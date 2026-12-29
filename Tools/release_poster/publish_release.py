"""Publish the already verified GitHub release to Telegram; no release mutations."""
from __future__ import annotations

import argparse
import asyncio
from dataclasses import dataclass
from datetime import datetime, timezone
import hashlib
import json
import logging
import os
from pathlib import Path
import re
import sys
import tempfile
from typing import Mapping
from urllib.parse import quote, unquote, urlsplit

HERE = Path(__file__).resolve().parent
REQUIRED_SECRETS = ("TG_BOT_TOKEN", "TG_API_ID", "TG_API_HASH", "TG_CHAT_ID")
MAX_APK_BYTES = 2 * 1024**3
VERSION = re.compile(
    r"v?(?P<base>\d+\.\d+\.\d+)"
    r"(?:(?:\s+v(?P<revision>[1-9]\d*))|(?P<beta>-beta(?:\.\d+)?))?"
)


NEW_YEAR_START = datetime(2026, 12, 29, tzinfo=timezone.utc)
NEW_YEAR_END = datetime(2027, 1, 8, tzinfo=timezone.utc)


def resolve_theme(theme: str, *, now: datetime | None = None) -> str:
    """Seasonal release artwork and caption accent share one UTC decision."""
    if theme in {"standard", "new-year"}:
        return theme
    if theme != "auto":
        raise ValueError("Unknown banner theme")
    now = datetime.now(timezone.utc) if now is None else now
    if now.tzinfo is None:
        raise ValueError("The season comparison requires a timezone")
    return "new-year" if NEW_YEAR_START <= now < NEW_YEAR_END else "standard"


class PosterError(Exception):
    """An actionable error whose text never includes credentials or HTTP URLs."""


@dataclass(frozen=True, repr=False)
class TelegramSettings:
    token: str
    api_id: int
    api_hash: str
    chat_id: int | str
    topic_id: int | None


@dataclass(frozen=True)
class PreparedRelease:
    apk: Path
    banner: Path
    size_bytes: int
    sha256: str
    photo_caption: str
    apk_caption: str
    release_url: str
    source_url: str


@dataclass(frozen=True)
class ReleaseLinks:
    release_url: str
    source_url: str
    revisions_url: str
    issue_url: str


def _chat_id(value: str) -> int | str:
    if re.fullmatch(r"-100\d+", value):
        return int(value)
    if re.fullmatch(r"@[A-Za-z0-9_]{1,32}", value):
        return value
    raise PosterError("Telegram chat ID must be a -100… channel ID or @username.")


def _topic_id(value: str) -> int | None:
    if not value:
        return None
    if not re.fullmatch(r"[1-9]\d*", value) or int(value) >= 2**31:
        raise PosterError("Telegram topic ID must be a positive message ID.")
    return int(value)


def telegram_settings(env: Mapping[str, str], channel: str) -> TelegramSettings | None:
    """Choose one route, not one chat for the banner and another for the APK."""
    if channel not in {"stable", "beta"}:
        raise PosterError("Unknown release channel.")
    if any(not env.get(key, "").strip() for key in REQUIRED_SECRETS):
        return None
    stable_chat = _chat_id(env["TG_CHAT_ID"].strip())
    chat = stable_chat
    topic = env.get("TG_TOPIC_ID", "").strip()
    if channel == "beta":
        beta_chat = env.get("TG_BETA_CHAT_ID", "").strip()
        if beta_chat:
            chat = _chat_id(beta_chat)
        beta_topic = env.get("TG_BETA_TOPIC_ID", "").strip()
        # A topic ID belongs to one chat. Never copy a Stable topic to another
        # destination merely because the Beta topic secret was omitted.
        same_route = str(chat).casefold() == str(stable_chat).casefold()
        topic = beta_topic or (topic if same_route else "")
    api_id = env["TG_API_ID"].strip()
    if not api_id.isdecimal() or not (0 < int(api_id) < 2**31):
        raise PosterError("TG_API_ID must be a positive Telegram application ID.")
    return TelegramSettings(
        env["TG_BOT_TOKEN"].strip(),
        int(api_id),
        env["TG_API_HASH"].strip(),
        chat,
        _topic_id(topic),
    )


