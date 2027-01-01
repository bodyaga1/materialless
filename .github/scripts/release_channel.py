"""Resolve the release channel, version and tag for a workflow run."""
import os
import re
import subprocess
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
BUILD = ROOT / "TMessagesProj/build.gradle"
APP_VERSION = re.compile(r"^def appVersionName = '(\d+\.\d+\.\d+)'$", re.M)
APP_CODE = re.compile(r"^def verCode = (\d+)$", re.M)
STABLE_TAG = re.compile(r"^v(\d+)\.(\d+)\.(\d+)$")
STABLE_REVISION_TAG = re.compile(r"^(\d+\.\d+\.\d+)-v([1-9]\d*)$")
BETA_TAG = re.compile(r"^v?(\d+)\.(\d+)\.(\d+)-beta\.(\d+)$")
# Keep this exact branch for successive owner-only builds, so cache entries stay accessible.
CLOSED_BETA_REF = "refs/heads/closed-beta/polish-20270101-17"
CLOSED_BETA_SUFFIX = "-beta.3-closed.23"


def version_key(text):
    parts = [int(part) for part in text.split(".")]
    return tuple(parts)


def version_text(key):
    return ".".join(str(part) for part in key)


def next_patch(key):
    return key[0], key[1], key[2] + 1


def git_tags():
    result = subprocess.run(
        ["git", "tag", "--list"], cwd=ROOT, capture_output=True, text=True, check=True
    )
    return result.stdout.splitlines()


def beta_number(base, tags):
    highest = 0
    for tag in tags:
        match = BETA_TAG.fullmatch(tag)
        if not match:
            continue
        candidate = f"{match.group(1)}.{match.group(2)}.{match.group(3)}"
        if candidate == base:
            highest = max(highest, int(match.group(4)))
    return highest + 1


def resolve(event, ref, ref_name, input_beta, input_publish, input_beta_base, app_version, tags):
    # The dedicated closed test branch can never publish, even via manual dispatch.
    if event in ("push", "workflow_dispatch") and ref == CLOSED_BETA_REF:
        return {"channel": "beta", "tag": "", "version_base": app_version,
                "version_suffix": CLOSED_BETA_SUFFIX, "publish": "false"}
    app_key = version_key(app_version)
    stable_keys = [version_key(f"{m.group(1)}.{m.group(2)}.{m.group(3)}")
                   for tag in tags if (m := STABLE_TAG.fullmatch(tag))]
    latest_stable = max(stable_keys, default=None)
    latest_beta = max((tuple(int(m[i]) for i in range(1, 4))
                       for tag in tags if (m := BETA_TAG.fullmatch(tag))), default=None)
    # Keep established Beta trains alive and allow a deliberate source bump to
    # the next Beta patch even if Stable still lags. Otherwise preserve the
    # historical next-patch rule and explicit input override.
    if latest_stable is not None and (
        app_key == next_patch(latest_stable)
        or app_key == latest_stable and beta_number(version_text(app_key), tags) > 1
        or latest_beta is not None and latest_beta > latest_stable
            and app_key in (latest_beta, next_patch(latest_beta))
    ):
        default_beta_base = version_text(app_key)
    else:
        default_beta_base = version_text(next_patch(max(stable_keys + [app_key])))

    if event == "pull_request":
        base = input_beta_base.strip() or default_beta_base
        return {
            "channel": "beta",
            "tag": "",
            "version_base": base,
            "version_suffix": "-beta.0",
            "publish": "false",
        }

    if event == "push" and ref.startswith("refs/tags/"):
        match = STABLE_TAG.fullmatch(ref_name)
        if not match:
            raise SystemExit(
                f"Only stable tags like v1.9.1 can publish a release; got {ref_name}. "
                "Beta releases are built from the beta branch."
            )
        tag_version = f"{match.group(1)}.{match.group(2)}.{match.group(3)}"
        return {
            "channel": "stable",
            "tag": ref_name,
            "version_base": tag_version,
            "version_suffix": "",
            "publish": "true",
        }

    beta = (event == "push" and ref == "refs/heads/beta") or (
        event == "workflow_dispatch" and input_beta.lower() == "true"
    )
    publish = "true" if event == "push" else input_publish.lower()
    if beta:
        base = input_beta_base.strip() or default_beta_base
        if not re.fullmatch(r"\d+\.\d+\.\d+", base):
            raise SystemExit(f"Invalid beta base version: {base}")
        number = beta_number(base, tags) if event != "pull_request" else 0
        tag = f"{base}-beta.{number}"
        return {
            "channel": "beta",
            "tag": tag,
            "version_base": base,
            "version_suffix": f"-beta.{number}",
            "publish": publish,
        }

    if event == "workflow_dispatch":
        if ref == "refs/heads/beta":
            raise SystemExit("Select beta=true to build from the Beta branch")
        tag = f"v{app_version}"
        return {
            "channel": "stable",
            "tag": tag,
            "version_base": app_version,
            "version_suffix": "",
            "publish": publish,
        }

    raise SystemExit(f"Unsupported release trigger: event={event}, ref={ref}")


