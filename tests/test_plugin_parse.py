import ast
import importlib.util
import json
import os
import sys
import types

import pytest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import baseline
import corpus

PYTHON_ROOT = os.environ.get("EXTERALESS_PYTHON_ROOT", corpus.PYTHON_ROOT)
METADATA_PARSER = os.path.join(PYTHON_ROOT, "extera_utils", "metadata_parser.py")

SYNTAX_BASELINE = "plugin_parse_syntax.json"
METADATA_BASELINE = "plugin_parse_metadata.json"
BASE_CLASS_BASELINE = "plugin_parse_base_class.json"


def _java_imports(source, path):
    roots = set()
    for node in ast.walk(ast.parse(source, filename=path)):
        if isinstance(node, ast.Import):
            names = [alias.name for alias in node.names]
        elif isinstance(node, ast.ImportFrom):
            names = [node.module or ""]
        else:
            continue
        for name in names:
            root = name.split(".")[0]
            if root in corpus.JAVA_ROOTS:
                roots.add(name)
    return sorted(roots)


def _install_stubs(names):
    for name in names:
        parts = name.split(".")
        for index in range(1, len(parts) + 1):
            dotted = ".".join(parts[:index])
            if dotted in sys.modules:
                continue
            module = types.ModuleType(dotted)
            module.__path__ = []
            sys.modules[dotted] = module
            if index > 1:
                setattr(sys.modules[".".join(parts[:index - 1])], parts[index - 1], module)


def _load_module(path, name):
    with open(path, encoding="utf-8") as handle:
        source = handle.read()
    _install_stubs(_java_imports(source, path))
    spec = importlib.util.spec_from_file_location(name, path)
    module = importlib.util.module_from_spec(spec)
    sys.modules[name] = module
    spec.loader.exec_module(module)
    return module


@pytest.fixture(scope="session")
def metadata_parser():
    if not os.path.isfile(METADATA_PARSER):
        pytest.skip(f"no metadata parser at {METADATA_PARSER}")
    return _load_module(METADATA_PARSER, "exteraless_metadata_parser")


@pytest.fixture(scope="session")
def plugins():
    loaded = corpus.load_corpus()
    if not loaded:
        pytest.skip(f"no plugin corpus at {corpus.CORPUS_DIR}")
    return loaded


def _report(new, gone, kind, reasons):
    lines = []
    if new:
        lines.append(f"{len(new)} plugin(s) newly {kind}:")
        for name in new:
            lines.append(f"  {name}: {reasons.get(name, '')}")
    if gone:
        lines.append(
            f"{len(gone)} baselined plugin(s) no longer {kind} "
            f"(refresh the baseline): {', '.join(gone)}")
    return "\n".join(lines)


def test_corpus_files_parse_as_python(plugins):
    reasons = {}
    for plugin in plugins:
        try:
            ast.parse(plugin.source, filename=plugin.name)
        except SyntaxError as error:
            reasons[plugin.name] = f"{type(error).__name__}: {error}"
        except ValueError as error:
            reasons[plugin.name] = f"{type(error).__name__}: {error}"
    new, gone = baseline.compare(SYNTAX_BASELINE, reasons)
    assert not new, _report(new, gone, "unparsable", reasons)


def test_metadata_parser_reads_every_plugin(metadata_parser, plugins):
    required = ("id", "name", "version")
    reasons = {}
    for plugin in plugins:
        try:
            meta = metadata_parser.read_metadata(plugin.path)
        except Exception as error:
            reasons[plugin.name] = f"{type(error).__name__}: {error}"
            continue
        missing = [
            field for field in required
            if not isinstance(meta.get(field), str) or not meta[field].strip()
        ]
        if missing:
            reasons[plugin.name] = "missing fields: " + ", ".join(missing)
    new, gone = baseline.compare(METADATA_BASELINE, reasons)
    assert not new, _report(new, gone, "rejected by the metadata parser", reasons)