def release_links(url: str, version: str, channel: str) -> ReleaseLinks:
    """Derive links only from a genuine GitHub release URL for this release."""
    match = VERSION.fullmatch(version.strip())
    if not match or channel not in {"stable", "beta"}:
        raise PosterError("Invalid version or release channel.")
    if (channel == "stable" and match["beta"]) or (channel == "beta" and match["revision"]):
        raise PosterError("Release version and channel do not match.")
    try:
        parts = urlsplit(url)
    except ValueError:
        raise PosterError("Expected an HTTPS github.com release URL.") from None
    path = re.fullmatch(
        r"/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)/releases/tag/([^/]+)", parts.path
    )
    if parts.scheme != "https" or parts.netloc != "github.com" or not path or parts.query or parts.fragment:
        raise PosterError("Expected an HTTPS github.com release URL.")
    owner, repository, encoded_tag = path.groups()
    if owner in {".", ".."} or repository in {".", ".."}:
        raise PosterError("Invalid GitHub repository URL.")
    tag = unquote(encoded_tag)
    base = match["base"]
    if channel == "beta":
        suffix = match["beta"] or "-beta"
        expected = {base + suffix, "v" + base + suffix}
    else:
        expected = {"v" + base, base}
        if match["revision"]:
            expected.add(f"{base}-v{match['revision']}")
    if tag not in expected:
        raise PosterError("GitHub release tag does not match the requested version and channel.")
    source = f"https://github.com/{owner}/{repository}"
    segment = quote(tag, safe="")
    return ReleaseLinks(
        f"{source}/releases/tag/{segment}",
        source,
        f"{source}/releases/download/{segment}/revisions-ru.md",
        f"{source}/issues/new",
    )


def _read_markdown(path: Path, label: str) -> str:
    if path.is_symlink() or not path.is_file():
        raise PosterError(f"Missing regular {label} file: {path.name}")
    try:
        return path.read_text(encoding="utf-8-sig")
    except (OSError, UnicodeError):
        raise PosterError(f"Could not read UTF-8 {label} file.") from None


def verify_apk(apk: Path, expected_digest: str) -> tuple[int, str]:
    if not re.fullmatch(r"[0-9a-fA-F]{64}", expected_digest):
        raise PosterError("Expected a complete verified SHA-256 digest (64 hex characters).")
    if apk.suffix.lower() != ".apk" or apk.is_symlink() or not apk.is_file():
        raise PosterError("Expected a regular APK file.")
    try:
        stat = apk.stat()
        if not (0 < stat.st_size <= MAX_APK_BYTES):
            raise PosterError("APK must be nonempty and no larger than Telegram's 2 GiB limit.")
        digest = hashlib.sha256()
        size = 0
        with apk.open("rb") as file:
            opened = os.fstat(file.fileno())
            for chunk in iter(lambda: file.read(1024 * 1024), b""):
                digest.update(chunk)
                size += len(chunk)
            finished = os.fstat(file.fileno())
        final = apk.stat()
    except OSError:
        raise PosterError("Could not read the verified APK.") from None
    actual = digest.hexdigest()
    fingerprint = lambda info: (info.st_dev, info.st_ino, info.st_size, info.st_mtime_ns)
    if size != stat.st_size or any(
        fingerprint(info) != fingerprint(stat) for info in (opened, finished, final)
    ):
        raise PosterError("APK changed while verifying SHA-256.")
    if actual != expected_digest.lower():
        raise PosterError("APK SHA-256 does not match the previously verified release asset.")
    return size, actual


