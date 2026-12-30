"""Publish the already verified GitHub release to Telegram; no release mutations."""
from __future__ import annotations

import argparse
import asyncio
from dataclasses import dataclass
import hashlib
import json
import logging
import os
from pathlib import Path
import re
import sys
import tempfile
import time
from typing import Mapping
from urllib.parse import quote, unquote, urlsplit

HERE = Path(__file__).resolve().parent
REQUIRED_SECRETS = ("TG_BOT_TOKEN", "TG_API_ID", "TG_API_HASH", "TG_CHAT_ID")
MAX_APK_BYTES = 2 * 1024**3
VERSION = re.compile(
    r"v?(?P<base>\d+\.\d+\.\d+)"
    r"(?:(?:\s+v(?P<revision>[1-9]\d*))|(?P<beta>-beta(?:\.\d+)?))?"
)


if __package__:
    from .seasonal_calendar import THEME_TEMPLATES, parse_published_at, resolve_theme
else:
    from seasonal_calendar import THEME_TEMPLATES, parse_published_at, resolve_theme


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


class DeliveryReceipt:
    """Local, exclusive write-ahead delivery receipt. Never assume a lost reply failed."""

    def __init__(self, path: Path, state: dict):
        self.path = path
        self.state = state
        self._closed = False
        self.resume_authorized = False

    @staticmethod
    def _identity(release_id, prepared, settings, run_id, run_attempt):
        if type(release_id) is not int or release_id <= 0:
            raise PosterError("A positive pinned GitHub release ID is required for delivery.")
        if (run_id is None) != (run_attempt is None) or any(
            type(value) is not int or value <= 0 for value in (run_id, run_attempt) if value is not None
        ):
            raise PosterError("Invalid source workflow run identity.")
        return dict(schema=1, release_id=release_id, release_url=prepared.release_url,
                    apk_name=prepared.apk.name, size_bytes=prepared.size_bytes,
                    sha256=prepared.sha256, run_id=run_id, run_attempt=run_attempt,
                    route_sha256=DeliveryReceipt._route(settings.chat_id, settings.topic_id))

    @staticmethod
    def _route(chat_id, topic_id):
        return hashlib.sha256(f"{str(chat_id).casefold()}:{topic_id}".encode()).hexdigest()

    @staticmethod
    def _lock_path(path):
        return path.with_name(path.name + ".active")

    @classmethod
    def _acquire(cls, path):
        try:
            path.parent.mkdir(parents=True, exist_ok=True)
            with cls._lock_path(path).open("x", encoding="utf-8"):
                pass
        except OSError:
            raise PosterError("Delivery receipt is locked or unavailable; do not resend.") from None

    @classmethod
    def create(cls, path, release_id, prepared, settings, *, run_id=None, run_attempt=None):
        path = Path(path)
        state = cls._identity(release_id, prepared, settings, run_id, run_attempt)
        state.update(stage="not_sent", peer_sha256=None, banner_id=None, apk_id=None)
        cls._acquire(path)
        item = cls(path, state)
        try:
            with path.open("x", encoding="utf-8") as file:
                json.dump(state, file, ensure_ascii=True, sort_keys=True)
                file.write("\n")
                file.flush()
                os.fsync(file.fileno())
            cls._sync_parent(path)
        except OSError:
            item.close()
            raise PosterError("Delivery receipt already exists or could not be created; do not resend.") from None
        return item

    @classmethod
    def resume(cls, path, release_id, prepared, settings, *, run_id=None, run_attempt=None,
               confirmed_banner_id=None):
        # A local receipt is not a shared ledger. Require an operator who has
        # checked the actual channel and confirmed the exact banner ID.
        if type(confirmed_banner_id) is not int or confirmed_banner_id <= 0:
            raise PosterError("Manual recovery requires confirmation of the missing APK and exact banner message ID.")
        path = Path(path)
        identity = cls._identity(release_id, prepared, settings, run_id, run_attempt)
        cls._acquire(path)
        item = cls(path, {})
        try:
            if path.is_symlink() or not path.is_file() or path.stat().st_size > 8192:
                raise ValueError("invalid receipt")
            state = json.loads(path.read_text(encoding="utf-8"))
            if type(state) is not dict or set(state) != set(identity) | {
                "stage", "peer_sha256", "banner_id", "apk_id"
            }:
                raise ValueError("invalid receipt")
            if any(type(state[key]) is not type(value) or state[key] != value for key, value in identity.items()):
                raise ValueError("different release")
            if (state["stage"] != "banner_confirmed" or state["apk_id"] is not None
                    or type(state["banner_id"]) is not int or state["banner_id"] != confirmed_banner_id
                    or not isinstance(state["peer_sha256"], str)
                    or not re.fullmatch(r"[a-f0-9]{64}", state["peer_sha256"])):
                raise ValueError("missing unambiguous recovery checkpoint")
            item.state = state
            item.resume_authorized = True
        except (OSError, UnicodeError, ValueError, TypeError):
            item.close()
            raise PosterError("Receipt does not prove a confirmed banner and unattempted APK for this exact release; do not resend.") from None
        return item

    @staticmethod
    def _sync_parent(path):
        # The production runner is Linux. A directory fsync makes the atomic
        # rename durable on that filesystem; no Windows-only dependency.
        if hasattr(os, "O_DIRECTORY"):
            fd = os.open(path.parent, os.O_RDONLY | os.O_DIRECTORY)
            try:
                os.fsync(fd)
            finally:
                os.close(fd)

    def close(self):
        if self._closed:
            return
        self._closed = True
        try:
            self._lock_path(self.path).unlink()
        except OSError:
            # A stale lock is safe: never cause a retry after publication.
            pass

    def _write(self, state):
        if self._closed:
            raise PosterError("Delivery receipt is closed; do not resend.")
        temp_path = None
        try:
            if json.loads(self.path.read_text(encoding="utf-8")) != self.state:
                raise ValueError("receipt changed")
            with tempfile.NamedTemporaryFile(mode="w", encoding="utf-8", dir=self.path.parent,
                                             prefix=self.path.name + ".", delete=False) as file:
                temp_path = Path(file.name)
                json.dump(state, file, ensure_ascii=True, sort_keys=True)
                file.write("\n")
                file.flush()
                os.fsync(file.fileno())
            os.replace(temp_path, self.path)
            self._sync_parent(self.path)
        except (OSError, UnicodeError, ValueError):
            raise PosterError("Could not save delivery checkpoint; inspect the chat before retrying.") from None
        finally:
            if temp_path is not None and temp_path.exists():
                try:
                    temp_path.unlink()
                except OSError:
                    pass
        self.state = state

    def bind_peer(self, canonical, topic_id=None):
        peer = self._route(canonical, topic_id)
        if self.state["peer_sha256"] == peer:
            return
        if self.state["stage"] != "not_sent" or self.state["peer_sha256"] is not None:
            raise PosterError("Delivery destination differs from the original receipt; do not resend.")
        self._write(dict(self.state, peer_sha256=peer))

    def mark(self, stage, *, banner_id=None, apk_id=None):
        expected = {"not_sent": "banner_pending", "banner_pending": "banner_confirmed",
                    "banner_confirmed": "apk_pending", "apk_pending": "complete"}
        if expected.get(self.state["stage"]) != stage or not self.state["peer_sha256"]:
            raise PosterError("Invalid delivery checkpoint transition; do not resend.")
        for message_id, required in ((banner_id, stage == "banner_confirmed"),
                                     (apk_id, stage == "complete")):
            if (required and (type(message_id) is not int or message_id <= 0)) or (not required and message_id is not None):
                raise PosterError("Invalid delivery message ID; do not resend.")
        if stage == "complete" and apk_id == self.state["banner_id"]:
            raise PosterError("Duplicate delivery message ID; do not resend.")
        state = dict(self.state, stage=stage)
        if banner_id is not None:
            state["banner_id"] = banner_id
        if apk_id is not None:
            state["apk_id"] = apk_id
        self._write(state)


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


