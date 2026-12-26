"""metainfo.yml parsing and normalization for Elyx plugins.

Produces the same metadata dict shape that extera_utils.metadata_parser yields
for plain .py plugins (id, name, description, author, version, icon,
app_version, sdk_version, beta, requirements) plus Elyx-specific extras
(min_version, requires). Also exposes read_metadata()/read_metadata_json() so
the host plugin loader can scan .elyx/.eaf files without executing anything.

Field rules of the .elyx metadata block:
  - id and name are required; id is 2-32 chars of [A-Za-z0-9_]
  - description defaults to "Description not provided", author to
    "Unknown author", version to "1.0.0"
  - legacy `min_version: X` maps to `app_version: ">=X"` when app_version is
    absent (same aliasing metadata_parser applies to __min_version__)
  - `requirements` is a comma-separated string (or YAML list) of PEP 508 specs
  - `requires` maps plugin ids (optionally with "(min_version)" suffix) to an
    optional download URL
  - description may contain {locale_key} placeholders resolved from the
    plugin's strings catalog (current locale, then English, then the key name)
  - dunder-wrapped keys (__name__) are normalized to their plain form
"""

from __future__ import annotations

import ast
import json
import re
import zipfile
from typing import Any, Callable, Dict, Optional

import yaml

from .archive import find_metainfo_member, load_refmap, open_archive, read_member
from .errors import ElyxArchiveError, ElyxArchiveReadError, MetainfoError

_ID_PATTERN = re.compile(r"^[A-Za-z0-9_]{2,32}$")
_PLACEHOLDER_PATTERN = re.compile(r"\{([A-Za-z0-9_]+)\}")
_REQUIRES_KEY_PATTERN = re.compile(r"^\s*([A-Za-z0-9_]{2,32})(?:\s*\(([^)]*)\))?\s*$")
_VERSION_POLICY = re.compile(r"(?:>=|<=|==|>|<)?\s*[0-9]{1,9}(?:\.[0-9]{1,9}){0,3}")


def _version_constraint(field: str, value: Any) -> str:
    if type(value) not in (str, int) or not _VERSION_POLICY.fullmatch(str(value).strip()):
        raise MetainfoError(f"invalid policy field {field!r}: use a quoted numeric version or constraint")
    return re.sub(r"\s+", "", str(value).strip())


def _minimum_constraint(value: str) -> str:
    return value if value.startswith((">", "<", "=")) else ">=" + value

_METADATA_EXTENSIONS = (".yaml", ".yml", ".json", ".py")


# Parsing

def _plain_key(key: str) -> str:
    return key[2:-2] if key.startswith("__") and key.endswith("__") and len(key) > 4 else key


def _normalize_keys(raw: Dict[str, Any]) -> Dict[str, Any]:
    """Normalize dunders; reject ambiguous policy, plain keys win for other values."""
    normalized: Dict[str, Any] = {}
    for key, value in raw.items():
        if not isinstance(key, str):
            continue
        plain = _plain_key(key)
        # Validate each beta spelling before alias equality (False == 0).
        if plain == "beta" and value is not None and type(value) is not bool:
            raise MetainfoError("invalid policy field 'beta': expected boolean or null")
        if plain in _POLICY_FIELDS and plain in normalized and normalized[plain] != value:
            raise MetainfoError(f"conflicting declarations for policy field {plain!r}")
        if plain not in normalized or key == plain:
            normalized[plain] = value
    return normalized


# Manifest values used for identity, compatibility, consent, and dependency checks.
_POLICY_FIELDS = frozenset({
    "id", "name", "version", "app_version", "sdk_version", "min_version",
    "beta", "permissions", "requirements", "requires",
})
_MUTATING_METHODS = frozenset({
    "append", "extend", "insert", "remove", "pop", "clear", "sort", "reverse",
    "update", "setdefault", "popitem", "add", "discard",
    "__setitem__", "__delitem__",
})