def prepare_release(args: argparse.Namespace, banner_path: Path) -> PreparedRelease:
    links = release_links(args.release_url, args.version, args.channel)
    theme = resolve_theme(getattr(args, "theme", "auto"))
    base_path = args.base or HERE / ("banner_new_year.png" if theme == "new-year" else "banner_base.png")
    size, digest = verify_apk(args.apk, args.sha256)
    revisions = _read_markdown(args.revisions, "Russian revision notes")
    release_notes = (
        _read_markdown(args.release_notes, "published release notes") if args.release_notes else ""
    )
    abis = [item.strip() for item in args.abis.split(",")]
    if not abis or any(not re.fullmatch(r"[A-Za-z0-9_.-]+", abi) for abi in abis):
        raise PosterError("Expected a comma-separated Android ABI list.")
    if len(set(abis)) != len(abis):
        raise PosterError("Android ABI list must not contain duplicates.")
    if not re.fullmatch(r"\d+(?:\.\d+){1,2}", args.min_android):
        raise PosterError("Expected minimum Android version, for example 7.0.")
    try:
        if __package__:
            from .captions import build_apk_caption, build_photo_caption, validate_caption
            from .generate_banner import generate_banner
        else:
            from captions import build_apk_caption, build_photo_caption, validate_caption
            from generate_banner import generate_banner

        photo = build_photo_caption(
            args.version, args.channel, revisions, links.release_url, links.revisions_url,
            links.issue_url, release_notes=release_notes, seasonal=theme == "new-year",
        )
        document = build_apk_caption(
            args.version, args.channel, args.apk.name, size, digest, args.min_android, abis
        )
        validate_caption(photo)
        validate_caption(document)
    except ImportError:
        raise PosterError("Release poster code or Pillow dependency is missing.") from None
    except (ValueError, TypeError):
        raise PosterError("Release captions are invalid or exceed Telegram's caption limit.") from None
    source_paths = [
        args.apk, args.revisions, args.release_notes,
        base_path,
        args.bold_font or HERE / "PlusJakartaSans-Bold.ttf",
        args.extra_bold_font or HERE / "PlusJakartaSans-ExtraBold.ttf",
    ]
    if any(path is not None and banner_path.resolve() == path.resolve() for path in source_paths):
        raise PosterError("Banner output must not overwrite a release input file.")
    # Report missing resources before Pillow tries to open them. The diagnostic
    # names a file, but cannot include Telegram credentials or request URLs.
    for path in source_paths[3:]:
        if not path.is_file():
            raise PosterError(f"Missing banner asset: {path.name}")
    try:
        generate_banner(
            args.version, args.channel, banner_path, base_path=base_path,
            bold_path=args.bold_font, extra_bold_path=args.extra_bold_font,
        )
        from PIL import Image
        with Image.open(banner_path) as image:
            if image.format != "PNG":
                raise PosterError("Banner generator did not produce PNG.")
            width, height = image.size
            if (not width or not height or width + height > 10000
                    or max(width, height) > 20 * min(width, height)):
                raise PosterError("Banner dimensions exceed Telegram sendPhoto limits.")
            image.verify()
        if not 0 < banner_path.stat().st_size <= 10 * 1024**2:
            raise PosterError("Banner exceeds Telegram sendPhoto's 10 MiB size limit.")
    except (OSError, ValueError, TypeError):
        raise PosterError("Could not render a valid PNG banner; check the template and fonts.") from None
    return PreparedRelease(args.apk, banner_path, size, digest, photo, document,
                           links.release_url, links.source_url)


def _bot_call(http, settings: TelegramSettings, method: str, data: dict,
              *, files: dict | None = None) -> dict:
    try:
        # requests defaults to zero HTTP retries. Never retry sendPhoto: a
        # timeout may mean Telegram accepted it but the response was lost.
        response = http.post(
            f"https://api.telegram.org/bot{settings.token}/{method}",
            data=data, files=files, timeout=(15, 120 if files else 30),
            allow_redirects=False,
        )
        response.raise_for_status()
        payload = response.json()
        if type(payload) is not dict or payload.get("ok") is not True:
            raise ValueError("unsuccessful Bot API response")
        result = payload.get("result")
        if type(result) is not dict:
            raise ValueError("invalid Bot API response")
        return result
    except Exception:
        # Requests exception messages can contain the complete bot-token URL.
        if method == "sendPhoto":
            raise PosterError(
                "Telegram banner send failed or its response was not confirmed. "
                "APK was NOT posted; inspect the chat manually before retrying."
            ) from None
        raise PosterError(
            "Telegram getChat failed. Verify the destination and the bot's channel membership."
        ) from None