def _validate_rendered_banner(banner_path: Path, *, expected_size: tuple[int, int] | None = None) -> None:
    from PIL import Image

    with Image.open(banner_path) as image:
        if image.format != "PNG":
            raise PosterError("Banner generator did not produce PNG.")
        width, height = image.size
        if expected_size is not None and image.size != expected_size:
            raise PosterError("Banner generator produced unexpected artwork dimensions.")
        if (not width or not height or width + height > 10000
                or max(width, height) > 20 * min(width, height)):
            raise PosterError("Banner dimensions exceed Telegram sendPhoto limits.")
        image.verify()
    if not 0 < banner_path.stat().st_size <= 10 * 1024**2:
        raise PosterError("Banner exceeds Telegram sendPhoto's 10 MiB size limit.")
    with Image.open(banner_path) as image:
        image.load()


def _render_selected_banner(args, theme: str, base_path: Path, banner_path: Path,
                            generate_banner) -> None:
    """Choose seasonal premium art before the optional ordinary Stable sequence."""
    if args.base is None and theme != "standard":
        from PIL import Image
        try:
            if __package__:
                from .premium_holiday import generate_premium_banner
            else:
                from premium_holiday import generate_premium_banner
            generate_premium_banner(
                args.version, args.channel, banner_path, theme,
                bold_path=args.bold_font, extra_bold_path=args.extra_bold_font,
            )
            _validate_rendered_banner(banner_path, expected_size=(1440, 810))
            return
        except (ImportError, OSError, ValueError, PosterError, Image.DecompressionBombError):
            print("Premium seasonal artwork unavailable; using the original seasonal banner.", file=sys.stderr)

    published_at = getattr(args, "published_at", None)
    if (args.base is None and theme == "standard" and args.channel == "stable"
            and getattr(args, "theme", "auto") == "auto" and published_at is not None):
        try:
            if __package__:
                from .monument_weekly import generate_weekly_banner, key_for_index
                from .weekly_rotation import read_rotation_index
            else:
                from monument_weekly import generate_weekly_banner, key_for_index
                from weekly_rotation import read_rotation_index

            index = read_rotation_index(
                getattr(args, "release_history", None), getattr(args, "release_id", None), published_at
            )
            group, variation = key_for_index(index)
            generate_weekly_banner(
                args.version, args.channel, banner_path, group, variation,
                bold_path=args.bold_font, extra_bold_path=args.extra_bold_font,
                fallback_to_default=False,
            )
            _validate_rendered_banner(banner_path, expected_size=(1440, 810))
            return
        except Exception:
            # Decorative selection must never block a valid release post. Do
            # not print exceptions: they may contain paths or sensitive settings.
            print("Weekly artwork unavailable; using the original standard banner.", file=sys.stderr)

    # Explicit base or standard uses the original renderer, which also serves
    # as the exact previous-artwork fallback for either optional series.
    generate_banner(
        args.version, args.channel, banner_path, base_path=base_path,
        bold_path=args.bold_font, extra_bold_path=args.extra_bold_font,
    )
    _validate_rendered_banner(banner_path)


