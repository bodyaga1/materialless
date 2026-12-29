"""Compose deterministic, bounded Telegram HTML from materialless release notes."""

import html
import re
from collections.abc import Iterable
from html.parser import HTMLParser
from urllib.parse import urlsplit


CAPTION_LIMIT = 1024
TRUNCATION_NOTICE = "• <i>…полный список изменений на GitHub</i>"
MISSING_NOTES = "Список изменений для этой версии не найден. Подробности на GitHub."
_VERSION = re.compile(r"v?(\d+\.\d+\.\d+)(?:(-beta(?:\.\d+)?)|( v\d+))?", re.I)
_HEADING = re.compile(r"^##\s+(.+?)\s*$")
_COMMENT = re.compile(r"^\s*<!--.*-->\s*$")
_ENTITIES = re.compile(r"&(?!amp;|lt;|gt;|quot;|#(?:[0-9]+|[xX][0-9a-fA-F]+);)")
_RAW_TAG = re.compile(r'</?(?:b|i|code|a|blockquote)>|<blockquote expandable>|<a href="[^"<>]+">')


def _version_label(version: str) -> str:
    """Canonical heading label: preserve the revision/beta suffix, strip only v."""
    match = _VERSION.fullmatch(version.strip())
    if not match:
        raise ValueError("Invalid materialless version label")
    return match[1] + (match[2] or "").lower() + (match[3] or "").lower()


def _channel(channel: str) -> str:
    result = channel.strip().lower()
    if result not in ("stable", "beta"):
        raise ValueError("Expected stable or beta")
    return result


def _heading_label(version: str, channel: str) -> str:
    result = _version_label(version)
    if channel == "beta":
        if " v" in result:
            raise ValueError("A stable revision cannot be published as beta")
        # A manually supplied beta version without number must not borrow a
        # numerically equal stable changelog.
        return result if "-beta" in result else result + "-beta"
    if "-beta" in result:
        raise ValueError("A beta version cannot be published as stable")
    return result


def _title(version: str, channel: str) -> str:
    _heading_label(version, channel)  # Reject inconsistent version/channel pairs.
    return f"<b>materialless v{_version_label(version)}</b> · <code>{channel.title()}</code>"


def _safe_url(url: str) -> bool:
    if not url or re.search(r'[\s\x00-\x1f\x7f<>"\\]', url):
        return False
    try:
        parts = urlsplit(url)
        return parts.scheme.lower() in ("http", "https") and bool(parts.hostname)
    except ValueError:
        return False


def _anchor(label: str, url: str) -> str:
    if not _safe_url(url):
        raise ValueError("Expected an absolute HTTP(S) link")
    return f'<a href="{html.escape(url, quote=True)}">{label}</a>'


def _exact_section(markdown: str, label: str) -> str:
    """Select only the exact level-two version heading; never match prefixes."""
    matches = []
    active = None
    for raw in markdown.lstrip("\ufeff").splitlines():
        heading = _HEADING.fullmatch(raw.strip())
        if heading:
            if active is not None:
                matches.append("\n".join(active).strip())
            try:
                current = _version_label(heading[1])
            except ValueError:
                current = None
            active = [] if current == label else None
        elif active is not None:
            active.append(raw)
    if active is not None:
        matches.append("\n".join(active).strip())
    if len(matches) > 1:
        raise ValueError("Duplicate exact version headings in release notes")
    return matches[0] if matches else ""


def _russian_beta_notes(markdown: str, label: str) -> str:
    """Fallback to the Russian half of an exact published Beta release body.

    revision_notes.py normally emits stable numbered source revisions only.
    release_notes.py produces the exact Beta title and wraps the English half
    in <details>/<summary>; no unrelated source revision is used as fallback.
    """
    # Cut the English block before searching headings, not after: translated
    # details may contain their own headings. This is the generator's delimiter.
    pieces = re.split(r"(?im)^\s*<details>\s*\n\s*<summary>English</summary>\s*$", markdown, maxsplit=1)
    return _exact_section(pieces[0], label)


