"""Only explicitly authorized nonpublishing test branches use the fast ARM64 build."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
WORKFLOW = (ROOT / ".github/workflows/release.yml").read_text()
GRADLE = (ROOT / "TMessagesProj/build.gradle").read_text()


def test_fast_test_build_never_changes_published_abis_or_cache():
    guard = "((github.event_name == 'workflow_dispatch' && inputs.publish == false && inputs.beta == true && (github.ref == 'refs/heads/ci/exteragram-13.5.0-20261231' || github.ref == 'refs/heads/closed-beta/polish-20270101-17')) || (github.event_name == 'push' && github.ref == 'refs/heads/closed-beta/polish-20270101-17'))"
    assert "NATIVE_TARGET: ${{ " + guard + " && 'arm64-v8a' || 'universal' }}" in WORKFLOW
    assert "CCACHE_MAXSIZE: ${{ " + guard + " && '4G' || '2G' }}" in WORKFLOW
    assert "max-size: ${{ env.CCACHE_MAXSIZE }}" in WORKFLOW
    assert "key: android-ndk" in WORKFLOW  # Reuse the existing branch-local cache.
    assert "targetAbis = ['arm64-v8a', 'x86_64']" in GRADLE
    assert "targetAbis = [nativeTarget]" in GRADLE
    assert "abiFilters(*targetAbis)" in GRADLE


def test_only_authorized_private_beta_receives_production_public_stats_origin():
    guard = "((github.event_name == 'workflow_dispatch' && inputs.publish == false && inputs.beta == true && (github.ref == 'refs/heads/ci/exteragram-13.5.0-20261231' || github.ref == 'refs/heads/closed-beta/polish-20270101-17')) || (github.event_name == 'push' && github.ref == 'refs/heads/closed-beta/polish-20270101-17'))"
    endpoint = next(line for line in WORKFLOW.splitlines() if "MATERIALLESS_ACTIVE_INSTALLS_URL:" in line)
    assert "github.repository == 'bodyaga1/materialless'" in endpoint
    assert "steps.release.outputs.publish == 'true' || (" + guard + ")" in endpoint
    assert "|| '' }}" in endpoint
    # Seal server and signed-catalogue public key stay the same as production;
    # neither publication nor a replacement key is needed to read the data.
    shared = (ROOT / "TMessagesProj/src/main/java/app/exteraless/premium/SharedLocalPremium.java").read_text()
    badges = (ROOT / "TMessagesProj/src/main/java/app/exteraless/badges/BadgesConfig.java").read_text()
    assert 'BASE = "https://materialless.bonanalama.workers.dev"' in shared
    assert "raw.githubusercontent.com/bodyaga1/materialless-badges/main/badges.json" in badges
    assert "BadgesCrypto.verify(OWNER_PUBLIC_KEY" in badges


def test_reusable_closed_branch_writes_gradle_cache_and_keeps_signing_verification():
    import yaml
    workflow = yaml.safe_load(WORKFLOW)
    triggers = workflow.get(True, workflow.get("on"))
    branch = "closed-beta/polish-20270101-17"
    assert triggers["push"]["branches"] == ["beta", branch]
    steps = {step.get("name"): step for step in workflow["jobs"]["build"]["steps"]}
    setup = steps["Set up Gradle"]
    assert setup["with"]["cache-read-only"] == "${{ github.ref_name != github.event.repository.default_branch && !(github.repository == 'bodyaga1/materialless' && github.event_name == 'push' && github.ref == 'refs/heads/" + branch + "') }}"
    assert "github.ref == 'refs/heads/" + branch + "'" in workflow["concurrency"]["group"]
    build = steps["Release Build"]
    verify = steps["Verify closed beta APK and signing continuity"]
    assert build["env"]["BUILD_VERSION_SUFFIX"] == "${{ steps.release.outputs.version_suffix }}"
    for key in ("VERSION_BASE", "VERSION_SUFFIX", "VERSION_CODE"):
        assert verify["env"][key] == "${{ steps.release.outputs." + key.lower() + " }}"
    assert 'test "$PUBLISH" = false' in verify["run"]
    assert "certificate SHA-256 digest:" in verify["run"] and 'test "$actual" = "$expected"' in verify["run"]
    assert "versionCode='${VERSION_CODE}'" in verify["run"]
    assert "versionName='${VERSION_BASE}${VERSION_SUFFIX}-${GITHUB_SHA:0:7}'" in verify["run"]
    publish_steps = {step.get("name"): step for step in workflow["jobs"]["publish"]["steps"]}
    assert "steps.release.outputs.publish == 'true'" in publish_steps["Publish GitHub Release"]["if"]
    assert "minifyEnabled = true" in GRADLE


def test_release_credentials_are_gated_and_publication_has_separate_permissions(tmp_path):
    import os
    import subprocess
    import yaml
    workflow = yaml.safe_load(WORKFLOW)
    build = workflow["jobs"]["build"]
    assert build["needs"] == "release_smoke"
    assert build["permissions"]["contents"] == "read"
    assert workflow["jobs"]["release_smoke"]["permissions"]["contents"] == "read"
    gate = next(step["run"] for step in workflow["jobs"]["release_smoke"]["steps"]
                if step.get("name") == "Run release and updater smoke tests")
    for test in ("forwarding_target_safety", "user_info_save", "media_stability_regressions",
                 "feed_lifecycle", "active_install_stats_client", "privacy_boundaries", "infra_lifecycle"):
        assert f"tests/test_{test}.py" in gate
    publish = workflow["jobs"]["publish"]
    assert publish["needs"] == "build"
    assert publish["permissions"] == {"contents": "write", "actions": "read"}
    assert "needs.build.outputs.publish == 'true'" in publish["if"]
    assert "github.repository == 'bodyaga1/materialless'" in publish["if"]
    steps = {step.get("name"): step for step in build["steps"]}
    policy = steps["Authorize production signing"]
    assert "github.repository == 'bodyaga1/materialless'" in policy["env"]["TRUSTED_RELEASE"]
    assert "github.event_name == 'push' || github.event_name == 'workflow_dispatch'" in policy["env"]["TRUSTED_RELEASE"]
    assert "refs/heads/closed-beta/polish-20270101-17" in policy["env"]["TRUSTED_PRIVATE"]
    assert steps["Restore signing key"]["if"] == "${{ steps.signing.outputs.required == 'true' }}"
    assert steps["Release Build"]["env"]["LOCAL_PROPERTIES"] == "${{ steps.signing.outputs.required == 'true' && secrets.LOCAL_PROPERTIES || '' }}"
    assert "release.keystore" in steps["Remove signing key"]["run"]
    # Evaluate the real shell policy with synthetic boolean inputs; do not touch secrets.
    for release, private, do_publish, code, required in [
        ("false", "false", "false", 0, "false"),
        ("false", "false", "true", 1, None),
        ("true", "false", "true", 0, "true"),
        ("true", "false", "false", 0, "false"),
        ("false", "true", "false", 0, "true"),
        ("false", "true", "true", 1, None),
    ]:
        out = tmp_path / "policy-output"
        out.write_text("")
        result = subprocess.run(["bash", "-c", policy["run"]], env={
            **os.environ, "GITHUB_OUTPUT": str(out), "PUBLISH": do_publish,
            "TRUSTED_RELEASE": release, "TRUSTED_PRIVATE": private,
        }, capture_output=True, text=True)
        assert result.returncode == code
        assert out.read_text() == (f"required={required}\n" if required else "")
    # Preview builds have no release signing credentials at all.
    for name in ("pr.yml", "canary.yml", "staging.yml"):
        text = (ROOT / ".github/workflows" / name).read_text()
        assert "secrets.LOCAL_PROPERTIES" not in text
        assert "secrets.RELEASE_KEYSTORE" not in text
