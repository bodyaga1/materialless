"""Offline release guard tests; no signer secrets or GitHub operations."""
import importlib.util
import sys
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[1]
def script(name):
    spec = importlib.util.spec_from_file_location(name, ROOT / ".github/scripts" / (name + ".py"))
    module = importlib.util.module_from_spec(spec)
    sys.modules[name] = module
    spec.loader.exec_module(module)
    return module


channel = script("release_channel")
verify = script("verify_release")
target = script("verify_release_target")


class ReleaseGuardTests(unittest.TestCase):
    def test_stale_beta_is_rejected_before_publication(self):
        tags = ["v1.9.2", "1.9.2-beta.1"]
        values = channel.resolve("push", "refs/heads/beta", "beta", "false", "true", "", "1.9.0", tags)
        self.assertEqual(values["version_base"], "1.9.3")
        with self.assertRaisesRegex(SystemExit, "behind"):
            channel.validate_publish(values, "1.9.0", 1347, tags, lambda _: 1348, lambda _: False)
        with self.assertRaisesRegex(SystemExit, "higher"):
            channel.validate_publish(values, "1.9.2", 1347, tags, lambda _: 1348, lambda _: True)
        with self.assertRaisesRegex(SystemExit, "higher"):
            channel.validate_publish(values, "1.9.2", 1348, tags, lambda _: 1348, lambda _: True)
        channel.validate_publish(values, "1.9.2", 1349, tags, lambda _: 1348, lambda _: True)

    def test_stable_tag_cannot_override_source_version_and_equal_beta_code_is_valid(self):
        tags = ["v1.9.1", "1.9.2-beta.1", "v1.9.2"]
        values = channel.resolve("push", "refs/tags/v1.9.2", "v1.9.2", "false", "true", "", "1.9.2", tags)
        with self.assertRaisesRegex(SystemExit, "must match"):
            channel.validate_publish(values, "1.9.1", 1348, tags, lambda _: 1348, lambda _: True)
        channel.validate_publish(values, "1.9.2", 1348, tags, lambda _: 1348, lambda _: True)

    def test_signature_and_package_version_checks(self):
        digest = "a" * 64
        badging = "package: name='com.materialless.app' versionCode='1348' versionName='1.9.2-abcdef0'"
        signers = verify.parse_signers("Signer #1 certificate DN: CN=Release\nSigner #1 certificate SHA-256 digest: " + digest)
        candidate = verify.ApkMetadata(*verify.parse_badging(badging), signers)
        reference = verify.ApkMetadata("com.materialless.app", 1347, "1.9.1-fedcba0", signers)
        verify.verify_candidate(candidate, "com.materialless.app", 1348, "1.9.2-abcdef0", reference)
        with self.assertRaises(verify.ReleaseError):
            verify.verify_candidate(candidate, "com.materialless.app", 1349, "1.9.2-abcdef0", reference)
        with self.assertRaises(verify.ReleaseError):
            verify.verify_candidate(candidate, "com.materialless.app", 1348, "1.9.2-abcdef0",
                                    verify.ApkMetadata(reference.package, 1349, reference.version_name, signers))
        with self.assertRaises(verify.ReleaseError):
            verify.verify_candidate(candidate, candidate.package, candidate.code, candidate.version_name,
                                    verify.ApkMetadata(candidate.package, 1347, reference.version_name, frozenset({"b"*64})))
        with self.assertRaises(verify.ReleaseError):
            verify.parse_signers("Signer #1 certificate DN: CN=Android Debug\nSigner #1 certificate SHA-256 digest: " + digest)

    def test_same_version_beta_apk_must_advance_android_code(self):
        package, signers = "com.materialless.app", frozenset({"a"*64})
        stable = verify.ApkMetadata(package, 1347, "1.9.2-fedcba0", signers)
        name = "1.9.2-beta.3-abcdef0"
        candidate = verify.ApkMetadata(package, 1348, name, signers)
        verify.verify_candidate(candidate, package, 1348, name, stable)
        with self.assertRaisesRegex(verify.ReleaseError, "must exceed"):
            verify.verify_candidate(verify.ApkMetadata(package, 1347, name, signers),
                                    package, 1347, name, stable)
        next_name = "1.9.3-beta.1-abcdef0"
        verify.verify_candidate(verify.ApkMetadata(package, 1347, next_name, signers),
                                package, 1347, next_name, stable)

    def test_universal_requires_both_telegram_native_libraries(self):
        with tempfile.TemporaryDirectory() as work:
            apk = Path(work) / "materialless.apk"
            with ZipFile(apk, "w") as archive:
                archive.writestr("lib/arm64-v8a/libtmessages.49.so", b"a")
                archive.writestr("lib/x86_64/libother.so", b"x")
            with self.assertRaisesRegex(verify.ReleaseError, "both|arm64-v8a"):
                verify.verify_abis(apk)
            with ZipFile(apk, "a") as archive:
                archive.writestr("lib/x86_64/libtmessages.49.so", b"x")
            with self.assertRaisesRegex(verify.ReleaseError, "Python"):
                verify.verify_abis(apk)
            with ZipFile(apk, "a") as archive:
                for abi in verify.REQUIRED_ABIS:
                    for library in ("libpython3.11.so", "libchaquopy_java.so"):
                        archive.writestr(f"lib/{abi}/{library}", b"native")
                archive.writestr("assets/chaquopy/bootstrap-native/arm64-v8a/java/chaquopy.so", b"native")
            with self.assertRaisesRegex(verify.ReleaseError, "Python extension"):
                verify.verify_abis(apk)
            with ZipFile(apk, "a") as archive:
                archive.writestr("assets/chaquopy/bootstrap-native/x86_64/java/chaquopy.so", b"native")
            with self.assertRaisesRegex(verify.ReleaseError, "runtime bundle"):
                verify.verify_abis(apk)
            with ZipFile(apk, "a") as archive:
                for name in ("app.imy", "bootstrap.imy", "build.json", "stdlib-common.imy",
                             "requirements-common.imy", "stdlib-arm64-v8a.imy", "stdlib-x86_64.imy",
                             "requirements-arm64-v8a.imy", "requirements-x86_64.imy"):
                    archive.writestr(f"assets/chaquopy/{name}", b"asset")
            verify.verify_abis(apk)
            # Even an entry whose name is present must have an actual payload.
            with ZipFile(apk, "r") as source, ZipFile(Path(work) / "empty.apk", "w") as archive:
                for entry in source.infolist():
                    data = source.read(entry)
                    if entry.filename == "assets/chaquopy/bootstrap-native/x86_64/java/chaquopy.so":
                        data = b""
                    archive.writestr(entry.filename, data)
            with self.assertRaisesRegex(verify.ReleaseError, "Python extension"):
                verify.verify_abis(Path(work) / "empty.apk")


    def test_debuggable_apk_is_rejected(self):
        with self.assertRaisesRegex(verify.ReleaseError, "debuggable"):
            verify.parse_badging("package: name='com.materialless.app' versionCode='1348' versionName='1.9.2'\napplication-debuggable\n".replace("\\n", "\n"))

    def test_existing_draft_and_remote_tag_must_match_checkout(self):
        checkout = "a" * 40
        old = "b" * 40
        tag = "v1.9.2"
        target.verify_target(tag, checkout, "", "", "")
        target.verify_target(tag, checkout, "true", checkout, "")
        target.verify_target(tag, checkout, "true", checkout, f"{old}\trefs/tags/{tag}\n{checkout}\trefs/tags/{tag}^{{}}\n".replace("\\t", "\t").replace("\\n", "\n"))
        with self.assertRaisesRegex(ValueError, "draft"):
            target.verify_target(tag, checkout, "true", old, "")
        with self.assertRaisesRegex(ValueError, "different commit"):
            target.verify_target(tag, checkout, "true", checkout, f"{old} refs/tags/{tag}")
        with self.assertRaisesRegex(ValueError, "no verified"):
            target.verify_target(tag, checkout, "false", checkout, "")