def _bot_chat(http, settings: TelegramSettings) -> dict:
    chat = _bot_call(http, settings, "getChat", {"chat_id": settings.chat_id})
    canonical = chat.get("id")
    if (type(canonical) is not int or canonical >= 0
            or chat.get("type") not in {"channel", "supergroup"}):
        raise PosterError("Telegram destination must be a channel or supergroup.")
    if isinstance(settings.chat_id, int) and settings.chat_id != canonical:
        raise PosterError("Bot API returned a different chat ID than requested.")
    if settings.topic_id is not None and chat.get("is_forum") is not True:
        raise PosterError("A topic ID was configured but the Telegram destination is not a forum.")
    return chat


async def _mtproto_peer(client, chat: dict, get_peer_id):
    canonical = chat["id"]
    # Telethon resolves a numeric channel for an authorized bot via
    # channels.getChannels when the access hash is zero and the bot belongs.
    # Fall back to the public username returned by getChat when available.
    try:
        peer = await client.get_input_entity(canonical)
    except Exception:
        username = chat.get("username")
        if not isinstance(username, str) or not re.fullmatch(r"[A-Za-z0-9_]{1,32}", username):
            raise PosterError(
                "MTProto cannot resolve the private channel ID. Ensure the bot is an "
                "administrator/member of the channel and check TG_CHAT_ID/TG_BETA_CHAT_ID."
            ) from None
        try:
            peer = await client.get_input_entity("@" + username)
        except Exception:
            raise PosterError("MTProto cannot resolve the Telegram channel; check bot membership.") from None
    try:
        if get_peer_id(peer) != canonical:
            raise ValueError("peer mismatch")
    except Exception:
        raise PosterError("Bot API and MTProto resolved different Telegram destinations.") from None
    return peer


async def publish_posts(settings: TelegramSettings, prepared: PreparedRelease, *,
                        http, client, get_peer_id) -> tuple[int, int]:
    """Resolve both transports and upload first; send a banner then a silent APK."""
    chat = _bot_chat(http, settings)
    try:
        try:
            await client.start(bot_token=settings.token)
        except Exception:
            raise PosterError("Telegram MTProto bot authentication failed; no posts were sent.") from None
        peer = await _mtproto_peer(client, chat, get_peer_id)
        # Bind the actual path at the last possible moment to the same digest
        # used in the caption, and check again after transferring its bytes.
        # Neither the banner nor APK post may be sent if local bytes changed.
        verify_apk(prepared.apk, prepared.sha256)
        try:
            uploaded = await client.upload_file(
                str(prepared.apk), file_size=prepared.size_bytes, file_name=prepared.apk.name
            )
            if uploaded is None:
                raise ValueError("missing upload handle")
        except Exception:
            raise PosterError("Telegram APK upload failed; no posts were sent.") from None

        verify_apk(prepared.apk, prepared.sha256)

        markup = {
            "inline_keyboard": [[
                {"text": "GitHub Release", "url": prepared.release_url},
                {"text": "Исходный код", "url": prepared.source_url},
            ]]
        }
        data = {
            "chat_id": chat["id"], "caption": prepared.photo_caption,
            "parse_mode": "HTML", "disable_notification": "false",
            "reply_markup": json.dumps(markup, ensure_ascii=False),
        }
        document_options = {
            "caption": prepared.apk_caption, "parse_mode": "html",
            "silent": True, "force_document": True,
            "mime_type": "application/vnd.android.package-archive",
        }
        if settings.topic_id is not None:
            data["message_thread_id"] = settings.topic_id
            document_options["reply_to"] = settings.topic_id

        try:
            with prepared.banner.open("rb") as photo:
                response = _bot_call(
                    http, settings, "sendPhoto", data,
                    files={"photo": (prepared.banner.name, photo, "image/png")},
                )
        except OSError:
            raise PosterError("Could not read the generated banner; no banner or APK was posted.") from None
        photo_id = response.get("message_id")
        if type(photo_id) is not int or photo_id <= 0:
            raise PosterError(
                "Telegram banner result had no confirmed message ID. "
                "APK was NOT posted; inspect the chat manually before retrying."
            )

        try:
            message = await client.send_file(peer, uploaded, **document_options)
            document_id = getattr(message, "id", None)
            if type(document_id) is not int or document_id <= 0:
                raise ValueError("missing document message ID")
        except Exception:
            raise PosterError(
                f"Telegram banner was posted (message ID {photo_id}), but the APK post failed "
                "or its response was not confirmed. Inspect the chat manually; do not resend the banner."
            ) from None
        return photo_id, document_id
    finally:
        try:
            await client.disconnect()
        except Exception:
            # A cleanup error must not trigger resending messages already sent.
            pass