def prepare_release(args: argparse.Namespace, banner_path: Path) -> PreparedRelease:
    links = release_links(args.release_url, args.version, args.channel)
    theme = resolve_theme(getattr(args, "theme", "auto"), now=getattr(args, "published_at", None))
    base_path = args.base or HERE / THEME_TEMPLATES[theme]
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
            links.issue_url, release_notes=release_notes,
            seasonal=args.base is None and theme in {"new-year", "christmas"},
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
    resolved_banner = banner_path.resolve()
    protected_paths = [*source_paths, getattr(args, "release_history", None), *HERE.glob("banner_*.png")]
    artwork_dirs = (HERE / "weekly_art", HERE / "premium_holiday_art")
    if (any(resolved_banner.is_relative_to(directory.resolve()) for directory in artwork_dirs)
            or any(path is not None and resolved_banner == path.resolve() for path in protected_paths)):
        raise PosterError("Banner output must not overwrite a release input file or bundled artwork.")
    # Report missing resources before Pillow tries to open them. The diagnostic
    # names a file, but cannot include Telegram credentials or request URLs.
    for path in source_paths[3:]:
        if not path.is_file():
            raise PosterError(f"Missing banner asset: {path.name}")
    try:
        _render_selected_banner(args, theme, base_path, banner_path, generate_banner)
    except (OSError, ValueError, TypeError):
        raise PosterError("Could not render a valid PNG banner; check the template and fonts.") from None
    return PreparedRelease(args.apk, banner_path, size, digest, photo, document,
                           links.release_url, links.source_url)