def _exec_python_mapping(name: str, source: str, *, strict_policy: bool = False) -> Dict[str, Any]:
    """Read simple public assignments from a .py data file without executing it."""
    try:
        tree = ast.parse(source, filename=name, mode="exec")
    except (SyntaxError, ValueError) as e:
        raise MetainfoError(f"cannot parse Python file {name}: {type(e).__name__}: {e}")
    values: Dict[str, Any] = {}

    class LiteralFloat(float):
        def __new__(cls, value, spelling):
            result = super().__new__(cls, value)
            result.spelling = spelling
            return result

    def policy_field(key: str) -> Optional[str]:
        if not strict_policy:
            return None
        plain = _plain_key(key)
        return plain if plain in _POLICY_FIELDS else None

    def reject(field: str) -> None:
        raise MetainfoError(f"policy field {field!r} in {name} must be a supported literal assignment")

    def validate_policy(field: str, value: Any) -> None:
        if field in ("id", "name"):
            valid = isinstance(value, str)
        elif field in ("app_version", "sdk_version", "min_version"):
            valid = value is None or type(value) in (str, int)
        elif field == "version":
            valid = type(value) in (str, int) and bool(str(value).strip())
        elif field in ("permissions", "requirements"):
            valid = value is None or isinstance(value, str) or (
                isinstance(value, (tuple, list)) and all(isinstance(item, str) for item in value)
            )
        elif field == "requires":
            valid = value is None or value == "" or (
                isinstance(value, dict) and all(isinstance(k, str) and (v is None or isinstance(v, str))
                                                for k, v in value.items())
            )
        else:  # beta
            valid = value is None or type(value) is bool
        if not valid:
            reject(field)

    def invalidate(key: str) -> None:
        field = policy_field(key)
        if field is not None:
            reject(field)
        values.pop(key, None)

    def root_name(node: ast.AST) -> Optional[str]:
        while isinstance(node, (ast.Attribute, ast.Subscript)):
            node = node.value
        return node.id if isinstance(node, ast.Name) else None

    def mutable_ids(value: Any, *, recursive: bool = True) -> set:
        found = set()
        visited = set()
        todo = [value]
        while todo:
            item = todo.pop()
            if id(item) in visited:
                continue
            visited.add(id(item))
            if type(item) in (list, dict, set):
                found.add(id(item))
            if recursive:
                if type(item) is dict:
                    todo.extend(item.values())
                    todo.extend(item.keys())
                elif type(item) in (list, tuple, set, frozenset):
                    todo.extend(item)
        return found

    def mutation_receiver(node: ast.AST) -> Any:
        # Only index exact builtin literal containers. No attribute lookup or user code.
        if isinstance(node, ast.Name):
            return values[node.id]
        if isinstance(node, ast.Subscript):
            container = mutation_receiver(node.value)
            index = resolve(node.slice)
            if type(container) is dict and type(index) in (str, int, bool):
                return container[index]
            if type(container) in (list, tuple) and type(index) is int:
                return container[index]
        raise ValueError("unresolved mutation receiver")

    def invalidate_mutation(*nodes: ast.AST) -> None:
        affected = set()
        unknown = set()
        for node in nodes:
            key = root_name(node)
            if key is None:
                continue
            field = policy_field(key)
            if field is not None:
                reject(field)
            try:
                ids = mutable_ids(mutation_receiver(node), recursive=False)
            except (ValueError, KeyError, IndexError, TypeError):
                ids = mutable_ids(values.get(key))
            if ids:
                affected.update(ids)
            else:
                unknown.add(key)
        # Compute all receiver identities before invalidating aliases (AugAssign may mutate both a
        # nested object and the containing slot). Don't miss shared children when a parent is dropped.
        for alias, candidate in list(values.items()):
            if alias in unknown or affected.intersection(mutable_ids(candidate)):
                invalidate(alias)

    def reject_unsupported_writes(node: ast.AST) -> None:
        if not strict_policy:
            return
        if isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef, ast.ClassDef)):
            invalidate(node.name)
            return  # Local declarations in a function/class aren't manifest fields.
        if isinstance(node, ast.Lambda):
            return
        if isinstance(node, ast.AugAssign):
            # +=, *=, |= etc may mutate a shared mutable object in place, not merely rebind.
            target = node.target
            if isinstance(target, (ast.Attribute, ast.Subscript)):
                invalidate_mutation(target, target.value)
            else:
                invalidate_mutation(target)
            reject_unsupported_writes(node.value)
            return
        if isinstance(node, ast.Name) and isinstance(node.ctx, (ast.Store, ast.Del)):
            invalidate(node.id)
        elif isinstance(node, (ast.Attribute, ast.Subscript)) and isinstance(node.ctx, (ast.Store, ast.Del)):
            if isinstance(node, ast.Subscript) and isinstance(node.value, ast.Call) and                     isinstance(node.value.func, ast.Name) and node.value.func.id in ("globals", "locals", "vars"):
                if isinstance(node.slice, ast.Constant) and type(node.slice.value) is str:
                    invalidate(node.slice.value)
                else:
                    raise MetainfoError(f"unsupported dynamic policy field write in {name}")
            else:
                invalidate_mutation(node.value)
            return
        elif isinstance(node, ast.Call) and isinstance(node.func, ast.Attribute) and node.func.attr in _MUTATING_METHODS:
            receiver = node.func.value
            if isinstance(receiver, ast.Call) and isinstance(receiver.func, ast.Name) and receiver.func.id in ("globals", "locals", "vars"):
                raise MetainfoError(f"unsupported dynamic policy field write in {name}")
            invalidate_mutation(receiver)
        elif isinstance(node, ast.alias):
            invalidate(node.asname or node.name.split(".")[0])
        elif isinstance(node, ast.ExceptHandler) and node.name is not None:
            invalidate(node.name)
        elif isinstance(node, (ast.MatchAs, ast.MatchStar, ast.MatchMapping)):
            key = getattr(node, "name", None) or getattr(node, "rest", None)
            if key is not None:
                invalidate(key)
        if isinstance(node, ast.comprehension):
            reject_unsupported_writes(node.iter)
            for cond in node.ifs:
                reject_unsupported_writes(cond)
            return
        for child in ast.iter_child_nodes(node):
            reject_unsupported_writes(child)

    def resolve(node: ast.AST, depth: int = 0) -> Any:
        # Metadata is a data format. Permit bounded string composition and
        # aliases of literal values, never runtime calls, lookups or formatting.
        if depth > 32:
            raise ValueError("metadata expression nesting limit")
        if isinstance(node, ast.Constant) and type(node.value) is float:
            return LiteralFloat(node.value, ast.get_source_segment(source, node))
        if isinstance(node, ast.Name):
            if node.id in values:
                return values[node.id]
            raise ValueError(node.id)
        if isinstance(node, (ast.List, ast.Tuple)):
            items = [resolve(item, depth + 1) for item in node.elts]
            return items if isinstance(node, ast.List) else tuple(items)
        if isinstance(node, ast.Dict):
            if any(key is None for key in node.keys):
                raise ValueError("metadata dictionary unpacking is not supported")
            mapping = {}
            for key, value in zip(node.keys, node.values):
                literal_key = resolve(key, depth + 1)
                if literal_key in mapping:
                    raise ValueError("duplicate metadata dictionary key")
                mapping[literal_key] = resolve(value, depth + 1)
            return mapping
        if isinstance(node, ast.BinOp) and isinstance(node.op, ast.Add):
            left, right = resolve(node.left, depth + 1), resolve(node.right, depth + 1)
            if type(left) is not str or type(right) is not str or len(left) + len(right) > 16384:
                raise ValueError("metadata string composition requires bounded strings")
            return left + right
        if isinstance(node, ast.JoinedStr):
            parts = []
            size = 0
            for part in node.values:
                if isinstance(part, ast.Constant) and type(part.value) is str:
                    text = part.value
                elif isinstance(part, ast.FormattedValue) and part.conversion in (-1, ord("s")) \
                        and part.format_spec is None:
                    scalar = resolve(part.value, depth + 1)
                    if isinstance(scalar, LiteralFloat):
                        scalar = float(scalar)
                    if type(scalar) not in (str, int, float, bool):
                        raise ValueError("metadata interpolation requires a literal scalar")
                    # All permitted types here are exact builtins from literal AST nodes.
                    text = str(scalar)
                else:
                    raise ValueError("metadata interpolation does not support runtime formatting")
                size += len(text)
                if size > 16384:
                    raise ValueError("metadata string composition limit")
                parts.append(text)
            return "".join(parts)
        return ast.literal_eval(node)

    unresolved = object()

    def bind(target: ast.AST, value: Any) -> None:
        if isinstance(target, ast.Name):
            if value is unresolved:
                invalidate(target.id)
                return
            field = policy_field(target.id)
            if field is not None:
                # Reject repeated declarations before overwriting an earlier policy,
                # including optional None. Nonpolicy aliases may still be rebound.
                if target.id in values:
                    raise MetainfoError(f"duplicate policy field {field!r} in {name}")
                if field in ("version", "app_version", "sdk_version", "min_version") and isinstance(value, LiteralFloat):
                    if not value.spelling or not re.fullmatch(r"[0-9]{1,9}(?:\.[0-9]{1,9}){1,3}", value.spelling):
                        raise MetainfoError(f"invalid policy field {field!r}: quote a non-decimal version")
                    value = value.spelling
                validate_policy(field, value)
            values[target.id] = value
            return
        if isinstance(target, (ast.Tuple, ast.List)):
            if type(value) in (tuple, list) and len(target.elts) == len(value):
                for sub_target, item in zip(target.elts, value):
                    bind(sub_target, item)
            else:
                reject_unsupported_writes(target)
            return
        reject_unsupported_writes(target)

    def evaluated(node: ast.AST) -> Any:
        reject_unsupported_writes(node)
        try:
            return resolve(node)
        except (ValueError, SyntaxError, TypeError, RecursionError, OverflowError):
            return unresolved

    for stmt in tree.body:
        if isinstance(stmt, ast.Assign):
            # Python evaluates the entire RHS once before *any* target is rebound.
            value = evaluated(stmt.value)
            for target in stmt.targets:
                bind(target, value)
        elif isinstance(stmt, ast.AnnAssign) and stmt.value is not None:
            bind(stmt.target, evaluated(stmt.value))
        else:
            reject_unsupported_writes(stmt)
    # Preserve shared literal objects while normalizing float wrappers. Expanding a DAG
    # such as a=[a, a] repeatedly would otherwise consume exponential time and memory.
    ordinary_memo: Dict[int, Any] = {}

    def ordinary_literal(value):
        if isinstance(value, LiteralFloat):
            return float(value)
        if type(value) not in (list, tuple, dict):
            return value
        key = id(value)
        if key in ordinary_memo:
            return ordinary_memo[key]
        if type(value) is list:
            result = []
            ordinary_memo[key] = result
            result.extend(ordinary_literal(item) for item in value)
        elif type(value) is tuple:
            result = tuple(ordinary_literal(item) for item in value)
            ordinary_memo[key] = result
        else:
            result = {}
            ordinary_memo[key] = result
            result.update((ordinary_literal(k), ordinary_literal(item)) for k, item in value.items())
        return result

    collected: Dict[str, Any] = {}
    for key, value in values.items():
        field = policy_field(key)
        if field is not None:
            if field in collected and collected[field] != value:
                raise MetainfoError(f"conflicting declarations for policy field {field!r} in {name}")
            collected[field] = value
            continue
        if key.startswith("_"):
            continue
        if isinstance(value, (str, int, float, bool, list, tuple, dict)) or value is None:
            collected[key] = ordinary_literal(value)
    return collected