async def _publish_live(settings: TelegramSettings, prepared: PreparedRelease) -> tuple[int, int]:
    # Lazy imports mean --dry-run and intentionally skipped builds never load
    # a transport, start an account session, or make Telegram requests.
    try:
        import cryptg  # Ensure the requested fast encryption backend is available.
        import requests
        from telethon import TelegramClient, utils
        from telethon.sessions import MemorySession
    except ImportError:
        raise PosterError("Install the pinned Telegram dependencies from requirements.txt.") from None
    previous_logging = logging.root.manager.disable
    logging.disable(logging.CRITICAL)
    try:
        with requests.Session() as http:
            client = TelegramClient(
                MemorySession(), settings.api_id, settings.api_hash,
                request_retries=0, flood_sleep_threshold=0, connection_retries=1,
            )
            return await publish_posts(settings, prepared, http=http, client=client,
                                       get_peer_id=utils.get_peer_id)
    except PosterError:
        raise
    except Exception:
        raise PosterError("Telegram transport failed; inspect the channel before retrying.") from None
    finally:
        logging.disable(previous_logging)


def parser() -> argparse.ArgumentParser:
    command = argparse.ArgumentParser(description=__doc__)
    command.add_argument("--apk", required=True, type=Path)
    command.add_argument("--version", required=True)
    command.add_argument("--channel", choices=("stable", "beta"), required=True)
    command.add_argument("--release-url", required=True)
    command.add_argument("--revisions", required=True, type=Path)
    command.add_argument("--sha256", required=True)
    command.add_argument("--release-notes", type=Path)
    command.add_argument("--banner", type=Path, help="PNG output (otherwise a temporary file)")
    command.add_argument("--theme", choices=("auto", "standard", "new-year"), default="auto",
                         help="Use the UTC seasonal artwork automatically or select a template")
    command.add_argument("--base", type=Path, help="Override the selected banner template")
    command.add_argument("--bold-font", type=Path, help="Override the Bold font")
    command.add_argument("--extra-bold-font", type=Path, help="Override the ExtraBold font")
    command.add_argument("--min-android", default="7.0")
    command.add_argument("--abis", default="arm64-v8a,x86_64")
    command.add_argument("--dry-run", action="store_true", help="Render and print captions without Telegram")
    return command


def main(argv: list[str] | None = None, *, env: Mapping[str, str] | None = None) -> int:
    args = parser().parse_args(argv)
    env = os.environ if env is None else env
    try:
        settings = None
        if not args.dry_run:
            if "[skip telegram]" in env.get("COMMIT_MESSAGE", "").lower():
                print("Telegram delivery skipped by commit request.")
                return 0
            settings = telegram_settings(env, args.channel)
            if settings is None:
                print("Telegram delivery skipped: required secrets are not configured.")
                return 0
        with tempfile.TemporaryDirectory(prefix="materialless-release-poster-") as directory:
            prepared = prepare_release(args, args.banner or Path(directory) / "banner.png")
            if args.dry_run:
                print("Dry-run: no Telegram requests made.")
                print("\nPhoto caption:\n" + prepared.photo_caption)
                print("\nAPK caption:\n" + prepared.apk_caption)
            else:
                assert settings is not None
                banner_id, document_id = asyncio.run(_publish_live(settings, prepared))
                print(f"Telegram release published: banner={banner_id}, APK={document_id}.")
        return 0
    except PosterError as error:
        print(f"Release poster: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())

