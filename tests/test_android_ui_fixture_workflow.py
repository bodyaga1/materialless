"""Static and shell checks: this dedicated CI job must never reach publishing."""
import os
import subprocess
from pathlib import Path

import pytest
import yaml


ROOT = Path(__file__).resolve().parents[1]
WORKFLOW = yaml.safe_load((ROOT / ".github/workflows/release.yml").read_text())
PREFIX = "refs/heads/closed-beta/ui-"
BUILD_IF = "${{ !startsWith(github.ref, 'refs/heads/closed-beta/ui-') }}"
FIXTURE_IF = ("${{ github.event_name == 'workflow_dispatch' && "
              "startsWith(github.ref, 'refs/heads/closed-beta/ui-') }}")


@pytest.mark.parametrize("event,ref,publish,build,fixture,allowed", [
    ("push", "refs/heads/beta", "", True, False, False),
    ("push", "refs/tags/v1.9.4", "", True, False, False),
    ("pull_request", "refs/pull/42/merge", "", True, False, False),
    ("workflow_dispatch", "refs/heads/main", "true", True, False, False),
    ("workflow_dispatch", "refs/heads/closed-beta/qa", "false", True, False, False),
    ("workflow_dispatch", PREFIX + "previews", "false", False, True, True),
    ("workflow_dispatch", PREFIX + "previews", "true", False, True, False),
    ("workflow_dispatch", PREFIX + "previews", "", False, True, False),
    ("workflow_dispatch", "refs/heads/Closed-Beta/UI-previews", "false", False, True, False),
    ("push", PREFIX + "previews", "", False, False, False),
    ("workflow_dispatch", "refs/tags/closed-beta/ui-previews", "false", True, False, False),
])
def test_job_isolation_and_fail_closed(event, ref, publish, build, fixture, allowed):
    jobs = WORKFLOW["jobs"]
    assert jobs["build"]["if"] == BUILD_IF
    assert jobs["android-ui-fixtures"]["if"] == FIXTURE_IF
    # GitHub's startsWith ignores case; runtime guard deliberately does not.
    is_ui_branch = ref.lower().startswith(PREFIX)
    assert (not is_ui_branch) is build
    assert (event == "workflow_dispatch" and is_ui_branch) is fixture
    assert f"startsWith(github.ref, '{PREFIX}')" in WORKFLOW["concurrency"]["group"]
    first = jobs["android-ui-fixtures"]["steps"][0]
    assert first["env"]["DISPATCH_PUBLISH"] == "${{ inputs.publish }}"
    env = dict(os.environ, GITHUB_EVENT_NAME=event, GITHUB_REF=ref, DISPATCH_PUBLISH=publish)
    run = subprocess.run(["bash", "-c", first["run"]], env=env, capture_output=True)
    assert (run.returncode == 0) is allowed, run.stderr


def test_fixture_has_only_read_permissions_and_synthetic_artifacts():
    job = WORKFLOW["jobs"]["android-ui-fixtures"]
    assert job["permissions"] == {"contents": "read"}
    assert job["runs-on"] == "ubuntu-24.04"
    assert job["timeout-minutes"] <= 30
    assert job["steps"][1]["uses"].startswith("actions/checkout@")
    assert job["steps"][1]["with"]["persist-credentials"] is False
    assert "submodules" not in job["steps"][1]["with"]
    for forbidden in ("secrets.", "GH_TOKEN", "LOCAL_PROPERTIES", "RELEASE_KEYSTORE",
                      "gh release", "git push", "assembleRelease", "./gradlew"):
        assert forbidden not in yaml.safe_dump(job)
    fixture = "\n".join(step.get("run", "") for step in job["steps"])
    assert "tests/run_android_previews.py" in fixture
    assert "tests/run_android_plugin_slider.py" in fixture
    assert "tests/run_android_autocheck_chips.py" in fixture
    assert "tests/run_android_section_animation.py" in fixture
    assert "tests/run_android_dock_preview_cadence.py" in fixture
    assert "tests/run_android_choice_sheet_scroll.py" in fixture
    assert "tests/run_android_pills.py" in fixture
    assert "tests/run_android_accent_presets.py" in fixture
    assert "tests/run_android_settings_search_fonts.py" in fixture
    assert "tests/run_android_scroll_reset.py" in fixture
    assert "tests/run_android_text_motion.py" in fixture
    assert "tests/run_android_dock_window.py" in fixture
    assert "tests/run_android_input_plate_idle.py" in fixture
    assert "tests/run_android_video_seek_cancellation.py" in fixture
    assert "tests/run_android_media_button_accessibility.py" in fixture
    assert "tests/run_android_video_timeline_geometry.py" in fixture
    assert "tests/run_android_custom_icon_preview.py" in fixture
    assert "tests/run_android_photo_blur_pinch.py" in fixture
    assert "tests/run_android_share_timestamp_accessibility.py" in fixture
    assert "tests/run_android_photo_curves_gesture.py" in fixture
    assert "tests/run_android_avatar_slider_accessibility.py" in fixture
    assert "tests/run_android_photo_curves_idle_fixed.py" in fixture
    assert "tests/run_android_photo_curves_draw_cadence.py" not in fixture
    assert "tests/run_android_settings_toolbar_search.py" in fixture
    assert "tests/run_android_crop_rotation_pointer.py" in fixture
    assert "tests/run_android_fonts_responsive.py" in fixture
    assert "tests/run_android_crop_area_locked_corners.py" in fixture
    assert "tests/run_android_text_style_accessibility.py" in fixture
    assert "system-images;android-36;google_apis;x86_64" in fixture
    assert "platforms;android-37.0" in fixture
    assert "build-tools;36.0.0" in fixture
    assert "55445ad0ff025963929892569a0bfc6b4c68e60d8b7c965dcffba09048c36c8e" in fixture
    assert "sha256sum --check" in fixture
    assert "ro.build.version.sdk" in fixture
    artifacts = job["steps"][-1]
    assert artifacts["uses"].startswith("actions/upload-artifact@")
    assert artifacts["if"] == "${{ always() }}"
    assert artifacts["with"]["path"] == "${{ runner.temp }}/ui-fixtures"
    assert artifacts["with"]["retention-days"] == 7
    for step in job["steps"]:
        if "run" in step:
            checked = subprocess.run(["bash", "-n"], input=step["run"], text=True, capture_output=True)
            assert checked.returncode == 0, checked.stderr