def _json_manifest(text: str) -> Any:
    class Pairs(dict):
        def __init__(self, pairs):
            super().__init__(pairs)
            self.duplicates = set()
            seen = set()
            for key, _ in pairs:
                if key in seen:
                    self.duplicates.add(key)
                seen.add(key)
    # A numeric JSON version must retain its spelling, not float-rounded 13.10 -> 13.1.
    from decimal import Decimal
    raw = json.loads(text, object_pairs_hook=Pairs, parse_float=Decimal)
    if isinstance(raw, Pairs):
        for key in raw.duplicates:
            if _plain_key(key) in _POLICY_FIELDS:
                raise MetainfoError(f"duplicate policy field {_plain_key(key)!r}")
        for key, value in list(raw.items()):
            field = _plain_key(key)
            if field in ("version", "app_version", "sdk_version", "min_version") and isinstance(value, Decimal):
                raw[key] = str(value)
            if field == "requires" and isinstance(value, Pairs) and value.duplicates:
                raise MetainfoError("duplicate policy field 'requires' dependency")
    def ordinary(value):
        if isinstance(value, Decimal):
            return float(value)
        if isinstance(value, dict):
            return {key: ordinary(item) for key, item in value.items()}
        if isinstance(value, list):
            return [ordinary(item) for item in value]
        return value
    return ordinary(raw)


