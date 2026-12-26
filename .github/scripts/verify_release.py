"""Verify the exact universal, update-compatible APK before any release is published."""
import argparse
import re
import subprocess
from collections import Counter
from dataclasses import dataclass
from pathlib import Path
from zipfile import BadZipFile, ZipFile


ROOT = Path(__file__).resolve().parents[2]
PACKAGE = re.compile(r"^APP_PACKAGE=(.+)$", re.M)
REQUIRED_ABIS = {"arm64-v8a", "x86_64"}


class ReleaseError(ValueError):
    pass


@dataclass(frozen=True)
class ApkMetadata:
    package: str
    code: int
    version_name: str
    signers: frozenset[str]


def parse_badging(output):
    if re.search(r"(?m)^application-debuggable(?:\s|$)", output):
        raise ReleaseError("APK is debuggable")
    line = next((line for line in output.splitlines() if line.startswith("package:")), "")
    fields = dict(re.findall(r"(\w+)='([^']*)'", line))
    try:
        return fields["name"], int(fields["versionCode"]), fields["versionName"]
    except (KeyError, ValueError) as error:
        raise ReleaseError("APK package/version metadata could not be verified") from error


def parse_signers(output):
    signers = frozenset(re.findall(
        r"(?mi)^Signer #\d+ certificate SHA-256 digest:\s*([0-9a-f]{64})\s*$", output.lower()))
    if not signers or re.search(r"(?mi)^Signer #\d+ certificate DN:.*\bCN=Android Debug\b", output):
        raise ReleaseError("APK has no verified production signer")
    return signers


def inspect(apk, aapt, apksigner):
    badging = subprocess.check_output([str(aapt), "dump", "badging", str(apk)], text=True)
    # apksigner verify returns nonzero if the APK signature is invalid.
    signer_output = subprocess.check_output(
        [str(apksigner), "verify", "--print-certs", str(apk)], text=True)
    package, code, version_name = parse_badging(badging)
    return ApkMetadata(package, code, version_name, parse_signers(signer_output))


def verify_candidate(candidate, expected_package, expected_code, expected_name, reference):
    if (candidate.package, candidate.code, candidate.version_name) != (
            expected_package, expected_code, expected_name):
        raise ReleaseError("APK package, versionCode or versionName differs from the release being published")
    if candidate.package != reference.package or candidate.signers != reference.signers:
        raise ReleaseError("APK package or signer differs from the previous published Stable APK")
    if candidate.code < reference.code:
        raise ReleaseError("APK versionCode is lower than the previous published Stable APK")
    beta = re.fullmatch(r"(\d+\.\d+\.\d+)-beta\.\d+-[0-9a-f]{7}", expected_name)
    stable = re.match(r"^(\d+\.\d+\.\d+)(?:$|[- ])", reference.version_name)
    if beta and stable and beta[1] == stable[1] and candidate.code == reference.code:
        raise ReleaseError("Same-version Beta APK versionCode must exceed the published Stable APK")
    if candidate.code <= 0:
        raise ReleaseError("APK versionCode is not positive")


def verify_abis(apk):
    with ZipFile(apk) as archive:
        counts = Counter(archive.namelist())
        # Duplicate ZIP members or placeholders are not valid runtime payloads.
        nonempty = {entry.filename for entry in archive.infolist()
                    if counts[entry.filename] == 1 and entry.file_size > 0}
        native = {match[1] for name in counts
                  if (match := re.fullmatch(r"lib/([^/]+)/[^/]+\.so", name))}
        telegram = {match[1] for name in nonempty
                    if (match := re.fullmatch(r"lib/([^/]+)/libtmessages\.\d+\.so", name))}
        python = {match[1] for name in nonempty
                  if (match := re.fullmatch(r"lib/([^/]+)/libpython3\.11\.so", name))}
        chaquopy = {match[1] for name in nonempty
                    if (match := re.fullmatch(r"lib/([^/]+)/libchaquopy_java\.so", name))}
        extensions = {f"assets/chaquopy/bootstrap-native/{abi}/java/chaquopy.so"
                      for abi in REQUIRED_ABIS}
        bundles = {"assets/chaquopy/app.imy", "assets/chaquopy/bootstrap.imy",
                   "assets/chaquopy/build.json", "assets/chaquopy/stdlib-common.imy",
                   "assets/chaquopy/requirements-common.imy"}
        bundles.update(f"assets/chaquopy/{kind}-{abi}.imy"
                       for abi in REQUIRED_ABIS for kind in ("stdlib", "requirements"))
    if native != REQUIRED_ABIS or telegram != REQUIRED_ABIS:
        raise ReleaseError("APK must contain arm64-v8a and x86_64 Telegram native libraries")
    if python != REQUIRED_ABIS or chaquopy != REQUIRED_ABIS:
        raise ReleaseError("APK must contain Python and Chaquopy native libraries for both ABIs")
    if not extensions.issubset(nonempty):
        raise ReleaseError("APK is missing a nonempty, unique Chaquopy Python extension for both ABIs")
    if not bundles.issubset(nonempty):
        raise ReleaseError("APK is missing a nonempty, unique Chaquopy runtime bundle")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk-dir", type=Path, required=True)
    parser.add_argument("--reference-dir", type=Path, required=True)
    parser.add_argument("--aapt", type=Path, required=True)
    parser.add_argument("--apksigner", type=Path, required=True)
    parser.add_argument("--code", type=int, required=True)
    parser.add_argument("--name", required=True)
    args = parser.parse_args()
    try:
        package = PACKAGE.search((ROOT / "gradle.properties").read_text(encoding="utf-8"))
        if package is None:
            raise ReleaseError("APP_PACKAGE is missing")
        candidates = sorted(args.apk_dir.glob("materialless-*.apk"))
        if len(candidates) != 1 or candidates[0].name != f"materialless-v{args.name}-{args.code}.apk":
            raise ReleaseError("Expected exactly one universal APK named for this release")
        references = sorted(args.reference_dir.glob("materialless-*.apk"))
        if not references:
            raise ReleaseError("No previous published Stable reference APK")
        candidate = inspect(candidates[0], args.aapt, args.apksigner)
        verify_abis(candidates[0])
        for reference_apk in references:
            verify_candidate(candidate, package[1].strip(), args.code, args.name,
                             inspect(reference_apk, args.aapt, args.apksigner))
    except (ReleaseError, subprocess.CalledProcessError, OSError, BadZipFile) as error:
        raise SystemExit(f"Release APK verification failed: {error}") from error
    print(f"Verified published APK: {candidate.package}, {candidate.version_name}, code {candidate.code}; signer continuity and both ABIs match.")


if __name__ == "__main__":
    main()