def _bot_call(http, settings: TelegramSettings, method: str, data: dict,
              *, files: dict | None = None) -> dict:
    # Only for read-only preflight calls. A send result may have been lost
    # after Telegram accepted it; never automatically repeat a mutation.
    read_only = method in {"getChat", "getMe", "getChatMember"}
    attempts = 3 if read_only else 1
    from requests.exceptions import ConnectionError as RequestConnectionError, SSLError, Timeout

    for attempt in range(attempts):
        status, delay = None, 2 ** attempt
        retry = False
        try:
            response = http.post(
                f"https://api.telegram.org/bot{settings.token}/{method}",
                data=data, files=files, timeout=(15, 120 if files else 30),
                allow_redirects=False,
            )
            status = getattr(response, "status_code", None)
            if type(status) is not int or not 100 <= status <= 599:
                status = None
            try:
                payload = response.json()
            except Exception:
                payload = None
            if ((status is None or 200 <= status < 300) and
                    type(payload) is dict and payload.get("ok") is False
                    and type(payload.get("error_code")) is int
                    and 400 <= payload["error_code"] <= 599):
                status = payload["error_code"]
            if (status is None or 200 <= status < 300) and type(payload) is dict:
                result = payload.get("result")
                if payload.get("ok") is True and type(result) is dict:
                    response.raise_for_status()
                    return result
            retry = status in (408, 429, 500, 502, 503, 504)
            if status == 429:
                params = payload.get("parameters") if type(payload) is dict else None
                retry_after = params.get("retry_after") if type(params) is dict else None
                # Respect Telegram's specified flood wait, within a bounded
                # total run. Never retry early when it asks for a long wait.
                retry = type(retry_after) is int and 0 <= retry_after <= 20
                if retry:
                    delay = max(delay, retry_after)
        except SSLError:
            retry = False
        except (RequestConnectionError, Timeout):
            retry = True
        except Exception:
            retry = False
        if read_only and retry and attempt + 1 < attempts:
            time.sleep(delay)
            continue
        if method == "sendPhoto":
            raise PosterError(
                "Telegram banner send failed or its response was not confirmed. "
                "APK was NOT posted; inspect the chat manually before retrying."
            ) from None
        reason = f"HTTP/API {status}" if status is not None and status >= 400 else "transport/response error"
        raise PosterError(
            f"Telegram {method} failed ({reason}); no new posts were sent. "
            "Verify bot credentials, destination and channel permissions."
        ) from None
    raise AssertionError("unreachable")


