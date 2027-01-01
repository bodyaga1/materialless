"""Only explicitly nonpublishing test-branch dispatches use the fast ARM64 build."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
WORKFLOW = (ROOT / ".github/workflows/release.yml").read_text()
GRADLE = (ROOT / "TMessagesProj/build.gradle").read_text()


def test_fast_test_build_never_changes_published_abis_or_cache():
    guard = ("github.event_name == 'workflow_dispatch' && inputs.publish == false && "
             "inputs.beta == true && github.ref == 'refs/heads/ci/exteragram-13.5.0-20261231'")
    assert "NATIVE_TARGET: ${{ " + guard + " && 'arm64-v8a' || 'universal' }}" in WORKFLOW
    assert "CCACHE_MAXSIZE: ${{ " + guard + " && '4G' || '2G' }}" in WORKFLOW
    assert "max-size: ${{ env.CCACHE_MAXSIZE }}" in WORKFLOW
    assert "key: android-ndk" in WORKFLOW  # Reuse the existing branch-local cache.
    assert "targetAbis = ['arm64-v8a', 'x86_64']" in GRADLE
    assert "targetAbis = [nativeTarget]" in GRADLE
    assert "abiFilters(*targetAbis)" in GRADLE
