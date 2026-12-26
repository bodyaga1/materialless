"""Use the declared production upstream/SDK versions in compatibility host fixtures."""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main"


def upstream_and_sdk_versions():
    properties = (ROOT / "gradle.properties").read_text(encoding="utf-8")
    constants = (MAIN / "java/app/exteraless/plugins/PluginsConstants.java").read_text(encoding="utf-8")
    upstream = re.findall(r"(?m)^UPSTREAM_VERSION_NAME\s*=\s*(\d+(?:\.\d+){1,3})[ \t]*$", properties)
    sdk = re.findall(r'public static final String SDK_VERSION\s*=\s*"(\d+(?:\.\d+){1,3})"\s*;', constants)
    assert len(upstream) == len(sdk) == 1, (upstream, sdk)
    return upstream[0], sdk[0]


def versions_for_fixture(source):
    upstream, sdk = upstream_and_sdk_versions()
    app_parts, sdk_parts = upstream.split("."), sdk.split(".")
    versions = {
        "@APP_COMPAT_VERSION@": upstream,
        "@SDK_VERSION@": sdk,
        # Keep future-version consent scenarios future across upstream upgrades.
        "@FUTURE_APP_VERSION@": f"{int(app_parts[0]) + 1}.0.0",
        "@FUTURE_SDK_VERSION@": f"{int(sdk_parts[0]) + 1}.0.0",
        "@FUTURE_APP_MINOR_VERSION@": f"{app_parts[0]}.{max(10, int(app_parts[1]) + 1)}",
        "@FUTURE_SDK_MINOR_VERSION@": f"{sdk_parts[0]}.{max(10, int(sdk_parts[1]) + 1)}",
    }
    for key, value in versions.items():
        source = source.replace(key, value)
    return source