def _bot_chat(http, settings: TelegramSettings) -> dict:
    chat = _bot_call(http, settings, "getChat", {"chat_id": settings.chat_id})
    canonical = chat.get("id")
    if (type(canonical) is not int or canonical >= 0
            or chat.get("type") not in {"channel", "supergroup"}):
        raise PosterError("Telegram destination must be a channel or supergroup.")
    if isinstance(settings.chat_id, int) and settings.chat_id != canonical:
        raise PosterError("Bot API returned a different chat ID than requested.")
    if isinstance(settings.chat_id, str):
        username = chat.get("username")
        if not isinstance(username, str) or ("@" + username).casefold() != settings.chat_id.casefold():
            raise PosterError("Bot API returned a different channel username than requested.")
    if settings.topic_id is not None and chat.get("is_forum") is not True:
        raise PosterError("A topic ID was configured but the Telegram destination is not a forum.")
    if chat["type"] == "channel":
        bot = _bot_call(http, settings, "getMe", {})
        bot_id = bot.get("id")
        if type(bot_id) is not int or bot_id <= 0 or bot.get("is_bot") is not True:
            raise PosterError("Telegram getMe did not identify a bot; no posts were sent.")
        member = _bot_call(http, settings, "getChatMember", {"chat_id": canonical, "user_id": bot_id})
        if not (member.get("status") == "creator" or
                (member.get("status") == "administrator" and member.get("can_post_messages") is True)):
            raise PosterError("Telegram bot cannot post in the channel; no posts were sent.")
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
                        http, client, get_peer_id, receipt: DeliveryReceipt | None = None) -> tuple[int, int]:
    """Resolve both transports and upload first; send a banner then a silent APK."""
    try:
        if receipt is not None and (
            receipt.state["stage"] not in {"not_sent", "banner_confirmed"}
            or (receipt.state["stage"] == "banner_confirmed" and not receipt.resume_authorized)
        ):
            raise PosterError("Receipt does not permit delivery; inspect the chat before retrying.")
        chat = _bot_chat(http, settings)
        if receipt is not None:
            receipt.bind_peer(chat["id"], settings.topic_id)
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

        if receipt is not None and receipt.state["stage"] == "banner_confirmed":
            # Never repeat a confirmed banner. The trusted receipt proves the
            # APK send was not started; preflight also confirmed the same peer.
            photo_id = receipt.state["banner_id"]
        else:
            try:
                with prepared.banner.open("rb") as photo:
                    if receipt is not None:
                        receipt.mark("banner_pending")
                    response = _bot_call(
                        http, settings, "sendPhoto", data,
                        files={"photo": (prepared.banner.name, photo, "image/png")},
                    )
            except OSError:
                raise PosterError("Could not read the generated banner; no banner or APK was posted.") from None
            photo_id = response.get("message_id")
            result_chat = response.get("chat")
            if (type(photo_id) is not int or photo_id <= 0 or type(result_chat) is not dict
                    or type(result_chat.get("id")) is not int or result_chat["id"] != chat["id"]):
                raise PosterError(
                    "Telegram banner result did not confirm both the message ID and destination. "
                    "APK was NOT posted; inspect the chat manually before retrying."
                )
            print(f"Telegram banner confirmed: message_id={photo_id}.", flush=True)
            if receipt is not None:
                receipt.mark("banner_confirmed", banner_id=photo_id)
        if receipt is not None:
            receipt.mark("apk_pending")
        try:
            message = await client.send_file(peer, uploaded, **document_options)
            document_id = getattr(message, "id", None)
            result_peer_id = get_peer_id(getattr(message, "peer_id", None))
            if (type(document_id) is not int or document_id <= 0 or document_id == photo_id
                    or type(result_peer_id) is not int or result_peer_id != chat["id"]):
                raise ValueError("unconfirmed document message ID or destination")
        except Exception:
            raise PosterError(
                f"Telegram banner was posted (message ID {photo_id}), but the APK post failed "
                "or its response was not confirmed. Inspect the chat manually; do not resend the banner."
            ) from None
        print(f"Telegram APK confirmed: message_id={document_id}.", flush=True)
        if receipt is not None:
            receipt.mark("complete", apk_id=document_id)
        return photo_id, document_id
    finally:
        try:
            await client.disconnect()
        except Exception:
            # A cleanup error must not trigger resending messages already sent.
            pass


async def _publish_live(settings: TelegramSettings, prepared: PreparedRelease,
                        receipt: DeliveryReceipt) -> tuple[int, int]:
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
                                       get_peer_id=utils.get_peer_id, receipt=receipt)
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
    command.add_argument("--theme", choices=("auto", *THEME_TEMPLATES), default="auto",
                         help="Use calendar-priority seasonal or ordered weekly artwork, or select a template")
    command.add_argument("--published-at", type=parse_published_at,
                         help="Verified GitHub publication timestamp (ISO 8601 with timezone; required for live CI)")
    command.add_argument("--release-history", type=Path,
                         help="Optional verified projected GitHub release history JSON for ordered artwork")
    command.add_argument("--base", type=Path, help="Override the selected banner template")
    command.add_argument("--bold-font", type=Path, help="Override the Bold font")
    command.add_argument("--extra-bold-font", type=Path, help="Override the ExtraBold font")
    command.add_argument("--min-android", default="7.0")
    command.add_argument("--abis", default="arm64-v8a,x86_64")
    command.add_argument("--dry-run", action="store_true", help="Render and print captions without Telegram")
    command.add_argument("--release-id", type=int, help="Pinned GitHub release ID (required for live Stable)")
    command.add_argument("--receipt", type=Path, help="Exclusive local delivery receipt (required for live Stable)")
    command.add_argument("--resume-confirmed-banner", action="store_true",
                         help="Resume ONLY from a trusted banner_confirmed receipt; never resend banner")
    command.add_argument("--receipt-run-id", type=int, help="Original workflow run ID for a trusted resume")
    command.add_argument("--receipt-run-attempt", type=int, help="Original workflow attempt for a trusted resume")
    command.add_argument("--confirm-missing-apk-after-banner", type=int,
                         help="Manual operator confirmation: APK absent in the live channel after this exact banner ID")
    return command


