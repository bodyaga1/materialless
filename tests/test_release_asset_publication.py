"""Exercise the real publication shell against synthetic releases, never GitHub."""
import importlib.util
import json
import os
from pathlib import Path
import shutil
import subprocess
import textwrap
import unittest
import tempfile


ROOT = Path(__file__).resolve().parents[1]
SCRIPTS = ROOT / ".github/scripts"
spec = importlib.util.spec_from_file_location("verify_release_assets", SCRIPTS / "verify_release_assets.py")
assets = importlib.util.module_from_spec(spec)
spec.loader.exec_module(assets)
WORKFLOW = (ROOT / ".github/workflows/release.yml").read_text()
PUBLISH = textwrap.dedent(WORKFLOW.split("      - name: Publish GitHub Release\n", 1)[1]
                         .split("      - name: Publish release to Telegram\n", 1)[0].split("        run: |\n", 1)[1])
SHA = "a" * 40


FAKE_GH = r'''#!/usr/bin/env python3
import hashlib, json, os, sys
from pathlib import Path
args = sys.argv[1:]
p = Path(os.environ["MOCK_RELEASE_STATE"])
s = json.loads(p.read_text())
s["calls"].append(args)
repo = "repos/owner/repo/releases"
release = s["release"]
rid = str(release["id"]) if release else ""
# Persist calls even when the real shell is expected to abort.
def save(): p.write_text(json.dumps(s))
def output(value): print(json.dumps(value))
if args[:2] == ["api", repo + "/latest"]:
    save()
    if s.get("inject") == "missing_stable": raise SystemExit(1)
    print("1.9.2-v2")
elif args[:3] == ["api", "--paginate", repo]:
    save()
    if "--jq" in args:  # Stable notes history
        print("v1.9.2")
    else:
        output(s.get("old_releases", []))
        output([release] if release else [])
elif args == ["api", f"{repo}/{rid}"] and release:
    save()
    output(release)
elif args[:4] == ["api", "--method", "POST", repo]:
    assert release is None and not s["assets"], args
    fields = dict(a.split("=", 1) for a in args[4:] if "=" in a)
    assert fields["draft"] == "true" and fields["make_latest"] == "false"
    assert fields["tag_name"] == os.environ["RELEASE_TAG"]
    assert fields["target_commitish"] == "a" * 40
    body = Path(fields["body"][1:]).read_text()
    release = {"id": 42, "draft": True, "target_commitish": fields["target_commitish"],
               "tag_name": "untagged-" + "9" * 20, "prerelease": fields["prerelease"] == "true",
               "name": fields["name"], "body": body}
    if s.get("inject") == "create_wrong_target":
        release["target_commitish"] = "b" * 40
    if s.get("inject") == "create_wrong_marker":
        release["body"] = "unowned"
    s["release"] = release
    save()
    output(release)
elif args[:2] == ["api", "--paginate"] and args[2] == f"{repo}/{rid}/assets?per_page=100":
    save()
    # Match gh api's concatenated JSON responses across multiple pages.
    output(s["assets"][:1])
    output(s["assets"][1:])
elif args[:3] == ["api", "--method", "POST"]:
    url = args[-1]
    prefix = f"https://uploads.github.com/{repo}/{rid}/assets?name="
    assert release["draft"] and url.startswith(prefix), args
    name = url[len(prefix):]
    content = Path(args[args.index("--input") + 1]).read_bytes()
    assert not any(a["name"] == name for a in s["assets"]), "duplicate or destructive upload"
    if s.get("inject") != "missing_after_upload":
        s["assets"].append({"id": 100 + len(s["assets"]), "name": name, "state": "uploaded", "size": len(content), "digest": "sha256:" + hashlib.sha256(content).hexdigest()})
    if s.get("inject") == "stale_after_upload" and not s.get("injected"):
        s["assets"].append({"id": 900, "name": "materialless-old-arm64-v8a.apk", "state": "uploaded", "size": 1, "digest": "sha256:" + "b" * 64})
        s["injected"] = True
    if s.get("inject") == "replace_draft":
        release["id"] += 1
    if s.get("inject") == "replace_placeholder":
        release["tag_name"] = "untagged-" + "8" * 20
    if s.get("inject") == "beta_moves_after_upload":
        s["beta_head"] = "c" * 40
    save()
    output({})
elif args[:3] == ["api", "--method", "PATCH"]:
    assert args[3] == f"{repo}/{rid}" and release["draft"], args
    assert "draft=false" in args and ("prerelease=true" in args or "prerelease=false" in args), args
    assert "tag_name=" + os.environ["RELEASE_TAG"] in args
    assert "target_commitish=" + "a" * 40 in args
    release["tag_name"] = os.environ["RELEASE_TAG"]
    release["draft"] = False
    if s.get("inject") == "stale_after_publish":
        s["assets"].append({"id": 901, "name": "old.zip", "state": "uploaded", "size": 1, "digest": "sha256:" + "c" * 64})
    save()
    output(release)
elif args[:2] == ["release", "list"]:
    save()  # beta retention: no older releases in the fixture
else:
    save()
    raise SystemExit("Unexpected gh call: " + repr(args))
'''