def code_at_tag(tag):
    text = subprocess.check_output(
        ["git", "show", f"{tag}:TMessagesProj/build.gradle"], cwd=ROOT, text=True)
    match = APP_CODE.search(text)
    if not match:
        raise SystemExit(f"Cannot determine Android build code at {tag}")
    return int(match[1])


def has_ancestor(tag):
    return subprocess.run(
        ["git", "merge-base", "--is-ancestor", tag, "HEAD"], cwd=ROOT, check=False
    ).returncode == 0


def validate_publish(values, app_version, app_code, tags, tag_code=code_at_tag, ancestor=has_ancestor):
    if values["publish"] != "true":
        return
    base = version_key(values["version_base"])
    stable = sorted((version_key(tag[1:]), tag) for tag in tags
                    if STABLE_TAG.fullmatch(tag) and tag != values["tag"])
    if values["channel"] == "stable" and values["version_base"] != app_version:
        raise SystemExit("Stable release tag must match the source appVersionName")
    if stable:
        previous, stable_tag = stable[-1]
        beta = values["channel"] == "beta"
        same_train = beta and base == previous
        if base < previous or base == previous and not beta:
            raise SystemExit("New release version must be newer than the existing Stable tag")
        if same_train and base != version_key(app_version):
            raise SystemExit("Same-version Beta must match the source appVersionName")
        references = [stable_tag]
        if beta:
            # Every Beta train must include the latest Stable revision even though its
            # tag is not the canonical vX.Y.Z Stable tag.
            revisions = [(int(m[2]), tag) for tag in tags
                         if (m := STABLE_REVISION_TAG.fullmatch(tag))
                         and version_key(m[1]) == previous]
            if revisions:
                references.append(max(revisions)[1])
        for reference in references:
            if beta and not ancestor(reference):
                raise SystemExit(f"Beta branch is behind {reference}; reconcile it with Stable first")
            reference_code = tag_code(reference)
            if beta and app_code <= reference_code:
                raise SystemExit(f"Beta Android build code must be higher than {reference}")
            if app_code < reference_code:
                raise SystemExit(f"Android build code is lower than {reference}")
    for tag in tags:
        match = BETA_TAG.fullmatch(tag)
        if not match or tag == values["tag"]:
            continue
        tag_base = tuple(int(match[i]) for i in range(1, 4))
        if stable and tag_base < stable[-1][0]:
            continue
        if values["channel"] == "beta":
            # Beta is the cumulative update channel. Never replace a newer train
            # or publish a branch that omits an already distributed Beta commit.
            if tag_base > base:
                raise SystemExit(f"Beta version must not be older than {tag}")
            if not ancestor(tag):
                raise SystemExit(f"Beta branch is behind {tag}; reconcile previous Beta changes first")
            if app_code <= tag_code(tag):
                raise SystemExit(f"Beta Android build code must be higher than {tag}")
        elif tag_base <= base and app_code < tag_code(tag):
            raise SystemExit(f"Android build code is lower than {tag}")


def main():
    text = BUILD.read_text(encoding="utf-8")
    match = APP_VERSION.search(text)
    code_match = APP_CODE.search(text)
    if not match or not code_match:
        raise SystemExit("Cannot read appVersionName/verCode from TMessagesProj/build.gradle")
    tags = git_tags()
    input_beta = os.environ.get("INPUT_BETA", "").strip().lower() or "false"
    input_publish = os.environ.get("INPUT_PUBLISH", "").strip().lower() or "true"
    values = resolve(
        os.environ.get("EVENT_NAME", ""),
        os.environ.get("REF", ""),
        os.environ.get("REF_NAME", ""),
        input_beta,
        input_publish,
        os.environ.get("INPUT_BETA_BASE", ""),
        match.group(1),
        tags,
    )
    if os.environ.get("SKIP_PUBLISH", "").lower() == "true":
        values["publish"] = "false"
    validate_publish(values, match[1], int(code_match[1]), tags)
    values["version_code"] = code_match[1]
    values["is_beta"] = "true" if values["channel"] == "beta" else "false"
    lines = [f"{key}={value}" for key, value in values.items()]
    output = os.environ.get("GITHUB_OUTPUT")
    if output:
        with open(output, "a", encoding="utf-8") as handle:
            handle.write("\n".join(lines) + "\n")
    else:
        print("\n".join(lines))


if __name__ == "__main__":
    main()