def main(argv: list[str] | None = None, *, env: Mapping[str, str] | None = None) -> int:
    args = parser().parse_args(argv)
    env = os.environ if env is None else env
    try:
        settings = None
        if args.resume_confirmed_banner:
            if env.get("GITHUB_ACTIONS", "").lower() == "true" and not args.dry_run:
                raise PosterError("Live recovery is manual-only; never use a copied receipt from another CI runner.")
            if not args.dry_run and (
                type(args.confirm_missing_apk_after_banner) is not int or args.confirm_missing_apk_after_banner <= 0
            ):
                raise PosterError("Inspect the live channel, then confirm the missing APK after the exact banner ID.")
        elif args.confirm_missing_apk_after_banner is not None:
            raise PosterError("Missing APK confirmation is only valid for a manual recovery.")
        if not args.dry_run:
            if "[skip telegram]" in env.get("COMMIT_MESSAGE", "").lower():
                print("Telegram delivery skipped by commit request.")
                return 0
            if args.channel != "stable":
                print("Telegram delivery skipped: enabled only for Stable releases.")
                return 0
            settings = telegram_settings(env, args.channel)
            if settings is None:
                if args.resume_confirmed_banner:
                    raise PosterError("Cannot resume delivery without configured Telegram credentials.")
                print("Telegram delivery skipped: required secrets are not configured.")
                return 0
        if (not args.dry_run and env.get("GITHUB_ACTIONS", "").lower() == "true"
                and args.published_at is None):
            raise PosterError("Live GitHub Actions delivery requires verified --published-at.")
        if args.banner is not None and args.receipt is not None:
            same = args.banner.resolve() == args.receipt.resolve()
            if not same:
                try:
                    same = args.banner.samefile(args.receipt)
                except OSError:
                    pass
            if same:
                raise PosterError("Banner output must not overwrite the delivery receipt.")
        with tempfile.TemporaryDirectory(prefix="materialless-release-poster-") as directory:
            prepared = prepare_release(args, args.banner or Path(directory) / "banner.png")
            if args.dry_run:
                print("Dry-run: no Telegram requests made.")
                print("\nPhoto caption:\n" + prepared.photo_caption)
                print("\nAPK caption:\n" + prepared.apk_caption)
            else:
                assert settings is not None
                if args.receipt is None or args.release_id is None:
                    raise PosterError("Live Stable delivery requires --release-id and --receipt.")
                if any(args.receipt.resolve() == source.resolve() for source in
                       (prepared.apk, prepared.banner, args.revisions, args.release_notes,
                        args.base, args.bold_font, args.extra_bold_font, args.release_history) if source is not None):
                    raise PosterError("Delivery receipt must not overwrite publication input files.")
                if args.resume_confirmed_banner:
                    if not args.receipt_run_id or not args.receipt_run_attempt:
                        raise PosterError("Resume requires the original trusted workflow run ID and attempt.")
                    receipt = DeliveryReceipt.resume(
                        args.receipt, args.release_id, prepared, settings,
                        run_id=args.receipt_run_id, run_attempt=args.receipt_run_attempt,
                        confirmed_banner_id=args.confirm_missing_apk_after_banner,
                    )
                    print("Manual recovery: use only the sole controlled receipt; copies do not share a lock. "
                          "If delivery is uncertain, stop rather than repeat.", file=sys.stderr)
                else:
                    if args.receipt_run_id is not None or args.receipt_run_attempt is not None:
                        raise PosterError("Original workflow run inputs are only valid for a resume.")
                    try:
                        run_id = int(env["GITHUB_RUN_ID"]) if env.get("GITHUB_RUN_ID") else None
                        run_attempt = int(env["GITHUB_RUN_ATTEMPT"]) if env.get("GITHUB_RUN_ATTEMPT") else None
                        if env.get("GITHUB_ACTIONS") == "true" and (run_id is None or run_attempt is None):
                            raise ValueError("missing workflow identity")
                    except ValueError:
                        raise PosterError("Invalid workflow run identity.") from None
                    receipt = DeliveryReceipt.create(args.receipt, args.release_id, prepared, settings,
                                                     run_id=run_id, run_attempt=run_attempt)
                try:
                    banner_id, document_id = asyncio.run(_publish_live(settings, prepared, receipt))
                    print(f"Telegram release published: banner={banner_id}, APK={document_id}.")
                finally:
                    receipt.close()
        return 0
    except PosterError as error:
        print(f"Release poster: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())