FAKE_GIT = r'''#!/usr/bin/env python3
import json, os, sys
from pathlib import Path
args = sys.argv[1:]
s = json.loads(Path(os.environ["MOCK_RELEASE_STATE"]).read_text())
sha = "a" * 40
if args == ["rev-parse", "HEAD"]: print(sha)
elif args[:3] == ["ls-remote", "--tags", "origin"]:
    if s["release"] and s["release"]["tag_name"] == os.environ["RELEASE_TAG"]:
        print(s["release"]["target_commitish"] + "\trefs/tags/" + os.environ["RELEASE_TAG"])
elif args == ["check-ref-format", "refs/tags/1.9.2-v2"]: pass
elif args == ["ls-remote", "--exit-code", "origin", "refs/tags/1.9.2-v2", "refs/tags/1.9.2-v2^{}"]:
    print("b" * 40 + "\trefs/tags/1.9.2-v2")
    print("d" * 40 + "\trefs/tags/1.9.2-v2^{}")
elif args == ["merge-base", "--is-ancestor", "d" * 40, sha]:
    if s.get("inject") == "divergent_beta": raise SystemExit(1)
elif args == ["ls-remote", "--exit-code", "origin", "refs/heads/beta"]:
    print(s.get("beta_head", sha) + "\trefs/heads/beta")
else: raise SystemExit("unexpected git: " + repr(args))
'''


def record(name, value, aid):
    return {"id": aid, "name": name, "state": "uploaded", **value}