def _read_link(text: str, start: int):
    """Read an inline markdown link with balanced URL parentheses."""
    close = text.find("](", start + 1)
    if close == -1 or close == start + 1:
        return None
    label = text[start + 1:close]
    if "[" in label or "]" in label:
        return None
    depth, end = 1, close + 2
    while end < len(text):
        char = text[end]
        if char == "(":
            depth += 1
        elif char == ")":
            depth -= 1
            if depth == 0:
                return end + 1, label, text[close + 2:end]
        end += 1
    return None


def _wrap_bold(rendered: str) -> str:
    # Telegram code entities cannot overlap bold. Split the bold span around
    # code while retaining both formatting styles for the surrounding text.
    parts = re.split(r"(<code>.*?</code>)", rendered)
    return "".join(part if part.startswith("<code>") else f"<b>{part}</b>"
                   for part in parts if part)


def _bold_end(text: str, start: int) -> int:
    index = start
    while index < len(text):
        if text[index] == "`":
            end = text.find("`", index + 1)
            if end != -1:
                index = end + 1
                continue
        if text.startswith("**", index):
            return index
        index += 1
    return -1


def _inline(text: str, *, allow_links: bool = True, wrap_bold: bool = True,
            allow_code: bool = True, depth: int = 0) -> str:
    """Render a deliberately small Markdown subset; never pass raw HTML through."""
    if depth > 12:
        return html.escape(text)
    result = []
    i = 0
    while i < len(text):
        if text[i] == "\\" and i + 1 < len(text) and text[i + 1] in r"\`*[]()":
            result.append(html.escape(text[i + 1]))
            i += 2
            continue
        if text[i] == "`":
            end = text.find("`", i + 1)
            if end > i + 1:
                value = html.escape(text[i + 1:end])
                result.append(f"<code>{value}</code>" if allow_code else value)
                i = end + 1
                continue
        if text.startswith("**", i):
            end = _bold_end(text, i + 2)
            if end > i + 2:
                rendered = _inline(text[i + 2:end], allow_links=allow_links,
                                   wrap_bold=False, allow_code=allow_code, depth=depth + 1)
                result.append(_wrap_bold(rendered) if wrap_bold else rendered)
                i = end + 2
                continue
        if allow_links and text[i] == "[":
            link = _read_link(text, i)
            if link:
                end, label, url = link
                rendered = _inline(label, allow_links=False, wrap_bold=wrap_bold,
                                   allow_code=False, depth=depth + 1)
                result.append(_anchor(rendered, url) if _safe_url(url) else html.escape(text[i:end]))
                i = end
                continue
        result.append(html.escape(text[i]))
        i += 1
    return "".join(result)


def _markdown_groups(markdown: str) -> list[tuple[str, list[str]]]:
    """Keep source sections and complete list items together for preview selection."""
    groups = []
    heading, entries = "", []
    continuation = False
    for raw in markdown.splitlines():
        line = raw.strip()
        if not line or _COMMENT.fullmatch(line):
            continuation = False
            continue
        bold_heading = re.fullmatch(r"\*\*(.+?)\*\*", line)
        if line.startswith("### ") or bold_heading:
            if entries:
                groups.append((heading, entries))
            label = line[4:].strip() if line.startswith("### ") else bold_heading[1]
            heading = _wrap_bold(_inline(label, wrap_bold=False))
            entries = []
            continuation = False
        elif line.startswith(("- ", "* ", "• ")):
            entries.append("• " + _inline(line[2:]))
            continuation = True
        elif continuation and entries:
            entries[-1] += " " + _inline(line)
        else:
            entries.append(_inline(line))
    if entries:
        groups.append((heading, entries))
    return groups