def test_metadata_parser_json_contract_never_raises(metadata_parser, plugins):
    for plugin in plugins:
        payload = json.loads(metadata_parser.read_metadata_json(plugin.path))
        assert isinstance(payload.get("ok"), bool), plugin.name
        if payload["ok"]:
            assert payload["meta"]["id"], plugin.name
        else:
            assert payload["error"], plugin.name


def _base_plugin_names(tree):
    names = {"BasePlugin"}
    for node in ast.walk(tree):
        if isinstance(node, ast.ImportFrom):
            for alias in node.names:
                if alias.name == "BasePlugin":
                    names.add(alias.asname or alias.name)
        elif isinstance(node, ast.Assign) and isinstance(node.value, ast.Name) \
                and node.value.id in names:
            for target in node.targets:
                if isinstance(target, ast.Name):
                    names.add(target.id)
    return names


def _declares_base_plugin_subclass(tree):
    names = _base_plugin_names(tree)
    for node in ast.walk(tree):
        if not isinstance(node, ast.ClassDef):
            continue
        for base in node.bases:
            if isinstance(base, ast.Name) and base.id in names:
                return True
            if isinstance(base, ast.Attribute) and base.attr in names:
                return True
    return False


def test_every_plugin_declares_a_base_plugin_subclass(plugins):
    reasons = {}
    for plugin in plugins:
        tree = plugin.tree
        if tree is None:
            continue
        if not _declares_base_plugin_subclass(tree):
            reasons[plugin.name] = "no class derived from BasePlugin"
    new, gone = baseline.compare(BASE_CLASS_BASELINE, reasons)
    assert not new, _report(new, gone, "without a BasePlugin subclass", reasons)


@pytest.mark.parametrize("declarations", [
    "__app_version__=None", "__sdk_version__=None", "__min_version__=None",
    "__requirements__=None", "__permissions__=None", "__beta__=None",
    "__app_version__=None\n__sdk_version__=None\n__min_version__=None\n__requirements__=None\n__permissions__=None\n__beta__=None",
])
def test_legacy_optional_literal_none_metadata_is_no_constraint(metadata_parser, tmp_path, declarations):
    path = tmp_path / "reviewdemo.py"
    path.write_text('__id__="reviewdemo"\n__name__="Review Demo"\n' + declarations + '\nraise RuntimeError("scanner must not execute")\n')
    parsed = metadata_parser.read_metadata(str(path))
    assert parsed["id"] == "reviewdemo" and parsed["app_version"] is None and parsed["sdk_version"] is None
    assert parsed["requirements"] == [] and parsed["permissions"] == []
    assert parsed["beta"] is False
    assert parsed["permissions_declared"] is ("__permissions__" in declarations)
    payload = json.loads(metadata_parser.read_metadata_json(str(path)))
    assert payload == {"ok": True, "meta": parsed}
    assert metadata_parser.source_policy(path.read_bytes(), str(path), allow_headerless=True)[0] == parsed


@pytest.mark.parametrize("declarations, expected", [
    ('__app_version__=None\n__min_version__="13.1.1"', ">=13.1.1"),
    ('__min_version__=None\n__app_version__=">=13.1.1"', ">=13.1.1"),
])
def test_optional_null_does_not_drop_real_version_alias(metadata_parser, declarations, expected):
    source = ('__id__="reviewdemo"\n__name__="Review Demo"\n' + declarations).encode()
    assert metadata_parser.source_policy(source, "reviewdemo.py", allow_headerless=False)[0]["app_version"] == expected


