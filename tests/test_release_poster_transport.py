"""Offline publication transport and command-line tests. No real Telegram credentials."""
import asyncio
import builtins
from contextlib import redirect_stderr, redirect_stdout
import hashlib
import io
import json
from pathlib import Path
import tempfile
from types import SimpleNamespace
import unittest
from unittest.mock import patch

from Tools.release_poster import publish_release as poster


SECRETS = {
    "TG_BOT_TOKEN": "123:NEVER_LOG_THIS_TOKEN",
    "TG_API_ID": "12345",
    "TG_API_HASH": "NEVER_LOG_THIS_HASH",
    "TG_CHAT_ID": "-1001234567890",
}


class FakeResponse:
    def __init__(self, value):
        self.value = value

    def raise_for_status(self):
        pass

    def json(self):
        return self.value


class FakeBot:
    def __init__(self, calls, *, fail_photo=False, username=None):
        self.calls = calls
        self.fail_photo = fail_photo
        self.username = username

    def post(self, url, *, data, files=None, timeout, allow_redirects):
        assert allow_redirects is False
        action = url.rsplit("/", 1)[-1]
        if action == "getChat":
            self.calls.append(("getChat", data))
            info = {"id": -1001234567890, "type": "supergroup", "is_forum": True}
            if self.username:
                info["username"] = self.username
            return FakeResponse({"ok": True, "result": info})
        assert action == "sendPhoto"
        self.calls.append(("sendPhoto", data, files["photo"][0], files["photo"][1].read()))
        if self.fail_photo:
            raise OSError("request failed with secret " + SECRETS["TG_BOT_TOKEN"])
        return FakeResponse({"ok": True, "result": {"message_id": 41, "chat": {"id": -1001234567890}}})


class FakeClient:
    def __init__(self, calls, *, fail_entity=False, fail_file=False, wrong_peer=False, mutate_upload=False):
        self.calls = calls
        self.fail_entity = fail_entity
        self.fail_file = fail_file
        self.wrong_peer = wrong_peer
        self.mutate_upload = mutate_upload

    async def start(self, *, bot_token):
        self.calls.append(("start",))
        assert bot_token == SECRETS["TG_BOT_TOKEN"]

    async def get_input_entity(self, target):
        self.calls.append(("entity", target))
        if self.fail_entity and isinstance(target, int):
            raise ValueError("private channel unavailable")
        return SimpleNamespace(peer_id=-100999 if self.wrong_peer else -1001234567890)

    async def upload_file(self, path, *, file_size, file_name):
        self.calls.append(("upload", Path(path).read_bytes(), file_size, file_name))
        if self.mutate_upload:
            Path(path).write_bytes(b"tampered after upload")
        return "input-file-handle"

    async def send_file(self, peer, uploaded, **kwargs):
        self.calls.append(("sendFile", peer.peer_id, uploaded, kwargs))
        if self.fail_file:
            raise RuntimeError(SECRETS["TG_API_HASH"])
        return SimpleNamespace(id=42, peer_id=SimpleNamespace(peer_id=-1001234567890))

    async def disconnect(self):
        self.calls.append(("disconnect",))