def _yaml_manifest(text: str) -> Any:
    # Inspect explicit keys, before SafeLoader flattens merges (legal overrides).
    # Read numeric version source spelling to avoid YAML float conversion loss.
    root = yaml.compose(text, Loader=yaml.SafeLoader)
    raw = yaml.safe_load(text)
    if isinstance(root, yaml.MappingNode) and isinstance(raw, dict):
        checked_requires = set()

        def check_requires(mapping, active):
            if id(mapping) in active:
                raise MetainfoError("cyclic policy field 'requires' mapping")
            if id(mapping) in checked_requires:
                return
            active = active | {id(mapping)}
            seen = set()
            for dep, value in mapping.value:
                if isinstance(dep, yaml.ScalarNode) and dep.tag == "tag:yaml.org,2002:merge":
                    merged = value.value if isinstance(value, yaml.SequenceNode) else [value]
                    for item in merged:
                        if isinstance(item, yaml.MappingNode):
                            check_requires(item, active)
                elif isinstance(dep, yaml.ScalarNode) and dep.tag == "tag:yaml.org,2002:str":
                    if dep.value in seen:
                        raise MetainfoError("duplicate policy field 'requires' dependency")
                    seen.add(dep.value)
            checked_requires.add(id(mapping))

        version_memo = {}

        def version_spellings(mapping, active):
            if id(mapping) in active:
                raise MetainfoError("cyclic policy field mapping")
            if id(mapping) in version_memo:
                return version_memo[id(mapping)]
            active = active | {id(mapping)}
            spellings = {}
            # SafeLoader flattens merge maps first; earlier maps win in a merge sequence.
            for key, value in mapping.value:
                if isinstance(key, yaml.ScalarNode) and key.tag == "tag:yaml.org,2002:merge":
                    merged = value.value if isinstance(value, yaml.SequenceNode) else [value]
                    for item in reversed(merged):
                        if isinstance(item, yaml.MappingNode):
                            spellings.update(version_spellings(item, active))
            seen = set()
            for key, value in mapping.value:
                if not isinstance(key, yaml.ScalarNode) or key.tag != "tag:yaml.org,2002:str":
                    continue
                spelling = key.value
                field = _plain_key(spelling)
                if field in _POLICY_FIELDS and spelling in seen:
                    raise MetainfoError(f"duplicate policy field {field!r}")
                seen.add(spelling)
                if field in ("version", "app_version", "sdk_version", "min_version"):
                    if isinstance(value, yaml.ScalarNode) and value.tag in ("tag:yaml.org,2002:int", "tag:yaml.org,2002:float"):
                        spellings[spelling] = value.value
                    else:
                        # Explicit nonnumeric overrides a numeric merged value.
                        spellings[spelling] = None
                if field == "requires" and isinstance(value, yaml.MappingNode):
                    check_requires(value, set())
            version_memo[id(mapping)] = spellings
            return spellings
        for key, spelling in version_spellings(root, set()).items():
            if spelling is not None:
                raw[key] = spelling
    return raw