@pytest.mark.parametrize("source", [
    '__id__=None\n__name__="Review Demo"\n__app_version__=None',
    '__id__="reviewdemo"\n__name__=None\n__sdk_version__=None',
    '__app_version__=None',  # still a managed-policy marker, not a headerless helper
    '__beta__=None',
    *['__id__="reviewdemo"\n__name__="Review Demo"\n' + field for field in (
        '__app_version__=False', '__sdk_version__=""', '__min_version__="bad"',
        '__beta__=0', '__beta__=1', '__beta__="false"', '__beta__=[]',
        '__beta__=None if True else True', '__beta__=None\n__beta__=True',
        '__beta__=True\n__beta__=None', '__requirements__=False', '__requirements__=[None]',
        '__permissions__=False', '__permissions__=[None]',
        '__app_version__=None\n__min_version__="bad"',
        '__app_version__=None\n__app_version__="13.1.1"',
        '__sdk_version__=None if True else "13.1.1"',
        '__requirements__=None\nif True:\n    __requirements__=["example"]',
    )],
])
def test_optional_none_does_not_weaken_strict_execution_metadata(metadata_parser, source):
    with pytest.raises(metadata_parser.PluginMetadataError):
        metadata_parser.source_policy(source.encode(), "reviewdemo.py", allow_headerless=True)


def test_optional_null_policy_invalidates_old_disk_cache(metadata_parser, tmp_path):
    from pathlib import Path
    path = tmp_path / "reviewdemo.py"
    path.write_text('__id__="reviewdemo"\n__name__="Review Demo"\n__app_version__=None\n__min_version__="13.1.1"\n')
    _, key = metadata_parser._source_bytes_and_key(str(path))
    cache = Path(metadata_parser._disk_cache_path(str(path)))
    cache.parent.mkdir()
    cache.write_text(json.dumps({"v": metadata_parser._DISK_CACHE_VERSION - 1, "size": key[0], "mtime_ns": key[1], "sha256": key[2],
        "meta": {"id": "reviewdemo", "app_version": None}, "roots": []}))
    assert metadata_parser.read_metadata(str(path))["app_version"] == ">=13.1.1"


@pytest.mark.parametrize("value, expected", [(None, False), (False, False), (True, True)])
def test_legacy_beta_literal_preserves_boolean_policy(metadata_parser, value, expected):
    source = f'__id__="reviewdemo"\n__name__="Review Demo"\n__beta__={value!r}\n'.encode()
    assert metadata_parser.source_policy(source, "reviewdemo.py", allow_headerless=False)[0]["beta"] is expected


@pytest.mark.parametrize("declarations, app, sdk", [
    ("__app_version__=12.9\n__sdk_version__=1.4", "12.9", "1.4"),
    ("__app_version__=12.10\n__sdk_version__=1.10", "12.10", "1.10"),
    ("__app_version__=12\n__sdk_version__=1", "12", "1"),
    ("__app_version__=None\n__min_version__=12.10", ">=12.10", None),
    ("__app_version__: str=(12.10)\n__min_version__=12.10", "12.10", None),
    ('__app_version__=">=12.10"\n__min_version__=12.10', ">=12.10", None),
    ("__app_version__=999999999.999999999", "999999999.999999999", None),
])
def test_plain_numeric_version_literals_retain_exact_spelling(metadata_parser, tmp_path, declarations, app, sdk):
    path = tmp_path / "plainfixture.py"
    source = ('__id__="plainfixture"\n__name__="Plain Fixture"\n' + declarations +
              '\nraise RuntimeError("scanner must not execute")\n')
    path.write_text(source)
    parsed = metadata_parser.read_metadata(str(path))
    assert parsed["app_version"] == app and parsed["sdk_version"] == sdk
    assert json.loads(metadata_parser.read_metadata_json(str(path))) == {"ok": True, "meta": parsed}
    assert metadata_parser.source_policy(path.read_bytes(), str(path), allow_headerless=False)[0] == parsed
    assert metadata_parser.source_policy(source, str(path), allow_headerless=True)[0] == parsed