class _CaptionParser(HTMLParser):
    TAGS = {"b", "i", "code", "a", "blockquote"}

    def __init__(self):
        super().__init__(convert_charrefs=False)
        self.stack = []
        self.visible = []

    def handle_starttag(self, tag, attrs):
        if tag not in self.TAGS or "code" in self.stack:
            raise ValueError("Unsupported Telegram HTML tag or nesting")
        if tag == "a":
            if "a" in self.stack or len(attrs) != 1 or attrs[0][0] != "href" or not _safe_url(attrs[0][1] or ""):
                raise ValueError("Invalid Telegram HTML link")
        elif tag == "blockquote":
            if attrs not in ([], [("expandable", None)]) or self.stack:
                raise ValueError("Invalid Telegram HTML blockquote")
        elif attrs:
            raise ValueError("Unexpected Telegram HTML attribute")
        if tag == "code" and any(parent != "blockquote" for parent in self.stack):
            raise ValueError("Telegram code cannot overlap other inline formatting")
        self.stack.append(tag)

    def handle_endtag(self, tag):
        if not self.stack or self.stack.pop() != tag:
            raise ValueError("Unbalanced Telegram HTML")

    def handle_startendtag(self, tag, attrs):
        raise ValueError("Self-closing Telegram HTML tags are unsupported")

    def handle_data(self, data):
        if any(char in data for char in "<>&"):
            raise ValueError("Unescaped special character in Telegram HTML")
        self.visible.append(data)

    def handle_entityref(self, name):
        if name not in ("amp", "lt", "gt", "quot"):
            raise ValueError("Unsupported Telegram HTML character reference")
        self.visible.append(html.unescape(f"&{name};"))

    def handle_charref(self, name):
        try:
            number = int(name[1:], 16) if name.lower().startswith("x") else int(name)
            if not (0 < number <= 0x10ffff) or 0xd800 <= number <= 0xdfff:
                raise ValueError
            self.visible.append(chr(number))
        except ValueError:
            raise ValueError("Invalid Telegram HTML numeric character reference") from None

    def handle_comment(self, data):
        raise ValueError("HTML comments are unsupported by Telegram")

    def handle_decl(self, decl):
        raise ValueError("HTML declarations are unsupported by Telegram")

    def unknown_decl(self, data):
        raise ValueError("HTML declarations are unsupported by Telegram")

    def handle_pi(self, data):
        raise ValueError("HTML processing instructions are unsupported by Telegram")


def validate_caption(caption: str, limit: int = CAPTION_LIMIT) -> None:
    """Check balanced supported HTML, raw length and parsed UTF-16 length.

    Telegram's actual caption budget applies after entities are parsed. Also
    keep the raw caption within the requested conservative 1024-character cap.
    """
    if len(caption) > limit:
        raise ValueError(f"Caption exceeds {limit} characters")
    if _ENTITIES.search(caption):
        raise ValueError("Invalid or unescaped Telegram HTML character reference")
    # HTMLParser is deliberately forgiving (e.g. it accepts </b garbage>).
    # Our output has canonical tags; reject any noncanonical raw tag before
    # using the parser for nesting, attributes, and decoded length.
    if any(not _RAW_TAG.match(caption, mark.start()) for mark in re.finditer("<", caption)):
        raise ValueError("Malformed or unsupported Telegram HTML tag")
    parser = _CaptionParser()
    parser.feed(caption)
    parser.close()
    if parser.stack:
        raise ValueError("Unclosed Telegram HTML tag")
    try:
        units = len("".join(parser.visible).encode("utf-16-le")) // 2
    except UnicodeEncodeError:
        raise ValueError("Invalid Unicode in Telegram caption") from None
    if units > limit:
        raise ValueError(f"Parsed caption exceeds {limit} UTF-16 units")


