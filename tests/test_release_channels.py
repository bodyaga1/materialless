"""Regression checks for Stable/Beta release workflow helpers."""
import importlib.util
import sys
from pathlib import Path

import pytest
import yaml


ROOT = Path(__file__).resolve().parents[1]


def load_script(name):
    scripts = str(ROOT / ".github/scripts")
    if scripts not in sys.path:
        sys.path.insert(0, scripts)
    path = ROOT / ".github/scripts" / f"{name}.py"
    spec = importlib.util.spec_from_file_location(name, path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


release_channel = load_script("release_channel")
release_notes = load_script("release_notes")


def test_stable_tag_publishes_full_release():
    result = release_channel.resolve("push", "refs/tags/v1.9.1", "v1.9.1", "false", "true", "", "1.9.1", ["v1.9.1"])
    assert result == {
        "channel": "stable",
        "tag": "v1.9.1",
        "version_base": "1.9.1",
        "version_suffix": "",
        "publish": "true",
    }


def test_main_push_is_not_a_release_trigger():
    with pytest.raises(SystemExit):
        release_channel.resolve("push", "refs/heads/main", "main", "false", "true", "", "1.9.0", [])


def test_beta_starts_after_current_stable_version():
    result = release_channel.resolve("push", "refs/heads/beta", "beta", "false", "true", "", "1.9.0", ["v1.7.9"])
    assert result["channel"] == "beta"
    assert result["version_base"] == "1.9.1"
    assert result["tag"] == "1.9.1-beta.1"
    assert result["version_suffix"] == "-beta.1"
    assert result["publish"] == "true"


def test_beta_number_increments_after_current_stable():
    tags = ["v1.9.1", "1.9.2-beta.1", "1.9.2-beta.3"]
    result = release_channel.resolve("push", "refs/heads/beta", "beta", "false", "true", "", "1.9.1", tags)
    assert result["tag"] == "1.9.2-beta.4"
    result = release_channel.resolve("workflow_dispatch", "refs/heads/main", "main", "true", "true", "1.9.2", "1.9.1", tags)
    assert result["tag"] == "1.9.2-beta.4"


@pytest.mark.parametrize("event,ref,ref_name,beta,publish,expected_tag,expected_suffix,expected_publish", [
    ("push", "refs/heads/beta", "beta", "false", "true", "1.9.2-beta.3", "-beta.3", "true"),
    ("pull_request", "refs/pull/42/merge", "42/merge", "false", "true", "", "-beta.0", "false"),
    ("workflow_dispatch", "refs/heads/main", "main", "true", "true", "1.9.2-beta.3", "-beta.3", "true"),
    ("workflow_dispatch", "refs/heads/main", "main", "true", "false", "1.9.2-beta.3", "-beta.3", "false"),
])
def test_source_already_next_stable_patch_keeps_current_beta_train(
        event, ref, ref_name, beta, publish, expected_tag, expected_suffix, expected_publish):
    # Actual source target/last Stable/Beta2 shape. Tags need not be sorted;
    # other version trains and CI tags must not determine our beta number.
    tags = ["1.9.2-beta.2", "v1.8.9", "ci-1234567", "v1.9.1", "1.9.2-beta.1",
            "1.9.0-beta.99"]
    result = release_channel.resolve(event, ref, ref_name, beta, publish, "", "1.9.2", tags)
    assert result == {"channel": "beta", "tag": expected_tag, "version_base": "1.9.2",
                      "version_suffix": expected_suffix, "publish": expected_publish}
    # Publication guards verify ancestry and strictly increasing Beta buildCode.
    release_channel.validate_publish(result, "1.9.2", 1348, tags,
                                     tag_code=lambda _: 1347, ancestor=lambda _: True)


def test_source_next_patch_starts_beta_when_no_matching_beta_tags():
    result = release_channel.resolve("push", "refs/heads/beta", "beta", "false", "true", "", "1.9.2", ["v1.9.1"])
    assert result["tag"] == "1.9.2-beta.1"


def test_beta_train_continues_after_same_version_stable_and_its_revisions_ship():
    tags = ["1.9.2-v1", "1.9.2-beta.2", "v1.9.2", "1.9.2-beta.1", "1.9.2-v2", "v1.9.1"]
    result = release_channel.resolve("push", "refs/heads/beta", "beta", "false", "true", "", "1.9.2", tags)
    assert result["tag"] == "1.9.2-beta.3" and result["channel"] == "beta"
    release_channel.validate_publish(result, "1.9.2", 1348, tags,
                                     tag_code=lambda _: 1347, ancestor=lambda _: True)
    preview = release_channel.resolve("pull_request", "refs/pull/42/merge", "42/merge", "false", "true", "", "1.9.2", tags)
    assert preview["version_base"] == "1.9.2" and preview["publish"] == "false"
    stable = release_channel.resolve("push", "refs/tags/v1.9.2", "v1.9.2", "false", "true", "", "1.9.2", tags)
    assert stable["channel"] == "stable" and stable["tag"] == "v1.9.2" and stable["version_suffix"] == ""


def test_same_version_beta_requires_real_source_version_and_latest_stable_revision():
    tags = ["v1.9.2", "1.9.2-v2", "1.9.2-v10", "1.9.2-beta.2"]
    result = release_channel.resolve("push", "refs/heads/beta", "beta", "false", "true", "", "1.9.2", tags)
    codes = {"v1.9.2": 1346, "1.9.2-v10": 1347, "1.9.2-beta.2": 1347}
    with pytest.raises(SystemExit, match=r"behind 1\.9\.2-v10"):
        release_channel.validate_publish(result, "1.9.2", 1348, tags, codes.__getitem__,
                                         ancestor=lambda tag: tag != "1.9.2-v10")
    with pytest.raises(SystemExit, match=r"higher than 1\.9\.2-v10"):
        release_channel.validate_publish(result, "1.9.2", 1347, tags, codes.__getitem__, ancestor=lambda _: True)
    with pytest.raises(SystemExit, match="source appVersionName"):
        release_channel.validate_publish(result, "1.9.0", 1348, tags, codes.__getitem__, ancestor=lambda _: True)
    release_channel.validate_publish(result, "1.9.2", 1348, tags, codes.__getitem__, ancestor=lambda _: True)


def test_superseding_beta_requires_latest_stable_revision_and_higher_android_code():
    tags = ["v1.9.2", "1.9.2-v2", "1.9.2-beta.3", "1.9.3-beta.1", "1.9.3-beta.2"]
    values = release_channel.resolve("push", "refs/heads/beta", "beta", "false", "true", "", "1.9.3", tags)
    assert values["tag"] == "1.9.3-beta.3"
    with pytest.raises(SystemExit, match=r"behind 1\.9\.2-v2"):
        release_channel.validate_publish(values, "1.9.3", 1348, tags, lambda _: 1347,
                                         lambda tag: tag != "1.9.2-v2")
    with pytest.raises(SystemExit, match=r"higher than 1\.9\.3-beta\.2"):
        release_channel.validate_publish(values, "1.9.3", 1348, tags,
                                         lambda tag: 1348 if tag == "1.9.3-beta.2" else 1347,
                                         lambda _: True)
    with pytest.raises(SystemExit, match=r"behind 1\.9\.3-beta\.2"):
        release_channel.validate_publish(values, "1.9.3", 1348, tags, lambda _: 1347,
                                         lambda tag: tag != "1.9.3-beta.2")
    older = dict(values, tag="1.9.2-beta.4", version_base="1.9.2")
    with pytest.raises(SystemExit, match=r"older than 1\.9\.3-beta\.1"):
        release_channel.validate_publish(older, "1.9.2", 1348, tags, lambda _: 1347, lambda _: True)
    release_channel.validate_publish(values, "1.9.3", 1348, tags, lambda _: 1347, lambda _: True)


def test_same_version_stable_without_beta_train_still_defaults_to_next_patch():
    args = ("push", "refs/heads/beta", "beta", "false", "true")
    tags = ["v1.9.2", "1.9.2-v2", "1.9.0-beta.3"]
    default = release_channel.resolve(*args, "", "1.9.2", tags)
    assert default["tag"] == "1.9.3-beta.1"
    explicit = release_channel.resolve(*args, "1.9.2", "1.9.2", tags)
    assert explicit["tag"] == "1.9.2-beta.1"


def test_manual_dispatch_from_beta_branch_cannot_accidentally_select_stable():
    args = ("workflow_dispatch", "refs/heads/beta", "beta")
    tags = ["v1.9.2", "1.9.2-v2", "1.9.2-beta.2"]
    with pytest.raises(SystemExit, match="Select beta=true"):
        release_channel.resolve(*args, "false", "true", "", "1.9.2", tags)
    result = release_channel.resolve(*args, "true", "true", "", "1.9.2", tags)
    assert result["channel"] == "beta" and result["tag"] == "1.9.2-beta.3"


def test_beta_default_uses_numeric_latest_stable_and_matching_beta_number():
    tags = ["v1.9.9", "1.9.11-beta.3", "v1.9.10", "v1.9.11-beta.10", "1.9.8-beta.99"]
    result = release_channel.resolve("push", "refs/heads/beta", "beta", "false", "true", "", "1.9.11", tags)
    assert result["tag"] == "1.9.11-beta.11"
    normalized = release_channel.resolve("push", "refs/heads/beta", "beta", "false", "true", "", "01.9.11", tags)
    assert normalized["tag"] == "1.9.11-beta.11"


@pytest.mark.parametrize("source,tags,expected", [
    ("1.9.0", ["v1.7.9"], "1.9.1-beta.1"),  # existing source floor contract
    ("1.9.2", [], "1.9.3-beta.1"),
    ("1.9.2", ["1.9.2-beta.2"], "1.9.3-beta.1"),  # no Stable evidence
    ("1.9.0", ["v1.9.2"], "1.9.3-beta.1"),  # stale source, guard still applies
])
def test_beta_default_retains_existing_fallback(source, tags, expected):
    result = release_channel.resolve("push", "refs/heads/beta", "beta", "false", "true", "", source, tags)
    assert result["tag"] == expected


def test_explicit_beta_base_still_overrides_default_train():
    tags = ["v1.9.1", "1.9.2-beta.2", "1.9.4-beta.8"]
    result = release_channel.resolve("workflow_dispatch", "refs/heads/main", "main", "true", "false", "1.9.4", "1.9.2", tags)
    assert result["tag"] == "1.9.4-beta.9" and result["publish"] == "false"
    preview = release_channel.resolve("pull_request", "refs/pull/42/merge", "42/merge", "false", "true", "1.9.4", "1.9.2", tags)
    assert preview["version_base"] == "1.9.4" and preview["version_suffix"] == "-beta.0"


def test_pull_request_only_builds_preview_artifact():
    result = release_channel.resolve("pull_request", "refs/pull/1/merge", "1/merge", "false", "true", "", "1.9.0", [])
    assert result["channel"] == "beta"
    assert result["tag"] == ""
    assert result["publish"] == "false"


def test_manual_stable_and_beta_channels():
    stable = release_channel.resolve("workflow_dispatch", "refs/heads/main", "main", "false", "true", "", "1.9.1", [])
    assert stable["channel"] == "stable" and stable["tag"] == "v1.9.1"
    beta = release_channel.resolve("workflow_dispatch", "refs/heads/main", "main", "true", "false", "", "1.9.1", [])
    assert beta["channel"] == "beta" and beta["tag"] == "1.9.2-beta.1" and beta["publish"] == "false"


def test_stable_notes_accumulate_since_previous_stable(tmp_path, monkeypatch):
    changelog = tmp_path / "changelog"
    changelog.mkdir()
    (changelog / "ru.md").write_text("## 1.9.1\n- Новое\n\n## 1.9.0\n- Старое\n", encoding="utf-8")
    (changelog / "en.md").write_text("## 1.9.1\n- New\n\n## 1.9.0\n- Old\n", encoding="utf-8")
    monkeypatch.setattr(release_notes, "CHANGELOG_DIR", changelog)
    monkeypatch.setattr(release_notes, "curated_notes", lambda *_: "")
    notes = release_notes.render("1.9.1 v1", "abcdef0", [], "stable", "1.7.9")
    assert "1.9.1" in notes and "1.9.0" in notes and "Старое" in notes and "Old" in notes
    notes = release_notes.render("1.9.1 v2", "abcdef0", [], "stable", "1.9.0")
    assert "Новое" in notes and "Старое" not in notes


def test_beta_notes_do_not_mix_with_stable_changelog(monkeypatch):
    def fail(*_):
        raise AssertionError("beta notes must not read the stable changelog")
    def curated(version_label, lang):
        assert version_label == "1.9.1-beta.1" and lang in ("en", "ru")
        return ""
    monkeypatch.setattr(release_notes, "curated_notes", curated)
    monkeypatch.setattr(release_notes, "section_range", fail)
    notes = release_notes.render("1.9.1-beta.1", "abcdef0", ["Fix beta"], "beta")
    primary, english = notes.split("<details>", 1)
    assert primary.startswith(f"{release_notes.BETA_NOTES_MARKER}\n## 1.9.1-beta.1")
    assert "Описание изменений пока не переведено" in primary
    assert "Fix beta" not in primary and "Fix beta" in english


def test_exact_beta_curated_notes_require_both_languages(tmp_path, monkeypatch):
    monkeypatch.setitem(release_notes.curated_notes.__globals__, "CURATED_DIR", tmp_path)
    (tmp_path / "ru.md").write_text(
        "## 1.9.2 v1\n- Stable RU\n## 1.9.2-beta.3\n- Prior RU\n"
        "## 1.9.2-beta.4\n- Точные изменения\n## 1.9.2-beta.40\n- Other RU\n", encoding="utf-8")
    (tmp_path / "en.md").write_text(
        "## 1.9.2 v1\n- Stable EN\n## 1.9.2-beta.4\n- Exact changes\n"
        "## 1.9.2-beta.40\n- Other EN\n", encoding="utf-8")
    notes = release_notes.render("1.9.2-beta.4", "abcdef0", ["Raw commit"], "beta")
    assert notes == (f"{release_notes.BETA_NOTES_MARKER}\n## 1.9.2-beta.4\n\n- Точные изменения\n\n<details>\n<summary>English</summary>"
                     "\n\n- Exact changes\n\n</details>")
    # A tag with a missing translation stays on the commit fallback rather than silently mixing versions.
    for tag in ("1.9.2-beta.3", "1.9.2-beta.5"):
        fallback = release_notes.render(tag, "abcdef0", ["Raw commit"], "beta")
        primary, english = fallback.split("<details>", 1)
        assert f"## {tag}" in primary and "Описание изменений пока не переведено" in primary
        assert "Raw commit" not in primary and "Raw commit" in english
        assert all(text not in fallback for text in ("Prior RU", "Stable RU", "Stable EN", "Other RU", "Other EN"))
    empty = release_notes.render("1.9.2-beta.6", "abcdef0", [], "beta")
    assert "В этой сборке нет новых коммитов." in empty and "No new commits in this build." in empty


def test_current_beta_curated_notes_match_bundled_changelog_and_leave_stable_range_separate():
    tag = "1.9.5-beta.2"
    historical_tag = "1.9.3-beta.3"
    for lang in ("en", "ru"):
        text = (release_notes.CHANGELOG_DIR / f"{lang}.md").read_text(encoding="utf-8-sig")
        assert text.startswith(f"## {tag}\n")
        bundled = text.split("\n## ", 1)[0].split("\n", 1)[1].strip()
        assert bundled == release_notes.curated_notes(tag, lang)
        assert "1393" in bundled and ".fdock" in bundled
        old_section = text.split(f"## {historical_tag}\n", 1)[1].split("\n## ", 1)[0].strip()
        assert old_section == release_notes.curated_notes(historical_tag, lang)
        assert "## 1.9.2-beta.1\n" in text
        for anchor in ("Bloom", "Material Studio", "13.3.1", "1348"):
            assert anchor in old_section
    stable = release_notes.render("1.9.2 v2", "abcdef0", [], "stable", "1.9.1")
    assert "Material Studio" not in stable and historical_tag not in stable and tag not in stable


def test_workflow_separates_stable_and_beta_triggers():
    workflow = yaml.safe_load((ROOT / ".github/workflows/release.yml").read_text(encoding="utf-8"))
    triggers = workflow[True] if True in workflow else workflow["on"]
    assert triggers["push"]["branches"] == ["beta", release_channel.CLOSED_BETA_REF.removeprefix("refs/heads/")]
    assert triggers["push"]["tags"] == ["v*"]
    assert triggers["pull_request"]["branches"] == ["beta"]
    assert "main" not in triggers.get("push", {}).get("branches", [])
    inputs = triggers["workflow_dispatch"]["inputs"]
    assert inputs["beta"]["default"] is False
    text = (ROOT / ".github/workflows/release.yml").read_text(encoding="utf-8")
    assert "Publish release to Telegram" in text
    assert "steps.publish_release.outputs.published == 'true'" in text



def test_source_bump_after_newer_beta_starts_exact_requested_train():
    args = ("push", "refs/heads/beta", "beta", "false", "true", "")
    tags = ["v1.9.2", "1.9.2-v2", "1.9.3-beta.16"]
    result = release_channel.resolve(*args, "1.9.4", tags)
    assert result["tag"] == "1.9.4-beta.1" and result["version_base"] == "1.9.4"
    release_channel.validate_publish(result, "1.9.4", 1362, tags, lambda _: 1361, lambda _: True)
    next_beta = release_channel.resolve(*args, "1.9.4", tags + ["1.9.4-beta.1"])
    assert next_beta["tag"] == "1.9.4-beta.2"
    assert release_channel.resolve(*args, "1.9.3", tags)["tag"] == "1.9.3-beta.17"


@pytest.mark.parametrize("event", ["push", "workflow_dispatch"])
@pytest.mark.parametrize("beta,publish", [("true", "true"), ("false", "false"), ("false", "true")])
def test_reusable_closed_branch_is_nonpublishing(event, beta, publish):
    result = release_channel.resolve(event, release_channel.CLOSED_BETA_REF,
                                     "closed-beta/polish-20270101-17", beta, publish, "", "1.9.5", [])
    assert result == {"channel": "beta", "tag": "", "version_base": "1.9.5",
                      "version_suffix": release_channel.CLOSED_BETA_SUFFIX, "publish": "false"}
    with pytest.raises(SystemExit):
        release_channel.resolve("push", "refs/heads/closed-beta/other", "closed-beta/other",
                                "false", "true", "", "1.9.5", [])
