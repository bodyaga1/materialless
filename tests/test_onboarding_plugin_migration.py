"""Regression coverage for archive safety before onboarding imports plugin code."""
import ast
import io
import json
import sys
import types
import warnings
import zipfile
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj" / "src" / "main" / "python"


@pytest.fixture
def preflight(monkeypatch):
    # Exercise the exact production function and archive reader without booting
    # Chaquopy/the plugin engine or running any plugin code.
    pkg = types.ModuleType("elyx_runtime")
    pkg.__path__ = [str(ROOT / "elyx_runtime")]
    monkeypatch.setitem(sys.modules, pkg.__name__, pkg)
    for name in ("errors", "archive"):
        qualified = f"elyx_runtime.{name}"
        module = types.ModuleType(qualified)
        module.__file__ = str(ROOT / "elyx_runtime" / f"{name}.py")
        monkeypatch.setitem(sys.modules, qualified, module)
        exec(compile(Path(module.__file__).read_text(encoding="utf-8"), module.__file__, "exec"),
             module.__dict__)
    source = ROOT / "extera_utils" / "plugin_loader.py"
    tree = ast.parse(source.read_text(encoding="utf-8"))
    function = next(node for node in tree.body if isinstance(node, ast.FunctionDef)
                    and node.name == "is_migration_safe_archive")
    namespace = {}
    exec(compile(ast.Module(body=[function], type_ignores=[]), str(source), "exec"), namespace)
    return namespace[function.name]


def make_archive(entries):
    data = io.BytesIO()
    with warnings.catch_warnings():
        warnings.simplefilter("ignore", UserWarning)
        with zipfile.ZipFile(data, "w", compression=zipfile.ZIP_DEFLATED) as archive:
            for name, value in entries:
                archive.writestr(name, value)
    data.seek(0)
    return data


BASE = [
    ("refmap.json", json.dumps({"main": "main.py"})),
    ("metainfo.json", '{"id":"demo","name":"Demo"}'),
    ("main.py", 'raise AssertionError("this code must never run during migration")'),
]
POISON = 'raise RuntimeError("executable data must not run while importing")'


@pytest.mark.parametrize(("entries", "expected"), [
    (BASE, True),
    ([("refmap.json", '{"metainfo":"meta.py","main":"main.py"}'), ("meta.py", POISON)], False),
    ([("refmap.json", '{"strings":"strings.py","main":"main.py"}'),
      BASE[1], ("strings.py", POISON)], False),
    ([("refmap.yaml", "main: main.py\nstrings: i18n\n"),
      BASE[1], ("i18n/locale_ru.py", POISON)], False),
    ([("refmap.yaml", "main: main.py\nlocales: i18n\n"),
      BASE[1], ("i18n/RU.PY", POISON)], False),
    ([("refmap.yaml", "main: main.py\nstrings: i18n\n"), BASE[1],
      ("i18n/deeper/other.py", POISON), ("i18n/locale_ru.json", "{}")], True),
    (BASE + [("../escape", "bad")], False),
    (BASE + [BASE[1]], False),
    ([("refmap.json", " " * 262145), BASE[1]], False),
    ([BASE[0], ("metainfo.json", " " * 524289)], False),
    ([("refmap.json", '{"main":["main.py"]}'), BASE[1]], False),
    ([BASE[0]], False),
    ([("refmap.json", '{"metainfo":"meta.txt"}'), ("meta.txt", "id: demo")], False),
    ([("refmap.yaml", "main: &entry main.py\nentry: *entry\n"), BASE[1]], False),
    ([BASE[0], ("metainfo.yaml", "id: demo\nname: Demo\na: &a [hello, hello]\n"
                "b: &b [*a, *a, *a]\ndescription: *b\n")], False),
    ([("refmap.json", '{"main":"main.py","strings":"locale.yml"}'), BASE[1],
      ("locale.yml", "title: &hello hello\ndesc: *hello\n")], False),
    ([BASE[0], ("metainfo.yaml", "id: demo\nname: Demo\ndescription: "
                + "[" * 40 + "text" + "]" * 40)], False),
    ([BASE[0], ("metainfo.json", '{"id":"demo","name":"Demo","description":'
                + "[" * 40 + '"text"' + "]" * 40 + "}")], False),
    ([("refmap.yaml", "main: main.py\nstrings: i18n\n"),
      ("metainfo.yaml", "id: demo\nname: Demo\nrequirements: [foo, bar]\n"
       "description: '{greeting}'\n"), ("i18n/locale_ru.yml", "greeting: Hello\n")], True),
    (None, False),
])
def test_archive_preflight(preflight, entries, expected):
    archive = make_archive(entries) if entries is not None else io.BytesIO(b"malformed")
    assert preflight(archive) is expected