def parse_mapping_file(name: str, data: bytes, *, what: str = "metainfo") -> Dict[str, Any]:
    """Parse a YAML/JSON/Python file into a plain mapping."""
    try:
        text = data.decode("utf-8")
    except UnicodeDecodeError as e:
        raise MetainfoError(f"{what} file {name} is not valid UTF-8: {e}")
    lowered = name.lower()
    strict = what == "metainfo"
    try:
        if lowered.endswith(".json"):
            parsed = _json_manifest(text) if strict else json.loads(text)
        elif lowered.endswith(".py"):
            parsed = _exec_python_mapping(name, text, strict_policy=strict)
        else:
            parsed = _yaml_manifest(text) if strict else yaml.safe_load(text)
    except MetainfoError:
        raise
    except Exception as e:
        raise MetainfoError(f"cannot parse {what} file {name}: {type(e).__name__}: {e}")
    if not isinstance(parsed, dict) or not parsed:
        raise MetainfoError(f"{what} file {name} must contain a non-empty mapping")
    return parsed


# Validation / normalization

def validate_plugin_id(plugin_id: Any) -> str:
    if not isinstance(plugin_id, str) or not _ID_PATTERN.match(plugin_id):
        raise MetainfoError(
            f"invalid plugin id {plugin_id!r}: must be 2-32 characters of "
            "ASCII letters, digits and '_'"
        )
    return plugin_id