def _photo_text(title: str, lines: list[str], footer: str, *, seasonal: bool) -> str:
    label = ("❄️ " if seasonal else "") + "<b>Что нового</b>"
    block = "<blockquote expandable>" + "\n".join(lines) + "</blockquote>"
    return "\n\n".join((title, label + "\n" + block, footer))


def _preview_groups(groups: list[tuple[str, list[str]]], selected: list[set[int]]) -> list[str]:
    """Emit the retained entries in source order, with no empty headings."""
    lines = []
    for (heading, entries), indexes in zip(groups, selected):
        if not indexes:
            continue
        if lines:
            lines.append("")
        if heading:
            lines.append(heading)
        lines.extend(entries[i] for i in sorted(indexes))
    return lines


def build_photo_caption(version: str, channel: str, revisions_text: str,
                        release_url: str, revisions_url: str, issue_url: str,
                        *, release_notes: str = "", seasonal: bool = False) -> str:
    channel = _channel(channel)
    label = _heading_label(version, channel)
    title = _title(version, channel)
    footer = "\n".join((
        " · ".join((_anchor("GitHub Release", release_url),
                    _anchor("Все изменения", revisions_url),
                    _anchor("Сообщить об ошибке", issue_url))),
        "",
        "APK в следующем сообщении ↓",
        f"#materialless #{channel}",
    ))
    notes = _exact_section(revisions_text, label)
    if not notes and channel == "beta":
        notes = _russian_beta_notes(release_notes, label)
    groups = _markdown_groups(notes) or [("", [MISSING_NOTES])]

    def render(selected, *, truncated):
        lines = _preview_groups(groups, selected)
        if truncated:
            if lines:
                lines.append("")
            lines.append(TRUNCATION_NOTICE)
        return _photo_text(title, lines, footer, seasonal=seasonal)

    # Show everything when possible. Otherwise reserve the omission notice and
    # select whole entries first across distinct sections, then fill remaining
    # space from the original entries. Never emit a heading without its text.
    complete = [set(range(len(entries))) for _, entries in groups]
    caption = render(complete, truncated=False)
    try:
        validate_caption(caption)
        return caption
    except ValueError:
        pass

    selected = [set() for _ in groups]

    def try_add(section, index):
        selected[section].add(index)
        try:
            validate_caption(render(selected, truncated=True))
        except ValueError:
            selected[section].remove(index)
            return False
        return True

    for section, (_, entries) in enumerate(groups):
        for index in range(len(entries)):
            if try_add(section, index):
                break

    for index in range(max(len(entries) for _, entries in groups)):
        for section, (_, entries) in enumerate(groups):
            if index < len(entries) and index not in selected[section]:
                try_add(section, index)

    caption = render(selected, truncated=True)
    validate_caption(caption)
    return caption


def build_apk_caption(version: str, channel: str, filename: str, size_bytes: int,
                      sha256: str, min_android: str,
                      abis: Iterable[str] | str) -> str:
    channel = _channel(channel)
    if not re.fullmatch(r"[a-fA-F0-9]{64}", sha256) or type(size_bytes) is not int or size_bytes < 0:
        raise ValueError("Invalid SHA-256 or APK file size")
    android = str(min_android).strip().removeprefix("Android ").rstrip("+")
    if not android:
        raise ValueError("Missing minimum Android version")
    abi_text = abis if isinstance(abis, str) else ", ".join(abis)
    if not abi_text.strip():
        raise ValueError("Missing APK architectures")
    lines = [
        _title(version, channel),
        f"<code>{html.escape(filename)}</code>",
        f"{size_bytes / 1024**2:.1f} МБ",
        f"Android {html.escape(android)}+ · {html.escape(abi_text)}",
        "",
        f"SHA-256: <code>{sha256.lower()}</code>",
    ]
    if channel == "beta":
        lines.extend(("", "⚠️ Это предварительная сборка; возможны ошибки."))
    lines.extend(("", f"#materialless #apk #{channel}"))
    caption = "\n".join(lines)
    validate_caption(caption)
    return caption