class ReleaseAssetTests(unittest.TestCase):
    def fixture(self, path, channel="stable", present="all", inject=None):
        apk_dir = path / "TMessagesProj/build/outputs/apk/release"
        notes_dir = path / "TMessagesProj/build/generated/revisionNotes/changelog"
        apk_dir.mkdir(parents=True)
        notes_dir.mkdir(parents=True)
        version, suffix = "1.9.2", "" if channel == "stable" else "-beta.1"
        tag = "v" + version if channel == "stable" else version + suffix
        name = version + suffix + "-" + SHA[:7]
        apk = apk_dir / f"materialless-v{name}-1348.apk"
        apk.write_bytes(b"synthetic APK, no signer secret")
        (notes_dir / "revisions-en.md").write_bytes(b"English revision")
        (notes_dir / "revisions-ru.md").write_bytes(b"Russian revision")
        expected = assets.expected_assets(apk_dir, notes_dir, name, 1348)
        manifest = path / "verified-release-assets.json"
        manifest.write_text(json.dumps(expected))
        (path / "TMessagesProj/build/release-version.txt").write_text(version)
        (path / ".github/scripts").mkdir(parents=True)
        for script in ("verify_release_assets.py", "verify_release_target.py", "release_notes.py", "revision_notes.py"):
            shutil.copyfile(SCRIPTS / script, path / ".github/scripts" / script)
        curated_dir = path / ".github/changelog"
        assets_dir = path / "TMessagesProj/src/main/assets/changelog"
        curated_dir.mkdir(parents=True)
        assets_dir.mkdir(parents=True)
        for lang in ("ru", "en"):
            notes = f"## {tag}\n- {lang} fixture notes\n"
            (curated_dir / f"{lang}.md").write_text(notes)
            (assets_dir / f"{lang}.md").write_text(notes)
        commits = path / "commits.txt"
        commits.write_text("Test commit\n")
        bin_dir = path / "bin"
        bin_dir.mkdir()
        for tool, code in (("git", FAKE_GIT), ("gh", FAKE_GH)):
            executable = bin_dir / tool
            executable.write_text(code)
            executable.chmod(0o755)
        remote = [record(name, value, i + 1) for i, (name, value) in enumerate(expected.items())]
        release = {"id": 42, "draft": True, "target_commitish": SHA, "tag_name": tag,
                   "prerelease": channel == "beta", "body": "Existing notes",
                   "name": f"materialless {tag} · Beta" if channel == "beta" else f"materialless {version}"}
        state = {"release": release, "assets": remote if present == "all" else remote[:1],
                 "calls": [], "inject": inject}
        p = path / "remote.json"
        p.write_text(json.dumps(state))
        out = path / "output"
        env = dict(os.environ, PATH=str(bin_dir) + os.pathsep + os.environ["PATH"],
                   MOCK_RELEASE_STATE=str(p), CHANNEL=channel, RELEASE_TAG=tag,
                   GITHUB_REPOSITORY="owner/repo", GITHUB_SERVER_URL="https://github.com", RUNNER_TEMP=str(path), GITHUB_OUTPUT=str(out),
                   VERSION_BASE=version, VERSION_SUFFIX=suffix, VERSION_CODE="1348",
                   CI_COMMITS_FILE=str(commits))
        return expected, p, env, out, apk

    def run_publish(self, path, state, env, out):
        result = subprocess.run(["bash", "-c", PUBLISH], cwd=path, env=env, text=True, capture_output=True)
        current = json.loads(state.read_text())
        published = out.exists() and "published=true" in out.read_text()
        self.assertFalse(any("DELETE" in call or "--clobber" in call for call in current["calls"]))
        return result, current, published

    def test_exact_paginated_assets_require_digest_size_state_and_unique_names(self):
        with tempfile.TemporaryDirectory() as work:
            expected, state, _, _, _ = self.fixture(Path(work))
            remote = json.loads(state.read_text())["assets"]
            self.assertEqual(assets.check_assets(expected, [remote[:1], remote[1:]]), [])
            self.assertEqual(assets.check_assets(expected, [remote[:1]], True), sorted(set(expected)-{remote[0]["name"]}))
            for change in ({"digest": None}, {"digest": "sha256:" + "b" * 64}, {"size": -1}, {"state": "starter"}, {"name": "old.zip"}):
                with self.subTest(change=change), self.assertRaises(assets.AssetError):
                    assets.check_assets(expected, [[dict(remote[0], **change)], remote[1:]], True)
            for pages in ([remote, [remote[0]]], [remote[:1]], [], remote):
                with self.subTest(pages=pages), self.assertRaises(assets.AssetError):
                    assets.check_assets(expected, pages)

    def test_valid_resume_and_missing_uploads_publish_by_pinned_id(self):
        for channel, present in (("stable", "all"), ("stable", "some"), ("beta", "some")):
            with self.subTest(channel=channel, present=present), tempfile.TemporaryDirectory() as work:
                path = Path(work)
                expected, state, env, out, _ = self.fixture(path, channel, present)
                result, current, published = self.run_publish(path, state, env, out)
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertTrue(published)
                self.assertEqual(assets.check_assets(expected, [current["assets"]]), [])
                uploads = [call for call in current["calls"] if "POST" in call]
                self.assertEqual(len(uploads), 0 if present == "all" else 2)
                patch = [call for call in current["calls"] if "PATCH" in call]
                self.assertEqual(len(patch), 1)
                self.assertEqual(patch[0][3], "repos/owner/repo/releases/42")
                self.assertIn("make_latest=" + ("true" if channel == "stable" else "false"), patch[0])
                outputs = dict(line.split("=", 1) for line in out.read_text().splitlines())
                self.assertEqual(outputs["release_id"], "42")
                self.assertEqual(outputs["release_url"], "https://github.com/owner/repo/releases/tag/" + env["RELEASE_TAG"])
                self.assertEqual(outputs["apk_sha256"], next(v["digest"][7:] for k, v in expected.items() if k.endswith(".apk")))
                self.assertTrue(outputs["apk_path"].endswith(next(k for k in expected if k.endswith(".apk"))))
                self.assertTrue(outputs["revisions_path"].endswith("/revisions-ru.md"))
                # A completed release cannot be advertised twice on a rerun.
                out.unlink()
                result, current, published = self.run_publish(path, state, env, out)
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertFalse(published)
                self.assertFalse(out.exists())
                self.assertEqual(len([c for c in current["calls"] if "PATCH" in c]), 1)

    def test_unexpected_or_wrong_same_name_blocks_before_any_upload(self):
        for kind in ("stale_abi", "zip", "wrong_bytes", "missing_digest", "starter"):
            with self.subTest(kind=kind), tempfile.TemporaryDirectory() as work:
                path = Path(work)
                _, state, env, out, _ = self.fixture(path, present="some")
                current = json.loads(state.read_text())
                first = current["assets"][0]
                if kind in ("stale_abi", "zip"):
                    current["assets"].append(dict(first, id=99, name="materialless-v1.9.2-0000000-1348-arm64-v8a.apk" if kind == "stale_abi" else "old.zip"))
                elif kind == "wrong_bytes": first["digest"] = "sha256:" + "b" * 64
                elif kind == "missing_digest": del first["digest"]
                else: first["state"] = "starter"
                state.write_text(json.dumps(current))
                result, current, published = self.run_publish(path, state, env, out)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("Review the draft's Assets manually", result.stderr)
                self.assertFalse(published)
                self.assertFalse(any("POST" in call or "PATCH" in call for call in current["calls"]))

    def test_post_upload_exact_set_and_draft_identity_are_mandatory(self):
        for inject in ("stale_after_upload", "missing_after_upload", "replace_draft"):
            with self.subTest(inject=inject), tempfile.TemporaryDirectory() as work:
                path = Path(work)
                _, state, env, out, _ = self.fixture(path, present="some", inject=inject)
                result, current, published = self.run_publish(path, state, env, out)
                self.assertNotEqual(result.returncode, 0)
                self.assertFalse(published)
                self.assertFalse(any("PATCH" in call for call in current["calls"]))

    def test_changed_local_bytes_and_external_post_publish_race_do_not_announce(self):
        with tempfile.TemporaryDirectory() as work:
            path = Path(work)
            _, state, env, out, apk = self.fixture(path)
            apk.write_bytes(b"changed after verification")
            result, current, published = self.run_publish(path, state, env, out)
            self.assertNotEqual(result.returncode, 0)
            self.assertFalse(published)
            self.assertFalse(any("POST" in call or "PATCH" in call for call in current["calls"]))
        with tempfile.TemporaryDirectory() as work:
            path = Path(work)
            _, state, env, out, _ = self.fixture(path, inject="stale_after_publish")
            result, current, published = self.run_publish(path, state, env, out)
            self.assertNotEqual(result.returncode, 0)
            self.assertFalse(published)
            self.assertIn("Release is already published; inspect its Assets manually", result.stderr)
            self.assertFalse(current["release"]["draft"])  # external race detected, not silently reverted

    def test_canonical_beta_must_include_published_stable_revision_and_current_head(self):
        for inject, expected_ok in ((None, True), ("divergent_beta", False),
                                    ("missing_stable", False), ("beta_moves_after_upload", False)):
            with self.subTest(inject=inject), tempfile.TemporaryDirectory() as work:
                path = Path(work)
                _, state, env, out, _ = self.fixture(path, "beta", "some", inject)
                env["GITHUB_REF"] = "refs/heads/beta"
                result, current, published = self.run_publish(path, state, env, out)
                self.assertEqual(published, expected_ok, result.stderr)
                self.assertEqual(result.returncode == 0, expected_ok, result.stderr)
                self.assertEqual(current["release"]["draft"], not expected_ok)
                patches = [call for call in current["calls"] if "PATCH" in call]
                self.assertEqual(len(patches), int(expected_ok))
                if inject in ("divergent_beta", "missing_stable"):
                    self.assertFalse(any("POST" in call for call in current["calls"]))
                if inject == "beta_moves_after_upload":
                    self.assertTrue(any("POST" in call for call in current["calls"]))
                    self.assertIn("Beta branch moved during build", result.stderr)

    def test_create_placeholder_draft_ignores_different_target_unmarked_orphan(self):
        for channel in ("stable", "beta"):
            with self.subTest(channel=channel), tempfile.TemporaryDirectory() as work:
                path = Path(work)
                expected, state, env, out, _ = self.fixture(path, channel)
                current = json.loads(state.read_text())
                orphan = dict(current["release"], id=77, tag_name="untagged-" + "7"*20,
                              target_commitish="b"*40)
                current.update(release=None, assets=[], old_releases=[orphan])
                state.write_text(json.dumps(current))
                result, current, published = self.run_publish(path, state, env, out)
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertTrue(published)
                self.assertEqual(current["release"]["tag_name"], env["RELEASE_TAG"])
                self.assertEqual(current["old_releases"], [orphan])
                self.assertEqual(assets.check_assets(expected, [current["assets"]]), [])
                self.assertEqual(len([c for c in current["calls"] if c[:4] ==
                                     ["api", "--method", "POST", "repos/owner/repo/releases"]]), 1)
                self.assertTrue(any(c == ["api", "repos/owner/repo/releases/42"] for c in current["calls"]))

    def test_marked_placeholder_retry_and_ambiguous_or_unowned_drafts(self):
        for mode in ("marked", "unmarked", "ambiguous", "wrong_target", "changed_placeholder"):
            with self.subTest(mode=mode), tempfile.TemporaryDirectory() as work:
                path = Path(work)
                expected, state, env, out, _ = self.fixture(path, "beta", "some")
                current = json.loads(state.read_text())
                release = current["release"]
                release["tag_name"] = "untagged-" + "9"*20
                if mode != "unmarked":
                    release["body"] += "\n<!-- materialless-release-tag:" + env["RELEASE_TAG"] + " -->\n"
                if mode == "ambiguous":
                    current["old_releases"] = [dict(release, id=43)]
                if mode == "wrong_target":
                    release["target_commitish"] = "b"*40
                if mode == "changed_placeholder":
                    current["inject"] = "replace_placeholder"
                state.write_text(json.dumps(current))
                result, current, published = self.run_publish(path, state, env, out)
                self.assertEqual(result.returncode == 0, mode == "marked", result.stderr)
                self.assertEqual(published, mode == "marked")
                if mode == "marked":
                    self.assertEqual(assets.check_assets(expected, [current["assets"]]), [])
                else:
                    self.assertFalse(any("PATCH" in call for call in current["calls"]))
                self.assertFalse(any(call[:4] ==
                                     ["api", "--method", "POST", "repos/owner/repo/releases"]
                                     for call in current["calls"]))

    def test_wrong_create_response_never_uploads_or_publishes(self):
        for inject in ("create_wrong_target", "create_wrong_marker"):
            with self.subTest(inject=inject), tempfile.TemporaryDirectory() as work:
                path = Path(work)
                _, state, env, out, _ = self.fixture(path, "beta", inject=inject)
                current = json.loads(state.read_text())
                current.update(release=None, assets=[])
                state.write_text(json.dumps(current))
                result, current, published = self.run_publish(path, state, env, out)
                self.assertNotEqual(result.returncode, 0)
                self.assertFalse(published)
                self.assertFalse(any("PATCH" in call or any("uploads.github.com" in a for a in call)
                                     for call in current["calls"]))

    def test_beta_publication_never_deletes_previous_releases(self):
        self.assertNotIn("gh release delete", PUBLISH)
        self.assertNotIn("--cleanup-tag", PUBLISH)

    def test_publication_queue_is_shared_only_by_publishing_runs(self):
        block = WORKFLOW.split("concurrency:\n", 1)[1].split("\njobs:", 1)[0]
        self.assertIn("queue: max", block)
        self.assertIn("cancel-in-progress: false", block)
        self.assertIn("inputs.publish == false", block)
        self.assertIn("github.event_name == 'pull_request'", block)
        self.assertIn("[skip publish]", block)
        self.assertIn("format('build-{0}', github.run_id) || 'publication'", block)


if __name__ == "__main__":
    unittest.main()