def _parse_requirements(value: Any) -> list:
    if value is None or value == "":
        return []
    if isinstance(value, str):
        return [item.strip() for item in value.split(",") if item.strip()]
    if isinstance(value, (list, tuple)) and all(isinstance(item, str) for item in value):
        return list(value)
    raise MetainfoError(
        "requirements must be a comma-separated string or a list of PEP 508 strings"
    )


def _parse_requires(value: Any) -> Dict[str, Dict[str, Optional[str]]]:
    if value in (None, "", {}):
        return {}
    if not isinstance(value, dict):
        raise MetainfoError("requires must be a mapping of plugin_id -> download URL")
    requires: Dict[str, Dict[str, Optional[str]]] = {}
    for raw_key, raw_url in value.items():
        if type(raw_key) is not str:
            raise MetainfoError("invalid policy field 'requires' dependency ID")
        match = _REQUIRES_KEY_PATTERN.match(raw_key)
        if not match:
            raise MetainfoError(f"invalid required plugin id {raw_key!r}")
        dep_id, dep_version = match.group(1), match.group(2)
        if dep_id in requires:
            raise MetainfoError("duplicate policy field 'requires' dependency")
        if raw_url is not None and type(raw_url) is not str:
            raise MetainfoError("invalid policy field 'requires' URL")
        minimum = None
        if dep_version is not None:
            minimum = _version_constraint("requires", dep_version)
            if minimum.startswith(">="):
                minimum = minimum[2:]
            elif minimum.startswith((">", "<", "=")):
                raise MetainfoError("invalid policy field 'requires': dependency minimum must be >= version")
        requires[dep_id] = {"min_version": minimum, "url": raw_url or None}
    return requires


def _parse_permissions(value: Any) -> list:
    from extera_utils.metadata_parser import PluginMetadataError, _validate_permissions
    try:
        return _validate_permissions([] if value is None or value == "" else value)
    except PluginMetadataError as e:
        raise MetainfoError(str(e).replace("__permissions__", "permissions")) from None


def resolve_placeholders(text: str, lookup: Optional[Callable[[str], Any]]) -> str:
    """Replace {key} placeholders using *lookup* (falls back to the key name)."""
    # Metadata is shown in UI and scanned even for disabled plugins. Never
    # expand a small template into an unbounded allocation via locale strings.
    limit = 1024 * 1024
    expanded_size = len(text)
    if expanded_size > limit:
        raise MetainfoError("metadata text size limit")
    if lookup is None or "{" not in text:
        return text

    def _replace(match: "re.Match") -> str:
        nonlocal expanded_size
        value = lookup(match.group(1))
        replacement = match.group(1) if value is None else str(value)
        expanded_size += len(replacement) - len(match.group(0))
        if expanded_size > limit:
            raise MetainfoError("metadata text size limit")
        return replacement

    return _PLACEHOLDER_PATTERN.sub(_replace, text)