@pytest.mark.parametrize("encoding, newline, cookie", [
    ("utf-8-sig", "\r\n", ""),
    ("latin-1", "\r\n", "# coding: latin-1"),
    ("latin-1", "\r", "# coding: latin-1"),
    ("latin-1", "\n", "# Café comment\n# coding: latin-1"),
    ("latin-1", "\r", "# Café comment\r# coding: latin-1"),
    ("latin-1", "\n", "# coding: latin-1 Café comment"),
])
def test_plain_numeric_literal_offsets_use_exact_decoded_source(metadata_parser, encoding, newline, cookie):
    # The AST stores UTF-8 byte column offsets, even for Latin-1 input. A
    # non-ASCII string on the same line must not shift the version token.
    # The real Python parser accepts non-UTF8 comments preceding a cookie
    # and bare CR files; don't reject these during lexical token extraction.
    source = newline.join(filter(None, (cookie, '__id__="plainfixture"',
              '__name__="Café"; __app_version__=12.10; __sdk_version__=1.10'))) + newline
    raw = source.encode(encoding)
    assert ast.parse(raw)  # all fixtures are valid Python source bytes
    meta, _ = metadata_parser.source_policy(raw, "plainfixture.py", allow_headerless=False)
    assert meta["name"] == "Café"
    assert meta["app_version"] == "12.10" and meta["sdk_version"] == "1.10"


@pytest.mark.parametrize("field, literal", [
    ("__app_version__", "1.2e1"), ("__sdk_version__", "1e1"),
    ("__min_version__", "1e999"), ("__app_version__", "-12.9"),
    ("__sdk_version__", "+1.4"), ("__min_version__", "0xC"),
    ("__app_version__", "1_2.9"), ("__sdk_version__", "1_2"),
    ("__min_version__", "0b1100"), ("__app_version__", "12."),
    ("__sdk_version__", ".9"), ("__min_version__", "12j"),
    ("__app_version__", "True"), ("__sdk_version__", "False"),
    ("__app_version__", "1234567890"), ("__sdk_version__", "1.1234567890"),
    ("__min_version__", 'float("12.9")'), ("__app_version__", "12.9 + 0"),
])
def test_plain_numeric_version_policy_rejects_non_decimal_syntax(metadata_parser, field, literal):
    source = ('__id__="plainfixture"\n__name__="Plain Fixture"\n'
              + f'{field}={literal}\nraise RuntimeError("scanner must not execute")\n').encode()
    with pytest.raises(metadata_parser.PluginMetadataError):
        metadata_parser.source_policy(source, "plainfixture.py", allow_headerless=True)


def test_plain_numeric_versions_do_not_collapse_alias_conflicts_or_duplicates(metadata_parser):
    prefix = '__id__="plainfixture"\n__name__="Plain Fixture"\n'
    for declarations, expected in (
        ("__app_version__=12.10\n__min_version__=12.1", "conflicting"),
        ("__sdk_version__=1.4\n__sdk_version__=1.4", "duplicate"),
        ("__app_version__=12.10\n__app_version__=None", "duplicate"),
    ):
        with pytest.raises(metadata_parser.PluginMetadataError, match=expected):
            metadata_parser.source_policy((prefix + declarations).encode(), "plainfixture.py", allow_headerless=False)
    with pytest.raises(metadata_parser.PluginMetadataError):
        metadata_parser.source_policy(b"__app_version__=12.9", "helper.py", allow_headerless=True)


def test_numeric_policy_invalidates_prior_disk_cache(metadata_parser, tmp_path):
    from pathlib import Path
    path = tmp_path / "plainfixture.py"
    path.write_text('__id__="plainfixture"\n__name__="Plain Fixture"\n__app_version__=12.10\n')
    _, key = metadata_parser._source_bytes_and_key(str(path))
    cache = Path(metadata_parser._disk_cache_path(str(path)))
    cache.parent.mkdir()
    cache.write_text(json.dumps({"v": metadata_parser._DISK_CACHE_VERSION - 1, "size": key[0],
        "mtime_ns": key[1], "sha256": key[2], "meta": {"id": "plainfixture", "app_version": "12.1"}, "roots": []}))
    assert metadata_parser.read_metadata(str(path))["app_version"] == "12.10"
