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