def build_metadata(raw: Dict[str, Any],
                   string_lookup: Optional[Callable[[str], Any]] = None) -> Dict[str, Any]:
    """Normalize a parsed metainfo mapping into the engine metadata shape."""
    meta = _normalize_keys(raw)

    plugin_id = validate_plugin_id(meta.get("id"))

    name = meta.get("name")
    if not isinstance(name, str) or not name.strip():
        raise MetainfoError("metainfo is missing the required non-empty `name` field")

    version = meta.get("version", "1.0.0")
    if version is None or type(version) is bool or isinstance(version, (list, tuple, dict, set)) or not str(version).strip():
        raise MetainfoError("invalid policy field 'version'")
    if not isinstance(version, str):
        version = str(version)

    description = meta.get("description")
    if not description:
        description = "Description not provided"
    else:
        description = resolve_placeholders(str(description), string_lookup)

    author = meta.get("author") or "Unknown author"

    declared_permissions = "permissions" in meta
    permissions = _parse_permissions(meta.get("permissions")) if declared_permissions else []

    # Literal null is the legacy spelling of an unspecified optional constraint.
    # A non-null legacy minimum still applies when app_version is null.
    versions = {field: _version_constraint(field, meta[field])
                for field in ("min_version", "app_version", "sdk_version")
                if field in meta and meta[field] is not None}
    min_version = versions.get("min_version")
    app_version = versions.get("app_version")
    if min_version is not None:
        legacy = _minimum_constraint(min_version)
        if app_version is not None and _minimum_constraint(app_version) != legacy:
            raise MetainfoError("conflicting policy fields 'app_version' and 'min_version'")
        if app_version is None:
            app_version = legacy
    # Beta was validated per raw spelling before alias normalization; null is false.

    return {
        "id": plugin_id,
        "name": name.strip(),
        "description": description,
        "author": str(author),
        "version": version,
        "icon": meta.get("icon") or None,
        "app_version": str(app_version) if app_version is not None else None,
        "sdk_version": versions.get("sdk_version"),
        "min_version": str(min_version) if min_version is not None else None,
        "beta": meta.get("beta") is True,
        "requirements": _parse_requirements(meta.get("requirements")),
        "requires": _parse_requires(meta.get("requires")),
        "permissions": permissions,
        "permissions_declared": declared_permissions,
    }


# Archive-level metadata reading (no extraction, no code execution)

def read_metadata(path: str, string_lookup: Optional[Callable[[str], Any]] = None) -> Dict[str, Any]:
    """Read and normalize the metadata of an .elyx/.eaf archive.

    Reads only the refmap, the metainfo file and (when no explicit
    *string_lookup* is given) the declared localization files — directly from
    the ZIP, without extracting or executing plugin code.
    """
    with open_archive(path) as zf:
        refmap = load_refmap(zf)
        metainfo_member = find_metainfo_member(zf, refmap)
        raw = parse_mapping_file(metainfo_member, read_member(zf, metainfo_member))
        if string_lookup is None:
            string_lookup = _archive_string_lookup(zf, refmap)
    return build_metadata(raw, string_lookup)


def _archive_string_lookup(zf: zipfile.ZipFile, refmap: Dict[str, str]):
    """A key lookup over the archive's localization files (current locale)."""
    from .localization import Strings, load_strings_from_zip

    declared = refmap.get("strings") or refmap.get("locales")
    if not declared:
        return None
    catalog = load_strings_from_zip(zf, declared.strip("/"))
    if not catalog:
        return None
    # Strings.get() already falls back to the key itself when missing, which
    # matches the documented placeholder behavior for absent keys.
    return Strings(catalog).get


def read_metadata_json(path: str) -> str:
    """Same contract as extera_utils.metadata_parser.read_metadata_json."""
    try:
        meta = read_metadata(path)
        return json.dumps({"ok": True, "meta": meta}, ensure_ascii=False)
    except Exception as e:
        # Refmap/manifest parsers wrap exceptions in domain errors. A wrapped
        # I/O, missing dependency, resource or unexpected runtime failure is
        # not proof that the archive bytes are malformed.
        format_errors = (ElyxArchiveError, MetainfoError, zipfile.BadZipFile,
                         UnicodeError, ValueError, SyntaxError, yaml.YAMLError)
        invalid_source = isinstance(e, (ElyxArchiveError, MetainfoError, zipfile.BadZipFile, UnicodeError))
        cause = e
        seen = set()
        while invalid_source and cause is not None and id(cause) not in seen:
            seen.add(id(cause))
            if isinstance(cause, ElyxArchiveReadError) or not isinstance(cause, format_errors):
                invalid_source = False
                break
            cause = cause.__cause__ if cause.__cause__ is not None else cause.__context__
        result = {"ok": False, "error": f"{type(e).__name__}: {e}"}
        if invalid_source:
            result["invalid_source"] = True
        return json.dumps(result, ensure_ascii=False)
