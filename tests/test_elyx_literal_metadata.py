"""Metadata is read before plugin consent; scanning data files must not execute them."""
import io
import json
import subprocess
import sys
import unittest
import zipfile
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
# Importing elyx_runtime installs its facade and loads SDK-dependent modules.
# Test the real scanner in a fresh interpreter, not pytest's SDK stub process.

class ElyxLiteralMetadataTests(unittest.TestCase):
    def run_in_child(self):
        if __name__ == "__main__":
            return False
        subprocess.run(
            [sys.executable, "-B", str(Path(__file__).resolve()),
             f"{type(self).__name__}.{self._testMethodName}"],
            check=True,
        )
        return True

    def archive(self, files):
        stream = io.BytesIO()
        with zipfile.ZipFile(stream, "w") as archive:
            for name, value in files.items():
                archive.writestr(name, value)
        stream.seek(0)
        return stream

    def test_literal_aliases_annotations_and_assignments_are_read_without_execution(self):
        if self.run_in_child():
            return
        src = b"""
id = "probe_plugin"
name: str = "Probe"
base = version = "1.2.3"
copy = name
author, label = ("Example", "Ready")
permissions = ["messages.read"]
obsolete = 1
obsolete = str(1)
raise RuntimeError("metadata scanner must not execute statements")
"""
        result = metadata.parse_mapping_file("metainfo.py", src)
        self.assertEqual(result["id"], "probe_plugin")
        self.assertEqual(result["name"], "Probe")
        self.assertEqual(result["base"], result["version"])
        self.assertEqual(result["copy"], "Probe")
        self.assertEqual((result["author"], result["label"]), ("Example", "Ready"))
        self.assertEqual(result["permissions"], ["messages.read"])
        self.assertNotIn("obsolete", result)

    def test_python_manifest_is_read_by_real_archive_scanner(self):
        if self.run_in_child():
            return
        archive = self.archive({
            "refmap.yml": "metainfo: metainfo.py\nmain: main.py\n",
            "metainfo.py": (
                'id = "probe_plugin"\nname: str = "Probe"\n'
                'permissions = ["messages.read"]\n'
                'raise RuntimeError("metadata scanner must not execute statements")\n'
            ),
            "main.py": 'raise RuntimeError("scanner must not load plugin runtime")\n',
        })
        result = metadata.read_metadata(archive)
        self.assertEqual(result["id"], "probe_plugin")
        self.assertEqual(result["name"], "Probe")
        self.assertTrue(result["permissions_declared"])
        self.assertEqual(result["permissions"], ["messages.read"])

    def test_python_locale_is_read_by_scanner_with_literal_fallback(self):
        if self.run_in_child():
            return
        archive = self.archive({
            "refmap.yml": "metainfo: metainfo.yml\nmain: main.py\nstrings: strings\n",
            "metainfo.yml": 'id: probe_plugin\nname: Probe\ndescription: "{title} {subtitle}"\n',
            "main.py": 'raise RuntimeError("scanner must not load plugin runtime")\n',
            "strings/strings_en.json": '{"title":"English","subtitle":"Fallback"}',
            "strings/strings_ru.py": (
                'heading: str = "Hello"\ntitle = heading\n'
                'raise RuntimeError("locale scanner must not execute statements")\n'
            ),
        })
        previous = localization._locale_override
        try:
            localization.set_locale_override("ru")
            result = metadata.read_metadata(archive)
        finally:
            localization.set_locale_override(previous)
        self.assertEqual(result["description"], "Hello Fallback")

    def test_yaml_and_json_mappings_are_unchanged(self):
        if self.run_in_child():
            return
        self.assertEqual(metadata.parse_mapping_file("meta.yml", b"id: probe_plugin\nname: Probe\n"),
                         {"id": "probe_plugin", "name": "Probe"})
        self.assertEqual(metadata.parse_mapping_file("meta.json", b'{"id":"probe_plugin","name":"Probe"}'),
                         {"id": "probe_plugin", "name": "Probe"})
        extra = metadata.parse_mapping_file("meta.json", b'{"id":"probe_plugin","name":"Probe","extra":{"n":1.5}}')
        self.assertIs(type(extra["extra"]["n"]), float)


    def test_nonliteral_or_ambiguous_policy_declarations_fail_closed_in_real_archive(self):
        if self.run_in_child():
            return
        cases = {
            "computed sdk": 'sdk_version = str("999")',
            "annotated app": 'app_version: str = str("999")',
            "legacy min": 'min_version = str("999")',
            "version": 'version = str("1.0")',
            "identity": 'id = str("probe_plugin")',
            "name": 'name = str("Probe")',
            "permissions": 'permissions = list(["messages.read"])',
            "requires": 'requires = {"dependency": str("description")}',
            "requirements": 'requirements = [str("example")]',
            "nested dependency": 'requires = {"dependency": {"nested": "unsupported"}}',
            "unresolved alias": 'base = str("999")\nsdk_version = base',
            "reassigned version": 'sdk_version = "1"\nsdk_version = str("999")',
            "annotation without value": 'sdk_version: str',
            "conditional policy": 'if True:\n    sdk_version = "999"',
            "namespace policy": 'globals()["sdk_version"] = "99"',
            "namespace update": 'globals().update({"sdk_version":"99"})',
            "namespace locals": 'locals().setdefault("sdk_version","99")',
            "mutable policy": 'permissions = ["messages.read"]\npermissions.append("files")',
            "mutable alias before policy": 'alias = ["messages.read"]\nalias.append("files")\npermissions = alias',
            "mutable alias after policy": 'alias = ["messages.read"]\npermissions = alias\nalias.append("files")',
            "nested alias mutation": 'alias = ["messages.read"]\npermissions = alias\nholder = [alias]\nholder[0].append("files")',
            "nested alias assignment mutation": 'alias = ["messages.read"]\npermissions = alias\nholder = {"p": alias}\nholder["p"][0] = "files"',
            "chained alias mutation": 'permissions = alias = ["messages.read"]\nalias.append("files")',
            "augmented alias mutation": 'alias = ["messages.read"]\npermissions = alias\nalias += ["files"]',
            "nested augmented alias mutation": 'alias = ["messages.read"]\npermissions = alias\nholder = [alias]\nholder[0] += ["files"]',
            "nested augmented policy-container mutation": 'requires = {"dep": None}\nalias = [requires]\nalias[0] |= {"dep2": None}',
            "duplicate nested dependency": 'requires = {"dep": None, "dep": "https://example.invalid"}',
            "empty version": 'sdk_version = ""',
            "null nonoptional version": 'version = None',
            "computed boolean beta": 'beta = bool(False)',
            "duplicate null beta": 'beta = True\nbeta = None',
            "duplicate beta after null": 'beta = None\nbeta = True',
            "dunder conflicting beta": '__beta__ = True\nbeta = None',
            "numeric beta": 'beta = 0',
            "null conflicting alias": '__app_version__ = None\napp_version = ">=99"',
            "malformed version": 'sdk_version = ">=not-a-version9"',
            "zero boolean version": 'sdk_version = False',
            "invalid beta": 'beta = "false"',
            "dunder nonliteral": '__sdk_version__ = str("999")',
            "dynamic f-string": 'sdk_version = f"{str(999)}"',
            "format spec": 'sdk_version = f"{1:10000000}"',
            "arithmetic": 'min_version = 1 + 2',
            "dunder conflict": '__app_version__ = ">=1"\napp_version = ">=2"',
        }
        for label, assignment in cases.items():
            with self.subTest(case=label):
                archive = self.archive({
                    "refmap.yml": "metainfo: metainfo.py\nmain: main.py\n",
                    "metainfo.py": 'id = "probe_plugin"\nname = "Probe"\n' + assignment + "\n",
                    "main.py": 'raise RuntimeError("scanner must not load plugin runtime")\n',
                })
                with self.assertRaisesRegex(metadata.MetainfoError, "policy field"):
                    metadata.read_metadata(archive)

    def test_optional_null_metadata_all_archive_formats_and_real_minimum_alias(self):
        if self.run_in_child():
            return
        for minimum in (None, "13.1.1"):
            for ext in ("py", "json", "yml"):
                with self.subTest(format=ext, minimum=minimum):
                    raw = {"id": "probe_plugin", "name": "Probe", "app_version": None,
                           "sdk_version": None, "min_version": minimum, "requirements": None,
                           "permissions": None, "requires": None, "beta": None}
                    if ext == "py":
                        text = "\n".join(f"{key}={value!r}" for key, value in raw.items())
                    elif ext == "json":
                        text = json.dumps(raw)
                    else:
                        text = "\n".join(f"{key}: {json.dumps(value)}" for key, value in raw.items())
                    member = "metainfo." + ext
                    archive = self.archive({"refmap.yml": f"metainfo: {member}\nmain: main.py\n",
                        member: text, "main.py": 'raise RuntimeError("scanner must not load plugin runtime")'})
                    result = metadata.read_metadata(archive)
                    self.assertEqual(result["app_version"], ">=" + minimum if minimum else None)
                    self.assertIsNone(result["sdk_version"])
                    self.assertIs(result["beta"], False)
                    self.assertEqual(result["min_version"], minimum)
                    self.assertEqual(result["requirements"], [])
                    self.assertEqual(result["permissions"], [])
                    self.assertTrue(result["permissions_declared"])
                    self.assertEqual(result["requires"], {})
        # A dependency with null download URL still requires that plugin and minimum.
        result = metadata.build_metadata({"id": "probe_plugin", "name": "Probe", "requires": {"dep (13.1.1)": None}})
        self.assertEqual(result["requires"], {"dep": {"min_version": "13.1.1", "url": None}})

    def test_beta_none_and_actual_booleans_only_across_archive_formats(self):
        if self.run_in_child():
            return
        examples = [([("beta", v)], v is True) for v in (None, False, True)]
        examples += [([("beta", v)], "reject") for v in (0, 1, "false", [])]
        examples += [([(first, a), (second, b)], "reject")
                     for first, second in (("beta", "beta"), ("beta", "__beta__"), ("__beta__", "beta"))
                     for a, b in ((True, None), (None, True), (False, 0), (0, False))]
        for fields, expected in examples:
            for ext in ("py", "json", "yml"):
                with self.subTest(fields=fields, format=ext):
                    pairs = [("id", "probe_plugin"), ("name", "Probe"), *fields]
                    if ext == "py":
                        text = "\n".join(f"{key}={value!r}" for key, value in pairs)
                    elif ext == "json":
                        text = "{" + ",".join(json.dumps(key) + ":" + json.dumps(value)
                                              for key, value in pairs) + "}"
                    else:
                        text = "\n".join(f"{key}: {json.dumps(value)}" for key, value in pairs)
                    member = "metainfo." + ext
                    archive = self.archive({"refmap.yml": f"metainfo: {member}\nmain: main.py\n",
                        member: text, "main.py": 'raise RuntimeError("scanner must not load plugin runtime")'})
                    if expected == "reject":
                        with self.assertRaisesRegex(metadata.MetainfoError, "policy field"):
                            metadata.read_metadata(archive)
                    else:
                        self.assertIs(metadata.read_metadata(archive)["beta"], expected)

    def test_repeated_policy_bindings_cannot_replace_real_constraints_with_null(self):
        if self.run_in_child():
            return
        examples = {
            "app_version": ">=99", "sdk_version": "99", "min_version": "99",
            "permissions": ["messages.read"], "requirements": ["example>=1"],
            "requires": {"dep (99)": None},
        }
        for field, real in examples.items():
            for spelling in (field, "__" + field + "__"):
                for first, second in ((real, None), (None, real), (None, None), (real, real)):
                    for ext in ("py", "json", "yml"):
                        with self.subTest(field=spelling, first=first, second=second, format=ext):
                            pairs = [("id", "probe_plugin"), ("name", "Probe"),
                                     (spelling, first), (spelling, second)]
                            if ext == "py":
                                text = "\n".join(f"{key}={value!r}" for key, value in pairs)
                            elif ext == "json":
                                text = "{" + ",".join(json.dumps(key) + ":" + json.dumps(value)
                                                      for key, value in pairs) + "}"
                            else:
                                text = "\n".join(f"{key}: {json.dumps(value)}" for key, value in pairs)
                            member = "metainfo." + ext
                            archive = self.archive({"refmap.yml": f"metainfo: {member}\nmain: main.py\n",
                                member: text, "main.py": 'raise RuntimeError("scanner must not load plugin runtime")'})
                            with self.assertRaisesRegex(metadata.MetainfoError, "duplicate policy field"):
                                metadata.read_metadata(archive)

        for src in (b'sdk_version: str = "99"\nsdk_version = None',
                    b'sdk_version, sdk_version = "99", None',
                    b'sdk_version = sdk_version = None',
                    b'id="probe_plugin"\nid="other"', b'name="Probe"\nname="Other"',
                    b'version="1"\nversion="2"', b'beta=True\nbeta=False'):
            with self.subTest(source=src):
                with self.assertRaisesRegex(metadata.MetainfoError, "duplicate policy field"):
                    metadata.parse_mapping_file("metainfo.py", src)

        # Rebinding ordinary aliases remains supported, and app/min are distinct fields.
        valid = metadata.build_metadata(metadata.parse_mapping_file("metainfo.py",
            b'id="probe_plugin"\nname="Probe"\nmin_target="12"\nmin_target="13.1.1"\n'
            b'app_version=None\nmin_version=min_target'))
        self.assertEqual(valid["app_version"], ">=13.1.1")
        self.assertEqual(metadata.parse_mapping_file("strings.py", b'sdk_version="old"\nsdk_version="new"',
            what="localization"), {"sdk_version": "new"})

    def test_policy_literals_aliases_and_nested_data_are_preserved(self):
        if self.run_in_child():
            return
        src = b"""
id = "probe_plugin"
name: str = "Probe"
target = "2." + "0"
__sdk_version__: str = target
major = 1
minor = 5
min_version = f"{major}.{minor}"
read_permission = "messages.read"
perms = [read_permission, "files"]
permissions = perms
requirements = ("example>=1",)
requires = {"other_plugin (1.2)": None}
optional = str("ignored")
first, second = "14.1", "15.2"
first, second = second, first
app_version = ">=1.5"
unused, swap = first, second
unrelated = ["one"]
holder = [perms, unrelated]
holder[1].append("two")
"""
        result = metadata.build_metadata(metadata.parse_mapping_file("metainfo.py", src))
        self.assertEqual(result["sdk_version"], "2.0")
        self.assertEqual(result["app_version"], ">=1.5")
        swapped = metadata.parse_mapping_file("metainfo.py", b'old, new = "1.2", "3.4"\nold, new = new, old\nsdk_version = new')
        self.assertEqual(swapped["sdk_version"], "1.2")
        shared = metadata.parse_mapping_file("metainfo.py",
            b'id="probe_plugin"\nname="Probe"\na=[1.2]\n' + b'a=[a,a]\n' * 40)
        self.assertIs(shared["a"][0], shared["a"][1])

        self.assertEqual(result["permissions"], ["messages.read", "files"])
        self.assertTrue(result["permissions_declared"])
        self.assertEqual(result["requirements"], ["example>=1"])
        self.assertEqual(result["requires"], {"other_plugin": {"min_version": "1.2", "url": None}})

    def test_locale_keys_and_nonpolicy_computations_still_use_literal_data_only(self):
        if self.run_in_child():
            return
        values = metadata.parse_mapping_file("strings_en.py",
            b'title = "Ready"\nsdk_version = str("label")\nrequires = list([])\n',
            what="localization")
        self.assertEqual(values, {"title": "Ready"})


    def test_literal_policy_validation_is_identical_for_archive_formats(self):
        if self.run_in_child():
            return
        cases = [
            ("metainfo.yml", "id: probe_plugin\nname: Probe\nsdk_version: false\n"),
            ("metainfo.yml", "id: probe_plugin\nname: Probe\npermissions: false\n"),
            ("metainfo.yml", "id: probe_plugin\nname: Probe\nsdk_version: '1'\nsdk_version: '99'\n"),
            ("metainfo.yml", "id: probe_plugin\nname: Probe\n__sdk_version__: '1'\nsdk_version: '99'\n"),
            ("metainfo.yml", "id: probe_plugin\nname: Probe\ndeps: &d {dep: null, dep: x}\nrequires: {<<: *d}\n"),
            ("metainfo.json", '{"id":"probe_plugin","name":"Probe","sdk_version":"1","sdk_version":"99"}'),
            ("metainfo.json", '{"id":"probe_plugin","name":null,"app_version":null}'),
            ("metainfo.yml", "id: null\nname: Probe\nsdk_version: null\n"),
            ("metainfo.py", 'id=None\nname="Probe"\nsdk_version=None'),
            ("metainfo.json", '{"id":"probe_plugin","name":"Probe","permissions":false}'),
            ("metainfo.json", '{"id":"probe_plugin","name":"Probe","requires":{"dep":"x","dep":"y"}}'),
            ("metainfo.py", 'id="probe_plugin"\nname="Probe"\npermissions=False'),
            ("metainfo.py", 'id="probe_plugin"\nname="Probe"\napp_version=">=1"\nmin_version=">=99"'),
        ]
        for member, content in cases:
            with self.subTest(member=member, content=content):
                archive = self.archive({
                    "refmap.yml": f"metainfo: {member}\nmain: main.py\n",
                    member: content,
                    "main.py": 'raise RuntimeError("scanner must not load plugin runtime")',
                })
                with self.assertRaises(metadata.MetainfoError):
                    metadata.read_metadata(archive)

        for member, content in [
            ("metainfo.yml", "id: probe_plugin\nname: Probe\nversion: 13.10\nsdk_version: 13.10\nmin_version: '>=1.5'\n"),
            ("metainfo.yml", "defaults: &v {version: 13.10, sdk_version: 13.10}\n<<: *v\nid: probe_plugin\nname: Probe\nmin_version: '>=1.5'\ndeps: &d {dep: null}\nrequires: {<<: *d, dep: https://example.invalid}\n"),
            ("metainfo.json", '{"id":"probe_plugin","name":"Probe","version":13.10,"sdk_version":13.10,"min_version":">=1.5"}'),
            ("metainfo.py", 'id="probe_plugin"\nname="Probe"\nbase=13.10\nversion=base\nsdk_version="13." + "10"\nmin_version=">=1.5"'),
        ]:
            with self.subTest(member=member):
                archive = self.archive({
                    "refmap.yml": f"metainfo: {member}\nmain: main.py\n",
                    member: content,
                    "main.py": 'raise RuntimeError("scanner must not load plugin runtime")',
                })
                result = metadata.read_metadata(archive)
                self.assertEqual(result["sdk_version"], "13.10")
                self.assertEqual(result["version"], "13.10")
                self.assertEqual(result["app_version"], ">=1.5")

if __name__ == "__main__":
    sys.path.insert(0, str(ROOT / "TMessagesProj/src/main/python"))
    from elyx_runtime import localization, metadata

    unittest.main()