class ReleasePosterTransportTests(unittest.TestCase):
    def setUp(self):
        self.work = tempfile.TemporaryDirectory()
        self.addCleanup(self.work.cleanup)
        self.root = Path(self.work.name)
        self.apk = self.root / "materialless-v1.9.4-beta.2-abcdef0-1348.apk"
        self.apk.write_bytes(b"fixture APK")
        self.banner = self.root / "banner.png"
        self.banner.write_bytes(b"fixture banner")
        self.revisions = self.root / "revisions-ru.md"
        self.revisions.write_text("## 1.9.4-beta.2\n- Исправления", encoding="utf-8")
        self.digest = hashlib.sha256(self.apk.read_bytes()).hexdigest()

    def args(self):
        return [
            "--apk", str(self.apk), "--version", "1.9.4-beta.2",
            "--channel", "beta",
            "--release-url", "https://github.com/bodyaga1/materialless/releases/tag/1.9.4-beta.2",
            "--revisions", str(self.revisions), "--sha256", self.digest,
        ]

    def stable_args(self):
        args = self.args()
        args[args.index("--version") + 1] = "1.9.4"
        args[args.index("--channel") + 1] = "stable"
        args[args.index("--release-url") + 1] = "https://github.com/bodyaga1/materialless/releases/tag/v1.9.4"
        return args

    def bundle(self):
        return poster.PreparedRelease(
            apk=self.apk, banner=self.banner, size_bytes=self.apk.stat().st_size,
            sha256=self.digest, photo_caption="<b>release</b>", apk_caption="<b>apk</b>",
            release_url="https://github.com/bodyaga1/materialless/releases/tag/1.9.4-beta.2",
            source_url="https://github.com/bodyaga1/materialless",
        )

    def send(self, settings, *, fail_entity=False, fail_photo=False, fail_file=False,
             wrong_peer=False, username=None, mutate_upload=False):
        calls = []
        client = FakeClient(calls, fail_entity=fail_entity, fail_file=fail_file,
                            wrong_peer=wrong_peer, mutate_upload=mutate_upload)
        bot = FakeBot(calls, fail_photo=fail_photo, username=username)
        self.calls = calls
        return asyncio.run(poster.publish_posts(
            settings, self.bundle(), http=bot, client=client,
            get_peer_id=lambda peer: peer.peer_id,
        ))

    def test_selects_stable_and_beta_routes_without_crossing_topics(self):
        env = dict(SECRETS, TG_TOPIC_ID="9", TG_BETA_CHAT_ID="@BetaChannel")
        self.assertEqual(poster.telegram_settings(env, "stable").chat_id, -1001234567890)
        self.assertEqual(poster.telegram_settings(env, "stable").topic_id, 9)
        self.assertEqual(poster.telegram_settings(env, "beta").chat_id, "@BetaChannel")
        self.assertIsNone(poster.telegram_settings(env, "beta").topic_id)
        self.assertEqual(poster.telegram_settings(
            dict(env, TG_BETA_TOPIC_ID="11"), "beta").topic_id, 11)
        self.assertEqual(poster.telegram_settings(
            dict(SECRETS, TG_TOPIC_ID="9"), "beta").topic_id, 9)

    def test_missing_secret_skips_before_reading_any_files(self):
        self.apk.unlink()
        env = dict(SECRETS)
        del env["TG_API_HASH"]
        with redirect_stdout(io.StringIO()) as output:
            self.assertEqual(poster.main(self.stable_args(), env=env), 0)
        self.assertIn("skipped", output.getvalue().lower())

    def test_skip_marker_is_case_insensitive(self):
        self.apk.unlink()
        with redirect_stdout(io.StringIO()) as output:
            self.assertEqual(poster.main(self.stable_args(), env=dict(
                SECRETS, COMMIT_MESSAGE="fix\n[SKIP TELEGRAM]")), 0)
        self.assertIn("skipped", output.getvalue().lower())

    def test_mismatched_hash_fails_without_network(self):
        self.apk.write_bytes(b"tampered")
        with redirect_stdout(io.StringIO()), redirect_stderr(io.StringIO()) as error:
            self.assertEqual(poster.main(self.stable_args(), env=SECRETS), 1)
        self.assertIn("SHA-256", error.getvalue())

    def test_send_two_ordered_posts_and_same_topic_with_single_notification(self):
        settings = poster.telegram_settings(dict(SECRETS, TG_BETA_TOPIC_ID="11"), "beta")
        result = self.send(settings)
        self.assertEqual(result, (41, 42))
        self.assertEqual([x[0] for x in self.calls],
                         ["getChat", "start", "entity", "upload", "sendPhoto", "sendFile", "disconnect"])
        photo = self.calls[4]
        self.assertEqual(photo[1]["chat_id"], -1001234567890)
        self.assertEqual(photo[1]["message_thread_id"], 11)
        self.assertEqual(photo[1]["parse_mode"], "HTML")
        self.assertEqual(photo[1]["disable_notification"], "false")
        buttons = json.loads(photo[1]["reply_markup"])["inline_keyboard"][0]
        self.assertEqual([button["text"] for button in buttons],
                         ["GitHub Release", "Исходный код"])
        self.assertEqual(photo[3], b"fixture banner")
        document = self.calls[5]
        self.assertEqual(document[1], photo[1]["chat_id"])
        self.assertEqual(document[2], "input-file-handle")
        self.assertEqual(document[3]["reply_to"], 11)
        self.assertTrue(document[3]["silent"])
        self.assertTrue(document[3]["force_document"])
        self.assertEqual(document[3]["parse_mode"], "html")

    def test_upload_must_remain_bound_to_verified_bytes_before_posting(self):
        settings = poster.telegram_settings(SECRETS, "stable")
        with self.assertRaises(poster.PosterError) as error:
            self.send(settings, mutate_upload=True)
        self.assertIn("SHA-256", str(error.exception))
        self.assertNotIn("sendPhoto", [x[0] for x in self.calls])
        self.assertNotIn("sendFile", [x[0] for x in self.calls])

    def test_username_uses_canonical_bot_api_peer_and_no_topic_parameters(self):
        settings = poster.telegram_settings(dict(SECRETS, TG_CHAT_ID="@PublicChannel"), "stable")
        self.assertEqual(self.send(settings, username="PublicChannel"), (41, 42))
        self.assertEqual(self.calls[0][1]["chat_id"], "@PublicChannel")
        self.assertEqual(self.calls[4][1]["chat_id"], -1001234567890)
        self.assertNotIn("message_thread_id", self.calls[4][1])
        self.assertNotIn("reply_to", self.calls[5][3])

    def test_numeric_resolution_can_fall_back_to_verified_public_username(self):
        settings = poster.telegram_settings(SECRETS, "stable")
        self.assertEqual(self.send(settings, fail_entity=True, username="PublicChannel"), (41, 42))
        self.assertIn(("entity", "@PublicChannel"), self.calls)

    def test_unresolved_or_mismatched_mtproto_peer_fails_before_upload_or_banner(self):
        settings = poster.telegram_settings(SECRETS, "stable")
        for kwargs in ({"fail_entity": True}, {"wrong_peer": True}):
            with self.subTest(kwargs=kwargs):
                with self.assertRaises(poster.PosterError):
                    self.send(settings, **kwargs)
                self.assertNotIn("upload", [x[0] for x in self.calls])
                self.assertNotIn("sendPhoto", [x[0] for x in self.calls])

    def test_photo_failure_is_not_retried_and_document_is_not_sent(self):
        settings = poster.telegram_settings(SECRETS, "beta")
        with self.assertRaises(poster.PosterError) as error:
            self.send(settings, fail_photo=True)
        self.assertNotIn(SECRETS["TG_BOT_TOKEN"], str(error.exception))
        self.assertEqual(sum(call[0] == "sendPhoto" for call in self.calls), 1)
        self.assertNotIn("sendFile", [x[0] for x in self.calls])

    def test_partial_delivery_failure_reports_banner_id_without_secret(self):
        settings = poster.telegram_settings(SECRETS, "beta")
        with self.assertRaises(poster.PosterError) as error:
            self.send(settings, fail_file=True)
        self.assertIn("41", str(error.exception))
        self.assertNotIn(SECRETS["TG_API_HASH"], str(error.exception))
        self.assertEqual(sum(call[0] == "sendPhoto" for call in self.calls), 1)
        self.assertEqual(sum(call[0] == "sendFile" for call in self.calls), 1)

    def test_invalid_or_mismatched_release_url_is_rejected(self):
        for url in [
            "https://evil.example/bodyaga1/materialless/releases/tag/1.9.4-beta.2",
            "https://github.com/bodyaga1/materialless/releases/tag/1.9.4-beta.1",
            "https://github.com/bodyaga1/materialless/releases/tag/1.9.4-beta.2?secret=x",
        ]:
            with self.subTest(url=url):
                with self.assertRaises(poster.PosterError):
                    poster.release_links(url, "1.9.4-beta.2", "beta")

    def test_dry_run_uses_real_banner_and_captions_without_credentials(self):
        from PIL import Image, ImageFont

        template = self.root / "banner_base.png"
        Image.new("RGB", (1200, 675), "#211510").save(template)
        font = ImageFont.truetype("DejaVuSans-Bold.ttf", 24).path
        output = io.StringIO()
        real_import = builtins.__import__

        def offline_import(name, *args, **kwargs):
            if name.split(".", 1)[0] in {"requests", "telethon", "cryptg"}:
                self.fail(f"dry-run imported transport {name}")
            return real_import(name, *args, **kwargs)

        with (redirect_stdout(output), redirect_stderr(io.StringIO()) as error,
              patch("builtins.__import__", side_effect=offline_import)):
            result = poster.main(self.args() + [
                "--dry-run", "--base", str(template), "--bold-font", font,
                "--extra-bold-font", font, "--banner", str(self.banner),
            ], env={})
        self.assertEqual(result, 0, error.getvalue())
        with Image.open(self.banner) as image:
            self.assertEqual((image.format, image.size), ("PNG", (1200, 675)))
        self.assertIn("Исправления", output.getvalue())
        self.assertIn(self.digest, output.getvalue())
        self.assertIn("dry-run", output.getvalue().lower())


if __name__ == "__main__":
    unittest.main()
