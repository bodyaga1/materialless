# Floating Dock Studio, based on the Floating Dock 1.0.0 source by @oppochatt.
# Settings and previews are built in. MainTabsActivity owns the live dock.

import colorsys
import json
import math
import os
import re
import secrets
import time
import traceback
import unicodedata

from android_utils import run_on_ui_thread

from java import dynamic_proxy, jarray, jbyte, jclass, jint

from ui.settings import Header, Input, Selector, Switch, Text

__id__ = "floatingdock"

__version__ = "1.0.0"

def _to_int(value, default):
    try:
        text = str(value).strip().replace(",", ".")
        if not text:
            return default
        return int(float(text))
    except Exception:
        return default

def _to_bool(value, default=False):
    if isinstance(value, bool):
        return value
    if value is None:
        return default
    text = str(value).strip().lower()
    if text in ("1", "true", "yes", "on", "да", "вкл"):
        return True
    if text in ("0", "false", "no", "off", "нет", "выкл"):
        return False
    return default

def _rgb(c):
    c &= 0xFFFFFFFF
    return ((c >> 16) & 255, (c >> 8) & 255, c & 255)

def _jc(rgb, alpha=255):
    v = (max(0, min(255, alpha)) << 24) | (rgb[0] << 16) | (rgb[1] << 8) | rgb[2]
    # Python int выбирает Paint.setColor(long) в Chaquopy. Нужен именно
    # setColor(int): ARGB32, а не ColorLong с ID цветового пространства.
    return jint(v - (1 << 32) if v > 0x7FFFFFFF else v)

def _mix(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))

def _lum(c):
    return 0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]

def _contrast(a, b):
    def luminance(rgb):
        channels = [v / 255.0 for v in rgb]
        channels = [v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4 for v in channels]
        return sum(v * weight for v, weight in zip(channels, (0.2126, 0.7152, 0.0722), strict=True))
    la, lb = sorted((luminance(a), luminance(b)))
    return (lb + 0.05) / (la + 0.05)

def _readable(fg, bg):
    if _contrast(fg, bg) >= 4.5:
        return fg
    target = max(((0, 0, 0), (255, 255, 255)), key=lambda color: _contrast(color, bg))
    for step in range(1, 21):
        color = _mix(fg, target, step / 20.0)
        if _contrast(color, bg) >= 4.5:
            return color
    return target

def _readable_on(fg, backgrounds):
    """Один цвет текста для всей поверхности, включая переход между цветами."""
    def score(color):
        return min(_contrast(color, background) for background in backgrounds)
    if score(fg) >= 4.5:
        return fg
    target = max(((0, 0, 0), (255, 255, 255)), key=score)
    for step in range(1, 21):
        color = _mix(fg, target, step / 20.0)
        if score(color) >= 4.5:
            return color
    return target

def _is_ru():
    try:
        locale = jclass("org.telegram.messenger.LocaleController").getInstance().currentLocale
        return str(locale.getLanguage()) == "ru"
    except Exception:
        return str(jclass("java.util.Locale").getDefault().getLanguage()) == "ru"

def _parse_hex(s):
    text = str(s or "").strip().lower()
    if text.startswith("0x"):
        text = text[2:]
    if text.startswith("#"):
        text = text[1:]
    if len(text) == 3:
        text = "".join(ch * 2 for ch in text)
    if not re.fullmatch(r"[0-9a-f]{6}|[0-9a-f]{8}", text):
        return None
    if len(text) == 8:  # AARRGGBB -> RGB
        text = text[2:]
    if len(text) == 6:
        try:
            return _rgb(int(text, 16))
        except Exception:
            return None
    return None

_TOK = re.compile(r"[A-Za-z]|[-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?")

_ARGC = {"M": 2, "L": 2, "H": 1, "V": 1, "C": 6, "S": 4}

def build_path(d):
    """Минимальный парсер SVG path (M L H V C S Z, абсолютные и относительные)."""
    path = jclass("android.graphics.Path")()
    toks = _TOK.findall(str(d or ""))
    i = 0
    cmd = None
    x = y = sx = sy = 0.0
    lcx = lcy = None
    n = len(toks)
    while i < n:
        t = toks[i]
        if t.isalpha():
            cmd = t
            i += 1
            if cmd in "Zz":
                path.close()
                x, y = sx, sy
                lcx = lcy = None
                continue
        if cmd is None:
            break  # путь без начальной команды — не роняем UI
        up = cmd.upper()
        rel = cmd.islower()
        k = _ARGC.get(up)
        if not k or i + k > n:
            break  # неизвестная команда или обрезанные координаты — не роняем UI
        try:
            a = [float(v) for v in toks[i:i + k]]
        except ValueError:
            break
        if not all(math.isfinite(v) for v in a):
            break
        i += k
        if up == "M":
            nx, ny = (x + a[0], y + a[1]) if rel else (a[0], a[1])
            path.moveTo(nx, ny)
            x, y, sx, sy = nx, ny, nx, ny
            cmd = "l" if rel else "L"
            lcx = lcy = None
        elif up == "L":
            nx, ny = (x + a[0], y + a[1]) if rel else (a[0], a[1])
            path.lineTo(nx, ny)
            x, y = nx, ny
            lcx = lcy = None
        elif up == "H":
            x = x + a[0] if rel else a[0]
            path.lineTo(x, y)
            lcx = lcy = None
        elif up == "V":
            y = y + a[0] if rel else a[0]
            path.lineTo(x, y)
            lcx = lcy = None
        elif up == "C":
            if rel:
                c1x, c1y, c2x, c2y, nx, ny = x + a[0], y + a[1], x + a[2], y + a[3], x + a[4], y + a[5]
            else:
                c1x, c1y, c2x, c2y, nx, ny = a
            path.cubicTo(c1x, c1y, c2x, c2y, nx, ny)
            lcx, lcy, x, y = c2x, c2y, nx, ny
        elif up == "S":
            if lcx is None:
                c1x, c1y = x, y
            else:
                c1x, c1y = 2 * x - lcx, 2 * y - lcy
            if rel:
                c2x, c2y, nx, ny = x + a[0], y + a[1], x + a[2], y + a[3]
            else:
                c2x, c2y, nx, ny = a
            path.cubicTo(c1x, c1y, c2x, c2y, nx, ny)
            lcx, lcy, x, y = c2x, c2y, nx, ny
    path.setFillType(jclass("android.graphics.Path$FillType").EVEN_ODD)
    return path

ICON_CHATS = "M20 2H4c-1.1 0-2 .9-2 2v18l4-4h14c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2z"

ICON_CONTACTS = ("M12 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm0 2c-2.67 0-8 1.34-8 4v2h16v-2"
                 "c0-2.66-5.33-4-8-4z")

ICON_CALLS = ("M6.62 10.79c1.44 2.83 3.76 5.14 6.59 6.59l2.2-2.2c.27-.27.67-.36 1.02-.24 1.12.37 2.33.57 3.57.57"
              ".55 0 1 .45 1 1V20c0 .55-.45 1-1 1-9.39 0-17-7.61-17-17 0-.55.45-1 1-1h3.5c.55 0 1 .45 1 1 0 1.25.2 "
              "2.45.57 3.57.11.35.03.74-.25 1.02l-2.2 2.2z")

ICON_SETTINGS = ("M19.14 12.94c.04-.3.06-.61.06-.94 0-.32-.02-.64-.07-.94l2.03-1.58c.18-.14.23-.41.12-.61l-1.92-3.32"
                 "c-.12-.22-.37-.29-.59-.22l-2.39.96c-.5-.38-1.03-.7-1.62-.94l-.36-2.54c-.04-.24-.24-.41-.48-.41h-3.84"
                 "c-.24 0-.43.17-.47.41l-.36 2.54c-.59.24-1.13.57-1.62.94l-2.39-.96c-.22-.08-.47 0-.59.22L2.74 8.87"
                 "c-.12.21-.08.47.12.61l2.03 1.58c-.05.3-.09.63-.09.94s.02.64.07.94l-2.03 1.58c-.18.14-.23.41-.12.61"
                 "l1.92 3.32c.12.22.37.29.59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36 2.54c.05.24.24.41.48.41h3.84"
                 "c.24 0 .44-.17.47-.41l.36-2.54c.59-.24 1.13-.56 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32"
                 "c.12-.22.07-.47-.12-.61l-2.01-1.58zM12 15.6c-1.98 0-3.6-1.62-3.6-3.6s1.62-3.6 3.6-3.6 3.6 1.62 "
                 "3.6 3.6-1.62 3.6-3.6 3.6z")

ICON_PROFILE = ("M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm0 3c1.66 0 3 1.34 3 3s-1.34 3"
                "-3 3-3-1.34-3-3 1.34-3 3-3zm0 14.2c-2.5 0-4.71-1.28-6-3.22.03-1.99 4-3.08 6-3.08 1.99 0 5.97 1.09 "
                "6 3.08-1.29 1.94-3.5 3.22-6 3.22z")

ICON_SAVED = "M17 3H7c-1.1 0-1.99.9-1.99 2L5 21l7-3 7 3V5c0-1.1-.9-2-2-2z"

ICON_ARCHIVE = ("M20.54 5.23l-1.39-1.68C18.88 3.21 18.47 3 18 3H6c-.47 0-.88.21-1.16.55L3.46 5.23C3.17 5.57 3 6.02 "
                "3 6.5V19c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2V6.5c0-.48-.17-.93-.46-1.27zM12 17.5L6.5 12H10v-2h4v2h3.5"
                "L12 17.5zM5.12 5l.81-1h12l.94 1H5.12z")

ICON_BACK = "M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.41-1.41L7.83 13H20v-2z"

ICON_RESET = ("M17.65 6.35C16.2 4.9 14.21 4 12 4c-4.42 0-7.99 3.58-7.99 8s3.57 8 7.99 8c3.73 0 6.84-2.55 7.73-6h-2.08"
              "c-.82 2.33-3.04 4-5.65 4-3.31 0-6-2.69-6-6s2.69-6 6-6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35z")

ICON_HANDLE = "M3 15h18v-2H3v2zm0 4h18v-2H3v2zm0-8h18V9H3v2zm0-6v2h18V5H3z"

ICON_PLUGINS = ("M20.5 11H19V7c0-1.1-.9-2-2-2h-4V3.5C13 2.12 11.88 1 10.5 1S8 2.12 8 3.5V5H4c-1.1 0-1.99.9-1.99 2v3.8H3.5"
                "c1.49 0 2.7 1.21 2.7 2.7s-1.21 2.7-2.7 2.7H2V20c0 1.1.9 2 2 2h3.8v-1.5c0-1.49 1.21-2.7 2.7-2.7 1.49 0 "
                "2.7 1.21 2.7 2.7V22H17c1.1 0 2-.9 2-2v-4h1.5c1.38 0 2.5-1.12 2.5-2.5S21.88 11 20.5 11z")

ICON_SEARCH = ("M15.5 14h-.79l-.28-.27C15.41 12.59 16 11.11 16 9.5 16 5.91 13.09 3 9.5 3S3 5.91 3 9.5 5.91 16 "
               "9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 "
                "5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z")

ICON_COMPOSE = "M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zM20.71 7.04c.39-.39.39-1.02 0-1.41l-2.34-2.34c-.39-.39-1.02-.39-1.41 0l-1.83 1.83 3.75 3.75 1.83-1.83z"

ICON_STORY = "M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm0 18c-4.41 0-8-3.59-8-8s3.59-8 8-8 8 3.59 8 8-3.59 8-8 8zm1-13h-2v4H7v2h4v4h2v-4h4v-2h-4V7z"

BUTTONS = {
    "chats": (ICON_CHATS, "Чаты", "Chats", True),
    "compose": (ICON_COMPOSE, "Новое сообщение", "New message", True),
    "story": (ICON_STORY, "Добавить историю", "Add a story", True),
    "contacts": (ICON_CONTACTS, "Контакты", "Contacts", True),
    "calls": (ICON_CALLS, "Звонки", "Calls", False),
    "saved": (ICON_SAVED, "Избранное", "Saved", False),
    "archive": (ICON_ARCHIVE, "Архив", "Archive", False),
    "search": (ICON_SEARCH, "Поиск", "Search", False),
    "settings": (ICON_SETTINGS, "Настройки", "Settings", True),
    "profile": (ICON_PROFILE, "Профиль", "Profile", True),
    "plugins": (ICON_PLUGINS, "Плагины", "Plugins", False),
}

ICON_RES = {
    "chats": ["tabs_chats_24", "msg_discussion", "menu_chats", "msg_chats"],
    "compose": ["filled_fab_compose_32", "msg_edit"],
    "story": ["outline_fab_story_24", "msg_stories"],
    "contacts": ["tabs_contacts_24", "msg_contacts", "menu_contacts"],
    "calls": ["tabs_calls_24", "msg_calls", "menu_calls"],
    "saved": ["msg_saved", "menu_saved", "msg_fave"],
    "archive": ["msg_archive", "menu_archive"],
    "search": ["outline_header_search", "msg_search", "ic_ab_search"],
    "settings": ["tabs_settings_24", "msg_settings", "msg_settings_old", "menu_settings"],
    "profile": ["tabs_profile_24", "msg_openprofile", "menu_profile", "msg_user"],
    "plugins": ["msg_plugins", "menu_plugins", "ic_plugins", "msg_extension"],
}

ICON_RES_ACTIVE = {
    "chats": ["tabs_chats_active_24"],
    "contacts": ["tabs_contact_active_24", "tabs_contacts_active_24"],
    "calls": ["tabs_calls_active_24"],
    "settings": ["tabs_settings_active_24"],
    "profile": ["tabs_profile_active_24"],
}

DEF_W, DEF_H, DEF_BOTTOM, DEF_ELEV = 334, 66, 10, 6

NO_LABEL_KEYS = ("saved", "compose", "story", "search", "plugins", "archive")

FAB_FIELDS = {"compose": ("floatingButton3", "floatingButtonContainer"),
              "story": ("floatingButtonStories", "storiesButton")}

BUTTONS["feed"] = ("M3 3H21V21H3Z M6 6V10H10V6Z M12 6V8H18V6Z M6 12V14H18V12Z M6 16V18H18V16Z", "Лента", "Feed", False)

DEFAULT_ORDER = ["chats", "compose", "story", "contacts", "calls", "saved", "archive", "search", "settings", "profile", "plugins", "feed"]

PRESETS = [
    ("Всё под рукой", "Within reach", ["chats", "compose", "story", "settings", "profile"]),
    ("Классика", "Classic", ["chats", "contacts", "settings", "profile"]),
    ("Минимум", "Minimal", ["chats", "settings", "profile"]),
    ("Избранное", "Saved", ["chats", "saved", "settings", "profile"]),
    ("Общение", "Social", ["chats", "contacts", "calls", "settings", "profile"]),
    ("Быстрый доступ", "Quick", ["chats", "search", "saved", "archive", "profile"]),
    ("Максимум", "Full", [k for k in DEFAULT_ORDER if k not in ("plugins", "feed")]),
]

DEFAULT_KEYS = ["chats", "contacts", "settings", "profile"]

def _normalize_keys(keys):
    if isinstance(keys, str):
        keys = re.split(r"[,\s]+", keys.lower())
    result = []
    for key in keys or []:
        if key in BUTTONS and key not in result:
            result.append(key)
    if not result:
        return list(DEFAULT_KEYS)
    for key in DEFAULT_KEYS:
        if len(result) >= 2:
            break
        if key not in result:
            result.append(key)
    return result

DEFAULTS = {"width_dp": str(DEF_W), "height_dp": str(DEF_H),
            "bottom_offset": str(DEF_BOTTOM), "elevation": str(DEF_ELEV), "bar_color": "", "accent_color": "", "tint": "0",
            "show_labels": True, "order": "chats,contacts,settings,profile,compose,story",
            "icon_size": "24", "label_size": "12", "bar_radius": "0", "indicator_radius": "0",
            "bar_opacity": "100", "border_width": "0", "border_color": "", "indicator_color": "",
            "inactive_color": "", "auto_contrast": True, "icon_source": 0, "show_badges": True,
            "animations": True, "animation_ms": "320", "animation_curve": 0,
            "haptic": False, "long_press": 0, "style_preset": 0, "search_placement": 1,
            "search_size": "52", "search_gap": "10", "search_shape": 0, "search_radius": "16",
            "search_color_mode": 0, "search_background": "", "search_icon_color": "",
            "search_chats_only": False,
            "bar_gradient": 0, "bar_color_end": "", "indicator_style": 0,
            "indicator_inset": "8", "indicator_weight": "3", "icon_scale": "100", "icon_lift": "0",
            "label_weight": 1, "badge_style": 0, "badge_color": "", "badge_text_color": "",
            "search_icon_dp": "0", "search_opacity": "0", "search_elevation": "-1",
            "search_border_width": "-1", "search_border_color": "", "search_motion": 0,
            "menu_width": "320", "menu_radius": "26", "menu_row_height": "56", "menu_icon_style": 0,
            "menu_dim": "22", "menu_blur": True, "menu_reveal": 0,
            "selection_ms": "0", "search_ms": "0", "menu_ms": "0", "merge_ms": "0",
            "animate_selection": True, "animate_search": True, "animate_menu": True, "animate_merge": True,
            "bar_padding": "6", "button_gap": "0", "label_gap": "6", "label_max_width": "0",
            "label_font": 0, "label_tracking": "0", "indicator_opacity": "100", "indicator_length": "22"}

for _k, _v in BUTTONS.items():
    DEFAULTS["btn_" + _k] = _v[3]
    DEFAULTS["label_" + _k] = ""
    DEFAULTS["button_color_" + _k] = ""
    DEFAULTS["icon_normal_" + _k] = 0
    DEFAULTS["icon_active_" + _k] = 0

ICON_OUTLINE = {
    "chats": "M3 3H21V18H8L3 22Z M5 5V17L7 16H19V5Z M7 8H17V10H7Z M7 12H14V14H7Z",
    "contacts": "M12 2C5 2 5 12 12 12C19 12 19 2 12 2Z M12 4C16 4 16 10 12 10C8 10 8 4 12 4Z M3 22V18C3 11 21 11 21 18V22Z M5 20H19V18C19 14 5 14 5 18Z",
    "calls": "M3 2H8L10 8L7 11L13 17L16 14L22 16V21C11 25 -1 13 3 2Z M5 4C3 13 12 22 20 19V18L17 17L14 20L4 10L8 7L7 4Z",
    "settings": "M8 2H16V6H20V10H23V14H20V18H16V22H8V18H4V14H1V10H4V6H8Z M10 4V8H6V12H3H6V16H10V20H14V16H18V12H21H18V8H14V4Z M12 8C6 8 6 16 12 16C18 16 18 8 12 8Z M12 10C15 10 15 14 12 14C9 14 9 10 12 10Z",
    "profile": "M12 1C-2 1 -2 23 12 23C26 23 26 1 12 1Z M12 3C24 3 24 21 12 21C0 21 0 3 12 3Z M12 5C6 5 6 13 12 13C18 13 18 5 12 5Z M12 7C15 7 15 11 12 11C9 11 9 7 12 7Z M5 19V17C5 12 19 12 19 17V19H17V17C17 15 7 15 7 17V19Z",
    "saved": "M5 2H19V23L12 19L5 23Z M7 4V19L12 17L17 19V4Z",
    "archive": "M2 3H22V9H20V22H4V9H2Z M4 5V7H20V5Z M6 9V20H18V9Z M8 12H16V14H8Z",
    "search": "M10 2C-1 2 -1 18 10 18C14 18 17 15 18 12C20 2 10 2 10 2Z M10 4C18 4 18 16 10 16C2 16 2 4 10 4Z M15 17L17 15L23 21L21 23Z",
    "compose": "M3 16L16 3L21 8L8 21L2 22Z M5 17L4 20L7 19L18 8L16 6Z M17 2L19 0L24 5L22 7Z",
    "story": "M12 1C-2 1 -2 23 12 23C26 23 26 1 12 1Z M12 3C24 3 24 21 12 21C0 21 0 3 12 3Z M11 6H13V11H18V13H13V18H11V13H6V11H11Z",
    "plugins": "M2 4H8V1H16V4H22V10H19V14H22V22H14V19H10V22H2V14H5V10H2Z M4 6V8H7V16H4V20H8V17H16V20H20V16H17V8H20V6H14V3H10V6Z",
}

ICON_GEOMETRIC = {
    "chats": "M2 3H22V17H9L3 23V17H2Z M6 7V9H18V7Z M6 11V13H14V11Z",
    "contacts": "M8 2H16V10H8Z M3 14L8 12H16L21 14V22H3Z",
    "calls": "M2 2H8V8L6 10L14 18L16 16H22V22H17L2 7Z",
    "settings": "M7 1H17V5H22V19H17V23H7V19H2V5H7Z M9 9V15H15V9Z",
    "profile": "M12 0L24 12L12 24L0 12Z M9 5V11H15V5Z M6 16V18H18V16L15 13H9Z",
    "saved": "M5 2H19V22L12 17L5 22Z M9 6V8H15V6Z",
    "archive": "M1 3H23V8H1Z M3 10H21V22H3Z M8 13V15H16V13Z",
    "search": "M2 2H17V17H2Z M5 5V14H14V5Z M17 15L23 21L21 23L15 17Z",
    "compose": "M2 17L17 2L22 7L7 22H2Z M6 17L8 19L18 9L16 7Z",
    "story": "M7 1H17L23 7V17L17 23H7L1 17V7Z M10 6V10H6V14H10V18H14V14H18V10H14V6Z",
    "plugins": "M2 2H11V11H2Z M13 2H22V11H13Z M2 13H11V22H2Z M13 13H22V22H13Z",
}

ICON_FAMILIES = (("Как в общих настройках", "Use the shared setting"), ("Контурные", "Outline"),
                 ("Плотные", "Solid"), ("Геометрические", "Geometric"))

def _petal_path(lobes, depth, phase=0.0):
    """Замкнутый плавный контур в viewport 100x100, без зависимости от MaterialShapes."""
    count = lobes * 8
    points = []
    for i in range(count):
        angle = 2.0 * math.pi * i / count
        radius = 1.0 - depth + depth * math.cos(lobes * angle + phase)
        points.append((radius * math.cos(angle), radius * math.sin(angle)))
    segments = []
    for i, point in enumerate(points):
        previous, following, after = points[i - 1], points[(i + 1) % count], points[(i + 2) % count]
        segments.append((point,
                         (point[0] + (following[0] - previous[0]) / 6.0,
                          point[1] + (following[1] - previous[1]) / 6.0),
                         (following[0] - (after[0] - point[0]) / 6.0,
                          following[1] - (after[1] - point[1]) / 6.0), following))
    all_points = [point for segment in segments for point in segment]
    extent = max(abs(value) for point in all_points for value in point)

    def xy(point):
        return "%.4f %.4f" % (50 + point[0] * 49 / extent, 50 + point[1] * 49 / extent)

    return "M" + xy(points[0]) + "".join("C" + " ".join(xy(p) for p in segment[1:]) for segment in segments) + "Z"

SEARCH_SHAPES = (
    ("circle", "Круг", "Circle", None),
    ("rounded_square", "Скруглённый квадрат", "Rounded square", None),
    ("square", "Квадрат", "Square", None),
    ("dock", "Как у панели", "Match the dock", None),
    ("custom", "Свой радиус", "Custom corners", None),
    ("squircle", "Сквиркл", "Squircle", "M50 1C88 1 99 12 99 50C99 88 88 99 50 99C12 99 1 88 1 50C1 12 12 1 50 1Z"),
    ("diamond", "Мягкий ромб", "Soft diamond", "M42 5C47 1 53 1 58 5L95 42C99 47 99 53 95 58L58 95C53 99 47 99 42 95L5 58C1 53 1 47 5 42Z"),
    ("clover", "Клевер", "Clover", _petal_path(4, 0.18, math.pi)),
    ("cookie", "Печенье", "Cookie", _petal_path(6, 0.075)),
    ("flower", "Цветок", "Flower", _petal_path(8, 0.12)),
    ("sunny", "Солнце", "Sunny", _petal_path(12, 0.07)),
    ("arch", "Арка", "Arch", "M1 50C1 21 19 1 50 1C81 1 99 21 99 50L99 86C99 94 94 99 86 99H14C6 99 1 94 1 86Z"),
    ("heart", "Сердце", "Heart", "M50 23C23 1 1 9 1 33C1 57 27 80 44 96C48 100 52 100 56 96C73 80 99 57 99 33C99 9 77 1 50 23Z"),
    ("pebble", "Камешек", "Pebble", "M67 1C87 1 99 15 99 38C99 65 80 94 51 98C23 99 1 85 1 61C1 33 31 1 67 1Z"),
)

NUMBER_LIMITS = {
    "width_dp": (0, 2000), "height_dp": (0, 160), "bottom_offset": (0, 120), "elevation": (0, 32),
    "icon_size": (18, 32), "label_size": (10, 16), "bar_radius": (0, 48), "indicator_radius": (0, 40),
    "bar_opacity": (50, 100), "border_width": (0, 3), "tint": (0, 60), "animation_ms": (0, 800),
    "icon_source": (0, 3), "animation_curve": (0, 4), "long_press": (0, 3), "style_preset": (0, 18),
    "search_placement": (0, 2), "search_size": (44, 64), "search_gap": (4, 24),
    "search_shape": (0, len(SEARCH_SHAPES) - 1), "search_radius": (0, 40), "search_color_mode": (0, 2),
    "bar_gradient": (0, 3), "indicator_style": (0, 5), "indicator_inset": (0, 18), "indicator_weight": (1, 6),
    "icon_scale": (100, 125), "icon_lift": (0, 5), "label_weight": (0, 2), "badge_style": (0, 1),
    "search_icon_dp": (0, 32), "search_opacity": (0, 100), "search_elevation": (-1, 32),
    "search_border_width": (-1, 4), "search_motion": (0, 2),
    "menu_width": (220, 400), "menu_radius": (0, 40), "menu_row_height": (48, 80),
    "menu_icon_style": (0, 2), "menu_dim": (0, 60), "menu_reveal": (0, 2),
    "selection_ms": (0, 1000), "search_ms": (0, 1000), "menu_ms": (0, 1000), "merge_ms": (0, 1000),
    "bar_padding": (0, 24), "button_gap": (0, 16), "label_gap": (0, 16), "label_max_width": (0, 180),
    "label_font": (0, 2), "label_tracking": (0, 12), "indicator_opacity": (20, 100), "indicator_length": (12, 64),
}

for _k in BUTTONS:
    NUMBER_LIMITS["icon_normal_" + _k] = (0, 3)
    NUMBER_LIMITS["icon_active_" + _k] = (0, 3)

ICON_OUTLINE["feed"] = BUTTONS["feed"][0]
ICON_GEOMETRIC["feed"] = BUTTONS["feed"][0]

COLOR_KEYS = ("bar_color", "accent_color", "indicator_color", "inactive_color", "border_color",
              "search_background", "search_icon_color", "bar_color_end", "badge_color", "badge_text_color", "search_border_color") + tuple("button_color_" + key for key in BUTTONS)

APPEARANCE_PRESETS = (
    ("Классика", "Classic", {}),
    ("Компактный", "Compact", {"width_dp": "300", "height_dp": "56", "icon_size": "22",
                              "label_size": "11", "bottom_offset": "8", "elevation": "3"}),
    ("Воздушный", "Airy", {"width_dp": "0", "height_dp": "72", "bar_radius": "24",
                         "indicator_radius": "20", "label_size": "13", "elevation": "8"}),
    ("Минимализм", "Minimal", {"width_dp": "280", "height_dp": "56", "show_labels": False,
                             "animation_ms": "220", "elevation": "2"}),
    ("Линза", "Lens", {"width_dp": "0", "height_dp": "68", "bar_radius": "34", "indicator_radius": "28",
                      "tint": "7", "border_width": "1", "elevation": "5", "animation_ms": "280"}),
    ("Контур", "Outline", {"width_dp": "320", "height_dp": "60", "bar_radius": "20", "indicator_radius": "14",
                          "border_width": "1", "elevation": "0", "icon_size": "23", "animation_ms": "240"}),
    ("Север", "Northern", {"width_dp": "0", "height_dp": "68", "bar_color": "#142A36", "bar_color_end": "#24514F",
                          "bar_gradient": 2, "accent_color": "#C0F3DF", "indicator_color": "#326457",
                          "inactive_color": "#C7D9DF", "border_width": "1", "border_color": "#456F75",
                          "icon_scale": "110", "animation_curve": 3, "animation_ms": "300"}),
    ("Штрих", "Stroke", {"width_dp": "310", "height_dp": "60", "indicator_style": 2,
                         "indicator_weight": "3", "bar_radius": "20", "elevation": "0",
                         "icon_lift": "2", "animation_curve": 4, "animation_ms": "260"}),
    ("Орбита", "Orbit", {"height_dp": "68", "indicator_style": 1, "indicator_weight": "2",
                         "icon_scale": "115", "icon_lift": "2", "bar_radius": "30",
                         "border_width": "1", "animation_curve": 3, "animation_ms": "360"}),
    ("Бумага", "Paper", {"width_dp": "320", "height_dp": "60", "bar_radius": "16", "bar_color": "#F5F1E8",
                         "accent_color": "#6A4C35", "inactive_color": "#6B655D", "border_color": "#D0C7B8",
                         "border_width": "1", "elevation": "0", "indicator_style": 2, "indicator_length": "32",
                         "indicator_weight": "2", "label_weight": 0, "bar_padding": "10", "button_gap": "4"}),
    ("Графит", "Graphite", {"width_dp": "0", "height_dp": "64", "bar_radius": "22", "bar_color": "#24272C",
                           "accent_color": "#F0F2F5", "inactive_color": "#B8BEC7", "border_color": "#535961",
                           "border_width": "1", "indicator_style": 1, "indicator_weight": "1", "indicator_opacity": "65",
                           "elevation": "0", "button_gap": "4", "icon_scale": "106", "label_tracking": "2"}),
    ("Лагуна", "Lagoon", {"width_dp": "0", "height_dp": "68", "bar_radius": "28", "bar_color": "#D9F4EF",
                         "bar_color_end": "#DDEFFC", "bar_gradient": 1, "accent_color": "#155F66", "inactive_color": "#42636C",
                         "indicator_style": 4, "indicator_length": "36", "indicator_weight": "3", "label_font": 1,
                         "icon_scale": "110", "bar_padding": "10", "label_gap": "8", "elevation": "3"}),
    ("Закат", "Sunset", {"height_dp": "70", "bar_radius": "28", "bar_color": "#3F263D", "bar_color_end": "#693A38",
                         "bar_gradient": 2, "accent_color": "#FFE2B8", "inactive_color": "#E8CBD2", "indicator_color": "#86514D",
                         "indicator_opacity": "70", "indicator_radius": "18", "label_font": 1, "label_weight": 2,
                         "icon_scale": "112", "icon_lift": "2", "button_gap": "4", "animation_ms": "360"}),
    ("Терминал", "Terminal", {"width_dp": "0", "height_dp": "60", "bar_radius": "8", "bar_color": "#121D1A",
                             "accent_color": "#A4E4BC", "inactive_color": "#ADC6B9", "border_color": "#385A49", "border_width": "1",
                             "indicator_style": 5, "indicator_weight": "3", "indicator_length": "24", "label_font": 2,
                             "label_weight": 0, "label_tracking": "3", "label_gap": "8", "button_gap": "6", "elevation": "0"}),
    ("Ирис", "Iris", {"width_dp": "0", "height_dp": "72", "bar_radius": "32", "bar_color": "#ECE6FA",
                      "bar_color_end": "#F8E9F0", "bar_gradient": 2, "accent_color": "#634A98", "inactive_color": "#685C78",
                      "indicator_color": "#D3C5EF", "indicator_radius": "22", "indicator_opacity": "80", "label_font": 1,
                      "icon_scale": "118", "icon_lift": "3", "bar_padding": "10", "button_gap": "4", "elevation": "5"}),
    ("Полярная ночь", "Polar night", {"width_dp": "0", "height_dp": "68", "bar_radius": "28", "bar_color": "#20263D",
                                       "bar_color_end": "#3B365E", "bar_gradient": 2, "accent_color": "#E5DDFC",
                                       "inactive_color": "#C8C8DC", "indicator_color": "#574B7A", "indicator_style": 1,
                                       "indicator_weight": "1", "indicator_opacity": "82", "border_color": "#514B6E",
                                       "border_width": "1", "label_font": 1, "icon_scale": "110", "bar_padding": "10",
                                       "button_gap": "4", "animation_curve": 3, "animation_ms": "340", "elevation": "3"}),
    ("Мох", "Moss", {"width_dp": "0", "height_dp": "66", "bar_radius": "24", "bar_color": "#1F332B",
                      "bar_color_end": "#30483A", "bar_gradient": 1, "accent_color": "#DCEBC5", "inactive_color": "#C3D4C7",
                      "indicator_color": "#526D59", "indicator_style": 5, "indicator_length": "24", "indicator_weight": "2",
                      "indicator_opacity": "90", "border_color": "#496456", "border_width": "1", "icon_scale": "108",
                      "icon_lift": "1", "bar_padding": "9", "button_gap": "4", "elevation": "2"}),
    ("Терракота", "Terracotta", {"width_dp": "0", "height_dp": "68", "bar_radius": "26", "bar_color": "#F3E2D5",
                                  "bar_color_end": "#E9CBBB", "bar_gradient": 1, "accent_color": "#70412D",
                                  "inactive_color": "#725E53", "indicator_color": "#B57B5C", "indicator_style": 2,
                                  "indicator_length": "36", "indicator_weight": "3", "border_color": "#D5B6A3",
                                  "border_width": "1", "label_font": 0, "icon_scale": "108", "bar_padding": "10",
                                  "button_gap": "4", "animation_curve": 1, "animation_ms": "300", "elevation": "2"}),
)

APPEARANCE_KEYS = frozenset(key for key in DEFAULTS if (key in ("label_size", "label_weight", "label_gap", "label_max_width", "label_font", "label_tracking") or not key.startswith(("btn_", "label_", "button_color_", "icon_normal_", "icon_active_", "search_", "menu_", "animate_")))
                            and key not in {"order", "haptic", "long_press", "show_badges", "style_preset"})

STYLE_KEYS = APPEARANCE_KEYS | frozenset(key for key in DEFAULTS if key.startswith(("button_color_", "icon_normal_", "icon_active_")))

STYLE_DESCRIPTIONS = (("Подпись у выбранной кнопки", "Label on the selected button"), ("Меньше по ширине и высоте", "Smaller width and height"),
                      ("Крупная панель с подписью", "Larger dock with a label"), ("Иконки без подписей", "Icons without labels"),
                      ("Капсула с тонкой обводкой", "Capsule with a fine outline"), ("Чёткие края, без тени", "Defined corners, no shadow"),
                      ("Тёмный переход от синего к зелёному", "Dark blue-to-green gradient"), ("Линия под выбранной вкладкой", "A line beneath the selected tab"),
                      ("Рамка и приподнятая иконка", "An outline and lifted icon"), ("Тёплый светлый фон и тонкая линия", "Warm light surface with a fine line"),
                      ("Тёмная панель с лёгкой рамкой", "Dark surface with a subtle outline"), ("Светлый градиент и линия сверху", "Light gradient with an overline"),
                      ("Тёплый градиент и мягкое выделение", "Warm gradient with a soft selection"), ("Рубленые углы и моноширинный текст", "Tight corners and monospace text"),
                       ("Сиреневая капсула и округлый шрифт", "Lilac capsule with rounded text"),
                       ("Сине-фиолетовый сумеречный градиент", "Dusky blue-to-violet gradient"),
                       ("Глубокие лесные тона и боковой маркер", "Deep forest tones and side marker"),
                       ("Тёплый терракотовый градиент", "Warm terracotta gradient"))

INDICATOR_NAMES = (("Подложка", "Pill"), ("Рамка", "Outline"), ("Линия", "Underline"), ("Точка", "Dot"),
                   ("Линия сверху", "Overline"), ("Боковой маркер", "Side marker"))

LABEL_FONTS = (("Системный", "System"), ("Округлый", "Rounded"), ("Моноширинный", "Monospace"))

GRADIENT_NAMES = (("Один цвет", "Solid"), ("Слева направо", "Left to right"), ("По диагонали", "Diagonal"), ("Сверху вниз", "Top to bottom"))

CURVE_NAMES = (("Material", "Material"), ("Плавное замедление", "Ease out"), ("Линейная", "Linear"),
               ("Мягкий отклик", "Soft response"), ("Быстрый отклик", "Quick response"))

PROFILE_KEY = "_dock_profiles_v1"

STYLE_KEY = "_dock_styles_v1"

UNDO_KEY = "_dock_undo_v1"

HISTORY_KEY = "_dock_history_v1"

RECENT_COLORS_KEY = "_dock_recent_colors_v1"

PRIVATE_SETTINGS = (PROFILE_KEY, STYLE_KEY, UNDO_KEY, HISTORY_KEY, RECENT_COLORS_KEY)

HISTORY_LIMIT = 20

PROFILE_LIMIT = 40

STYLE_LIMIT = 24

CONFIG_LIMIT = 16000

ACCENT_PALETTES = (
    ("Авто", "Auto", ""), ("Лаванда", "Lavender", "#7965C1"),
    ("Океан", "Ocean", "#3478C5"), ("Мята", "Mint", "#27856C"),
    ("Роза", "Rose", "#BC527D"), ("Персик", "Peach", "#B56B35"),
    ("Янтарь", "Amber", "#A56916"), ("Бирюза", "Teal", "#167A87"),
    ("Сланец", "Slate", "#5B6880"), ("Лайм", "Lime", "#667A1B"),
)

CONFIG_GROUPS = (("appearance", "Оформление", "Appearance"), ("buttons", "Кнопки и порядок", "Buttons and order"),
                 ("search", "Поиск", "Search"), ("motion", "Нажатия и анимации", "Taps and motion"))

SETTING_LABELS = {
    "order": ("Порядок кнопок", "Button order"), "show_labels": ("Подпись выбранной вкладки", "Selected tab label"),
    "show_badges": ("Счётчики сообщений", "Message counters"), "style_preset": ("Готовый стиль", "Dock style"),
    "search_placement": ("Расположение поиска", "Search position"), "bar_gradient": ("Градиент фона панели", "Dock background gradient"),
    "bar_color_end": ("Второй цвет градиента", "Second gradient color"), "indicator_style": ("Форма выделения", "Selection shape"),
    "indicator_inset": ("Отступ выделения", "Selection inset"), "indicator_weight": ("Толщина выделения", "Selection thickness"),
    "indicator_opacity": ("Непрозрачность выделения", "Selection opacity"), "indicator_length": ("Длина выделения", "Selection length"),
    "icon_scale": ("Увеличение выбранной иконки", "Selected icon scale"), "icon_lift": ("Подъём выбранной иконки", "Selected icon lift"),
    "label_weight": ("Начертание подписей", "Label weight"), "label_font": ("Шрифт подписей", "Label font"),
    "label_tracking": ("Межбуквенный интервал подписей", "Label letter spacing"), "label_gap": ("Отступ до подписи", "Space before label"),
    "label_max_width": ("Максимальная ширина подписи", "Maximum label width"), "bar_padding": ("Отступ от краёв капсулы", "Dock edge padding"),
    "button_gap": ("Расстояние между кнопками", "Space between buttons"), "badge_style": ("Вид счётчика", "Counter style"),
    "badge_color": ("Фон счётчика", "Counter background"), "badge_text_color": ("Цвет текста счётчика", "Counter text color"),
    "search_motion": ("Появление поиска", "Search entrance"), "menu_width": ("Ширина меню удержания", "Long-press menu width"),
    "menu_radius": ("Скругление меню удержания", "Long-press menu corners"), "menu_row_height": ("Высота пункта меню", "Menu row height"),
    "menu_icon_style": ("Значки меню удержания", "Long-press menu icons"), "menu_dim": ("Затемнение под меню", "Menu dimming"),
    "menu_blur": ("Размытие под меню", "Menu blur"), "menu_reveal": ("Появление меню удержания", "Long-press menu entrance"),
    "selection_ms": ("Длительность движения выделения", "Selection duration"), "search_ms": ("Длительность появления поиска", "Search duration"),
    "menu_ms": ("Длительность появления меню", "Menu duration"), "merge_ms": ("Длительность встраивания кнопок", "Button merge duration"),
    "animate_selection": ("Анимация выделения", "Animate selection"), "animate_search": ("Анимация поиска", "Animate search"),
    "animate_menu": ("Анимация меню удержания", "Animate long-press menus"), "animate_merge": ("Анимация встраивания кнопок", "Animate button merging"),
    "search_size": ("Размер кнопки поиска", "Search button size"), "elevation": ("Тень панели", "Dock shadow"),
    "icon_source": ("Набор иконок", "Icon family"), "search_icon_dp": ("Размер иконки поиска", "Search icon size"),
}

ENUM_LABELS = {
    "icon_source": (("Иконки приложения", "App icons"), ("Встроенные Material", "Built-in Material"), ("Контурные", "Outline"), ("Геометрические", "Geometric")),
    "search_placement": (("Внутри панели", "Inside the dock"), ("Справа от панели", "Beside the dock"), ("Скрыт", "Hidden")),
    "indicator_style": INDICATOR_NAMES, "bar_gradient": GRADIENT_NAMES, "animation_curve": CURVE_NAMES, "label_font": LABEL_FONTS,
    "label_weight": (("Обычные", "Regular"), ("Средние", "Medium"), ("Жирные", "Bold")),
    "badge_style": (("Число", "Count"), ("Точка", "Dot")),
    "search_motion": (("Скольжение", "Slide"), ("Масштаб", "Scale"), ("Проявление", "Fade")),
    "menu_reveal": (("Разворачивание", "Unfold"), ("Подъём", "Rise"), ("Проявление", "Fade")),
    "menu_icon_style": (("Значки на подложке", "Icons with a background"), ("Только значки", "Plain icons"), ("Только текст", "Text only")),
}

def _config_group(key):
    if key.startswith("animate_") or key.endswith("_ms") or key in ("animations", "animation_curve", "search_motion", "menu_reveal", "haptic", "long_press"):
        return "motion"
    if key.startswith("search_"):
        return "search"
    if key.startswith(("btn_", "icon_normal_", "icon_active_")) or key in ("order", "show_labels", "show_badges") or key in {"label_" + item for item in BUTTONS}:
        return "buttons"
    return "appearance"

def _select_config(values, groups, current=None):
    groups = set(groups)
    if not groups or not groups <= {item[0] for item in CONFIG_GROUPS}:
        raise ValueError("choose at least one supported configuration section")
    result = {key: value for key, value in _clean_settings(values).items() if _config_group(key) in groups}
    if groups != {item[0] for item in CONFIG_GROUPS}:
        result.pop("style_preset", None)
        if current is not None and any(key in APPEARANCE_KEYS and current.get(key) != value for key, value in result.items()):
            result["style_preset"] = 0
    return result

def _hex_color(rgb):
    return "#%02X%02X%02X" % tuple(max(0, min(255, int(value))) for value in rgb)

def _search_normalize(text):
    text = unicodedata.normalize("NFKC", str(text)).casefold().replace("ё", "е")
    return " ".join(re.findall(r"[^\W_]+", text, flags=re.UNICODE))

def _profile_name(value):
    if not isinstance(value, str):
        raise ValueError("invalid configuration name")
    value = " ".join("".join(ch for ch in value if not unicodedata.category(ch).startswith("C")).split())[:40]
    if not value:
        raise ValueError("configuration name is empty")
    return value

def _config_data(text):
    if not isinstance(text, str) or len(text.encode("utf-8")) > CONFIG_LIMIT:
        raise ValueError("configuration is too large")
    text = text.strip().lstrip("\ufeff")
    if text.startswith("```") and text.endswith("```"):
        text = "\n".join(text.splitlines()[1:-1])
    data = json.loads(text)
    # Читаем и конфиги, сохранённые до переименования плагина.
    if not isinstance(data, dict) or data.get("plugin") not in (__id__, "floating_dock") or type(data.get("schema")) is not int or data["schema"] != 1:
        raise ValueError("not a Floating Dock configuration (schema 1)")
    if data.get("name"):
        _profile_name(data["name"])
    return data

def _clean_settings(values):
    if not isinstance(values, dict):
        raise ValueError("settings must be an object")
    result = {}
    for key, value in values.items():
        if key not in DEFAULTS:
            continue
        default = DEFAULTS[key]
        if isinstance(default, bool):
            text = str(value).strip().lower()
            if text not in ("true", "false", "1", "0", "yes", "no", "on", "off", "да", "нет", "вкл", "выкл"):
                raise ValueError("invalid switch: " + key)
            result[key] = _to_bool(value, default)
        elif key in NUMBER_LIMITS:
            try:
                numeric = float(str(value).strip().replace(",", "."))
                if not math.isfinite(numeric):
                    raise ValueError
                low, high = NUMBER_LIMITS[key]
                number = max(low, min(high, int(numeric)))
                if key == "search_icon_dp" and number:
                    number = max(18, number)
            except (ValueError, TypeError, OverflowError):
                raise ValueError("invalid number: " + key) from None
            result[key] = number if isinstance(default, int) else str(number)
        elif key in COLOR_KEYS:
            if not isinstance(value, str) or (value.strip() and _parse_hex(value) is None):
                raise ValueError("invalid HEX: " + key)
            result[key] = value.strip()
        elif isinstance(value, str):
            result[key] = " ".join(value.split())[:32] if key.startswith("label_") else value[:256]
        else:
            raise ValueError("invalid text: " + key)
    if not result:
        raise ValueError("no supported settings")
    if "order" in result:
        keys = _normalize_keys(result["order"])
        keys = _normalize_keys([k for k in keys if result.get("btn_" + k, True)])
        result["order"] = ",".join(keys)
        for key in DEFAULT_ORDER:
            result["btn_" + key] = key in keys
    return result

_OnClick = jclass("android.view.View$OnClickListener")

_OnPreDraw = jclass("android.view.ViewTreeObserver$OnPreDrawListener")

class _PreDraw(dynamic_proxy(_OnPreDraw)):
    def __init__(self, fn):
        super().__init__()
        self.fn = fn
        self.failed = False

    def onPreDraw(self):
        try:
            self.fn()
            self.failed = False
        except Exception as e:
            if not self.failed:
                _log("pre-draw error: " + str(e))
            self.failed = True
        return True

_OnAnimUpdate = jclass("android.animation.ValueAnimator$AnimatorUpdateListener")

class _AnimUpdate(dynamic_proxy(_OnAnimUpdate)):
    def __init__(self, fn, on_error=None):
        super().__init__()
        self.fn = fn
        self.on_error = on_error
        self.failed = False

    def onAnimationUpdate(self, anim):
        if self.failed:
            return
        try:
            self.fn(float(anim.getAnimatedFraction()))
        except Exception as e:
            self.failed = True
            _log("animation update error: " + str(e))
            _cleanup(("cancel failed animation", anim.cancel))
            if self.on_error is not None:
                _cleanup(("animation recovery", self.on_error))

_LOG = [None]

def _log(msg):
    try:
        if _LOG[0] is not None:
            _LOG[0](msg)
    except Exception:
        pass

def _cleanup(*tasks):
    """Ошибка одного Android-объекта не должна отменять остальную очистку."""
    for label, action in tasks:
        try:
            action()
        except Exception as e:
            _log("%s: %s" % (label, e))

class _Click(dynamic_proxy(_OnClick)):
    def __init__(self, fn):
        super().__init__()
        self.fn = fn

    def onClick(self, v):
        try:
            self.fn()
        except Exception as e:
            _log("click error: %s" % e)

_OnLongClick = jclass("android.view.View$OnLongClickListener")

class _LongClick(dynamic_proxy(_OnLongClick)):
    def __init__(self, fn):
        super().__init__()
        self.fn = fn

    def onLongClick(self, v):
        try:
            return bool(self.fn())
        except Exception as e:
            _log("long click error: %s" % e)
            return False

_OnTouch = jclass("android.view.View$OnTouchListener")

class _Touch(dynamic_proxy(_OnTouch)):
    def __init__(self, fn):
        super().__init__()
        self.fn = fn

    def onTouch(self, v, ev):
        try:
            return bool(self.fn(v, ev))
        except Exception as e:
            _log("touch error: %s" % e)
            return False

_OnDismiss = jclass("android.content.DialogInterface$OnDismissListener")

class _Dismiss(dynamic_proxy(_OnDismiss)):
    def __init__(self, fn):
        super().__init__()
        self.fn = fn

    def onDismiss(self, dialog):
        try:
            self.fn()
        except Exception:
            pass

class _PopupDismiss(dynamic_proxy(jclass("android.widget.PopupWindow$OnDismissListener"))):
    def __init__(self, fn):
        super().__init__()
        self.fn = fn

    def onDismiss(self):
        self.fn()

class DockMenu:
    """Анимация, снимок под меню и продолжение исходного жеста удержания."""

    def __init__(self, plugin, popup, content, rows, choose, anchor, width, height):
        self.p, self.popup, self.content = plugin, popup, content
        self.rows, self.choose, self.anchor = rows, choose, anchor
        self.anim = None
        self.overlay = self.blur = self.dim = None
        self.bitmap = None
        self.hovered = None
        self.closed = False
        self.dragging = plugin._menu_touch_anchor is anchor
        self.left_anchor = False
        self.width, self.height = width, height
        self.density = anchor.getContext().getResources().getDisplayMetrics().density

    def prepare(self, pivot_x):
        self.content.setPivotX(float(pivot_x))
        self.content.setPivotY(float(self.height))
        root = self.anchor.getRootView()
        self.overlay = root.getOverlay()
        try:
            self.bitmap = jclass("org.telegram.messenger.AndroidUtilities").makeBlurBitmap(root) if _to_bool(self.p.get_setting("menu_blur", True), True) else None
            if self.bitmap is not None:
                self.blur = jclass("android.graphics.drawable.BitmapDrawable")(
                    root.getResources(), self.bitmap)
                self.blur.setBounds(0, 0, root.getWidth(), root.getHeight())
            if self.blur is not None:
                self.overlay.add(self.blur)
        except Exception as e:
            self.p.log("menu blur unavailable: " + str(e))
        self.dim = jclass("android.graphics.drawable.ColorDrawable")(_jc((0, 0, 0)))
        self.dim.setBounds(0, 0, root.getWidth(), root.getHeight())
        self.overlay.add(self.dim)
        self.apply(0.0)
        if self.dragging:
            self.anchor.getParent().requestDisallowInterceptTouchEvent(True)

    def apply(self, fraction):
        if self.closed:
            return
        f = max(0.0, min(1.0, fraction))
        reveal = self.p.number("menu_reveal")
        self.content.setAlpha(float(f if reveal == 2 else min(1.0, f * 3.0)))
        self.content.setScaleY(float(0.74 + 0.26 * f) if reveal == 0 else 1.0)
        self.content.setTranslationY(float(12 * self.density * (1.0 - f)) if reveal != 2 else 0.0)
        for i, (row, _) in enumerate(self.rows):
            delay = 0.22 * (len(self.rows) - 1 - i) / max(1, len(self.rows) - 1) if reveal == 0 else 0.0
            progress = max(0.0, min(1.0, (f - delay) / (1.0 - delay)))
            row.setAlpha(float(1.0 if reveal == 2 else progress))
            row.setTranslationY(float(8 * self.density * (1.0 - progress)) if reveal == 0 else 0.0)
        if self.blur is not None:
            self.blur.setAlpha(round(255 * f))
        if self.dim is not None:
            # У затемнения исходный цвет непрозрачный, нужная альфа задаётся здесь.
            self.dim.setAlpha(round(255 * self.p.number("menu_dim") / 100.0 * f))

    def start(self):
        if not self.p.motion_duration("menu"):
            self.apply(1.0)
            return
        anim = self.anim = jclass("android.animation.ValueAnimator").ofFloat(0.0, 1.0)
        self.p.configure_animation(anim, "menu")

        def update(fraction):
            if not self.closed and self.p._menu is self and self.anim is anim:
                self.apply(fraction)

        anim.addUpdateListener(_AnimUpdate(update, self.p.dismiss_popup))
        anim.start()

    def hit(self, x, y):
        position = jarray(jint)(2)
        self.content.getLocationOnScreen(position)
        if not (position[0] <= x < position[0] + self.content.getWidth() and
                position[1] <= y < position[1] + self.content.getHeight()):
            return None
        for row, entry in self.rows:
            row.getLocationOnScreen(position)
            if (position[0] <= x < position[0] + row.getWidth() and
                    position[1] <= y < position[1] + row.getHeight()):
                return row, entry
        return None

    def drag(self, event):
        if self.closed or not self.dragging:
            return False
        action = int(event.getActionMasked())
        if action in (3, 5, 6) or int(event.getPointerCount()) != 1:
            self.p.dismiss_popup()
            return True
        anchor_position = jarray(jint)(2)
        self.anchor.getLocationOnScreen(anchor_position)
        x, y = float(event.getRawX()), float(event.getRawY())
        if not (anchor_position[0] <= x < anchor_position[0] + self.anchor.getWidth() and
                anchor_position[1] <= y < anchor_position[1] + self.anchor.getHeight()):
            self.left_anchor = True
        if self.left_anchor and self.anim is not None:
            # Проверяем отпускание по окончательной геометрии: масштаб раскрытия
            # иначе сдвигает строки под неподвижным пальцем прямо перед выбором.
            old, self.anim = self.anim, None
            _cleanup(("finish menu reveal", old.cancel))
            self.apply(1.0)
        found = self.hit(x, y)
        row = found[0] if found is not None else None
        if row is not self.hovered:
            if self.hovered is not None:
                self.hovered.setPressed(False)
            self.hovered = row
            if row is not None:
                # Ускоряем завершение раскрытия, когда палец уже дошёл до списка.
                old, self.anim = self.anim, None
                if old is not None:
                    old.cancel()
                self.apply(1.0)
                row.setPressed(True)
                self.p.haptic(row)
        if action == 1:
            self.dragging = False
            self.p._menu_touch_anchor = None
            self.anchor.setPressed(False)
            self.anchor.cancelLongPress()
            self.anchor.getParent().requestDisallowInterceptTouchEvent(False)
            if found is not None:
                self.choose(found[1])
            elif self.left_anchor:
                self.p.dismiss_popup()
            else:
                # Просто отпустили исходную кнопку: меню остаётся для обычного выбора.
                self.popup.setFocusable(True)
                self.popup.update()
        return True

    def close(self):
        if self.closed:
            return
        self.closed = True
        old, self.anim = self.anim, None
        hovered, anchor, overlay = self.hovered, self.anchor, self.overlay
        drawables = (self.blur, self.dim)
        self.overlay = self.blur = self.dim = self.bitmap = None
        self.hovered = self.anchor = None
        self.rows = []
        self.choose = self.content = self.popup = None
        if old is not None:
            _cleanup(("menu animation cleanup", old.cancel))
        if hovered is not None:
            _cleanup(("menu hover cleanup", lambda: hovered.setPressed(False)))
        if anchor is not None:
            _cleanup(("menu anchor cleanup", lambda: anchor.setPressed(False)),
                     ("menu gesture cleanup", lambda: anchor.getParent().requestDisallowInterceptTouchEvent(False)
                      if anchor.getParent() is not None else None))
        if overlay is not None:
            for drawable in drawables:
                if drawable is not None:
                    _cleanup(("menu overlay cleanup", lambda d=drawable: overlay.remove(d)))

class ButtonsEditor:
    """Полноэкранный редактор: превью, кнопки, порядок и готовые наборы."""

    def __init__(self, plugin):
        self.p = plugin
        self.dlg = None
        self._token = None
        self._order_token = None
        self.available = set(plugin._fab_sources)
        self.sel = []
        self.drag = None

    # ---------- утилиты ----------
    def dp(self, v):
        return int(v * self.density)

    def tr(self, ru, en):
        return ru if self.ru else en

    def rr(self, rgb, r):
        g = jclass("android.graphics.drawable.GradientDrawable")()
        g.setShape(0)
        g.setColor(_jc(rgb))
        g.setCornerRadius(float(self.dp(r)))
        return g

    def text(self, s, sp, rgb, medium=False):
        tv = jclass("android.widget.TextView")(self.ctx)
        tv.setText(s)
        tv.setTextSize(2, float(sp))
        tv.setTextColor(_jc(rgb))
        if medium:
            tv.setTypeface(jclass("android.graphics.Typeface").create("sans-serif-medium", 0))
        return tv

    def icon_view(self, key, rgb, selected, size=24):
        iv = jclass("android.widget.ImageView")(self.ctx)
        d = self.p.stock_icon(key, rgb, selected)
        if d is None:
            d = self.p.make_icon(BUTTONS[key][0], rgb, self.dp(size))
        iv.setImageDrawable(d)
        return iv

    def path_icon(self, path, rgb, size=24):
        iv = jclass("android.widget.ImageView")(self.ctx)
        iv.setImageDrawable(self.p.make_icon(path, rgb, self.dp(size)))
        return iv

    def label(self, key):
        return self.p.button_label(key, self.ru)

    def click(self, callback):
        token = self._token
        return _Click(lambda: callback() if self.p._active and token is not None and
                      self._token is token and self.dlg is not None else None)

    def load_colors(self):
        p = self.p
        c = p.compute_colors()
        card = p.theme_color("key_windowBackgroundWhite", (30, 30, 30))
        text = p.theme_color("key_windowBackgroundWhiteBlackText", (255, 255, 255))
        page = p.theme_color("key_windowBackgroundGray", _mix(card, (0, 0, 0), 0.3))
        self.c = {
            "page": page, "card": card, "text": text,
            "sub": _mix(text, card, 0.45), "chip": _mix(card, text, 0.10),
            "ind": c["indicator"], "on_ind": c["sel"], "bar": c["bar"], "unsel": c["unsel"],
            "dark": _lum(card) < 128,
        }

    # ---------- показ ----------
    def show(self):
        p = self.p
        if not p._active:
            return
        try:
            if self.dlg is not None and self.dlg.isShowing():
                return
        except Exception:
            pass
        stage = "activity"
        try:
            act = p.ui_activity()
            if act is None or act.isFinishing() or act.isDestroyed():
                p._last_editor_error = "activity: no active Activity"
                p.log("editor: no active Activity")
                return
            stage = "prepare"
            self.ctx = act
            metrics = act.getResources().getDisplayMetrics()
            self.density = metrics.density
            self.ru = _is_ru()
            self.sel = list(p.enabled_keys())
            self.drag = None
            token = self._token = object()
            self.load_colors()
            stage = "content"
            root = self.build_ui()
            stage = "dialog"
            # У AlertDialog есть собственные поля, предел ширины и ScrollView.
            # Тема Activity даёт непрозрачное окно без этих ограничений.
            styles = jclass("android.R$style")
            theme = styles.Theme_Material_NoActionBar if self.c["dark"] else styles.Theme_Material_Light_NoActionBar
            dialog = self.dlg = jclass("android.app.Dialog")(act, jint(theme))
            dialog.requestWindowFeature(1)  # FEATURE_NO_TITLE
            dialog.setCancelable(True)
            dialog.setCanceledOnTouchOutside(False)
            dialog.setContentView(root, jclass("android.view.ViewGroup$LayoutParams")(-1, -1))
            dialog.setOnDismissListener(_Dismiss(lambda: self.on_dismiss(token)))
            window = dialog.getWindow()
            window.setBackgroundDrawable(jclass("android.graphics.drawable.ColorDrawable")(_jc(self.c["page"])))
            stage = "render"
            errors = self.render()
            if errors:
                raise RuntimeError("; ".join(errors))
            stage = "show"
            dialog.show()
            window.setLayout(-1, -1)  # MATCH_PARENT: поворот и размер окна обрабатывает Android.
            self.after_show()
            p._last_editor_error = None
            p.log("fullscreen editor shown (sel=%s)" % ",".join(self.sel))
        except Exception as e:
            self.dismiss()
            p._last_editor_error = "%s: %s" % (stage, e)
            p.log("editor show error: " + traceback.format_exc())
            self.report_show_error()

    def after_show(self):
        pass

    def report_show_error(self):
        self.p.show_editor_error()

    def on_dismiss(self, token=None):
        if token is not None and token is not self._token:
            return
        dialog = self.dlg
        self.dlg = self._token = None
        self._order_token = None
        self.drag = None
        if dialog is not None:
            _cleanup(("editor listener cleanup", lambda: dialog.setOnDismissListener(None)))
        for name in ("card_main", "card_order", "card_presets"):
            card = getattr(self, name, None)
            setattr(self, name, None)
            if card is not None:
                _cleanup(("editor card cleanup", card.removeAllViews))
        self.rows = []
        self.ctx = self.scroll = None

    def dismiss(self):
        d = self.dlg
        self.dlg = None
        if d is not None:
            _cleanup(("editor listener detach", lambda: d.setOnDismissListener(None)),
                     ("editor dismiss", lambda: d.dismiss() if d.isShowing() else None))
        self.on_dismiss()

    # ---------- каркас ----------
    def build_ui(self):
        ctx, dp, c = self.ctx, self.dp, self.c
        LL = jclass("android.widget.LinearLayout")
        FL = jclass("android.widget.FrameLayout")
        SV = jclass("android.widget.ScrollView")

        root = LL(ctx)
        root.setOrientation(1)
        root.setBackground(self.rr(c["page"], 0))
        root.setFitsSystemWindows(True)

        bar = FL(ctx)
        back = FL(ctx)
        back.setContentDescription(self.tr("Закрыть редактор", "Close the editor"))
        back.setFocusable(True)
        back.addView(self.path_icon(ICON_BACK, c["text"]), FL.LayoutParams(dp(24), dp(24), 17))
        back.setOnClickListener(self.click(self.dismiss))
        lp = FL.LayoutParams(dp(48), dp(48), 8388627)
        lp.setMargins(dp(8), 0, 0, 0)
        bar.addView(back, lp)

        title = self.text(self.tr("Кнопки панели", "Dock buttons"), 18, c["text"], True)
        title.setGravity(17)
        bar.addView(title, FL.LayoutParams(-2, -2, 17))

        reset = FL(ctx)
        reset.setContentDescription(self.tr("Стандартные кнопки", "Default buttons"))
        reset.setFocusable(True)
        reset.addView(self.path_icon(ICON_RESET, c["sub"]), FL.LayoutParams(dp(24), dp(24), 17))
        reset.setOnClickListener(self.click(lambda: self.set_sel(list(DEFAULT_KEYS))))
        lp = FL.LayoutParams(dp(48), dp(48), 8388629)
        lp.setMargins(0, 0, dp(8), 0)
        bar.addView(reset, lp)
        root.addView(bar, LL.LayoutParams(-1, dp(56)))

        self.scroll = SV(ctx)
        self.scroll.setVerticalScrollBarEnabled(False)
        self.scroll.setOverScrollMode(2)  # OVER_SCROLL_NEVER: без растягивания у границ.
        self.scroll.setFillViewport(True)
        content = LL(ctx)
        content.setOrientation(1)
        content.setPadding(dp(12), dp(4), dp(12), dp(24))
        self.scroll.addView(content, FL.LayoutParams(-1, -2))
        root.addView(self.scroll, LL.LayoutParams(-1, 0, 1.0))

        self.card_main = self.new_card(content)
        self.card_order = self.new_card(content)
        self.card_presets = self.new_card(content)
        return root

    def new_card(self, parent):
        LL = jclass("android.widget.LinearLayout")
        card = LL(self.ctx)
        card.setOrientation(1)
        card.setBackground(self.rr(self.c["card"], 24))
        card.setPadding(self.dp(10), self.dp(10), self.dp(10), self.dp(10))
        lp = LL.LayoutParams(-1, -2)
        lp.setMargins(0, 0, 0, self.dp(12))
        parent.addView(card, lp)
        return card

    def render(self):
        if self.dlg is None:
            return []
        self.drag = None
        self.available = set(self.p.discover_fabs())
        errors = []
        for fn in (self.render_main, self.render_order, self.render_presets):
            try:
                fn()
            except Exception as e:
                self.p._last_editor_error = "%s: %s" % (fn.__name__, e)
                errors.append(self.p._last_editor_error)
                self.p.log("editor render error (%s): %s" % (fn.__name__, e))
                self.toast("Ошибка: %s (%s)" % (fn.__name__, e))
        return errors

    # ---------- состояние ----------
    def set_sel(self, keys):
        self.p.log("editor set_sel: " + ",".join(keys))
        self.drag = None
        try:
            self.sel = self.p.save_buttons(keys)
        except Exception as e:
            self.p.log("editor save error: " + str(e))
        self.render_later()

    def toast(self, msg):
        try:
            jclass("android.widget.Toast").makeText(self.ctx, msg, 0).show()
        except Exception:
            pass

    def render_later(self):
        dialog = self.dlg

        def job():
            if self.p._active and dialog is not None and self.dlg is dialog:
                self.render()
        run_on_ui_thread(job, 30)

    def toggle(self, key):
        self.p.log("editor toggle: " + key)
        if key == "search":
            placement = (self.p.number("search_placement") + 1) % 3
            self.p.set_setting("search_placement", placement)
            self.sel = self.p.enabled_keys()
            self.toast((self.tr("Поиск в капсуле", "Search inside the dock"),
                        self.tr("Поиск отдельно справа", "Search on the right"),
                        self.tr("Поиск скрыт", "Search hidden"))[placement])
            self.render_later()
            return
        if key in self.sel:
            if len(self.sel) <= 2:
                jclass("android.widget.Toast").makeText(
                    self.ctx, self.tr("Нужно минимум 2 кнопки", "At least 2 buttons required"), 0).show()
                return
            self.sel.remove(key)
        else:
            self.sel.append(key)
        try:
            self.sel = self.p.save_buttons(self.sel)
        except Exception as e:
            self.p.log("editor save error: " + str(e))
        self.render_later()

    # ---------- карточка: превью + плитки ----------
    def render_main(self):
        ctx, dp = self.ctx, self.dp
        LL = jclass("android.widget.LinearLayout")
        card = self.card_main
        card.removeAllViews()
        hlp = LL.LayoutParams(-1, -2)
        hlp.setMargins(0, 0, 0, dp(10))
        card.addView(self.preview_view(), hlp)

        per_row = self.grid_columns(3) if isinstance(self, DockStudio) else 3
        for r in range(0, len(DEFAULT_ORDER), per_row):
            row = LL(ctx)
            row.setOrientation(0)
            for k in DEFAULT_ORDER[r:r + per_row]:
                row.addView(self.chip(k), self.cell_lp())
            for _ in range(per_row - len(DEFAULT_ORDER[r:r + per_row])):
                row.addView(jclass("android.view.View")(ctx), self.cell_lp())
            card.addView(row, LL.LayoutParams(-1, -2))

    def preview_view(self):
        ctx, dp, c = self.ctx, self.dp, self.c
        LL = jclass("android.widget.LinearLayout")

        holder = LL(ctx)
        holder.setGravity(17)
        holder.setBackground(self.rr(c["page"], 18))
        holder.setPadding(dp(10), dp(10), dp(10), dp(10))
        cap = LL(ctx)
        cap.setOrientation(0)
        cap.setGravity(17)
        cap.setBackground(self.p.bar_background(self.p.compute_colors(), dp))
        cap.setPadding(dp(6), 0, dp(6), 0)
        height = max(40, min(88, self.p.number("height_dp") or DEF_H))
        icon_size = self.p.number("icon_size")
        show_labels = _to_bool(self.p.get_setting("show_labels", True), True)
        preview = [k for k in self.sel if k not in FAB_FIELDS or k in self.available]
        if len(preview) < 2:
            preview.extend(k for k in DEFAULT_KEYS if k not in preview)
            preview = preview[:2]
        selected = next((k for k in preview if k not in NO_LABEL_KEYS), None)
        for k in preview:
            first = k == selected
            item = LL(ctx)
            item.setOrientation(0)
            item.setGravity(17)
            if first:
                item.setBackground(self.p.pill(c["ind"], dp(self.p.number("indicator_radius"))))
                item.setPadding(dp(10), 0, dp(10), 0)
            item.addView(self.icon_view(k, c["on_ind"] if first else c["unsel"], first, icon_size),
                         LL.LayoutParams(dp(icon_size), dp(icon_size)))
            if first and show_labels:
                tv = self.text(self.label(k), self.p.number("label_size"), c["on_ind"], True)
                tv.setSingleLine(True)
                tv.setEllipsize(jclass("android.text.TextUtils$TruncateAt").END)
                tlp = LL.LayoutParams(0, -2, 1.0)
                tlp.setMargins(dp(6), 0, 0, 0)
                item.addView(tv, tlp)
            ilp = LL.LayoutParams(0, dp(max(32, height - 12)), 2.0 if (first and show_labels) else 1.0)
            ilp.setMargins(dp(2), 0, dp(2), 0)
            cap.addView(item, ilp)
        holder.addView(cap, LL.LayoutParams(0, dp(height), 1.0))
        if self.p.number("search_placement") == 1:
            colors = self.p.compute_colors()
            size = dp(self.p.number("search_size"))
            _, foreground = self.p.search_palette(colors)
            search = jclass("android.widget.FrameLayout")(ctx)
            search.setBackground(self.p.search_background(colors, dp, size))
            icon_size = self.p.search_icon_size(size, dp)
            search.addView(self.icon_view("search", foreground, False),
                            jclass("android.widget.FrameLayout").LayoutParams(icon_size, icon_size, 17))
            slp = LL.LayoutParams(size, size)
            slp.leftMargin = dp(self.p.number("search_gap"))
            slp.gravity = 16
            holder.addView(search, slp)
        return holder

    def cell_lp(self, h=80):
        lp = jclass("android.widget.LinearLayout").LayoutParams(0, self.dp(max(h, self.cell_min_height())), 1.0)
        lp.setMargins(self.dp(3), self.dp(3), self.dp(3), self.dp(3))
        return lp

    def cell_min_height(self):
        font_scale = max(1.0, float(self.ctx.getResources().getConfiguration().fontScale))
        return max(80, int(round(56 + 56 * font_scale)))

    def chip(self, key):
        c = self.c
        on = key in self.sel or (key == "search" and self.p.number("search_placement") == 1)
        LL = jclass("android.widget.LinearLayout")
        v = LL(self.ctx)
        v.setOrientation(1)
        v.setGravity(17)
        v.setBackground(self.rr(c["ind"] if on else c["chip"], 16))
        v.setFocusable(True)
        rgb = c["on_ind"] if on else c["unsel"]
        v.addView(self.icon_view(key, rgb, on), LL.LayoutParams(self.dp(24), self.dp(24)))
        label = self.label(key)
        if key == "search" and self.p.number("search_placement") == 1:
            label += self.tr(" · справа", " · right")
        elif key == "search" and self.p.number("search_placement") == 2:
            label += self.tr(" · скрыт", " · hidden")
        unavailable = key in FAB_FIELDS and key not in self.available
        v.setContentDescription(label + (self.tr(", недоступно сейчас", ", currently unavailable") if unavailable else ""))
        tv = self.text(label, 12, rgb, True)
        tv.setSingleLine(False)
        tv.setMaxLines(2)
        tv.setEllipsize(jclass("android.text.TextUtils$TruncateAt").END)
        tv.setGravity(17)
        tlp = LL.LayoutParams(-1, -2)
        tlp.setMargins(0, self.dp(4), 0, 0)
        v.addView(tv, tlp)
        if unavailable:
            status = self.text(self.tr("Сейчас недоступно", "Currently unavailable"), 10, c["sub"])
            status.setSingleLine(False)
            status.setMaxLines(2)
            status.setEllipsize(jclass("android.text.TextUtils$TruncateAt").END)
            status.setGravity(17)
            status.setImportantForAccessibility(2)
            params = LL.LayoutParams(-1, -2)
            params.topMargin = self.dp(2)
            v.addView(status, params)
        v.setMinimumHeight(self.dp(self.cell_min_height()))
        self.p.touch_feedback(v, rgb, self.dp(16))
        v.setOnClickListener(self.click(lambda k=key: self.toggle(k)))
        return v

    # ---------- карточка: порядок вкладок ----------
    def head(self, card, title, sub):
        LL = jclass("android.widget.LinearLayout")
        t = self.text(title, 17, self.c["text"], True)
        t.setPadding(self.dp(6), self.dp(4), self.dp(6), 0)
        card.addView(t, LL.LayoutParams(-2, -2))
        if sub:
            s = self.text(sub, 13, self.c["sub"])
            s.setPadding(self.dp(6), 0, self.dp(6), self.dp(6))
            card.addView(s, LL.LayoutParams(-2, -2))

    def render_order(self):
        ctx, dp, c = self.ctx, self.dp, self.c
        LL = jclass("android.widget.LinearLayout")
        card = self.card_order
        card.removeAllViews()
        self.head(card, self.tr("Порядок вкладок", "Tab order"),
                  self.tr("Потяните ручку справа вверх или вниз", "Drag the handle on the right up or down"))
        font_scale = max(1.0, float(ctx.getResources().getConfiguration().fontScale))
        self.row_h = dp(max(52, 24 + 24 * font_scale))
        self._order_token = object()
        box = LL(ctx)
        box.setOrientation(1)
        self.rows = []
        for i, k in enumerate(self.sel):
            row = LL(ctx)
            row.setOrientation(0)
            row.setGravity(16)
            row.setPadding(dp(10), 0, 0, 0)
            row.setContentDescription(self.label(k))
            row.addView(self.icon_view(k, c["text"], False), LL.LayoutParams(dp(24), dp(24)))
            tv = self.text(self.label(k), 16, c["text"])
            tlp = LL.LayoutParams(0, -2, 1.0)
            tlp.setMargins(dp(14), 0, 0, 0)
            row.addView(tv, tlp)
            handle = jclass("android.widget.FrameLayout")(ctx)
            handle.addView(self.path_icon(ICON_HANDLE, c["sub"]),
                           jclass("android.widget.FrameLayout").LayoutParams(dp(24), dp(24), 17))
            token = self._order_token
            handle.setOnTouchListener(_Touch(lambda v, ev, idx=i, t=token:
                self.on_handle(idx, ev) if self.p._active and t is not None and t is self._order_token and self.dlg is not None else False))
            row.addView(handle, LL.LayoutParams(dp(56), -1))
            box.addView(row, LL.LayoutParams(-1, self.row_h))
            self.rows.append(row)
        card.addView(box, LL.LayoutParams(-1, -2))

    def on_handle(self, i, ev):
        if self.dlg is None or not self.p._active or not 0 <= i < len(self.rows):
            return False
        act = int(ev.getActionMasked())
        if act in (5, 6) or int(ev.getPointerCount()) != 1:
            act = 3
        n = len(self.rows)
        H = float(self.row_h)
        if act == 0:  # DOWN
            self.drag = {"i": i, "y0": float(ev.getRawY()), "t": i}
            row = self.rows[i]
            row.setBackground(self.rr(self.c["chip"], 14))
            row.setTranslationZ(float(self.dp(6)))
            self.scroll.requestDisallowInterceptTouchEvent(True)
            return True
        d = self.drag
        if d is None:
            if act in (1, 3):
                try:
                    self.scroll.requestDisallowInterceptTouchEvent(False)
                except Exception:
                    pass
            return False
        i = d["i"]
        if act == 2:  # MOVE
            dy = float(ev.getRawY()) - d["y0"]
            dy = max(-i * H, min((n - 1 - i) * H, dy))
            self.rows[i].setTranslationY(dy)
            t = max(0, min(n - 1, int(round(i + dy / H))))
            if t != d["t"]:
                d["t"] = t
                for j, r in enumerate(self.rows):
                    if j == i:
                        continue
                    ty = 0.0
                    if i < t and i < j <= t:
                        ty = -H
                    elif t < i and t <= j < i:
                        ty = H
                    r.animate().translationY(ty).setDuration(120).start()
            return True
        if act in (1, 3):  # UP / CANCEL
            self.drag = None
            self.scroll.requestDisallowInterceptTouchEvent(False)
            t = d["t"] if act == 1 else i
            if t != i:
                new = list(self.sel)
                new.insert(t, new.pop(i))
                self.set_sel(new)
            else:
                self.render_later()
            return True
        return True

    # ---------- карточка: готовые наборы ----------
    def render_presets(self):
        ctx = self.ctx
        LL = jclass("android.widget.LinearLayout")
        card = self.card_presets
        card.removeAllViews()
        self.head(card, self.tr("Готовые наборы", "Presets"),
                  self.tr("Заменят кнопки и их порядок", "Replace buttons and their order"))
        per_row = self.grid_columns(3) if isinstance(self, DockStudio) else 3
        for r in range(0, len(PRESETS), per_row):
            row = LL(ctx)
            row.setOrientation(0)
            part = PRESETS[r:r + per_row]
            for ru_name, en_name, keys in part:
                row.addView(self.preset_tile(ru_name if self.ru else en_name, keys), self.cell_lp(64))
            for _ in range(per_row - len(part)):
                row.addView(jclass("android.view.View")(ctx), self.cell_lp(64))
            card.addView(row, LL.LayoutParams(-1, -2))

    def plural(self, n):
        if not self.ru:
            return "%d button%s" % (n, "" if n == 1 else "s")
        if n % 10 == 1 and n % 100 != 11:
            w = "кнопка"
        elif 2 <= n % 10 <= 4 and not 12 <= n % 100 <= 14:
            w = "кнопки"
        else:
            w = "кнопок"
        return "%d %s" % (n, w)

    def preset_tile(self, name, keys):
        c = self.c
        on = (list(keys) == list(self.sel))
        LL = jclass("android.widget.LinearLayout")
        v = LL(self.ctx)
        v.setOrientation(1)
        v.setGravity(17)
        v.setBackground(self.rr(c["ind"] if on else c["chip"], 16))
        fg = c["on_ind"] if on else c["text"]
        t1 = self.text(name, 13, fg, True)
        t1.setSingleLine(True)
        t1.setGravity(17)
        v.addView(t1, LL.LayoutParams(-2, -2))
        t2 = self.text(self.plural(len(keys)), 11, fg if on else c["sub"])
        t2.setGravity(17)
        v.addView(t2, LL.LayoutParams(-2, -2))
        v.setClickable(True)
        v.setFocusable(True)
        v.setContentDescription(name + ", " + self.plural(len(keys)))
        self.p.touch_feedback(v, fg, self.dp(16))
        v.setOnClickListener(self.click(lambda nm=name, ks=list(keys): self.apply_preset(nm, ks)))
        return v

    def apply_preset(self, name, keys):
        self.p.log("editor preset: %s -> %s" % (name, ",".join(keys)))
        self.toast(self.tr("Набор «%s»", "Preset “%s”") % name)
        self.set_sel(keys)

class _Slider(dynamic_proxy(jclass("android.widget.SeekBar$OnSeekBarChangeListener"))):
    def __init__(self, changed, stopped):
        super().__init__()
        self.changed, self.stopped = changed, stopped
        self.tracking = False

    def onProgressChanged(self, view, progress, from_user):
        if from_user:
            _cleanup(("settings slider progress", lambda: self.changed(int(progress))))
            # Клавиши и TalkBack меняют progress без начала/конца жеста.
            if not self.tracking:
                _cleanup(("settings slider keyboard commit", lambda: self.stopped(int(progress))))

    def onStartTrackingTouch(self, view):
        self.tracking = True

    def onStopTrackingTouch(self, view):
        self.tracking = False
        _cleanup(("settings slider commit", lambda: self.stopped(int(view.getProgress()))))

class _TextChanged(dynamic_proxy(jclass("android.text.TextWatcher"))):
    def __init__(self, changed):
        super().__init__()
        self.changed = changed

    def beforeTextChanged(self, text, start, count, after):
        pass

    def onTextChanged(self, text, start, before, count):
        _cleanup(("settings text change", lambda: self.changed(str(text))))

    def afterTextChanged(self, editable):
        pass

class LiveDockPreview:
    """Изолированные View используют математику, drawable и анимации настоящей панели."""

    def __init__(self, studio, values):
        self.studio, self.plugin, self.values = studio, studio.p, dict(values)
        self._active, self._gen, self._lifetime = True, 0, object()
        self._density = studio.density
        self._stock, self._tabs = None, []
        self._icon_src, self._fab_sources = {}, {}
        self._anim = self._search_anim = self._popup = self._menu = self._menu_touch_anchor = None
        self._painted = self._applied = self._indicator_bounds = self._indicator_size = None
        self._stock_alpha = 1.0
        self._search_progress = self._search_target = 1.0
        self._search_interactive = None
        self._views, self._icon_pairs, self._slots = [], [], []
        self._label_ws, self._label_full_ws, self._label_holders, self._prog = [], [], [], []
        self._keys = self.enabled_keys()
        self._icons = [BUTTONS[key][0] for key in self._keys]
        self._sel = next((i for i, key in enumerate(self._keys) if key == getattr(studio, "_preview_key", "chats") and key not in NO_LABEL_KEYS),
                         next((i for i, key in enumerate(self._keys) if key not in NO_LABEL_KEYS), -1))
        self._pre_draw = None
        self._panel = self._bar_host = None

    def __getattr__(self, name):
        if name in ("theme_color", "is_dark_theme", "native_tab_color", "touch_scale_feedback"):
            return getattr(self.plugin, name)
        method = getattr(type(self.plugin), name, None)
        if callable(method):
            return method.__get__(self, type(self))
        raise AttributeError(name)

    def get_setting(self, key, default=None):
        return self.values.get(key, default)

    def set_setting(self, *args, **kwargs):
        raise RuntimeError("preview cannot write settings")

    def log(self, message):
        self.plugin.log("preview: " + str(message))

    def current_account(self):
        return 0

    def report(self, key):
        if self._active:
            self.studio.live_status.setText(self.studio.tr("Проверка: %s", "Preview: %s") % self.button_label(key))

    def menu_entries(self, key):
        keys = ("search", "archive", "saved") if key in ("chats", "search") else ("compose", "story") if key in FAB_FIELDS else (key, "saved")
        entries = [{"id": item, "label": self.tr("Пример: %s", "Sample: %s") % self.button_label(item), "icon": item,
                    "action": lambda item=item: self.report(item)} for item in dict.fromkeys(keys)]
        if key == "settings":
            entries.append({"id": "editor", "label": self.tr("Настроить панель · пример", "Customize the dock · sample"),
                            "icon": "settings", "action": lambda: self.report("settings")})
        return entries

    def select(self, index):
        if not self._active or not 0 <= index < len(self._keys):
            return
        self.dismiss_popup()
        key = self._keys[index]
        self.report(key)
        if key not in NO_LABEL_KEYS:
            self.studio._preview_key = key
            self.refresh_selection(idx=index)

    def build(self):
        ui, ctx = self.studio, self.studio.ctx
        dp = ui.dp
        LL, FL, IV, TV = (jclass("android.widget." + name) for name in ("LinearLayout", "FrameLayout", "ImageView", "TextView"))
        metrics = ctx.getResources().getDisplayMetrics()
        width = max(120, int((ui._layout_width or metrics.widthPixels) / ui.density) - 88)
        width = min(width, self.number("width_dp") or width)
        height = max(48, self.number("height_dp") or DEF_H)
        self._icon_px, self._dp6 = dp(self.number("icon_size")), dp(self.number("label_gap"))
        panel = self._panel = LL(ctx)
        panel.setOrientation(0)
        panel.setGravity(16)
        panel.setLayoutDirection(0)
        panel.setClipChildren(False)
        self._lp = LL.LayoutParams(dp(width), dp(height))
        panel.setLayoutParams(self._lp)
        colors = self._colors = self.compute_colors()
        self._search_size = dp(min(height, self.number("search_size"))) if self.number("search_placement") == 1 else 0
        self._search_gap = dp(self.number("search_gap")) if self._search_size else 0
        self._search = self._search_image = self._search_holder = None
        bar_width = max(dp(44), dp(width) - self._search_size - self._search_gap)
        scroller = self._scroller = jclass("android.widget.HorizontalScrollView")(ctx)
        scroller.setHorizontalScrollBarEnabled(False)
        scroller.setFillViewport(True)
        scroller.setOverScrollMode(2)
        scroller.setClipToOutline(True)
        scroller.setBackground(self.bar_background(colors, dp))
        scroller.setElevation(float(dp(self.number("elevation"))))
        host = self._bar_host = FL(ctx)
        bar = self._bar = LL(ctx)
        bar.setOrientation(0)
        bar.setGravity(17)
        bar.setPadding(dp(self.number("bar_padding")), 0, dp(self.number("bar_padding")), 0)
        self._indicator = self.indicator_background(colors, dp)
        self._indicator_layer = jclass("android.graphics.drawable.LayerDrawable")(jarray(jclass("android.graphics.drawable.Drawable"))([self._indicator]))
        host.setBackground(self._indicator_layer)
        labels = _to_bool(self.get_setting("show_labels", True), True)
        for index, key in enumerate(self._keys):
            slot = FL(ctx)
            slot.setContentDescription(self.button_label(key) + ui.tr(" · предпросмотр", " · preview"))
            slot.setFocusable(True)
            self.touch_feedback(slot, colors["unsel"], dp(24))
            col = LL(ctx)
            col.setGravity(17)
            col.setClipChildren(False)
            col.setImportantForAccessibility(4)
            wrap = FL(ctx)
            wrap.setClipChildren(False)
            image = IV(ctx)
            wrap.addView(image, FL.LayoutParams(self._icon_px, self._icon_px, 17))
            col.addView(wrap, LL.LayoutParams(self._icon_px, self._icon_px))
            label = TV(ctx)
            label.setText(self.button_label(key))
            label.setTextSize(2, float(self.number("label_size")))
            label.setSingleLine(True)
            label.setEllipsize(jclass("android.text.TextUtils$TruncateAt").END)
            self.configure_label(label)
            label.measure(0, 0)
            full_width = int(label.getMeasuredWidth()) + dp(2) if labels and key not in NO_LABEL_KEYS else 0
            if not full_width:
                label.setVisibility(8)
            label_holder = FL(ctx)
            label_holder.setClipChildren(True)
            label_holder.addView(label, FL.LayoutParams(full_width, -2, 19))
            col.addView(label_holder, LL.LayoutParams(0, -1))
            inset = min(dp(self.number("indicator_inset")), max(0, (dp(height) - dp(24)) // 2))
            lp = FL.LayoutParams(-1, -1, 17)
            lp.setMargins(dp(2), inset, dp(2), inset)
            slot.addView(col, lp)
            slot.setOnClickListener(_Click(lambda index=index: self.select(index)))
            slot.setOnLongClickListener(_LongClick(lambda key=key, slot=slot: self.show_tab_menu(key, slot) if self._active else False))
            slot.setOnTouchListener(_Touch(lambda view, event: self.on_menu_anchor_touch(view, event, panel)))
            lp = LL.LayoutParams(0, -1, 1.0)
            lp.rightMargin = dp(self.number("button_gap")) if index < len(self._keys) - 1 else 0
            bar.addView(slot, lp)
            self._slots.append(slot)
            self._views.append((wrap, image, label))
            self._icon_pairs.append(None)
            self._label_full_ws.append(full_width)
            self._label_ws.append(full_width)
            self._label_holders.append(label_holder)
        row_width = max(bar_width, self.minimum_row_width(dp))
        host.setMinimumWidth(row_width)
        bar.setMinimumWidth(row_width)
        host.addView(bar, FL.LayoutParams(row_width, -1))
        scroller.addView(host, FL.LayoutParams(row_width, -1))
        panel.addView(scroller, LL.LayoutParams(bar_width, -1))
        self._row_inner = row_width - self.row_reserve(dp)
        self.layout_weights(self._row_inner, dp)
        if self._search_size:
            self._search_holder = holder = FL(ctx)
            self._search = search = FL(ctx)
            search.setBackground(self.search_background(colors, dp, self._search_size))
            self.search_feedback(search, colors, dp, self._search_size)
            search.setContentDescription(ui.tr("Поиск · предпросмотр", "Search · preview"))
            search.setFocusable(True)
            self._search_image = image = IV(ctx)
            _, foreground = self.search_palette(colors)
            px = self.search_icon_size(self._search_size, dp)
            image.setImageDrawable(self.stock_icon("search", foreground) or self.make_icon(ICON_SEARCH, foreground, px))
            search.addView(image, FL.LayoutParams(px, px, 17))
            search.setOnClickListener(_Click(lambda: self.report("search")))
            search.setOnLongClickListener(_LongClick(lambda: self.show_tab_menu("search", search) if self._active else False))
            search.setOnTouchListener(_Touch(lambda view, event: self.on_menu_anchor_touch(view, event, panel)))
            holder.addView(search, FL.LayoutParams(self._search_size, self._search_size, 21))
            panel.addView(holder, LL.LayoutParams(self._search_size + self._search_gap, self._search_size))
            self.sync_search_interaction()
        self.refresh_selection(force=True)
        self._pre_draw = _PreDraw(self.sync_indicator)
        host.getViewTreeObserver().addOnPreDrawListener(self._pre_draw)
        return panel

    def close(self):
        self._active = False
        self._gen += 1
        self.dismiss_popup()
        for animation in (self._anim, self._search_anim):
            if animation is not None:
                _cleanup(("preview animation cleanup", animation.cancel))
        if self._bar_host is not None and self._pre_draw is not None:
            observer = self._bar_host.getViewTreeObserver()
            if observer.isAlive():
                observer.removeOnPreDrawListener(self._pre_draw)
        self._anim = self._search_anim = self._pre_draw = None

class DockStudio(ButtonsEditor):
    """Настройки по задачам, общие виджеты и локальная библиотека конфигов."""

    def __init__(self, plugin):
        super().__init__(plugin)
        self.page = "home"
        self.history = []
        self.incoming = None
        self.edit = None
        self.input = None
        self._page_token = None
        self._page_anim = None
        self._transition_direction = None
        self._back_swipe = None
        self._render_job = None
        self._back_dispatcher = self._back_callback = None
        self.controls = {}
        self._input_edit = None
        self._rendered_page = None
        self._scroll_restore = None
        self._layout_width = None
        self._layout_listener = None
        self.input_error = None
        self.profile_id = self.style_id = self.field_group = self.choice = self.reorder_key = None
        self._focus_targets = {}
        self._restore_focus = None
        self._shape_undo_saved = False
        self.color_draft = self.icon_draft = self.parts = None
        self.query = ""
        self.search_key = None
        self.search_field = self.color_field = None
        self._color_job = self._search_job = None
        self._live_preview = None

    def mount_fragment(self, host):
        """Use exactly the existing Studio layout, without a separate Android window."""
        self.host = host
        self.ctx = self.p.ui_activity()
        self.density = self.ctx.getResources().getDisplayMetrics().density
        self.ru = _is_ru()
        self.sel = list(self.p.enabled_keys())
        self._token = object()
        self.load_colors()
        # The existing page/callback guards use dlg as a lifetime identity.
        # In a fragment that identity is the host, never an Android Dialog.
        self.dlg = host
        try:
            root = self.build_ui()
            root.setFitsSystemWindows(False)  # Insets belong to the Telegram fragment.
            errors = self.render()
            if errors:
                raise RuntimeError("; ".join(errors))
            return root
        except Exception:
            self.unmount_fragment()
            raise

    def unmount_fragment(self):
        self.host = None
        self.dlg = None
        self.on_dismiss()

    def dismiss(self):
        host = getattr(self, "host", None)
        if host is not None:
            self.hide_keyboard()
            host.closeStudio()
        else:
            super().dismiss()

    def has_inner_back(self):
        return bool(self.history or self.page != "home")

    def report_show_error(self):
        self.p._dialog(self.tr("Не удалось открыть настройки", "Could not open settings"),
                       self.tr("Попробуйте открыть их ещё раз. Подробности: ", "Try opening them again. Details: ") + str(self.p._last_editor_error),
                       lambda: self.p.open_studio(), self.tr("Повторить", "Try again"))

    def load_colors(self):
        super().load_colors()
        # Меню берёт поверхности из темы, а акцент — из выбранного цвета панели.
        # Нечитаемые пользовательские цвета самой панели не мешают её исправить.
        accent = _parse_hex(self.p.get_setting("accent_color", "")) or self.p.native_tab_color(True) or self.p.theme_color(
            "key_windowBackgroundWhiteBlueText", (51, 144, 236))
        self.c["accent"] = _readable(accent, self.c["card"])
        self.c["chip"] = _mix(self.c["card"], self.c["text"], 0.065 if self.c["dark"] else 0.045)
        self.c["line"] = _mix(self.c["card"], self.c["text"], 0.16 if self.c["dark"] else 0.10)
        self.c["ind"] = _mix(self.c["card"], accent, 0.22 if self.c["dark"] else 0.12)
        self.c["on_ind"] = _readable(accent, self.c["ind"])
        self.c["stage"] = _mix(self.c["page"], accent, 0.10 if self.c["dark"] else 0.045)
        self.c["danger"] = _readable((231, 104, 116) if self.c["dark"] else (179, 49, 68), self.c["card"])
        self.c["danger_bg"] = _mix(self.c["card"], self.c["danger"], 0.10)
        self.c["text"] = _readable(self.c["text"], self.c["card"])
        self.c["sub"] = _readable(self.c["sub"], self.c["card"])
        self.c["on_ind"] = _readable(self.c["on_ind"], self.c["ind"])
        self.c["unsel"] = _readable(self.c["unsel"], self.c["chip"])

    def surface(self, color, radius=24, edge=None):
        drawable = self.rr(color, radius)
        drawable.setStroke(max(1, self.dp(1)), _jc(self.c["line"] if edge is None else edge))
        return drawable

    def new_card(self, parent):
        LL = jclass("android.widget.LinearLayout")
        card = LL(self.ctx)
        card.setOrientation(1)
        card.setBackground(self.surface(self.c["card"], 26))
        card.setPadding(self.dp(16), self.dp(16), self.dp(16), self.dp(16))
        params = LL.LayoutParams(-1, -2)
        params.bottomMargin = self.dp(16)
        parent.addView(card, params)
        return card

    def head(self, card, title, sub):
        LL = jclass("android.widget.LinearLayout")
        label = self.text(title, 19, self.c["text"], True)
        self.accessibility(label, "setAccessibilityHeading", True)
        params = LL.LayoutParams(-1, -2)
        params.setMargins(self.dp(2), self.dp(2), self.dp(2), self.dp(10 if not sub else 4))
        card.addView(label, params)
        if sub:
            background = self.c["page"] if card is self.content else self.c["card"]
            text = self.text(sub, 13, _readable(self.c["sub"], background))
            params = LL.LayoutParams(-1, -2)
            params.setMargins(self.dp(2), 0, self.dp(2), self.dp(12))
            card.addView(text, params)

    def brand_mark(self):
        LL, FL = jclass("android.widget.LinearLayout"), jclass("android.widget.FrameLayout")
        mark = LL(self.ctx)
        mark.setGravity(16)
        mark.setImportantForAccessibility(4)
        bar = LL(self.ctx)
        bar.setGravity(17)
        bar.setPadding(self.dp(4), self.dp(4), self.dp(4), self.dp(4))
        bar.setBackground(self.rr(self.c["accent"], 12))
        for index in range(3):
            dot = jclass("android.view.View")(self.ctx)
            dot.setBackground(self.rr(_readable((255, 255, 255), self.c["accent"]), 4))
            params = LL.LayoutParams(self.dp(12 if index == 0 else 4), self.dp(4))
            params.setMargins(self.dp(2), 0, self.dp(2), 0)
            bar.addView(dot, params)
        mark.addView(bar, LL.LayoutParams(self.dp(44), self.dp(20)))
        dot = FL(self.ctx)
        dot.setBackground(self.rr(self.c["accent"], 8))
        params = LL.LayoutParams(self.dp(12), self.dp(12))
        params.leftMargin = self.dp(4)
        mark.addView(dot, params)
        return mark

    def icon_badge(self, path, color=None, background=None):
        FL = jclass("android.widget.FrameLayout")
        badge = FL(self.ctx)
        badge.setImportantForAccessibility(4)
        badge.setBackground(self.rr(background or self.c["ind"], 16))
        badge.addView(self.path_icon(path, color or self.c["on_ind"], 22), FL.LayoutParams(self.dp(22), self.dp(22), 17))
        return badge

    def after_show(self):
        studio, token = self, self._token
        self.dlg.getWindow().setSoftInputMode(16)  # ADJUST_RESIZE
        try:
            class Back(dynamic_proxy(jclass("android.window.OnBackInvokedCallback"))):
                def onBackInvoked(self):
                    if studio.p._active and studio._token is token:
                        studio.back()
            self._back_callback = Back()
            self._back_dispatcher = self.dlg.getOnBackInvokedDispatcher()
            self._back_dispatcher.registerOnBackInvokedCallback(0, self._back_callback)
        except Exception:
            self._back_dispatcher = self._back_callback = None
        class Key(dynamic_proxy(jclass("android.content.DialogInterface$OnKeyListener"))):
            def onKey(self, dialog, key_code, event):
                if int(key_code) != 4 or studio._token is not token:
                    return False
                if int(event.getAction()) == 1:
                    studio.back()
                return True
        self.dlg.setOnKeyListener(Key())

    def click(self, callback):
        token, lifetime = self._page_token, self.p._lifetime

        def action():
            if not self.p._active or self.p._lifetime is not lifetime or self.dlg is None or token is not self._page_token:
                return
            try:
                callback()
            except Exception as e:
                self.p.log("settings action error: " + traceback.format_exc())
                self.p._dialog(self.tr("Не получилось", "Could not complete the action"), str(e))
        return _Click(action)

    @staticmethod
    def accessibility(view, method, value):
        # Эти свойства появились в API 28/30. Остальные функции меню доступны
        # и на старых Android; отсутствие свойства не мешает работе.
        try:
            getattr(view, method)(value)
        except Exception:
            pass

    def control(self, view, key, background, radius=18):
        self._focus_targets[key] = view
        self.p.touch_feedback(view, _readable(self.c["text"], background), self.dp(radius))
        view.setOnTouchListener(_Touch(lambda target, event: self.control_touch(target, event)))
        fallback = view.getForeground()
        ring = self.rr(background, radius)
        ring.setColor(jint(0))
        ring.setStroke(max(1, self.dp(2)), _jc(_readable(self.c["text"], background)))
        states = jclass("android.graphics.drawable.StateListDrawable")()
        states.addState(jarray(jint)([16842910, 16842908]), ring)  # enabled, focused
        states.addState(jarray(jint)([]), fallback or jclass("android.graphics.drawable.ColorDrawable")(jint(0)))
        view.setForeground(states)
        return view

    def control_touch(self, view, event):
        self.p.touch_scale_feedback(view, event)
        return self.handle_back_swipe(view, event)

    def bind_back_swipe(self, view, edge_only=False):
        view.setOnTouchListener(_Touch(lambda target, event: self.handle_back_swipe(target, event, edge_only)))

    def back_swipe_edge_x(self, event):
        try:
            position = jarray(jint)(2)
            self.root.getLocationOnScreen(position)
            return float(event.getRawX()) - float(position[0])
        except Exception:
            try:
                return float(event.getX())
            except Exception:
                return float("inf")

    def back_swipe_slop(self, view):
        try:
            configuration = jclass("android.view.ViewConfiguration").get(view.getContext())
            return max(1.0, float(configuration.getScaledTouchSlop()))
        except Exception:
            return float(self.dp(8))

    def handle_back_swipe(self, view, event, edge_only=False):
        action = int(event.getActionMasked())
        if action == 0:  # ACTION_DOWN
            if self.dlg is None or not self.p._active:
                self._back_swipe = None
                return False
            if edge_only and self.back_swipe_edge_x(event) > self.dp(32):
                self._back_swipe = None
                return False
            self._back_swipe = {
                "view": view, "x": float(event.getX()), "y": float(event.getY()),
                "token": self._page_token, "axis": None, "recognized": False,
                "slop": self.back_swipe_slop(view),
            }
            return False
        state = self._back_swipe
        if state is None or state["view"] is not view:
            return False
        if action == 2:  # ACTION_MOVE
            dx = float(event.getX()) - state["x"]
            dy = float(event.getY()) - state["y"]
            if state["axis"] is None and max(abs(dx), abs(dy)) > state["slop"]:
                if abs(dx) >= abs(dy) * 1.25:
                    state["axis"] = "horizontal"
                elif abs(dy) >= abs(dx) * 1.25:
                    state["axis"] = "vertical"
            if (not state["recognized"] and state["axis"] == "horizontal" and
                    state["token"] is self._page_token and self.page != "home" and
                    dx >= self.dp(64)):
                state["recognized"] = True
                _cleanup(("cancel tap after back swipe", view.cancelLongPress),
                         ("clear pressed state after back swipe", lambda: view.setPressed(False)))
            return state["recognized"]
        if action == 1:  # ACTION_UP
            self._back_swipe = None
            if state["recognized"] and state["token"] is self._page_token and self.page != "home":
                self.back()
                return True
            return False
        if action in (3, 5, 6):  # ACTION_CANCEL / ACTION_POINTER_DOWN / ACTION_POINTER_UP
            recognized = state["recognized"]
            self._back_swipe = None
            return recognized
        return state["recognized"]

    def focused_control(self):
        return next((key for key, view in self._focus_targets.items() if view.isFocused()), None)

    def build_ui(self):
        LL, FL = jclass("android.widget.LinearLayout"), jclass("android.widget.FrameLayout")
        font_scale = max(1.0, float(self.ctx.getResources().getConfiguration().fontScale))
        done_width = self.dp(max(88, 56 * font_scale))
        root = self.root = LL(self.ctx)
        root.setOrientation(1)
        root.setClickable(True)
        self.bind_back_swipe(root)
        root.setBackground(self.rr(self.c["page"], 0))
        root.setFitsSystemWindows(True)
        bar = FL(self.ctx)
        bar.setClickable(True)
        self.bind_back_swipe(bar)
        back = self.back_button = FL(self.ctx)
        back.setContentDescription(self.tr("Назад", "Back"))
        back.setFocusable(True)
        back.addView(self.path_icon(ICON_BACK, self.c["text"]), FL.LayoutParams(self.dp(24), self.dp(24), 17))
        back.setOnClickListener(ButtonsEditor.click(self, self.back))
        self.control(back, ("toolbar", "back"), self.c["page"], 16)
        bar.addView(back, FL.LayoutParams(self.dp(56), -1, 8388627))
        self.title = self.text("Floating Dock", 18, self.c["text"], True)
        self.title.setSingleLine(True)
        self.title.setEllipsize(jclass("android.text.TextUtils$TruncateAt").END)
        self.title.setGravity(17)
        title_lp = FL.LayoutParams(-1, -1)
        title_lp.setMargins(self.dp(56), 0, done_width + self.dp(4), 0)
        bar.addView(self.title, title_lp)
        done = self.done = self.text(self.tr("Готово", "Done"), 14, self.c["text"], True)
        done.setGravity(17)
        done.setSingleLine(True)
        done.setFocusable(True)
        done.setOnClickListener(ButtonsEditor.click(self, self.finish))
        self.control(done, ("toolbar", "done"), self.c["page"], 16)
        bar.addView(done, FL.LayoutParams(done_width, -1, 8388629))
        root.addView(bar, LL.LayoutParams(-1, self.dp(max(56, 24 + 22 * font_scale))))
        self.scroll = jclass("android.widget.ScrollView")(self.ctx)
        self.scroll.setOverScrollMode(2)
        self.scroll.setFillViewport(True)
        self.scroll.setVerticalScrollBarEnabled(False)
        self.scroll.setDescendantFocusability(131072)  # FOCUS_BEFORE_DESCENDANTS
        self.scroll.setFocusableInTouchMode(True)
        self.bind_back_swipe(self.scroll)
        self.content = LL(self.ctx)
        self.content.setOrientation(1)
        self.content.setClickable(True)
        self.bind_back_swipe(self.content)
        self.content.setPadding(self.dp(16), self.dp(8), self.dp(16), self.dp(28))
        self.scroll.addView(self.content, FL.LayoutParams(-1, -2))
        root.addView(self.scroll, LL.LayoutParams(-1, 0, 1.0))
        studio, token = self, self._token

        class Layout(dynamic_proxy(jclass("android.view.View$OnLayoutChangeListener"))):
            def onLayoutChange(self, view, left, top, right, bottom, old_left, old_top, old_right, old_bottom):
                width = int(right) - int(left)
                if studio._token is token and width > 0 and width != studio._layout_width:
                    previous, studio._layout_width = studio._layout_width, width
                    if previous is not None:
                        studio.render_later()
        self._layout_listener = Layout()
        root.addOnLayoutChangeListener(self._layout_listener)
        return root

    def on_dismiss(self, token=None):
        if token is not None and token is not self._token:
            return
        self.cancel_page_animation()
        self.close_live_preview()
        self._color_job = self._search_job = None
        self.color_draft = self.icon_draft = self.parts = None
        self.search_field = self.color_field = None
        self._back_swipe = None
        self._transition_direction = None
        self._page_token = None
        self._render_job = None
        self.cancel_scroll_restore()
        if self._back_dispatcher is not None and self._back_callback is not None:
            _cleanup(("settings back callback cleanup", lambda: self._back_dispatcher.unregisterOnBackInvokedCallback(self._back_callback)))
        self._back_dispatcher = self._back_callback = None
        if getattr(self, "root", None) is not None and self._layout_listener is not None:
            _cleanup(("settings layout listener cleanup", lambda: self.root.removeOnLayoutChangeListener(self._layout_listener)))
        self._layout_listener = self._layout_width = None
        self.controls.clear()
        self._focus_targets.clear()
        self._restore_focus = None
        self._shape_undo_saved = False
        self.history = []
        self.edit = None
        self.input = None
        self._input_edit = self.input_error = self._rendered_page = None
        self.incoming = None
        content = getattr(self, "content", None)
        if content is not None:
            _cleanup(("settings content cleanup", content.removeAllViews))
        self.content = self.root = self.title = self.done = self.back_button = None
        super().on_dismiss(token)

    def capture_input(self):
        if self.input is not None and self.edit is not None and self._input_edit is self.edit:
            self.edit["draft"] = str(self.input.getText())
            self.edit["selection"] = (int(self.input.getSelectionStart()), int(self.input.getSelectionEnd()))

    def page_state(self):
        self.capture_input()
        state = {key: getattr(self, key, None) for key in ("page", "profile_id", "style_id", "field_group", "choice", "reorder_key", "incoming", "query", "search_key")}
        for key in ("color_draft", "icon_draft", "parts"):
            value = getattr(self, key, None)
            state[key] = dict(value) if value is not None else None
        state["edit"] = dict(self.edit) if self.edit is not None else None
        state["scroll"] = self.scroll_position()
        state["focus"] = self.focused_control()
        return state

    def scroll_position(self):
        if self._scroll_restore is not None:
            return self._scroll_restore[3]
        return int(self.scroll.getScrollY()) if self.scroll is not None else 0

    def restore_page(self, state):
        if isinstance(state, str):  # Корневые маршруты, открытые из SDK или файла.
            state = {"page": state, "scroll": 0}
        self.input = self._input_edit = None
        self._restore_focus = state.get("focus")
        for key in ("page", "profile_id", "style_id", "field_group", "choice", "reorder_key", "incoming", "edit", "color_draft", "icon_draft", "parts", "query", "search_key"):
            setattr(self, key, state.get(key))
        self.render(scroll_y=state.get("scroll", 0))

    def navigate(self, page):
        self.history.append(self.page_state())
        self._transition_direction = -1
        self.page = page
        self.render(scroll_y=0)

    def back(self):
        if self.history:
            self.hide_keyboard()
            self._transition_direction = 1
            self.restore_page(self.history.pop())
        elif self.page != "home":
            self.hide_keyboard()
            self._transition_direction = 1
            self.page = "home"
            self.edit = self.incoming = None
            self.render(scroll_y=0)
        else:
            self.dismiss()

    def finish(self):
        if self.page == "input":
            self.submit_input()
        elif self.page == "color":
            self.commit_color()
        elif self.page == "icon":
            self.commit_icon()
        else:
            self.hide_keyboard()
            self.dismiss()

    def hide_keyboard(self):
        field = self.input or self.color_field or self.search_field
        if field is not None and self.ctx is not None:
            _cleanup(("settings keyboard hide", lambda: self.ctx.getSystemService("input_method").hideSoftInputFromWindow(field.getWindowToken(), 0)))

    def render(self, scroll_y=None):
        if self.dlg is None:
            return []
        self.capture_input()
        same_page = self._rendered_page == self.page
        transition_direction = self._transition_direction
        self._transition_direction = None
        if not same_page and self._rendered_page is not None and transition_direction is None:
            transition_direction = -1
        self.cancel_page_animation()
        focus_key = self.focused_control() if same_page else self._restore_focus
        self._restore_focus = None
        if scroll_y is None:
            scroll_y = self.scroll_position() if self._rendered_page == self.page else 0
        self.cancel_scroll_restore()
        try:
            self.close_live_preview()
            self.search_field = self.color_field = None
            self._color_job = self._search_job = None
            self.scroll.requestDisallowInterceptTouchEvent(False)
            self.drag = None
            self._order_token = None
            self._render_job = None
            self._page_token = object()
            self.controls = {}
            self._focus_targets = {("toolbar", "back"): self.back_button, ("toolbar", "done"): self.done}
            self.input = self._input_edit = self.input_error = None
            self.sel = self.p.enabled_keys()
            self.available = set(self.p.discover_fabs())
            self.load_colors()
            self.content.removeAllViews()
            titles = {"home": ("Моя панель", "My dock"), "buttons": ("Кнопки", "Buttons"),
                      "look": ("Внешний вид", "Appearance"), "search": ("Поиск", "Search"),
                      "motion": ("Нажатия и анимация", "Taps and motion"), "profiles": ("Мои конфиги", "My configurations"),
                      "profile": ("Сохранённый конфиг", "Saved configuration"), "import": ("Новый конфиг", "New configuration"),
                      "advanced": ("Точные настройки", "Precise settings"), "help": ("Как настроить панель", "Customize the dock"),
                      "input": ("Ввод", "Edit"), "choice": ("Выберите вариант", "Choose an option"),
                      "reorder": ("Переместить кнопку", "Move a button"),
                       "recovery": ("Помощь и восстановление", "Help and recovery"),
                       "custom_style": ("Мой стиль", "My style")}
            titles["shapes"] = ("Форма поиска", "Search shape")
            titles.update(finish=("Фон и выделение", "Surface and selection"),
                          details=("Иконки и счётчики", "Icons and counters"), menus=("Меню удержания", "Long-press menus"),
                          search_finish=("Оформление поиска", "Search appearance"), styles=("Все стили", "All styles"),
                           spacing=("Отступы и пропорции", "Spacing and proportions"), button_colors=("Цвета кнопок", "Button colors"))
            titles.update(color=("Выбор цвета", "Choose a color"), icons=("Рисунки кнопок", "Button artwork"), icon=("Иконка кнопки", "Button icon"),
                          changes=("История изменений", "Change history"), parts=("Применить по частям", "Apply selected sections"),
                          live=("Проверить панель", "Try the dock"), find=("Найти настройку", "Find a setting"), setting=("Настройка", "Setting"))
            self.title.setText(self.edit["title"] if self.page == "input" and self.edit else self.tr(*titles.get(self.page, titles["home"])))
            if self.page == "advanced":
                groups = {"look": ("Размеры и цвета", "Sizes and colors"), "search": ("Параметры поиска", "Search details"),
                          "motion": ("Параметры анимации", "Motion details"), "labels": ("Названия кнопок", "Button labels")}
                self.title.setText(self.tr(*groups.get(self.field_group, titles["advanced"])))
            if self.page == "choice" and self.choice and len(self.choice) > 2:
                self.title.setText(self.choice[2])
            if not same_page:
                self.accessibility(self.content, "setAccessibilityPaneTitle", str(self.title.getText()))
            editing = self.page in ("input", "color", "icon")
            self.done.setText(self.tr("Сохранить", "Save") if editing else self.tr("Готово", "Done"))
            done_background = self.c["accent"] if editing else self.c["ind"]
            self.done.setBackground(self.rr(done_background, 20))
            self.done.setTextColor(_jc(_readable((255, 255, 255), done_background) if editing else self.c["on_ind"]))
            scale = max(1.0, float(self.ctx.getResources().getConfiguration().fontScale))
            done_width = self.dp(max(88, (84 if editing else 56) * scale))
            params = self.done.getLayoutParams()
            params.width = done_width
            self.done.setLayoutParams(params)
            params = self.title.getLayoutParams()
            params.setMargins(self.dp(56), 0, done_width + self.dp(4), 0)
            self.title.setLayoutParams(params)
            if self.page in ("home", "look", "search", "motion", "profiles", "finish", "details", "search_finish", "styles", "spacing", "button_colors"):
                self.hero()
            getattr(self, "page_" + self.page, self.page_home)()
            self._rendered_page = self.page
            self.p._last_editor_error = None
            if self.page != "input":
                (self._focus_targets.get(focus_key) or self.scroll).requestFocus()
            self.restore_scroll(scroll_y)
            if transition_direction is not None:
                self.animate_page_transition(transition_direction)
            return []
        except Exception as e:
            self.p._last_editor_error = "settings: " + str(e)
            self.p.log("settings render error: " + traceback.format_exc())
            self.content.removeAllViews()
            card = self.section(self.tr("Не удалось показать страницу", "Could not show this page"))
            self.note(card, self.tr("Настройки сохранены. Можно повторить попытку или вернуться назад.",
                                    "Your settings are saved. Try again or go back."))
            self.action(card, self.tr("Повторить", "Try again"), "", self.render)
            self.action(card, self.tr("Назад", "Back"), "", self.back)
            return [str(e)]

    def cancel_page_animation(self):
        animation, self._page_anim = self._page_anim, None
        if animation is not None:
            _cleanup(("settings page animation cancel", animation.cancel))
        content = getattr(self, "content", None)
        if content is not None:
            _cleanup(("settings page animation reset", lambda: content.setAlpha(1.0)),
                     ("settings page translation reset", lambda: content.setTranslationX(0.0)))

    def animate_page_transition(self, direction):
        content = self.content
        try:
            if not jclass("android.animation.ValueAnimator").areAnimatorsEnabled():
                return
        except Exception:
            pass

        distance = float(self.dp(18))
        start_x = -distance if direction < 0 else distance
        try:
            content.setAlpha(0.78)
            content.setTranslationX(start_x)
            animation = jclass("android.animation.ValueAnimator").ofFloat(0.0, 1.0)
            animation.setDuration(180)
            try:
                animation.setInterpolator(jclass("android.view.animation.DecelerateInterpolator")(1.6))
            except Exception:
                pass
            token = self._page_token
            self._page_anim = animation

            def update(fraction):
                if self.dlg is None or self._page_token is not token or self._page_anim is not animation:
                    return
                progress = max(0.0, min(1.0, fraction))
                content.setAlpha(0.78 + 0.22 * progress)
                content.setTranslationX(start_x * (1.0 - progress))
                if progress >= 1.0:
                    content.setAlpha(1.0)
                    content.setTranslationX(0.0)
                    self._page_anim = None

            def recover():
                if self._page_token is token and self.content is content:
                    content.setAlpha(1.0)
                    content.setTranslationX(0.0)
                    if self._page_anim is animation:
                        self._page_anim = None

            animation.addUpdateListener(_AnimUpdate(update, recover))
            animation.start()
        except Exception:
            self._page_anim = None
            _cleanup(("settings page animation fallback", lambda: content.setAlpha(1.0)),
                     ("settings page translation fallback", lambda: content.setTranslationX(0.0)))

    def restore_scroll(self, position):
        token, scroll = self._page_token, self.scroll
        observer = scroll.getViewTreeObserver()

        def restore():
            if self._scroll_restore is not pending:
                return
            self.cancel_scroll_restore()
            if self.dlg is not None and self._page_token is token and self.scroll is scroll:
                scroll.scrollTo(0, max(0, int(position)))
        # post() может выполниться до traversal. PreDraw гарантирует, что
        # новое содержимое уже измерено и ScrollView знает свой диапазон.
        listener = _PreDraw(restore)
        pending = self._scroll_restore = (scroll, listener, token, int(position))
        observer.addOnPreDrawListener(listener)
        scroll.requestLayout()

    def cancel_scroll_restore(self):
        pending, self._scroll_restore = self._scroll_restore, None
        if pending is not None:
            scroll, listener = pending[:2]

            def remove():
                # До show() у View временный observer. При присоединении к окну
                # Android переносит слушатели в другой и помечает прежний мёртвым.
                observer = scroll.getViewTreeObserver()
                if observer.isAlive():
                    observer.removeOnPreDrawListener(listener)
            _cleanup(("settings scroll listener cleanup", remove))

    def grid_columns(self, maximum=2):
        metrics = self.ctx.getResources().getDisplayMetrics()
        width = (self._layout_width / self.density) if self._layout_width else float(metrics.widthPixels) / self.density
        scale = max(1.0, float(self.ctx.getResources().getConfiguration().fontScale))
        minimum = 150 if maximum == 2 else 98
        return max(1, min(maximum, int((width - 52) / (minimum * scale))))

    def render_later(self):
        if self._render_job is not None:
            return
        token = self._render_job = object()
        dialog, page = self.dlg, self.page

        def job():
            if self._render_job is token:
                self._render_job = None
                if self.p._active and dialog is not None and self.dlg is dialog and self.page == page:
                    self.render()
        run_on_ui_thread(job, 40)

    def section(self, title, description=""):
        card = self.new_card(self.content)
        self.head(card, title, description)
        self.accessibility(card.getChildAt(0), "setAccessibilityHeading", True)
        return card

    def note(self, parent, text):
        background = self.c["page"] if parent is self.content else self.c["card"]
        tv = self.text(text, 13, _readable(self.c["sub"], background))
        tv.setPadding(self.dp(6), self.dp(6), self.dp(6), self.dp(10))
        parent.addView(tv, jclass("android.widget.LinearLayout").LayoutParams(-1, -2))
        return tv

    def action(self, parent, title, sub, callback, icon=None, primary=False, red=False, destination=False, selected=False, focus_key=None):
        LL = jclass("android.widget.LinearLayout")
        row = LL(self.ctx)
        row.setOrientation(0)
        row.setGravity(16)
        row.setMinimumHeight(self.dp(60))
        row.setPadding(self.dp(12), self.dp(12), self.dp(12), self.dp(12))
        background = self.c["danger_bg"] if red else self.c["accent"] if primary else self.c["ind"] if selected else self.c["card"] if destination else self.c["chip"]
        row.setBackground(self.surface(background, 18, _mix(background, self.c["accent"], 0.25)) if selected else self.rr(background, 18))
        foreground = _readable(self.c["danger"] if red else (255, 255, 255) if primary else self.c["on_ind"] if selected else self.c["text"], background)
        if icon:
            iv = self.icon_badge(icon, foreground, _mix(background, foreground, 0.08))
            ilp = LL.LayoutParams(self.dp(40), self.dp(40))
            ilp.rightMargin = self.dp(12)
            row.addView(iv, ilp)
        labels = LL(self.ctx)
        labels.setOrientation(1)
        labels.addView(self.text(title, 16, foreground, True), LL.LayoutParams(-1, -2))
        if sub:
            subview = self.text(sub, 13, foreground if primary or selected or red else _readable(self.c["sub"], background))
            slp = LL.LayoutParams(-1, -2)
            slp.topMargin = self.dp(3)
            labels.addView(subview, slp)
        row.addView(labels, LL.LayoutParams(0, -2, 1.0))
        if destination:
            chevron = self.text("›", 25, foreground)
            chevron.setGravity(17)
            chevron.setImportantForAccessibility(2)
            row.addView(chevron, LL.LayoutParams(self.dp(24), -2))
        row.setFocusable(True)
        row.setImportantForAccessibility(1)
        row.setContentDescription(title + (", " + sub if sub else ""))
        labels.setImportantForAccessibility(4)
        row.setOnClickListener(self.click(callback))
        self.control(row, focus_key or ("action", title), background)
        row.setSelected(selected)
        lp = LL.LayoutParams(-1, -2)
        lp.bottomMargin = self.dp(6)
        parent.addView(row, lp)
        return row

    def link(self, parent, title, sub, callback, icon=None, primary=False, selected=False, focus_key=None):
        return self.action(parent, title, sub, callback, icon, primary=primary, destination=True, selected=selected, focus_key=focus_key)

    def status(self, parent, title, description=""):
        LL = jclass("android.widget.LinearLayout")
        row = LL(self.ctx)
        row.setGravity(16)
        row.setPadding(self.dp(12), self.dp(12), self.dp(12), self.dp(12))
        row.setBackground(self.rr(self.c["ind"], 18))
        text = self.text(title + ("\n" + description if description else ""), 14, self.c["on_ind"], True)
        row.addView(text, LL.LayoutParams(-1, -2))
        row.setContentDescription(title + (", " + description if description else ""))
        parent.addView(row, LL.LayoutParams(-1, -2))
        return row

    def preview_view(self, selected_key=None):
        LL, FL = jclass("android.widget.LinearLayout"), jclass("android.widget.FrameLayout")
        metrics = self.ctx.getResources().getDisplayMetrics()
        screen_width = (self._layout_width or metrics.widthPixels) / self.density
        available = max(80, int(screen_width - 88))
        configured_width = self.p.number("width_dp")
        width = min(available, configured_width if configured_width >= 120 else available)
        stock = self.p._stock
        automatic_height = int(stock.getHeight() / self.density) if stock is not None and stock.getHeight() > 0 else DEF_H
        configured_height = self.p.number("height_dp")
        height = max(40, min(160, configured_height if configured_height >= 40 else automatic_height))
        size = min(self.p.number("search_size"), height) if self.p.number("search_placement") == 1 else 0
        gap = self.p.number("search_gap") if size else 0
        if size + gap + 56 > width:
            size = max(0, min(size, width - gap - 56))
            if size < 40:
                size = gap = 0
        cap_width = max(1, width - size - gap)
        holder = LL(self.ctx)
        holder.setOrientation(1)
        holder.setGravity(17)
        holder.setPadding(self.dp(12), self.dp(18), self.dp(12), self.dp(18))
        holder.setBackground(self.rr(self.c["stage"], 22))
        holder.setContentDescription(self.tr("Предпросмотр: ", "Preview: ") + self.p.config_summary(self.p.current_config()))
        row = LL(self.ctx)
        row.setOrientation(0)
        row.setGravity(16)
        row.setImportantForAccessibility(4)
        colors = self.p.compute_colors()
        cap = FL(self.ctx)
        cap.setBackground(self.p.bar_background(colors, self.dp))
        cap.setClipToOutline(True)
        inner = LL(self.ctx)
        inner.setOrientation(0)
        inner.setGravity(17)
        inner.setPadding(self.dp(self.p.number("bar_padding")), 0, self.dp(self.p.number("bar_padding")), 0)
        keys = [key for key in self.sel if key not in FAB_FIELDS or key in self.available]
        if len(keys) < 2:
            keys = _normalize_keys(keys)
        selected = selected_key if selected_key in keys and selected_key not in NO_LABEL_KEYS else next((key for key in keys if key not in NO_LABEL_KEYS), None)
        labels = _to_bool(self.p.get_setting("show_labels", True), True)
        icon = self.p.number("icon_size")
        icon_scale, icon_lift = self.p.selected_icon_transform(self.dp(height), self.dp(icon), self.density)
        minimum = max(44, icon + 20)
        label_width = min(64, self.p.number("label_max_width") or 64)
        needed = minimum * len(keys) + (label_width + self.p.number("label_gap") if selected and labels else 0) + 2 * self.p.number("bar_padding") + (len(keys) - 1) * self.p.number("button_gap")
        preview_inner = max(cap_width, needed) - 2 * self.p.number("bar_padding") - (len(keys) - 1) * self.p.number("button_gap") - 4 * len(keys)
        total_weight = len(keys) + (1 if selected and labels else 0)
        for index, key in enumerate(keys):
            on = key == selected
            item = LL(self.ctx)
            item.setOrientation(0)
            item.setGravity(17)
            item.setClipChildren(False)
            if on:
                item.setBackground(self.p.indicator_preview(colors, self.dp,
                    width=self.dp(max(1, int(preview_inner * (2 if labels else 1) / total_weight))),
                    height=self.dp(max(24, height - 2 * self.p.number("indicator_inset")))))
                item.setPadding(self.dp(10), 0, self.dp(10), 0)
            image = self.icon_view(key, self.p.button_icon_color(key, colors, on), on, icon)
            if on:
                image.setScaleX(float(icon_scale))
                image.setScaleY(float(icon_scale))
                image.setTranslationY(float(-icon_lift))
            item.addView(image, LL.LayoutParams(self.dp(icon), self.dp(icon)))
            if on and labels:
                label = self.text(self.label(key), self.p.number("label_size"), colors["sel"], True)
                self.p.configure_label(label)
                if self.p.number("label_max_width"):
                    label.setMaxWidth(self.dp(self.p.number("label_max_width")))
                label.setSingleLine(True)
                label.setEllipsize(jclass("android.text.TextUtils$TruncateAt").END)
                params = LL.LayoutParams(-2, -2) if self.p.number("label_max_width") else LL.LayoutParams(0, -2, 1.0)
                params.leftMargin = self.dp(self.p.number("label_gap"))
                item.addView(label, params)
            params = LL.LayoutParams(0, self.dp(max(24, height - 2 * self.p.number("indicator_inset"))), 2.0 if on and labels else 1.0)
            params.setMargins(self.dp(2), 0, self.dp(2) + (self.dp(self.p.number("button_gap")) if index < len(keys) - 1 else 0), 0)
            inner.addView(item, params)
        # При избытке кнопок показываем начало строки без вложенной прокрутки.
        cap.addView(inner, FL.LayoutParams(self.dp(max(cap_width, needed)), -1))
        row.addView(cap, LL.LayoutParams(self.dp(cap_width), self.dp(height)))
        if size:
            search = FL(self.ctx)
            search.setBackground(self.p.search_background(colors, self.dp, self.dp(size)))
            _, foreground = self.p.search_palette(colors)
            icon_size = self.p.search_icon_size(self.dp(size), self.dp)
            search.addView(self.icon_view("search", foreground, False), FL.LayoutParams(icon_size, icon_size, 17))
            params = LL.LayoutParams(self.dp(size), self.dp(size))
            params.leftMargin = self.dp(gap)
            row.addView(search, params)
        holder.addView(row, LL.LayoutParams(self.dp(width), self.dp(height)))
        if needed > cap_width:
            note = self.text(self.tr("Если кнопки не помещаются, панель на главном экране прокручивается.",
                                     "Scroll the dock on the main screen to reach buttons that do not fit."), 12, _readable(self.c["sub"], self.c["stage"]))
            params = LL.LayoutParams(-1, -2)
            params.topMargin = self.dp(8)
            holder.addView(note, params)
        return holder

    def hero(self):
        LL = jclass("android.widget.LinearLayout")
        card = self.new_card(self.content)
        title = self.text("Floating Dock" if self.page == "home" else self.tr("Ваша панель", "Your dock"),
                          28 if self.page == "home" else 16, self.c["text"], True)
        self.accessibility(title, "setAccessibilityHeading", True)
        params = LL.LayoutParams(-1, -2)
        params.bottomMargin = self.dp(10)
        card.addView(title, params)
        if self.page == "home":
            signature = LL(self.ctx)
            signature.setGravity(16)
            signature.addView(self.brand_mark(), LL.LayoutParams(self.dp(64), self.dp(24)))
            label = self.text(self.tr("Ваша панель", "Your dock"), 13, self.c["sub"])
            params = LL.LayoutParams(0, -2, 1.0)
            params.leftMargin = self.dp(10)
            signature.addView(label, params)
            params = LL.LayoutParams(-1, -2)
            params.bottomMargin = self.dp(14)
            card.addView(signature, params)
        card.addView(self.preview_view(), LL.LayoutParams(-1, -2))
        if self.page == "home":
            self.note(card, self.tr("Начните с кнопок и стиля — остальные настройки можно не менять. Изменения сохраняются сразу.",
                                    "Start with buttons and a style; the other settings are optional. Changes save automatically."))
        if self.page != "home" and self.p.get_setting(UNDO_KEY, ""):
            self.action(card, self.tr("Отменить последнее изменение", "Undo the latest change"), "", self.restore_previous, ICON_RESET)
        if self.page != "home" and self.p.config_history()["redo"]:
            self.action(card, self.tr("Повторить изменение", "Redo change"), "", self.repeat_change)
        self.link(card, self.tr("Попробовать панель", "Try the dock"),
                  self.tr("Переключение вкладок и меню прямо здесь", "Test tab transitions and menus here"), lambda: self.navigate("live"), ICON_HANDLE)

    def navigation_tile(self, key, title, description, icon):
        LL = jclass("android.widget.LinearLayout")
        tile = LL(self.ctx)
        tile.setOrientation(1)
        tile.setPadding(self.dp(16), self.dp(16), self.dp(16), self.dp(16))
        tile.setMinimumHeight(self.dp(148))
        tile.setBackground(self.surface(self.c["card"], 24))
        top = LL(self.ctx)
        top.setGravity(16)
        top.addView(self.icon_badge(icon), LL.LayoutParams(self.dp(44), self.dp(40)))
        arrow = self.text("›", 24, self.c["accent"])
        arrow.setGravity(8388613)
        top.addView(arrow, LL.LayoutParams(0, -2, 1.0))
        params = LL.LayoutParams(-1, -2)
        params.bottomMargin = self.dp(14)
        tile.addView(top, params)
        tile.addView(self.text(title, 16, self.c["text"], True), LL.LayoutParams(-1, -2))
        params = LL.LayoutParams(-1, -2)
        params.topMargin = self.dp(4)
        tile.addView(self.text(description, 13, self.c["sub"]), params)
        tile.setFocusable(True)
        tile.setImportantForAccessibility(1)
        tile.setContentDescription(title + ", " + description)
        for index in range(tile.getChildCount()):
            tile.getChildAt(index).setImportantForAccessibility(4)
        tile.setOnClickListener(self.click(lambda: self.navigate(key)))
        self.control(tile, ("route", key), self.c["card"], 24)
        return tile

    def apply_values(self, values):
        values = _clean_settings(values)
        current = self.p.current_config()
        if all(current[key] == value for key, value in values.items()):
            return False
        if "style_preset" not in values and any(key in APPEARANCE_KEYS and current[key] != value for key, value in values.items()):
            values["style_preset"] = 0
        changed = self.p.apply_config(values, remember=True)
        if changed:
            self.render_later()
        return changed

    def set_sel(self, keys):
        self.drag = None
        if self.p.number("search_placement") != 0:
            keys = [key for key in keys if key != "search"]
        self.apply_values({"order": ",".join(_normalize_keys(keys))})
        self.sel = self.p.enabled_keys()

    def toggle(self, key):
        if key == "search":
            self.navigate("search")
            return
        keys = self.p.enabled_keys()
        if key in keys:
            if len(keys) <= 2:
                self.toast(self.tr("Оставьте хотя бы две кнопки", "Keep at least two buttons"))
                return
            keys.remove(key)
        else:
            keys.append(key)
        self.set_sel(keys)

    def choices(self, parent, key, options, selected, callback=None, sample=None, confirm_selected=False):
        LL = jclass("android.widget.LinearLayout")
        columns = self.grid_columns()
        for start in range(0, len(options), columns):
            row = LL(self.ctx)
            row.setOrientation(0)
            for value, label, sub in options[start:start + columns]:
                on = value == selected
                tile = LL(self.ctx)
                tile.setOrientation(1)
                tile.setGravity(16)
                tile.setPadding(self.dp(12), self.dp(12), self.dp(12), self.dp(12))
                tile.setMinimumHeight(self.dp(72))
                tile.setBackground(self.surface(self.c["ind"] if on else self.c["chip"], 20,
                                               _mix(self.c["ind"], self.c["accent"], 0.45) if on else self.c["line"]))
                color = self.c["on_ind"] if on else _readable(self.c["text"], self.c["chip"])
                if sample:
                    sample_view = sample(value)
                    sample_view.setImportantForAccessibility(4)
                    params = LL.LayoutParams(-1, self.dp(64 if key == "search_shape" else 52))
                    params.bottomMargin = self.dp(8)
                    tile.addView(sample_view, params)
                if key == "accent_color":
                    swatch = jclass("android.view.View")(self.ctx)
                    automatic = self.preview_ui(dict(self.p.current_config(), accent_color="")).p.compute_colors()["sel"]
                    swatch.setBackground(self.rr(_parse_hex(value) or automatic, 12))
                    swatch_lp = LL.LayoutParams(self.dp(40), self.dp(16))
                    swatch_lp.bottomMargin = self.dp(8)
                    tile.addView(swatch, swatch_lp)
                title = self.text(label, 14, color, True)
                tile.addView(title, LL.LayoutParams(-1, -2))
                if sub:
                    tile.addView(self.text(sub, 12, color if on else _readable(self.c["sub"], self.c["chip"])), LL.LayoutParams(-1, -2))
                tile.setSelected(on)
                tile.setFocusable(True)
                tile.setContentDescription(label + (", " + sub if sub else "") + (self.tr(", выбрано", ", selected") if on else ""))
                tile.setImportantForAccessibility(1)
                for child_index in range(tile.getChildCount()):
                    tile.getChildAt(child_index).setImportantForAccessibility(2)
                tile.setOnClickListener(self.click(lambda val=value, selected=on:
                    None if selected and not confirm_selected else (callback(val) if callback else self.apply_values({key: val}))))
                self.accessibility(tile, "setStateDescription", self.tr("Выбрано", "Selected") if on else self.tr("Не выбрано", "Not selected"))
                self.control(tile, ("choice", key, value), self.c["ind"] if on else self.c["chip"])
                lp = LL.LayoutParams(0, -2, 1.0)
                lp.setMargins(self.dp(3), self.dp(3), self.dp(3), self.dp(3))
                row.addView(tile, lp)
                self.controls[(key, value)] = tile
            if row.getChildCount() < columns:
                row.addView(jclass("android.view.View")(self.ctx), LL.LayoutParams(0, 1, 1.0))
            parent.addView(row, LL.LayoutParams(-1, -2))

    def switch(self, parent, key, title, description):
        on = _to_bool(self.p.get_setting(key, DEFAULTS[key]), DEFAULTS[key])
        row = self.action(parent, title, description, lambda: self.apply_values({key: not on}))
        row.setSelected(on)
        state = self.tr("Включено", "On") if on else self.tr("Выключено", "Off")
        row.setContentDescription(title + (", " + description if description else "") + ", " + state)
        self.accessibility(row, "setStateDescription", self.tr("Включено", "On") if on else self.tr("Выключено", "Off"))
        FL, LL = jclass("android.widget.FrameLayout"), jclass("android.widget.LinearLayout")
        track = FL(self.ctx)
        background = self.c["accent"] if on else self.c["chip"]
        track.setBackground(self.rr(background, 16) if on else self.surface(background, 16, _readable(self.c["sub"], background)))
        knob = jclass("android.view.View")(self.ctx)
        knob.setBackground(self.rr(_readable((255, 255, 255) if on else self.c["sub"], background), 12))
        klp = FL.LayoutParams(self.dp(22), self.dp(22), 8388629 if on else 8388627)
        klp.setMargins(self.dp(3), 0, self.dp(3), 0)
        track.addView(knob, klp)
        lp = LL.LayoutParams(self.dp(48), self.dp(28))
        lp.leftMargin = self.dp(10)
        row.addView(track, lp)
        self.controls[key] = row

    def slider(self, parent, key, title, low, high, step=1, suffix=""):
        LL = jclass("android.widget.LinearLayout")
        current = self.p.number(key)
        label = self.note(parent, "%s · %s%s" % (title, current, suffix))
        label.setFocusable(True)
        label.setMinimumHeight(self.dp(48))
        label.setContentDescription(self.tr("%s, %s. Нажмите, чтобы ввести точное значение.", "%s, %s. Tap to enter an exact value.") % (title, current))
        label.setOnClickListener(self.click(lambda: self.edit_number(key, title)))
        self.control(label, ("number", key), self.c["card"], 12)
        seek = jclass("android.widget.SeekBar")(self.ctx)
        seek.setMax((high - low) // step)
        original_progress = max(0, min((high - low) // step, (current - low) // step))
        committed = [original_progress]
        seek.setProgress(original_progress)
        seek.setContentDescription("%s · %s%s" % (title, current, suffix))
        if not low <= current <= high:
            self.note(parent, self.tr("Сохранено точное значение %s. Ползунок задаёт %s–%s; нажмите на число для ручного ввода.",
                                      "Exact value %s is saved. The slider covers %s–%s; tap the number to edit it.") % (current, low, high))
        token = self._page_token

        def active():
            return self.p._active and self.dlg is not None and self._page_token is token

        def changed(value):
            if active():
                label.setText("%s · %s%s" % (title, low + value * step, suffix))
                seek.setContentDescription("%s · %s%s" % (title, low + value * step, suffix))

        def stopped(value):
            if active() and value != committed[0]:
                self.apply_values({key: str(low + value * step)})
                committed[0] = value
        seek.setOnSeekBarChangeListener(_Slider(changed, stopped))
        parent.addView(seek, LL.LayoutParams(-1, self.dp(48)))
        self.controls[key] = seek
        self._focus_targets[("slider", key)] = seek
        self.bind_back_swipe(seek, edge_only=True)

    def edit_number(self, key, title):
        low, high = NUMBER_LIMITS[key]
        hint = self.tr("Целое число от %d до %d", "A whole number from %d to %d") % (low, high)
        if key in ("width_dp", "height_dp"):
            hint += self.tr(". 0 — автоматически; остальные значения от %d", ". 0 is automatic; other values start at %d") % (120 if key == "width_dp" else 40)
        elif key == "search_icon_dp":
            hint = self.tr("0 — размер иконок панели; свой размер от 18 до 32 dp", "0 uses the dock icon size; custom size from 18 to 32 dp")
        elif key in ("selection_ms", "search_ms", "menu_ms", "merge_ms"):
            hint += self.tr(". 0 — общая длительность", ". 0 uses the shared duration")
        elif key in ("search_elevation", "search_border_width"):
            hint += self.tr(". −1 — как у панели", ". −1 uses the dock value")
        elif key == "search_opacity":
            hint += self.tr(". 0 — как у панели", ". 0 uses the dock value")
        value = self.p.number(key)
        if key in ("width_dp", "height_dp") and value < (120 if key == "width_dp" else 40):
            value = 0
        self.input_page(title, hint, str(value), lambda text: self.save_field(key, text), numeric=True, key=key)

    def page_home(self):
        LL = jclass("android.widget.LinearLayout")
        self.link(self.content, self.tr("Найти настройку", "Find a setting"), self.tr("Например, тень или размер поиска", "For example, shadow or search size"), lambda: self.navigate("find"), ICON_SEARCH)
        self.head(self.content, self.tr("Настройка", "Customize"), "")
        index = self.p.number("style_preset")
        style = self.tr(*APPEARANCE_PRESETS[index - 1][:2]) if index else self.tr("Свой стиль", "Custom style")
        search = (self.tr("Внутри панели", "Inside the dock"), self.tr("Отдельно справа", "Separate button"), self.tr("Скрыт", "Hidden"))[self.p.number("search_placement")]
        motion = self.tr("Переходы · %d мс", "Transitions · %d ms") % self.p.number("animation_ms") if self.p.get_setting("animations", True) else self.tr("Без анимации", "Animations off")
        routes = [("buttons", self.tr("Кнопки", "Buttons"), self.plural(len(self.sel)), ICON_HANDLE),
                  ("look", self.tr("Внешний вид", "Appearance"), style, ICON_STORY),
                  ("search", self.tr("Поиск", "Search"), search, ICON_SEARCH),
                  ("motion", self.tr("Нажатия и анимация", "Taps and motion"), motion, ICON_COMPOSE)]
        columns = self.grid_columns()
        for start in range(0, len(routes), columns):
            row = LL(self.ctx)
            for route in routes[start:start + columns]:
                params = LL.LayoutParams(0, -2, 1.0)
                params.setMargins(self.dp(4), 0, self.dp(4), self.dp(8))
                row.addView(self.navigation_tile(*route), params)
            params = LL.LayoutParams(-1, -2)
            params.bottomMargin = self.dp(4)
            self.content.addView(row, params)
        saved = self.section(self.tr("Сохранить и поделиться", "Save and share"))
        self.link(saved, self.tr("Мои конфиги", "My configurations"), self.tr("Сохранить, загрузить или поделиться", "Save, load or share"),
                  lambda: self.navigate("profiles"), ICON_SAVED)
        if self.p.get_setting(UNDO_KEY, ""):
            self.action(saved, self.tr("Вернуть предыдущий вид", "Restore previous look"), self.tr("Отменить последнее изменение", "Undo the latest change"), self.restore_previous, ICON_RESET)
        self.link(saved, self.tr("История изменений", "Change history"), self.tr("До 20 шагов · отмена и повтор", "Up to 20 steps · undo and redo"), lambda: self.navigate("changes"), ICON_RESET)
        help_card = self.new_card(self.content)
        self.link(help_card, self.tr("Как настроить панель", "How to customize the dock"), "", lambda: self.navigate("help"))
        self.link(help_card, self.tr("Помощь и восстановление", "Help and recovery"), "", lambda: self.navigate("recovery"))

    def page_buttons(self):
        intro = self.new_card(self.content)
        self.card_main = intro
        self.render_main()
        self.note(intro, self.tr("Нажмите на кнопку, чтобы добавить или убрать её. Выбранные кнопки выделены цветом.",
                                 "Tap a button to add or remove it. Selected buttons have a tinted background."))
        if self.p.get_setting(UNDO_KEY, ""):
            self.action(intro, self.tr("Отменить последнее изменение", "Undo the latest change"), "", self.restore_previous, ICON_RESET)
        self.card_order = self.new_card(self.content)
        self.render_order()
        self.card_presets = self.new_card(self.content)
        self.render_presets()
        labels = self.section(self.tr("Названия и значки", "Labels and icons"))
        self.switch(labels, "show_labels", self.tr("Название выбранной вкладки", "Selected tab label"), self.tr("Подпись рядом с иконкой", "Text beside the icon"))
        self.switch(labels, "show_badges", self.tr("Счётчики сообщений", "Message counters"), self.tr("Как в обычной панели приложения", "Match the app's original bar"))
        self.link(labels, self.tr("Переименовать кнопки", "Rename buttons"), self.tr("Например, «Избранное» → «Заметки»", "For example, Saved → Notes"), lambda: self.open_fields("labels"))
        self.link(labels, self.tr("Рисунки кнопок", "Button artwork"), self.tr("Обычная и выбранная иконка каждой кнопки", "Normal and selected artwork for each button"), lambda: self.navigate("icons"), ICON_STORY)

    def chip(self, key):
        view = super().chip(key)
        on = key in self.sel or (key == "search" and self.p.number("search_placement") == 1)
        label = view.getChildAt(1)
        label.setText(str(label.getText()))
        label.setSingleLine(False)
        label.setMaxLines(2)
        label.setEllipsize(jclass("android.text.TextUtils$TruncateAt").END)
        label.setGravity(17)
        label.setLayoutParams(jclass("android.widget.LinearLayout").LayoutParams(-1, -2))
        view.setPadding(self.dp(6), self.dp(12), self.dp(6), self.dp(12))
        view.setMinimumHeight(self.dp(self.cell_min_height()))
        view.setSelected(on)
        view.setContentDescription(str(view.getContentDescription()) + (self.tr(", выбрано", ", selected") if on else self.tr(", не выбрано", ", not selected")))
        for index in range(view.getChildCount()):
            child = view.getChildAt(index)
            child.setImportantForAccessibility(2)
            if index > 1:
                child.setSingleLine(False)
                child.setMaxLines(2)
                child.setEllipsize(jclass("android.text.TextUtils$TruncateAt").END)
                child.setLayoutParams(jclass("android.widget.LinearLayout").LayoutParams(-1, -2))
        if key == "search":
            view.setOnClickListener(self.click(lambda: self.navigate("search")))
        self.control(view, ("button", key), self.c["ind"] if on else self.c["chip"], 16)
        return view

    def cell_lp(self, h=80):
        height = max(h, self.cell_min_height())
        lp = jclass("android.widget.LinearLayout").LayoutParams(0, self.dp(height), 1.0)
        lp.setMargins(self.dp(3), self.dp(3), self.dp(3), self.dp(3))
        return lp

    def preset_tile(self, name, keys):
        view = super().preset_tile(name, keys)
        view.setMinimumHeight(self.dp(76))
        view.setPadding(self.dp(8), self.dp(12), self.dp(8), self.dp(12))
        label = view.getChildAt(0)
        label.setSingleLine(False)
        label.setGravity(17)
        label.setLayoutParams(jclass("android.widget.LinearLayout").LayoutParams(-1, -2))
        on = _normalize_keys(keys) == self.sel
        label.setText(name)
        view.setSelected(on)
        view.setContentDescription(name + ", " + self.plural(len(keys)) + (self.tr(", выбрано", ", selected") if on else ""))
        self.control(view, ("preset", name), self.c["ind"] if on else self.c["chip"], 16)
        return view

    def render_order(self):
        super().render_order()
        for key, row in zip(self.sel, self.rows, strict=True):
            text = row.getChildAt(1)
            text.setSingleLine(True)
            text.setEllipsize(jclass("android.text.TextUtils$TruncateAt").END)
            row.setFocusable(True)
            row.setContentDescription(self.label(key) + self.tr(". Нажмите, чтобы выбрать новое место", ". Tap to choose a new position"))
            row.setOnClickListener(self.click(lambda key=key: self.open_reorder(key)))
            row.getChildAt(2).setImportantForAccessibility(2)
            self.control(row, ("order", key), self.c["card"], 14)

    def open_reorder(self, key):
        self.reorder_key = key
        self.navigate("reorder")

    def page_reorder(self):
        key = self.reorder_key
        card = self.section(self.tr("Куда переместить «%s»?", "Where should “%s” go?") % self.label(key),
                            self.tr("Выберите место в порядке слева направо", "Choose a position from left to right"))
        for index, item in enumerate(self.sel):
            on = item == key
            self.action(card, "%d · %s" % (index + 1, self.label(item)),
                        self.tr("Текущее место", "Current position") if on else "",
                        lambda index=index: self.move_button(key, index), primary=on)

    def move_button(self, key, index):
        keys = self.p.enabled_keys()
        if key in keys:
            keys.insert(max(0, min(len(keys) - 1, index)), keys.pop(keys.index(key)))
            self.set_sel(keys)
        self.back()

    def page_look(self):
        styles = self.section(self.tr("Готовые стили", "Dock styles"),
                              self.tr("Стиль задаёт размеры, цвета и анимации", "A style sets sizes, colors and motion"))
        self.link(styles, self.tr("Все %d стилей", "All %d styles") % len(APPEARANCE_PRESETS),
                  self.tr("Светлые, тёмные, цветные и из темы приложения", "Light, dark, colorful and app-themed"), lambda: self.navigate("styles"), ICON_STORY)
        quick = list(dict.fromkeys([1, 2, 7, 8] + ([self.p.number("style_preset")] if self.p.number("style_preset") else [])))
        self.choices(styles, "style_preset", [(i, self.tr(*APPEARANCE_PRESETS[i - 1][:2]), self.tr(*STYLE_DESCRIPTIONS[i - 1])) for i in quick],
                     self.p.number("style_preset"), self.choose_style, sample=self.appearance_sample)
        if self.p.number("style_preset") == 0:
            self.note(styles, self.tr("Сейчас — ваша настройка. Готовый стиль заменит размеры, цвета и анимации.",
                                      "Your custom setup is active. A style replaces sizes, colors and animations."))
        colors = self.section(self.tr("Цвет акцента", "Accent color"), self.tr("«Авто» подстраивается под тему приложения", "Auto follows your app theme"))
        self.choices(colors, "accent_color", [(p[2], self.tr(p[0], p[1]), "") for p in ACCENT_PALETTES],
                     next((palette[2] for palette in ACCENT_PALETTES if palette[2].lower() == str(self.p.get_setting("accent_color", "")).lower()), None)
                     if not self.p.get_setting("indicator_color", "") else None,
                     lambda color: self.apply_values({"accent_color": color, "indicator_color": ""}))
        self.link(colors, self.tr("Свой цвет", "Custom color"), str(self.p.get_setting("accent_color", "")) or self.tr("Автоматически", "Automatic"),
                    lambda: self.open_color("accent_color", self.tr("Выбранная иконка и текст", "Selected icon and text")))
        size = self.section(self.tr("Размер и положение", "Size and position"))
        self.choices(size, "height_auto", [(0, self.tr("Высота автоматически", "Automatic height"), self.tr("Как в приложении", "Follow the app")),
                     (66, self.tr("Своя высота", "Custom height"), self.tr("Настройте ползунком", "Adjust the slider"))],
                     0 if self.p.number("height_dp") < 40 else 66,
                     lambda value: self.apply_values({"height_dp": str(value)}) if value == 0 or self.p.number("height_dp") < 40 else None)
        if self.p.number("height_dp") >= 40:
            self.slider(size, "height_dp", self.tr("Высота панели", "Dock height"), 48, 88)
        self.slider(size, "icon_size", self.tr("Размер иконок", "Icon size"), 18, 32)
        self.slider(size, "bottom_offset", self.tr("Расстояние от нижнего края", "Distance from the bottom"), 0, 48)
        self.choices(size, "width_auto", [(0, self.tr("По ширине приложения", "Follow the app"), self.tr("Автоматически", "Automatic")),
                     (334, self.tr("Своя ширина", "Custom width"), self.tr("Настройте ползунком", "Adjust the slider"))],
                     0 if self.p.number("width_dp") < 120 else 334,
                     lambda value: self.apply_values({"width_dp": str(value)}) if value == 0 or self.p.number("width_dp") < 120 else None)
        if self.p.number("width_dp") >= 120:
            self.slider(size, "width_dp", self.tr("Ширина панели", "Dock width"), 240, 440)
        self.note(size, self.tr("Нажмите на число над ползунком, чтобы ввести точное значение.", "Tap a number above a slider to enter an exact value."))
        details = self.section(self.tr("Оформление по частям", "Style each part"))
        self.link(details, self.tr("Фон и выделение", "Surface and selection"),
                  self.tr(*GRADIENT_NAMES[self.p.number("bar_gradient")]) + " · " + self.tr(*INDICATOR_NAMES[self.p.number("indicator_style")]),
                  lambda: self.navigate("finish"), ICON_STORY)
        self.link(details, self.tr("Иконки и счётчики", "Icons and counters"), self.tr("Размер выбранной иконки, подписи и цвет счётчиков", "Selected icon size, labels and counter colors"),
                  lambda: self.navigate("details"), ICON_CHATS)
        self.link(details, self.tr("Отступы и пропорции", "Spacing and proportions"), self.tr("Края капсулы, промежутки и ширина подписи", "Capsule edges, gaps and label width"),
                  lambda: self.navigate("spacing"), ICON_HANDLE)
        self.link(details, self.tr("Цвета кнопок", "Button colors"), self.tr("Свой цвет для каждой иконки", "A custom color for each icon"),
                  lambda: self.navigate("button_colors"), ICON_CONTACTS)
        self.link(details, self.tr("Меню удержания", "Long-press menus"), self.tr("Ширина, углы, значки и фон под меню", "Width, corners, icons and backdrop"),
                  lambda: self.navigate("menus"), ICON_HANDLE)
        self.link(self.content, self.tr("Точные настройки внешнего вида", "Fine-tune appearance"),
                    self.tr("Свои цвета, скругления, прозрачность и шрифт", "Custom colors, corners, opacity and text size"), lambda: self.open_fields("look"))

    def choose_style(self, index):
        self.apply_values(self.p.appearance_values(index))

    def page_styles(self):
        groups = ((self.tr("Из темы приложения", "From the app theme"), range(1, 7)),
                  (self.tr("Тёмные", "Dark"), (7, 11, 13, 14)),
                  (self.tr("Светлые", "Light"), (10, 12, 15)),
                  (self.tr("Акцент на выделении", "Selection accents"), (8, 9)),
                  (self.tr("Новые палитры", "New palettes"), (16, 17, 18)))
        for title, indices in groups:
            card = self.section(title)
            self.choices(card, "style_preset", [(i, self.tr(*APPEARANCE_PRESETS[i - 1][:2]), self.tr(*STYLE_DESCRIPTIONS[i - 1])) for i in indices],
                         self.p.number("style_preset"), self.choose_style, sample=self.appearance_sample)
        self.note(self.content, self.tr("Выбор применяется сразу. Его можно отменить рядом с предпросмотром. Цвета отдельных кнопок и их названия сохраняются.",
                                        "Styles apply immediately. Undo is beside the preview. Individual button colors and names are kept."))
        library = self.section(self.tr("Мои стили", "My styles"),
                               self.tr("Сохраните оформление отдельно от кнопок, поиска и конфигов.",
                                       "Save appearance separately from buttons, search and configurations."))
        try:
            styles = self.p.local_styles()
        except ValueError as error:
            self.note(library, str(error))
            return
        save = self.action(library, self.tr("Сохранить свой стиль", "Save a custom style"),
                           self.tr("Цвета, размеры, выделение и рисунки иконок", "Colors, sizing, selection and icon artwork"),
                           self.save_current_style, ICON_SAVED, primary=True,
                           focus_key=("action", "save_custom_style"))
        if len(styles) >= STYLE_LIMIT:
            save.setEnabled(False)
            self.note(library, self.tr("Все %d мест заняты. Удалите стиль, чтобы сохранить новый.",
                                       "All %d slots are used. Delete a style before saving another.") % STYLE_LIMIT)
        if not styles:
            self.note(library, self.tr("Пока пусто. Настройте внешний вид и сохраните его как стиль.",
                                       "No saved styles yet. Customize the appearance and save it here."))
            return
        active = self.p.matching_style()
        for item in styles:
            row = self.link(library, item["name"], self.style_summary(item["settings"]),
                            lambda ident=item["id"]: self.open_style(ident), selected=active is not None and active["id"] == item["id"],
                            focus_key=("custom_style", item["id"]))
            params = jclass("android.widget.LinearLayout").LayoutParams(self.dp(40), self.dp(32))
            params.rightMargin = self.dp(12)
            row.addView(self.style_badge(item["settings"]), 0, params)

    def page_custom_style(self):
        item = self.p.style(self.style_id)
        card = self.section(item["name"], self.style_summary(item["settings"]))
        preview = self.p.current_config()
        preview.update(item["settings"])
        self.config_preview(card, preview)
        self.note(card, self.tr("Стиль меняет только оформление и рисунки. Состав кнопок, поиск и меню останутся прежними.",
                                  "This style changes appearance and icon artwork only. Buttons, search and menus stay as they are."))
        active = self.p.matching_style()
        if active is not None and active["id"] == item["id"]:
            self.status(card, self.tr("Сейчас используется", "Currently applied"))
        else:
            self.action(card, self.tr("Применить стиль", "Apply style"), self.tr("Можно отменить в истории изменений", "Undo is available in change history"),
                        lambda: self.apply_saved_style(item["id"]), primary=True)
        manage = self.section(self.tr("Управление стилем", "Manage style"))
        self.link(manage, self.tr("Переименовать", "Rename"), "",
                  lambda: self.input_page(self.tr("Название стиля", "Style name"), "", item["name"],
                                          lambda name: self.rename_saved_style(item["id"], name), max_length=40))
        self.action(manage, self.tr("Создать копию", "Make a copy"), self.tr("Исходный стиль останется в библиотеке", "Keep the original in your library"),
                    lambda: self.saved_custom_style(self.p.save_style(item["name"], item["settings"])))
        self.action(manage, self.tr("Обновить текущим оформлением", "Update from current appearance"),
                    self.tr("Заменить сохранённые цвета и параметры оформления", "Replace its saved colors and appearance settings"),
                    lambda: self.confirm_update_style(item))
        self.action(manage, self.tr("Удалить стиль", "Delete style"), self.tr("Текущая панель не изменится", "The current dock will not change"),
                    lambda: self.confirm_delete_style(item), red=True)

    def style_summary(self, settings):
        color = str(settings.get("bar_color", "")) or self.tr("Цвет темы", "Theme color")
        gradient = self.tr(*GRADIENT_NAMES[_to_int(settings.get("bar_gradient", 0), 0)])
        indicator = self.tr(*INDICATOR_NAMES[_to_int(settings.get("indicator_style", 0), 0)])
        return " · ".join((color, gradient, indicator))

    def style_badge(self, values):
        FL = jclass("android.widget.FrameLayout")
        preview = self.preview_ui(dict(DEFAULTS, **values)).p
        colors = preview.compute_colors()
        badge = FL(self.ctx)
        badge.setImportantForAccessibility(4)
        bar = FL(self.ctx)
        bar.setBackground(preview.bar_background(colors, self.dp))
        indicator = jclass("android.view.View")(self.ctx)
        indicator.setBackground(preview.indicator_preview(colors, self.dp, self.dp(16), self.dp(12)))
        params = FL.LayoutParams(self.dp(16), self.dp(12), 17)
        bar.addView(indicator, params)
        badge.addView(bar, FL.LayoutParams(-1, self.dp(18), 17))
        return badge

    def save_current_style(self):
        try:
            if len(self.p.local_styles()) >= STYLE_LIMIT:
                self.p.notify(self.tr("Сначала удалите ненужный стиль.", "Delete an unused style first."))
                return False
        except ValueError as error:
            self.input_problem(str(error))
            return False
        self.input_page(self.tr("Название стиля", "Style name"),
                        self.tr("Например, «Полярное сияние»", "For example, Polar lights"),
                        self.tr("Мой стиль", "My style"),
                        lambda name: self.saved_custom_style(self.p.save_style(name)), max_length=40)
        return True

    def saved_custom_style(self, item):
        if self.page == "input":
            self.back()
        self.p.notify(self.tr("Стиль сохранён", "Style saved"))
        self.open_style(item["id"])
        return item

    def open_style(self, style_id):
        state = self.page_state()
        self.style_id = style_id
        self.history.append(state)
        self.page = "custom_style"
        self.render(scroll_y=0)

    def apply_saved_style(self, style_id):
        changed = self.p.apply_style(style_id)
        self.p.notify(self.tr("Стиль применён", "Style applied") if changed else self.tr("Этот стиль уже используется", "This style is already applied"))
        self.render()
        return changed

    def rename_saved_style(self, style_id, name):
        self.p.rename_style(style_id, name)
        self.back()
        self.p.notify(self.tr("Стиль переименован", "Style renamed"))

    def confirm_update_style(self, item):
        def update():
            self.p.update_style(item["id"])
            self.p.notify(self.tr("Стиль обновлён", "Style updated"))
            self.render_later()
        self.p._dialog(self.tr("Обновить «%s»?", "Update “%s”?") % item["name"],
                       self.tr("В стиль запишется текущее оформление и рисунки. Кнопки и поиск не изменятся.",
                               "The current appearance and icon artwork will replace this style. Buttons and search are not included."),
                       update, self.tr("Обновить", "Update"))

    def confirm_delete_style(self, item):
        def remove():
            self.p.delete_style(item["id"])
            if self.page == "custom_style" and self.style_id == item["id"]:
                self.back()
            else:
                self.render_later()
            self.p.notify(self.tr("Стиль удалён", "Style deleted"))
        self.p._dialog(self.tr("Удалить «%s»?", "Delete “%s”?") % item["name"],
                       self.tr("Сохранённая копия исчезнет. Текущая панель не изменится.",
                               "Only the saved copy will be removed. The current dock will not change."),
                       remove, self.tr("Удалить", "Delete"))

    def page_spacing(self):
        card = self.section(self.tr("Воздух внутри капсулы", "Space inside the capsule"))
        self.slider(card, "bar_padding", self.tr("Отступ от краёв", "Padding at the edges"), 0, 24, suffix=" dp")
        self.slider(card, "button_gap", self.tr("Между кнопками", "Between buttons"), 0, 16, suffix=" dp")
        self.note(card, self.tr("Зоны нажатия остаются не меньше 44 dp. Если места мало, капсула прокручивается.",
                               "Tap targets stay at least 44 dp wide. The capsule scrolls when more space is needed."))
        labels = self.section(self.tr("Иконка и подпись", "Icon and label"))
        self.slider(labels, "label_gap", self.tr("Отступ до подписи", "Space before the label"), 0, 16, suffix=" dp")
        self.choices(labels, "label_width_auto", [(True, self.tr("По доступному месту", "Use available space"), ""),
                                                 (False, self.tr("Ограничить ширину", "Limit label width"), "")], not self.p.number("label_max_width"),
                     lambda automatic: self.apply_values({"label_max_width": "0" if automatic else str(self.p.number("label_max_width") or 112)}))
        if self.p.number("label_max_width"):
            self.slider(labels, "label_max_width", self.tr("Максимальная ширина подписи", "Maximum label width"), 32, 180, suffix=" dp")
        self.note(labels, self.tr("Длинное название сокращается многоточием. Полное название остаётся в описании кнопки.",
                                 "Long labels use an ellipsis. The button's accessibility description keeps the full name."))

    def page_button_colors(self):
        card = self.section(self.tr("Свои цвета иконок", "Custom icon colors"),
                            self.tr("Цвет виден у невыбранной кнопки. Выбранная вкладка использует общий акцент.",
                                    "Custom colors appear on unselected buttons. The selected tab uses the shared accent."))
        for key in self.p.enabled_keys():
            self.color_link(card, "button_color_" + key, self.p.button_label(key))
        self.note(card, self.tr("Пустое поле берёт общий цвет невыбранных иконок. Автоматическая читаемость учитывает фон и градиент. Стили сохраняют эти цвета.",
                               "Empty uses the shared unselected color. Automatic contrast checks the surface and gradient. Styles keep these colors."))
        if any(self.p.get_setting("button_color_" + key, "") for key in BUTTONS):
            self.action(card, self.tr("Вернуть общие цвета", "Use shared colors"),
                        self.tr("У всех кнопок, включая скрытые. Можно отменить.", "For every button, including hidden ones. You can undo this."),
                        lambda: self.apply_values({"button_color_" + key: "" for key in BUTTONS}), ICON_RESET)

    def color_link(self, parent, key, title):
        self.link(parent, title, str(self.p.current_config().get(key, "")) or self.tr("Автоматически", "Automatic"),
                  lambda: self.open_color(key, title))

    def open_color(self, key, title):
        if key not in COLOR_KEYS:
            raise ValueError("unsupported color")
        value = str(self.p.current_config().get(key, ""))
        rgb = _parse_hex(value) or self.p.compute_colors()["sel" if key == "accent_color" else "bar" if key.startswith("bar_color") else "unsel"]
        hue, saturation, brightness = colorsys.rgb_to_hsv(*(channel / 255.0 for channel in rgb))
        self.history.append(self.page_state())
        self.color_draft = {"key": key, "title": title, "value": value, "hsv": (hue, saturation, brightness)}
        self.page = "color"
        self.render(scroll_y=0)

    def color_values(self):
        draft = self.color_draft
        values = dict(self.p.current_config(), **{draft["key"]: draft["value"]})
        if draft["key"] == "accent_color":
            values["indicator_color"] = ""
        return values

    def set_color_draft(self, value, update_field=True):
        if self.page != "color" or self.color_draft is None:
            return False
        value = str(value).strip()
        rgb = _parse_hex(value)
        self.color_draft["value"] = value
        valid = not value or rgb is not None
        if rgb is not None:
            self.color_draft["hsv"] = colorsys.rgb_to_hsv(*(channel / 255.0 for channel in rgb))
        if update_field and self.color_field is not None:
            self._color_field_update = True
            try:
                self.color_field.setText(value)
                self.color_field.setSelection(int(self.color_field.length()))
            finally:
                self._color_field_update = False
        self.color_error.setText("" if valid else self.tr("Введите HEX, например #7965C1", "Enter HEX, for example #7965C1"))
        self.color_error.setVisibility(0 if not valid and self.color_draft.get("submitted") else 8)
        if valid:
            self.sync_color_controls()
            self.refresh_color_preview()
        return valid

    def sync_color_controls(self):
        for index, maximum in enumerate((359, 100, 100)):
            value = round(self.color_draft["hsv"][index] * maximum)
            self.controls[("color", index)].setProgress(value)
            title = self.tr("Оттенок", "Hue") if index == 0 else self.tr("Насыщенность", "Saturation") if index == 1 else self.tr("Яркость", "Brightness")
            text = "%s · %d%s" % (title, value, "°" if index == 0 else "%")
            self.color_labels[index].setText(text)
            self.controls[("color", index)].setContentDescription(text)

    def refresh_color_preview(self):
        if self._color_job is not None:
            return
        token, draft = self._page_token, self.color_draft
        pending = self._color_job = object()

        def update():
            if self._color_job is not pending:
                return
            self._color_job = None
            if self.dlg is not None and self._page_token is token and self.color_draft is draft and self.p._active:
                self.color_preview.removeAllViews()
                values = self.color_values()
                target = draft["key"][len("button_color_"):] if draft["key"].startswith("button_color_") else None
                selected = next((key for key in self.p.enabled_keys() if key != target and key not in NO_LABEL_KEYS), None) if target else None
                self.config_preview(self.color_preview, values, selected)
                if target in BUTTONS:
                    preview = self.preview_ui(values)
                    colors = preview.p.compute_colors()
                    sample = jclass("android.widget.LinearLayout")(self.ctx)
                    sample.setOrientation(0)
                    sample.setGravity(16)
                    sample.setPadding(self.dp(14), self.dp(12), self.dp(14), self.dp(12))
                    sample.setBackground(preview.p.bar_background(colors, self.dp))
                    sample.addView(preview.icon_view(target, preview.p.button_icon_color(target, colors, False), False),
                                   jclass("android.widget.LinearLayout").LayoutParams(self.dp(28), self.dp(28)))
                    label = self.text(self.p.button_label(target) + self.tr(" · не выбрана", " · unselected"), 14, _readable(colors["unsel"], colors["bar"]))
                    params = jclass("android.widget.LinearLayout").LayoutParams(0, -2, 1.0)
                    params.leftMargin = self.dp(12)
                    sample.addView(label, params)
                    self.color_preview.addView(sample, jclass("android.widget.LinearLayout").LayoutParams(-1, -2))
                value = draft["value"]
                rgb = _parse_hex(value)
                self.color_swatch.setBackground(self.surface(rgb or self.c["chip"], 18))
                self.color_readout.setText(_hex_color(rgb) if rgb else self.tr("Общий цвет", "Shared color"))
        run_on_ui_thread(update, 32)

    def color_component(self, index, progress):
        draft = self.color_draft
        hsv = list(draft["hsv"])
        hsv[index] = progress / float(359 if index == 0 else 100)
        value = _hex_color(round(channel * 255) for channel in colorsys.hsv_to_rgb(*hsv))
        self.set_color_draft(value)
        # У чёрного/серого RGB не хранит выбранные оттенок и насыщенность.
        draft["hsv"] = tuple(hsv)
        self.sync_color_controls()

    def page_color(self):
        draft = self.color_draft
        if draft is None:
            raise ValueError("no color is being edited")
        LL = jclass("android.widget.LinearLayout")
        card = self.section(draft["title"], self.tr("Проверьте цвет на панели и сохраните, когда понравится", "Preview the color on your dock, then save it"))
        self.color_preview = LL(self.ctx)
        self.color_preview.setOrientation(1)
        card.addView(self.color_preview, LL.LayoutParams(-1, -2))
        self.color_swatch = jclass("android.view.View")(self.ctx)
        self.color_swatch.setImportantForAccessibility(2)
        card.addView(self.color_swatch, LL.LayoutParams(-1, self.dp(48)))
        self.color_readout = self.note(card, "")
        self.color_field = field = jclass("android.widget.EditText")(self.ctx)
        field.setText(draft["value"])
        field.setTextColor(_jc(self.c["text"]))
        field.setTextSize(2, 17.0)
        field.setHint("#7965C1")
        field.setContentDescription(self.tr("Цвет в HEX. Пустое поле — общий цвет.", "HEX color. Leave empty for the shared color."))
        field.setSingleLine(True)
        field.setInputType(524289)
        field.setImeOptions(6 | 0x10000000)
        field.setPadding(self.dp(12), self.dp(10), self.dp(12), self.dp(10))
        field.setMinimumHeight(self.dp(52))
        field.setBackground(self.surface(self.c["chip"], 16, self.c["accent"]))
        self.bind_back_swipe(field, edge_only=True)
        card.addView(field, LL.LayoutParams(-1, -2))
        self.color_error = self.note(card, "")
        self.color_error.setTextColor(_jc(self.c["danger"]))
        self.color_error.setAccessibilityLiveRegion(1)
        self.color_error.setVisibility(8)
        token = self._page_token

        def text_changed(value):
            if not getattr(self, "_color_field_update", False) and self._page_token is token and self.dlg is not None:
                self.set_color_draft(value, update_field=False)
        field.addTextChangedListener(_TextChanged(text_changed))
        studio = self

        class SubmitColor(dynamic_proxy(jclass("android.widget.TextView$OnEditorActionListener"))):
            def onEditorAction(self, view, action_id, event):
                if int(action_id) == 6 and studio._page_token is token and studio.dlg is not None:
                    studio.commit_color()
                    return True
                return False
        field.setOnEditorActionListener(SubmitColor())
        self.color_labels = []
        for index, (title, maximum) in enumerate(((self.tr("Оттенок", "Hue"), 359), (self.tr("Насыщенность", "Saturation"), 100), (self.tr("Яркость", "Brightness"), 100))):
            label = self.note(card, title)
            self.color_labels.append(label)
            seek = jclass("android.widget.SeekBar")(self.ctx)
            seek.setMax(maximum)
            seek.setProgress(round(draft["hsv"][index] * maximum))
            seek.setContentDescription(title)
            self.bind_back_swipe(seek, edge_only=True)

            def changed(progress, index=index, label=label, seek=seek, title=title, maximum=maximum):
                if self._page_token is token and self.dlg is not None and self.p._active:
                    label.setText("%s · %d%s" % (title, progress, "°" if maximum == 359 else "%"))
                    seek.setContentDescription(str(label.getText()))
                    self.color_component(index, progress)
            seek.setOnSeekBarChangeListener(_Slider(changed, lambda value: None))
            card.addView(seek, LL.LayoutParams(-1, self.dp(48)))
            self.controls[("color", index)] = seek
            self._focus_targets[("color", index)] = seek
        self.action(card, self.tr("Использовать общий цвет", "Use the shared color"), self.tr("Убрать собственный цвет этого элемента", "Clear this element's custom color"), lambda: self.set_color_draft(""))
        recent = self.p.recent_colors()
        if recent:
            saved = self.section(self.tr("Последние цвета", "Recent colors"))
            self.choices(saved, "recent_color", [(color, color, "") for color in recent], None,
                         lambda color: self.set_color_draft(color), sample=lambda color: self.color_sample(color))
        actions = self.new_card(self.content)
        self.action(actions, self.tr("Сохранить цвет", "Save color"), "", self.commit_color, primary=True)
        self.action(actions, self.tr("Отмена", "Cancel"), "", self.back)
        self.set_color_draft(draft["value"], update_field=False)

    def color_sample(self, value):
        view = jclass("android.view.View")(self.ctx)
        view.setBackground(self.surface(_parse_hex(value) or self.c["chip"], 12))
        return view

    def commit_color(self):
        draft = self.color_draft
        if draft is not None:
            draft["submitted"] = True
        if draft is None or not self.set_color_draft(str(self.color_field.getText()).strip(), update_field=False):
            if self.color_field is not None:
                self.color_field.requestFocus()
            return False
        value = draft["value"]
        if value:
            value = _hex_color(_parse_hex(value))
        values = {draft["key"]: value}
        if draft["key"] == "accent_color":
            values["indicator_color"] = ""
        self.apply_values(values)
        self.p.remember_color(value)
        self.hide_keyboard()
        self.back()
        return True

    def page_finish(self):
        background = self.section(self.tr("Фон капсулы", "Capsule surface"))
        self.choices(background, "bar_gradient", [(i, self.tr(*name), "") for i, name in enumerate(GRADIENT_NAMES)], self.p.number("bar_gradient"))
        self.color_link(background, "bar_color", self.tr("Основной цвет", "Primary color"))
        if self.p.number("bar_gradient"):
            self.color_link(background, "bar_color_end", self.tr("Второй цвет", "Second color"))
            self.note(background, self.tr("Автоматическая читаемость смягчает слишком контрастный переход, чтобы иконки были видны на всём фоне.",
                                          "Automatic contrast softens extreme gradients to keep icons readable across the surface."))
        self.slider(background, "bar_opacity", self.tr("Непрозрачность панели", "Dock opacity"), 50, 100)
        self.slider(background, "elevation", self.tr("Тень панели", "Dock shadow"), 0, 20)
        selection = self.section(self.tr("Выбранная вкладка", "Selected tab"))
        self.choices(selection, "indicator_style", [(i, self.tr(*name), "") for i, name in enumerate(INDICATOR_NAMES)], self.p.number("indicator_style"))
        if self.p.number("indicator_style") == 0:
            self.color_link(selection, "indicator_color", self.tr("Цвет подложки", "Pill color"))
        else:
            self.color_link(selection, "accent_color", self.tr("Цвет выделения и иконки", "Selection and icon color"))
            self.slider(selection, "indicator_weight", self.tr("Толщина выделения", "Selection thickness"), 1, 6)
        self.slider(selection, "indicator_opacity", self.tr("Непрозрачность выделения", "Selection opacity"), 20, 100, suffix="%")
        if self.p.number("indicator_style") in (2, 4, 5):
            self.slider(selection, "indicator_length", self.tr("Длина линии или маркера", "Line or marker length"), 12, 64, suffix=" dp")
        self.slider(selection, "indicator_inset", self.tr("Отступ выделения сверху и снизу", "Selection inset at top and bottom"), 0, 18)
        self.link(selection, self.tr("Скругление выделения", "Selection corners"), self.tr("0 — капсула", "0 for a pill") if not self.p.number("indicator_radius") else str(self.p.number("indicator_radius")),
                  lambda: self.edit_number("indicator_radius", self.tr("Скругление выделения", "Selection corners")))
        border = self.section(self.tr("Обводка капсулы", "Capsule border"))
        self.slider(border, "border_width", self.tr("Толщина обводки", "Border thickness"), 0, 3)
        self.color_link(border, "border_color", self.tr("Цвет обводки", "Border color"))

    def page_details(self):
        icons = self.section(self.tr("Выбранная иконка", "Selected icon"))
        self.slider(icons, "icon_scale", self.tr("Увеличение, %", "Scale, %"), 100, 125)
        self.slider(icons, "icon_lift", self.tr("Поднять иконку, dp", "Lift the icon, dp"), 0, 5)
        self.note(icons, self.tr("Размер и положение меняются вместе с выделением. Область нажатия остаётся на месте.",
                                "Size and position follow the selection transition. The tap target stays in place."))
        self.choices(icons, "icon_source", [(0, self.tr("Иконки приложения", "App icons"), ""), (1, self.tr("Встроенные Material", "Built-in Material"), ""),
                                           (2, self.tr("Контурные", "Outline"), ""), (3, self.tr("Геометрические", "Geometric"), "")], self.p.number("icon_source"))
        self.link(icons, self.tr("Рисунки кнопок", "Button artwork"), self.tr("Свой вариант для каждой кнопки и состояния", "Choose artwork for each button and state"), lambda: self.navigate("icons"), ICON_STORY)
        labels = self.section(self.tr("Подписи", "Labels"))
        self.choices(labels, "label_font", [(i, self.tr(*name), "") for i, name in enumerate(LABEL_FONTS)], self.p.number("label_font"))
        self.choices(labels, "label_weight", [(0, self.tr("Обычные", "Regular"), ""), (1, self.tr("Средние", "Medium"), ""),
                                             (2, self.tr("Жирные", "Bold"), "")], self.p.number("label_weight"))
        self.slider(labels, "label_size", self.tr("Размер текста, sp", "Text size, sp"), 10, 16)
        self.slider(labels, "label_tracking", self.tr("Межбуквенный интервал", "Letter spacing"), 0, 12, suffix="%")
        self.note(labels, self.tr("Дополнительное расстояние между буквами — в процентах от размера шрифта.",
                                 "Extra space between letters, as a percentage of the text size."))
        self.note(labels, self.tr("Показ подписи выбранной вкладки включается в разделе «Кнопки».", "Enable the selected tab label in Buttons."))
        counters = self.section(self.tr("Счётчики сообщений", "Message counters"))
        self.choices(counters, "badge_style", [(0, self.tr("Число", "Count"), ""), (1, self.tr("Точка", "Dot"), "")], self.p.number("badge_style"))
        self.color_link(counters, "badge_color", self.tr("Фон счётчика", "Counter background"))
        if not self.p.number("badge_style"):
            self.color_link(counters, "badge_text_color", self.tr("Текст счётчика", "Counter text"))
        self.note(counters, self.tr("Точка скрывает число на экране. В описании для озвучивания число сохраняется.",
                                   "The dot hides the visible count. The accessibility description keeps the count."))

    def page_icons(self):
        card = self.section(self.tr("Для каждой кнопки", "For each button"),
                            self.tr("Выберите рисунки обычной и выбранной иконки. Действие кнопки остаётся прежним.", "Choose normal and selected artwork. The button keeps its action."))
        keys = list(self.p.enabled_keys())
        if self.p.number("search_placement") == 1 and "search" not in keys:
            keys.append("search")
        for key in keys:
            normal, active = self.p.number("icon_normal_" + key), self.p.number("icon_active_" + key)
            description = self.tr(*ICON_FAMILIES[normal]) + " / " + (self.tr(*ICON_FAMILIES[active]) if active else self.tr("Как обычная", "Same as normal"))
            self.link(card, self.p.button_label(key), description, lambda key=key: self.open_icon(key), BUTTONS[key][0])
        self.note(card, self.tr("Для кнопок-действий используется обычный рисунок. Выбранное состояние проверяется в примере.",
                               "Action buttons use normal artwork. You can inspect the selected artwork in the sample."))
        if any(self.p.number("icon_normal_" + key) or self.p.number("icon_active_" + key) for key in BUTTONS):
            self.action(card, self.tr("Вернуть общие иконки", "Use shared artwork"), self.tr("Можно отменить в истории", "You can undo this in history"),
                        lambda: self.apply_values({prefix + key: 0 for key in BUTTONS for prefix in ("icon_normal_", "icon_active_")}), ICON_RESET)

    def open_icon(self, key):
        if key not in BUTTONS:
            raise ValueError("unsupported button")
        self.history.append(self.page_state())
        self.icon_draft = {"key": key, "normal": self.p.number("icon_normal_" + key), "active": self.p.number("icon_active_" + key)}
        self.page = "icon"
        self.render(scroll_y=0)

    def icon_sample(self, family, selected=False):
        draft = self.icon_draft
        values = dict(self.p.current_config(), **{"icon_normal_" + draft["key"]: draft["normal"], "icon_active_" + draft["key"]: draft["active"]})
        values[("icon_active_" if selected else "icon_normal_") + draft["key"]] = family
        ui = self.preview_ui(values)
        FL = jclass("android.widget.FrameLayout")
        frame = FL(self.ctx)
        colors = ui.p.compute_colors()
        background = colors["indicator"] if selected else colors["bar"]
        frame.setBackground(self.surface(background, 16, colors["border"]))
        rgb = _readable(colors["sel"] if selected else colors["unsel"], background)
        frame.addView(ui.icon_view(draft["key"], rgb, selected, 28), FL.LayoutParams(self.dp(28), self.dp(28), 17))
        return frame

    def select_icon(self, state, family):
        if state in ("normal", "active") and family in range(4):
            self.icon_draft[state] = family
            self.render_later()

    def page_icon(self):
        draft = self.icon_draft
        if draft is None:
            raise ValueError("no icon is being edited")
        values = dict(self.p.current_config(), **{"icon_normal_" + draft["key"]: draft["normal"], "icon_active_" + draft["key"]: draft["active"]})
        preview = self.section(self.p.button_label(draft["key"]), self.tr("Изменения применятся после сохранения", "Changes apply when you save"))
        self.config_preview(preview, values)
        normal = self.section(self.tr("Обычная иконка", "Normal icon"))
        self.choices(normal, "icon_normal", [(i, self.tr(*name), "") for i, name in enumerate(ICON_FAMILIES)], draft["normal"],
                     lambda value: self.select_icon("normal", value), sample=self.icon_sample)
        active = self.section(self.tr("Выбранная иконка", "Selected icon"))
        names = [(0, self.tr("Как обычная", "Same as normal"), "")] + [(i, self.tr(*ICON_FAMILIES[i]), "") for i in range(1, 4)]
        self.choices(active, "icon_active", names, draft["active"], lambda value: self.select_icon("active", value), sample=lambda value: self.icon_sample(value, True))
        self.action(self.content, self.tr("Сохранить иконки", "Save artwork"), "", self.commit_icon, primary=True)
        self.action(self.content, self.tr("Отмена", "Cancel"), "", self.back)

    def commit_icon(self):
        draft = self.icon_draft
        if draft is None:
            return False
        self.apply_values({"icon_normal_" + draft["key"]: draft["normal"], "icon_active_" + draft["key"]: draft["active"]})
        self.back()
        return True

    def page_menus(self):
        card = self.section(self.tr("Размер и форма меню", "Menu size and shape"))
        self.slider(card, "menu_width", self.tr("Ширина, dp", "Width, dp"), 220, 400)
        self.slider(card, "menu_radius", self.tr("Скругление углов, dp", "Corner radius, dp"), 0, 40)
        self.slider(card, "menu_row_height", self.tr("Минимальная высота пункта, dp", "Minimum row height, dp"), 48, 80)
        self.note(card, self.tr("Меню ограничивается экраном, а пункты растут вместе с системным шрифтом.", "The menu fits the screen, and rows grow with the system font."))
        self.choices(card, "menu_icon_style", [(0, self.tr("Значки на подложке", "Icons with a background"), ""),
                                              (1, self.tr("Только значки", "Plain icons"), ""), (2, self.tr("Только текст", "Text only"), "")], self.p.number("menu_icon_style"))
        backdrop = self.section(self.tr("Фон под меню", "Menu backdrop"))
        self.switch(backdrop, "menu_blur", self.tr("Размывать интерфейс", "Blur the interface"), self.tr("Снимок создаётся при открытии меню", "A snapshot is created when the menu opens"))
        self.slider(backdrop, "menu_dim", self.tr("Затемнение, %", "Dimming, %"), 0, 60)
        motion = self.section(self.tr("Появление меню", "Menu entrance"))
        self.choices(motion, "menu_reveal", [(0, self.tr("Разворачивание", "Unfold"), ""), (1, self.tr("Подъём", "Rise"), ""),
                                            (2, self.tr("Проявление", "Fade"), "")], self.p.number("menu_reveal"))
        self.link(motion, self.tr("Скорость и включение анимаций", "Animation speed and switches"), "", lambda: self.navigate("motion"))

    def appearance_sample(self, index):
        values = dict(self.p.current_config(), **self.p.appearance_values(index))
        ui = self.preview_ui(values)
        colors = ui.p.compute_colors()
        LL, FL = jclass("android.widget.LinearLayout"), jclass("android.widget.FrameLayout")
        frame = FL(self.ctx)
        row = LL(self.ctx)
        row.setGravity(16)
        row.setOrientation(0)
        width = min(100, int((ui.p.number("width_dp") or 334) * 100 / 334))
        height = max(18, int((ui.p.number("height_dp") or DEF_H) / 3))
        frame_radius = max(self.dp(height / 2), self.dp(ui.p.number("bar_radius") / 3))
        clipper = FL(self.ctx)
        clipper.setClipToOutline(True)
        clipper.setBackground(ui.p.bar_background(colors, lambda value: max(0, self.dp(value / 3))))
        clipper.getBackground().setCornerRadius(float(frame_radius))
        bar = LL(self.ctx)
        bar.setGravity(17)
        bar.setOrientation(0)
        for position in range(3):
            slot = LL(self.ctx)
            slot.setOrientation(0)
            slot.setGravity(17)
            slot.setClipChildren(False)
            if position == 0:
                slot.setBackground(ui.p.indicator_preview(colors, lambda value: max(1, self.dp(value / 3)), height=self.dp(max(12, height - 4))))
            dot = jclass("android.view.View")(self.ctx)
            dot.setBackground(self.rr(colors["sel"] if position == 0 else colors["unsel"], 3))
            slot.addView(dot, LL.LayoutParams(self.dp(5), self.dp(5)))
            label_on = position == 0 and values["show_labels"]
            if label_on:
                label = jclass("android.view.View")(self.ctx)
                label.setBackground(self.rr(colors["sel"], 2))
                params = LL.LayoutParams(self.dp(12), self.dp(3))
                params.leftMargin = self.dp(3)
                slot.addView(label, params)
            params = LL.LayoutParams(0, self.dp(max(12, height - 4)), 1.8 if label_on else 1.0)
            params.setMargins(self.dp(3), 0, self.dp(3), 0)
            bar.addView(slot, params)
        clipper.addView(bar, FL.LayoutParams(-1, -1))
        row.addView(clipper, LL.LayoutParams(self.dp(width), self.dp(height)))
        frame.addView(row, FL.LayoutParams(-2, -2, 17))
        return frame

    def page_search(self):
        card = self.section(self.tr("Расположение поиска", "Search position"))
        self.choices(card, "search_placement", [(1, self.tr("Справа от панели", "Beside the dock"), self.tr("Отдельная кнопка", "Separate button")),
                     (0, self.tr("Внутри панели", "Inside the dock"), self.tr("Рядом с вкладками", "With your tabs")),
                     (2, self.tr("Скрыть", "Hide"), self.tr("Убрать кнопку поиска", "Remove the search button"))], self.p.number("search_placement"))
        if self.p.number("search_placement") == 1:
            shape = self.section(self.tr("Форма и размер", "Shape and size"))
            self.link(shape, self.tr("Выбрать форму", "Choose a shape"), self.p.search_shape_label(), self.open_shapes, ICON_SEARCH)
            self.slider(shape, "search_size", self.tr("Размер кнопки", "Button size"), 44, 64)
            self.slider(shape, "search_gap", self.tr("Расстояние до панели", "Space beside the dock"), 4, 24)
            self.switch(shape, "search_chats_only", self.tr("Показывать только в чатах", "Show only in Chats"), self.tr("В других разделах поиск скрывается", "Search is hidden in other sections"))
            color = self.section(self.tr("Цвет кнопки поиска", "Search button color"))
            self.choices(color, "search_color_mode", [(0, self.tr("Как панель", "Match the dock"), ""),
                         (1, self.tr("Акцентная", "Accent"), ""), (2, self.tr("Свои цвета", "Custom colors"), "")], self.p.number("search_color_mode"))
            if self.p.number("search_color_mode") == 2:
                for key, title in (("search_background", self.tr("Фон кнопки", "Button background")),
                                   ("search_icon_color", self.tr("Иконка поиска", "Search icon"))):
                    self.link(color, title, str(self.p.get_setting(key, "")) or self.tr("Автоматически", "Automatic"),
                              lambda key=key, title=title: self.input_page(title,
                                  self.tr("Цвет в формате #7965C1. Пусто — автоматически.", "A color such as #7965C1. Empty is automatic."),
                                  str(self.p.get_setting(key, "")), lambda text: self.save_field(key, text), key=key))
            self.link(self.content, self.tr("Оформление поиска", "Search appearance"),
                      self.tr("Иконка, тень, обводка и непрозрачность", "Icon, shadow, border and opacity"), lambda: self.navigate("search_finish"))
            self.link(self.content, self.tr("Точные настройки поиска", "Fine-tune search"), self.tr("Свои скругления и точные значения", "Custom corners and exact values"), lambda: self.open_fields("search"))
        else:
            self.note(self.content, self.tr("Форма и размер отдельно настраиваются, когда поиск находится справа от панели.",
                                            "Shape and size options are available when search sits beside the dock."))

    def open_shapes(self):
        self._shape_undo_saved = False
        self.navigate("shapes")

    def search_style_option(self, key, title, fallback, inherited, low, high, unit):
        card = self.section(title)
        value = self.p.number(key)
        base = max(low, min(high, self.p.number(fallback)))
        self.choices(card, key + "_inherit", [(True, self.tr("Как у панели", "Match the dock"), str(base) + unit),
                                             (False, self.tr("Своё значение", "Custom value"), "")], value == inherited,
                     lambda use_dock: self.apply_values({key: str(inherited if use_dock else base if value == inherited else value)}))
        if value != inherited:
            self.slider(card, key, title, low, high, suffix=unit)
        return card

    def page_search_finish(self):
        if self.p.number("search_placement") != 1:
            self.note(self.content, self.tr("Эти параметры сохранены для отдельной кнопки справа.",
                                           "These settings are saved for the separate button beside the dock."))
        self.search_style_option("search_icon_dp", self.tr("Размер иконки", "Icon size"), "icon_size", 0, 18, 32, " dp")
        self.search_style_option("search_elevation", self.tr("Тень поиска", "Search shadow"), "elevation", -1, 0, 32, " dp")
        border = self.search_style_option("search_border_width", self.tr("Толщина обводки", "Border width"), "border_width", -1, 0, 4, " dp")
        self.color_link(border, "search_border_color", self.tr("Цвет обводки поиска", "Search border color"))
        self.search_style_option("search_opacity", self.tr("Непрозрачность поиска", "Search opacity"), "bar_opacity", 0, 1, 100, "%")
        self.note(self.content, self.tr("Эти параметры меняют только отдельный поиск. «Как у панели» следует за дальнейшими изменениями панели.",
                                       "These options affect only the separate search button. Match the dock follows later dock changes."))

    def shape_sample(self, index):
        FL = jclass("android.widget.FrameLayout")
        sample = FL(self.ctx)
        button = FL(self.ctx)
        colors = self.p.compute_colors()
        size = self.dp(52)
        button.setBackground(self.p.search_background(colors, self.dp, size, index))
        _, foreground = self.p.search_palette(colors)
        icon_size = self.p.search_icon_size(size, self.dp, index)
        button.addView(self.icon_view("search", foreground, False), FL.LayoutParams(icon_size, icon_size, 17))
        sample.addView(button, FL.LayoutParams(size, size, 17))
        return sample

    def page_shapes(self):
        card = self.section(self.tr("Выберите форму", "Choose a shape"),
                            self.tr("Цвет и размер берутся из настроек поиска", "Uses your search color and size"))
        self.choices(card, "search_shape", [(index, self.p.search_shape_label(index), "") for index in range(len(SEARCH_SHAPES))],
                     self.p.number("search_shape"), self.choose_shape, sample=self.shape_sample)
        if self.p.number("search_shape") == 4:
            self.link(card, self.tr("Скругление углов", "Corner radius"), self.tr("%d dp", "%d dp") % self.p.number("search_radius"),
                      lambda: self.edit_number("search_radius", self.tr("Скругление поиска", "Search corner radius")))
        self.note(card, self.tr("Форма применяется сразу. «Назад» вернёт к настройкам поиска.",
                               "The shape is applied immediately. Back returns to search settings."))

    def choose_shape(self, index):
        if index == self.p.number("search_shape"):
            return
        if self.p.apply_config({"search_shape": index}, remember=not self._shape_undo_saved):
            self._shape_undo_saved = True
            self.render_later()

    def page_motion(self):
        card = self.section(self.tr("Анимация и вибрация", "Animation and haptics"))
        self.switch(card, "animations", self.tr("Плавные переходы", "Smooth transitions"), self.tr("Движение выделения, поиска и меню", "Selection, search and menus"))
        if _to_bool(self.p.get_setting("animations", True), True):
            self.choices(card, "animation_ms", [("180", self.tr("Быстро", "Quick"), ""), ("320", self.tr("Спокойно", "Balanced"), ""),
                         ("480", self.tr("Плавно", "Relaxed"), "")], str(self.p.number("animation_ms")))
            if self.p.number("animation_ms") not in (180, 320, 480):
                self.note(card, self.tr("Своя длительность: %d мс", "Custom duration: %d ms") % self.p.number("animation_ms"))
            self.choices(card, "animation_curve", [(i, self.tr(*name), "") for i, name in enumerate(CURVE_NAMES)], self.p.number("animation_curve"))
            channels = self.section(self.tr("Движение по отдельности", "Motion for each element"),
                                    self.tr("0 мс в точном значении — общая длительность", "An exact value of 0 ms uses the shared duration"))
            for channel, title in (("selection", self.tr("Выделение и иконки", "Selection and icons")), ("search", self.tr("Кнопка поиска", "Search button")),
                                   ("menu", self.tr("Меню удержания", "Long-press menu")), ("merge", self.tr("Встраивание кнопок приложения", "Merging the app buttons"))):
                self.switch(channels, "animate_" + channel, title, "")
                if _to_bool(self.p.get_setting("animate_" + channel, True), True):
                    self.link(channels, self.tr("Длительность: ", "Duration: ") + title,
                              self.tr("Общая", "Shared") if not self.p.number(channel + "_ms") else self.tr("%d мс", "%d ms") % self.p.number(channel + "_ms"),
                              lambda channel=channel, title=title: self.edit_number(channel + "_ms", title))
            self.choices(channels, "search_motion", [(0, self.tr("Поиск: сдвиг", "Search: slide"), ""), (1, self.tr("Поиск: уменьшение", "Search: shrink"), ""),
                                                    (2, self.tr("Поиск: проявление", "Search: fade"), "")], self.p.number("search_motion"))
            self.note(channels, self.tr("Системное отключение анимаций учитывается. Повторное нажатие продолжает переход из текущего положения.",
                                       "System animation settings apply. A repeated tap continues from the current position."))
        self.switch(card, "haptic", self.tr("Лёгкая вибрация", "Gentle haptics"), self.tr("При нажатии на кнопку", "When you tap a button"))
        hold = self.section(self.tr("Удержание кнопки", "Long press"))
        self.choices(hold, "long_press", [(0, self.tr("Меню действий", "Action menu"), self.tr("Папки, аккаунты и другое", "Folders, accounts and more")),
                     (1, self.tr("Настройка кнопок", "Edit buttons"), ""), (2, self.tr("Ничего", "Do nothing"), ""),
                     (3, self.tr("Меню приложения", "App's own menu"), "")], self.p.number("long_press"))
        self.link(self.content, self.tr("Точная скорость и характер анимации", "Fine-tune motion"), "", lambda: self.open_fields("motion"))
        self.link(self.content, self.tr("Оформление меню удержания", "Style the long-press menu"), "", lambda: self.navigate("menus"))

    def page_profiles(self):
        card = self.section(self.tr("Текущая панель", "Current dock"),
                            self.tr("Сохраните кнопки, цвета, размеры и поведение одним конфигом", "Save buttons, colors, sizes and behavior in one configuration"))
        self.link(card, self.tr("Сохранить текущую панель", "Save the current dock"), self.tr("Дайте ей имя, чтобы найти позже", "Give it a name for later"), self.save_current, ICON_SAVED, primary=True)
        self.action(card, self.tr("Поделиться текущей панелью", "Share the current dock"), self.tr("Отправить другу файл .fdock", "Send a .fdock file to a friend"), self.p.share_config)
        incoming = self.section(self.tr("Импорт конфига", "Import a configuration"))
        self.action(incoming, self.tr("Открыть файл", "Open a file"), self.tr("Выбрать скачанный .fdock", "Choose a downloaded .fdock file"), self.p.pick_config_file)
        self.action(incoming, self.tr("Вставить из сообщения", "Paste from a message"), self.tr("Для конфигов, отправленных текстом", "For configurations shared as text"), self.p.import_config)
        profiles = self.p.local_profiles()
        saved = self.section(self.tr("Сохранённые · %d из %d", "Saved · %d of %d") % (len(profiles), PROFILE_LIMIT))
        if len(profiles) == PROFILE_LIMIT:
            self.note(saved, self.tr("Все места заняты. Чтобы сохранить новый вариант, откройте и удалите ненужный.",
                                     "Your collection is full. Open and delete an unused setup to save a new one."))
        if not profiles:
            self.note(saved, self.tr("Пока пусто. Нажмите «Сохранить текущую панель», чтобы добавить первый конфиг.",
                                      "No saved configurations. Tap Save the current dock to add the first one."))
        current = self.p.current_config()
        for item in profiles:
            same = item["settings"] == current
            row = self.link(saved, item["name"], (self.tr("Сейчас на панели · ", "Currently applied · ") if same else "") + self.p.config_summary(item["settings"]),
                            lambda ident=item["id"]: self.open_profile(ident), ICON_SAVED, selected=same, focus_key=("profile", item["id"]))
            row.removeView(row.getChildAt(0))
            params = jclass("android.widget.LinearLayout").LayoutParams(self.dp(40), self.dp(40))
            params.rightMargin = self.dp(12)
            row.addView(self.config_badge(item["settings"]), 0, params)
        if self.p.get_setting(UNDO_KEY, ""):
            self.action(self.content, self.tr("Вернуть предыдущий вид", "Restore previous look"), self.tr("Перед загрузкой конфига он сохраняется автоматически", "Kept automatically before loading a configuration"), self.restore_previous, ICON_RESET)

    def save_current(self):
        self.input_page(self.tr("Название конфига", "Configuration name"), self.tr("Например, «Мята» или «На каждый день»", "For example, Mint or Everyday"),
                        self.tr("Моя панель", "My dock"), lambda name: self.saved(self.p.save_profile(name)), max_length=40)

    def saved(self, item):
        if self.page == "input":
            self.back()
        elif self.page == "import":
            self.page = "profiles"
            self.history = ["home"]
            self.incoming = None
            self.render(scroll_y=0)
        self.p.notify(self.tr("Конфиг сохранён", "Configuration saved"))
        self.open_profile(item["id"])

    def open_profile(self, profile_id):
        state = self.page_state()
        self.profile_id = profile_id
        self.history.append(state)
        self.page = "profile"
        self.render(scroll_y=0)

    def page_profile(self):
        item = self.p.profile(self.profile_id)
        card = self.section(item["name"], self.p.config_summary(item["settings"]))
        self.config_preview(card, item["settings"])
        same = item["settings"] == self.p.current_config()
        if same:
            self.status(card, self.tr("Сейчас на панели", "Currently applied"), self.tr("Этот вариант уже применяется", "You are using this setup"))
        else:
            self.action(card, self.tr("Применить", "Apply"), self.tr("Предыдущий вид можно будет вернуть", "You can restore the previous look"),
                        lambda: self.load_profile(item["id"]), primary=True)
        self.link(card, self.tr("Применить по частям", "Apply selected sections"), self.tr("Оформление, кнопки, поиск или анимации", "Appearance, buttons, search or motion"), lambda: self.open_profile_parts(item["id"]))
        self.action(card, self.tr("Поделиться", "Share"), self.tr("Другу понадобится Floating Dock", "Your friend needs Floating Dock"), lambda: self.p.share_config(item["id"]))
        self.action(card, self.tr("Скопировать текст конфига", "Copy configuration text"), self.tr("Можно вставить прямо в сообщение", "Paste it into a message"), lambda: self.copy_profile(item))
        manage = self.section(self.tr("Управление", "Manage"))
        self.link(manage, self.tr("Переименовать", "Rename"), "", lambda: self.input_page(self.tr("Новое имя", "New name"), "", item["name"],
                    lambda name: self.rename_saved(item["id"], name), max_length=40))
        self.action(manage, self.tr("Создать копию", "Make a copy"), self.tr("Оригинал останется в списке", "Keep the original in your collection"),
                    lambda: self.saved(self.p.save_profile(item["name"], item["settings"])))
        self.action(manage, self.tr("Обновить текущим видом панели", "Update with the current dock"),
                    self.tr("Заменить содержимое этого конфига", "Replace this saved setup"), lambda: self.confirm_update(item))
        self.action(manage, self.tr("Удалить конфиг", "Delete configuration"), self.tr("Вид панели не изменится", "Your dock will keep its current look"),
                    lambda: self.confirm_delete(item), red=True)

    def preview_ui(self, values):
        # Независимый объект читает только переданные настройки и не трогает хранилище.
        class Preview:
            def get_setting(self, key, default=None):
                return values.get(key, default)

            def __getattr__(self, name):
                if name in ("theme_color", "is_dark_theme", "native_tab_color", "touch_scale_feedback"):
                    return getattr(self.plugin, name)
                method = getattr(type(self.plugin), name, None)
                return method.__get__(self, type(self)) if callable(method) else getattr(self.plugin, name)
        preview = Preview()
        preview.plugin = self.p
        ui = DockStudio(preview)
        ui.ctx, ui.ru, ui.density = self.ctx, self.ru, self.density
        ui._layout_width = self._layout_width
        ui.sel = _normalize_keys(values.get("order", DEFAULTS["order"]))
        ui.available = set(FAB_FIELDS)
        ui.load_colors()
        return ui

    def config_preview(self, parent, values, selected_key=None):
        parent.addView(self.preview_ui(values).preview_view(selected_key), jclass("android.widget.LinearLayout").LayoutParams(-1, -2))

    def config_badge(self, values):
        FL = jclass("android.widget.FrameLayout")
        preview = self.preview_ui(values).p
        colors = preview.compute_colors()
        badge = FL(self.ctx)
        badge.setImportantForAccessibility(4)
        bar = FL(self.ctx)
        bar.setBackground(self.p.pill(colors["bar"], self.dp(10)))
        bar.getBackground().setStroke(max(1, self.dp(1)), _jc(colors["border"]))
        selected = jclass("android.view.View")(self.ctx)
        selected.setBackground(self.rr(colors["indicator"], 6))
        params = FL.LayoutParams(self.dp(12), self.dp(10), 19)
        params.leftMargin = self.dp(3)
        bar.addView(selected, params)
        separate = preview.number("search_placement") == 1
        badge.addView(bar, FL.LayoutParams(self.dp(27 if separate else 40), self.dp(18), 19))
        if separate:
            dot = jclass("android.view.View")(self.ctx)
            background, _ = preview.search_palette(colors)
            dot.setBackground(self.surface(background, 8, colors["border"]))
            badge.addView(dot, FL.LayoutParams(self.dp(10), self.dp(10), 21))
        return badge

    def load_profile(self, profile_id):
        changed = self.p.apply_profile(profile_id)
        self.p.notify(self.tr("Панель обновлена", "Dock updated") if changed else self.tr("Этот вариант уже на панели", "This setup is already applied"))
        self.page = "home"
        self.history = []
        self.edit = self.incoming = None
        self.render(scroll_y=0)

    def open_profile_parts(self, profile_id):
        item = self.p.profile(profile_id)
        self.parts = {"name": item["name"], "settings": item["settings"], "groups": {group[0] for group in CONFIG_GROUPS}}
        self.navigate("parts")

    def section_toggles(self, parent, data):
        for key, ru, en in CONFIG_GROUPS:
            on = key in data["groups"]
            available = sum(_config_group(item) == key for item in data["settings"])
            row = self.action(parent, self.tr(ru, en),
                              self.tr("Включено", "Included") if on else self.tr("Оставить мои настройки", "Keep my settings"),
                              lambda key=key: self.toggle_config_group(data, key), selected=on, focus_key=("parts", key))
            row.setSelected(on)
            self.accessibility(row, "setStateDescription", self.tr("Включено", "Included") if on else self.tr("Не включено", "Not included"))
            if not available:
                row.setEnabled(False)
                row.setAlpha(0.55)
            self.controls[("parts", key)] = row

    def toggle_config_group(self, data, group):
        groups = set(data["groups"])
        groups.symmetric_difference_update({group})
        data["groups"] = groups
        self.render_later()

    def selected_config_values(self, data):
        all_groups = {group[0] for group in CONFIG_GROUPS}
        base = dict((data.get("base") if data["groups"] == all_groups else None) or self.p.current_config())
        if data["groups"]:
            base.update(_select_config(data["settings"], data["groups"], base))
        return _clean_settings(base)

    @staticmethod
    def has_selected_settings(data):
        return any(_config_group(key) in data["groups"] for key in data["settings"])

    def page_parts(self):
        data = self.parts
        if data is None:
            raise ValueError("no configuration selected")
        card = self.section(data["name"], self.tr("Отмеченные разделы заменят ваши настройки. Остальные сохранятся.",
                                               "Selected sections replace your settings. Other sections stay as they are."))
        self.config_preview(card, self.selected_config_values(data))
        self.section_toggles(card, data)
        apply = self.action(card, self.tr("Применить выбранное", "Apply selected sections"), "", self.commit_parts, primary=True)
        apply.setEnabled(self.has_selected_settings(data))
        if not self.has_selected_settings(data):
            self.note(card, self.tr("Выберите хотя бы один раздел", "Choose at least one section"))
        self.action(card, self.tr("Отмена", "Cancel"), "", self.back)

    def commit_parts(self):
        data = self.parts
        if data is None or not self.has_selected_settings(data):
            return False
        changed = self.p.apply_config_parts(data["settings"], data["groups"])
        self.p.notify(self.tr("Выбранные разделы применены", "Selected sections applied") if changed else self.tr("Эти настройки уже применены", "These settings are already applied"))
        self.back()
        return changed

    def copy_profile(self, item):
        from android_utils import copy_to_clipboard
        copy_to_clipboard(self.p.config_json(item["settings"], item["name"]))
        self.p.notify(self.tr("Конфиг скопирован. Отправьте его другу сообщением.", "Copied. Paste it into a message for your friend."))

    def rename_saved(self, profile_id, name):
        self.p.rename_profile(profile_id, name)
        self.back()

    def confirm_delete(self, item):
        def remove():
            self.p.delete_profile(item["id"])
            if self.page == "profile" and self.profile_id == item["id"]:
                if self.history:
                    self.back()
                else:
                    self.page = "profiles"
                    self.render(scroll_y=0)
            else:
                self.render_later()
            self.p.notify(self.tr("Конфиг удалён", "Configuration deleted"))
        self.p._dialog(self.tr("Удалить «%s»?", "Delete “%s”?") % item["name"],
                       self.tr("Исчезнет только сохранённый вариант. Текущая панель останется.", "Only this saved copy will be removed. Your current dock stays as it is."), remove, self.tr("Удалить", "Delete"))

    def confirm_update(self, item):
        def update():
            self.p.update_profile(item["id"])
            self.p.notify(self.tr("Сохранённый вариант обновлён", "Saved configuration updated"))
            self.render_later()
        self.p._dialog(self.tr("Обновить «%s»?", "Update “%s”?") % item["name"],
                       self.tr("В этот конфиг запишется нынешний вид панели.", "Replace this configuration with your dock's current setup."),
                       update, self.tr("Обновить", "Update"))

    def page_import(self):
        data = self.incoming
        if data is None:
            self.page_profiles()
            return
        if "groups" not in data:
            data["groups"] = {group[0] for group in CONFIG_GROUPS}
            data["base"] = {key: value for key, value in (data.get("values") or self.p.current_config()).items() if key not in data["settings"]}
            data["base"] = dict(self.p.current_config(), **data["base"])
        values = self.selected_config_values(data)
        card = self.section(data["name"], self.p.config_summary(values))
        self.config_preview(card, values)
        self.section_toggles(card, data)
        self.note(card, self.tr("В библиотеке сохранится весь конфиг. На панели изменятся только отмеченные разделы.",
                               "The full configuration is saved in your library. Only selected sections change on your dock."))
        self.note(card, self.tr("Посмотрите, подходит ли вам этот вариант. Предыдущий вид сохранится для возврата.",
                                "See if this look works for you. Your previous setup will be kept for restoring."))
        apply = self.action(card, self.tr("Сохранить и применить", "Save and apply"), self.tr("Добавить в «Мои конфиги» и включить", "Add to your collection and use it now"), lambda: self.accept_import(True), primary=True)
        apply.setEnabled(self.has_selected_settings(data))
        if not self.has_selected_settings(data):
            self.note(card, self.tr("Для применения выберите хотя бы один раздел", "Choose at least one section to apply"))
        self.action(card, self.tr("Только сохранить", "Just save"), self.tr("Посмотреть позже, не меняя панель", "Keep it for later without changing your dock"), lambda: self.accept_import(False))
        self.action(card, self.tr("Отмена", "Cancel"), "", self.back)

    def accept_import(self, apply):
        data = self.incoming
        if data is None or (apply and "groups" in data and not self.has_selected_settings(data)):
            return False
        values = data.get("values") or dict(self.p.current_config(), **data["settings"])
        item = self.p.save_profile(data["name"], values)
        if apply:
            groups = data.get("groups", {group[0] for group in CONFIG_GROUPS})
            if groups == {group[0] for group in CONFIG_GROUPS}:
                self.p.apply_config(values, remember=True)
            else:
                self.p.apply_config_parts(data["settings"], groups)
            self.incoming = None
            self.page = "home"
            self.history = []
            self.edit = None
            self.render(scroll_y=0)
        else:
            self.saved(item)
        return True

    def restore_previous(self):
        if self.p.undo_config():
            self.p.notify(self.tr("Предыдущий вид возвращён", "Previous look restored"))
            self.render_later()

    def repeat_change(self):
        if self.p.redo_config():
            self.p.notify(self.tr("Изменение повторено", "Change redone"))
            self.render_later()

    def page_changes(self):
        history = self.p.config_history()
        card = self.section(self.tr("Отмена и повтор", "Undo and redo"),
                            self.tr("Отмена: %d · повтор: %d. Сохраняются до 20 шагов.", "Undo: %d · redo: %d. Up to 20 steps are kept.") % (len(history["undo"]), len(history["redo"])))
        self.config_preview(card, self.p.current_config())
        undo = self.action(card, self.tr("Отменить изменение", "Undo change"), "", self.restore_previous, ICON_RESET)
        redo = self.action(card, self.tr("Повторить изменение", "Redo change"), "", self.repeat_change)
        undo.setEnabled(bool(history["undo"]))
        redo.setEnabled(bool(history["redo"]))
        self.note(card, self.tr("Новое изменение убирает ветку повтора. История остаётся на устройстве и не отправляется вместе с конфигом.",
                               "A new change clears redo. History stays on this device and is not shared with configurations."))
        if not history["undo"] and not history["redo"]:
            self.note(card, self.tr("Измените любой параметр панели — здесь появится возможность его отменить.", "Change a dock setting to start using undo."))

    def close_live_preview(self):
        preview, self._live_preview = self._live_preview, None
        if preview is not None:
            _cleanup(("live preview cleanup", preview.close))

    def page_live(self):
        card = self.section(self.tr("Попробуйте вашу панель", "Try your dock"),
                            self.tr("Нажимайте вкладки и удерживайте кнопки. Действия здесь показывают пример и не открывают другие экраны.",
                                    "Tap tabs and hold buttons. Actions here show a sample without opening another app screen."))
        self.live_status = self.note(card, self.tr("Выберите вкладку в предпросмотре", "Select a tab in the preview"))
        self.live_status.setAccessibilityLiveRegion(1)
        self._live_preview = preview = LiveDockPreview(self, self.p.current_config())
        panel = preview.build()
        holder = jclass("android.widget.LinearLayout")(self.ctx)
        holder.setGravity(17)
        holder.setPadding(0, self.dp(20), 0, self.dp(20))
        holder.setBackground(self.rr(self.c["stage"], 22))
        holder.addView(panel, panel.getLayoutParams())
        card.addView(holder, jclass("android.widget.LinearLayout").LayoutParams(-1, -2))
        if preview._search is not None:
            self.action(card, self.tr("Проверить появление поиска", "Test the search transition"),
                        self.tr("Нажатие скрывает или возвращает кнопку", "Tap to hide or show the button"),
                        lambda: preview.set_search_visible(preview._search_target < 0.5) if preview._active else None)
        self.action(card, self.tr("Проверить меню удержания", "Test the long-press menu"),
                    self.tr("Открыть пример для выбранной вкладки", "Open a sample for the selected tab"),
                    lambda: preview.show_tab_menu(preview._keys[max(0, preview._sel)], preview._slots[max(0, preview._sel)]) if preview._active else None)
        if self.p.number("height_dp") and self.p.number("height_dp") < 48:
            self.note(card, self.tr("Здесь высота увеличена до 48 dp для удобного нажатия. Настройка панели не меняется.",
                                   "This preview is 48 dp high for easier tapping. Your dock height is unchanged."))
        self.note(card, self.tr("Предпросмотр использует движение и выделение самой панели. Изменения настроек проверяйте после возвращения на этот экран.",
                               "The preview uses the dock's own motion and selection code. Reopen it after changing settings."))

    def page_find(self):
        LL = jclass("android.widget.LinearLayout")
        card = self.section(self.tr("Найти настройку", "Find a setting"))
        field = self.search_field = jclass("android.widget.EditText")(self.ctx)
        field.setText(self.query or "")
        field.setTextSize(2, 17.0)
        field.setTextColor(_jc(_readable(self.c["text"], self.c["chip"])))
        field.setHint(self.tr("Тень, подпись, размер поиска…", "Shadow, label, search size…"))
        field.setHintTextColor(_jc(_readable(self.c["sub"], self.c["chip"])))
        field.setContentDescription(self.tr("Поиск по настройкам панели", "Search dock settings"))
        field.setSingleLine(True)
        field.setInputType(524289)
        field.setImeOptions(3 | 0x10000000)
        field.setPadding(self.dp(12), self.dp(10), self.dp(12), self.dp(10))
        field.setMinimumHeight(self.dp(52))
        field.setBackground(self.surface(self.c["chip"], 16, self.c["accent"]))
        self.bind_back_swipe(field, edge_only=True)
        card.addView(field, LL.LayoutParams(-1, -2))
        self._focus_targets[("find", "query")] = field
        self.find_results = LL(self.ctx)
        self.find_results.setOrientation(1)
        self.content.addView(self.find_results, LL.LayoutParams(-1, -2))
        token = self._page_token

        def changed(value):
            if self.dlg is None or self._page_token is not token:
                return
            if len(value) > 96:
                field.setText(value[:96])
                field.setSelection(int(field.length()))
                return
            self.query = value[:96]
            pending = self._search_job = object()

            def update():
                if self._search_job is pending and self._page_token is token and self.dlg is not None and self.p._active:
                    self._search_job = None
                    self.render_find_results()
            run_on_ui_thread(update, 120)
        field.addTextChangedListener(_TextChanged(changed))
        self.render_find_results()

    def render_find_results(self):
        self.find_results.removeAllViews()
        for key in list(self._focus_targets):
            if key[0] == "result":
                del self._focus_targets[key]
        results = self.p.find_settings(self.query or "")
        if not self.query:
            preferred = ("height_dp", "accent_color", "icon_source", "search_size", "animation_ms", "show_labels")
            results = sorted(results, key=lambda item: preferred.index(item["key"]) if item["key"] in preferred else len(preferred))[:6]
        card = self.new_card(self.find_results)
        self.head(card, self.tr("Часто используемые", "Common settings") if not self.query else self.tr("Найдено: %d", "Found: %d") % len(results), "")
        if not results:
            self.note(card, self.tr("Ничего не найдено. Попробуйте «цвет», «подпись» или «поиск».", "No matches. Try color, label or search."))
        for item in results[:24]:
            self.link(card, item["title"], item["path"], lambda key=item["key"]: self.open_setting(key), focus_key=("result", item["key"]))
        if len(results) > 24:
            self.note(card, self.tr("Показаны первые 24 результата. Уточните запрос.", "Showing the first 24 matches. Refine your search."))

    def open_setting(self, key):
        item = next((item for item in self.p.settings_catalog() if item["key"] == key), None)
        if item is None:
            return
        self.hide_keyboard()
        if key in COLOR_KEYS:
            self.open_color(key, item["title"])
        elif key.startswith(("icon_normal_", "icon_active_")):
            self.open_icon(key.split("_", 2)[2])
        elif key == "style_preset":
            self.navigate("styles")
        elif key == "order" or key.startswith("btn_"):
            self.navigate("buttons")
        elif key in NUMBER_LIMITS and not item["options"]:
            self.edit_number(key, item["title"])
        elif isinstance(DEFAULTS[key], str) and key not in COLOR_KEYS:
            self.input_page(item["title"], item["hint"], str(self.p.get_setting(key, DEFAULTS[key])), lambda text: self.save_field(key, text), key=key, max_length=32)
        else:
            self.search_key = key
            self.navigate("setting")

    def page_setting(self):
        item = next((item for item in self.p.settings_catalog() if item["key"] == self.search_key), None)
        if item is None:
            raise ValueError("setting is unavailable")
        card = self.section(item["title"], item["path"])
        key = item["key"]
        if isinstance(DEFAULTS[key], bool):
            self.switch(card, key, item["title"], item["hint"])
        else:
            self.choices(card, key, [(i, title, "") for i, title in enumerate(item["options"])], self.p.number(key))
        route = {"appearance": "look", "buttons": "buttons", "search": "search", "motion": "motion"}[_config_group(key)]
        self.link(card, self.tr("Все настройки раздела", "All settings in this section"), item["path"], lambda: self.navigate(route))

    def input_page(self, title, hint, initial, callback, numeric=False, multiline=False, max_length=None, key=None):
        state = self.page_state()
        self.edit = {"title": title, "hint": hint, "initial": str(initial), "callback": callback, "numeric": numeric,
                     "multiline": multiline, "max_length": max_length, "key": key}
        self.history.append(state)
        self.page = "input"
        self.render(scroll_y=0)

    def page_input(self):
        edit = self.edit
        card = self.section(edit["title"], edit["hint"])
        field = self.input = jclass("android.widget.EditText")(self.ctx)
        self._input_edit = edit
        text = str(edit.get("draft", edit["initial"]))
        field.setText(text)
        field.setTextSize(2, 17.0)
        field.setTextColor(_jc(self.c["text"]))
        field.setHint("")
        field.setContentDescription(edit["title"])
        field.setSingleLine(not edit["multiline"])
        if edit["numeric"]:
            field.setInputType(2 | (4096 if NUMBER_LIMITS.get(edit.get("key"), (0, 0))[0] < 0 else 0))
        else:
            field.setInputType(131073 if edit["multiline"] else (524289 if edit.get("key") in COLOR_KEYS else 1))
        field.setPadding(self.dp(12), self.dp(12), self.dp(12), self.dp(12))
        field.setMinimumHeight(self.dp(52))
        field.setBackground(self.surface(self.c["chip"], 16, self.c["accent"]))
        self.bind_back_swipe(field, edge_only=True)
        field.setImeOptions(6 | 0x10000000)  # IME_ACTION_DONE | IME_FLAG_NO_EXTRACT_UI
        studio, token = self, self._page_token

        class Submit(dynamic_proxy(jclass("android.widget.TextView$OnEditorActionListener"))):
            def onEditorAction(self, view, action_id, event):
                enter = event is not None and int(event.getKeyCode()) in (66, 160)
                if (int(action_id) == 6 or enter) and not edit["multiline"]:
                    if studio._page_token is token and studio.dlg is not None and studio.p._active:
                        if event is None or int(event.getAction()) == 1:
                            studio.submit_input()
                    return True
                return False
        field.setOnEditorActionListener(Submit())
        card.addView(field, jclass("android.widget.LinearLayout").LayoutParams(-1, -2))
        self.input_error = self.note(card, edit.get("error", ""))
        self.input_error.setTextColor(_jc(_readable((199, 65, 80), self.c["card"])))
        self.input_error.setVisibility(0 if edit.get("error") else 8)
        self.input_error.setAccessibilityLiveRegion(1)
        if edit.get("max_length"):
            self.note(card, self.tr("До %d символов", "Up to %d characters") % edit["max_length"])
        self.action(card, self.tr("Сохранить", "Save"), "", self.submit_input, primary=True)
        if edit.get("key") in DEFAULTS:
            self.action(card, self.tr("Вернуть стандартное значение", "Use the default value"), "", lambda: self.reset_input_value(edit["key"]))
        self.action(card, self.tr("Отмена", "Cancel"), "", self.back)
        field.requestFocus()
        # Android использует индексы UTF-16; сохраняем и ограничиваем именно их.
        length = int(field.length())
        start, end = edit.get("selection", (length, length))
        field.setSelection(max(0, min(length, start)), max(0, min(length, end)))

    def reset_input_value(self, key):
        self.input.setText(str(DEFAULTS[key]))
        self.input.setSelection(int(self.input.length()))
        self.edit.pop("error", None)
        self.input_error.setVisibility(8)

    def input_problem(self, message):
        if self.page == "input" and self.edit is not None and self.input_error is not None:
            self.edit["error"] = message
            self.input_error.setText(message)
            self.input_error.setVisibility(0)
            self.input.requestFocus()
        else:
            self.p._dialog(self.tr("Проверьте значение", "Check the value"), message)
        return False

    def submit_input(self):
        if self.page != "input" or self.input is None:
            return False
        self.capture_input()
        edit = self.edit
        text = edit["draft"]
        if edit.get("max_length") and len(" ".join(text.split())) > edit["max_length"]:
            return self.input_problem(self.tr("Сократите название до %d символов.", "Shorten the name to %d characters.") % edit["max_length"])
        try:
            result = edit["callback"](text)
        except ValueError as e:
            return self.input_problem(str(e))
        except Exception:
            self.p.log("settings input error: " + traceback.format_exc())
            return self.input_problem(self.tr("Не удалось сохранить. Ваш текст остался в поле; попробуйте ещё раз.",
                                              "Could not save. Your text is still in the field; try again."))
        return result is not False

    def open_fields(self, group):
        self.field_group = group
        self.navigate("advanced")

    def page_advanced(self):
        group = self.field_group or "look"
        config = self.p.current_config()
        sources = {"look": (self.p.size_settings, self.p.color_settings), "search": (self.p.search_settings,),
                   "motion": (self.p.behavior_settings,), "labels": (self.p.label_settings,)}
        card = None
        for source in sources[group]:
            for setting in source():
                kind = type(setting).__name__
                # ui.settings — dataclass в SDK. Поддержка dict нужна только для тестового SDK.
                value = setting.get if isinstance(setting, dict) else lambda key, default=None, s=setting: getattr(s, key, default)
                kind = value("type", kind)
                key, title = value("key"), value("text", "")
                if group == "search" and key in {"search_color_mode", "search_background", "search_icon_color", "search_chats_only"}:
                    continue  # Цвет и видимость доступны на основной странице поиска.
                if str(kind).lower() in ("header", "0"):
                    if title:
                        card = self.section(title)
                    continue
                if card is None:
                    card = self.section(self.tr("Точные настройки", "Precise settings"))
                if not key:
                    if value("on_click"):
                        callback = self.open_shapes if group == "search" and getattr(value("on_click"), "__name__", "") == "open_search_shapes" else value("on_click")
                        self.link(card, title, value("subtext", ""), callback)
                    elif title:
                        self.note(card, title)
                elif key in NUMBER_LIMITS and value("items"):
                    options = list(enumerate(value("items")))
                    self.link(card, title, options[self.p.number(key)][1], lambda k=key, opts=options, title=title: self.open_choice(k, opts, title))
                elif isinstance(DEFAULTS.get(key), bool):
                    self.switch(card, key, title, value("subtext") or "")
                elif key in COLOR_KEYS:
                    self.color_link(card, key, title)
                elif key in DEFAULTS:
                    current = str(config[key])
                    summary = current or self.tr("Автоматически", "Automatic")
                    hint = value("subtext") or ""
                    if key in NUMBER_LIMITS:
                        low, high = NUMBER_LIMITS[key]
                        hint = self.tr("Целое число от %d до %d. ", "A whole number from %d to %d. ") % (low, high) + hint
                    self.link(card, title, summary, lambda k=key, t=title, hint=hint, v=current:
                                self.input_page(t, hint, v, lambda text: self.save_field(k, text), numeric=k in NUMBER_LIMITS, key=k,
                                                max_length=32 if k.startswith("label_") else None))

    def open_choice(self, key, options, title=None):
        self.choice = (key, options, title or self.tr("Выберите вариант", "Choose an option"))
        self.navigate("choice")

    def page_choice(self):
        key, options = self.choice[:2]
        title = self.choice[2] if len(self.choice) > 2 else self.tr("Выберите вариант", "Choose an option")
        card = self.section(title)
        self.choices(card, key, [(value, label, "") for value, label in options], self.p.number(key), lambda value: self.chosen(key, value), confirm_selected=True)

    def chosen(self, key, value):
        self.apply_values({key: value})
        self.back()

    def save_field(self, key, text):
        try:
            if key in NUMBER_LIMITS:
                # Импорт прежних конфигов остаётся терпимым; ручной ввод — точным.
                raw = str(text).strip()
                low, high = NUMBER_LIMITS[key]
                if not re.fullmatch(r"[+-]?[0-9]+", raw) or not low <= int(raw) <= high:
                    raise ValueError("out of range")
                if key in ("width_dp", "height_dp") and 0 < int(raw) < (120 if key == "width_dp" else 40):
                    raise ValueError("too small")
                if key == "search_icon_dp" and 0 < int(raw) < 18:
                    raise ValueError("too small")
            values = _clean_settings({key: text})
        except ValueError:
            if key in COLOR_KEYS:
                message = self.tr("Введите цвет, например #7965C1. Чтобы цвет выбирался автоматически, оставьте поле пустым.",
                                  "Enter a color such as #7965C1. Leave it empty to choose the color automatically.")
            elif key in NUMBER_LIMITS:
                low, high = NUMBER_LIMITS[key]
                if key in ("width_dp", "height_dp"):
                    low = 120 if key == "width_dp" else 40
                    message = self.tr("Введите 0 для автоматического размера или целое число от %d до %d.",
                                      "Enter 0 for automatic sizing, or a whole number from %d to %d.") % (low, high)
                elif key == "search_icon_dp":
                    message = self.tr("Введите 0 для размера иконок панели или целое число от 18 до 32.",
                                      "Enter 0 to use the dock icon size, or a whole number from 18 to 32.")
                else:
                    message = self.tr("Введите целое число от %d до %d.", "Enter a whole number from %d to %d.") % (low, high)
            else:
                message = self.tr("Введите обычный текст.", "Enter plain text.")
            return self.input_problem(message)
        self.apply_values(values)
        self.back()
        return True

    def page_help(self):
        card = self.section(self.tr("Как настроить панель", "How to customize the dock"))
        for title, description in ((self.tr("1. Оставьте нужные кнопки", "1. Pick your buttons"), self.tr("Откройте «Кнопки». Нажатие добавляет или убирает кнопку, ручка справа меняет порядок.", "Open Buttons. Tap to add or remove a button, then drag its handle to reorder.")),
                (self.tr("2. Подберите внешний вид", "2. Pick a look"), self.tr("Выберите готовый стиль и цвет. Размеры меняются ползунками. Превью показывает результат.", "Choose a style and color, then adjust the sliders. Check the preview as you go.")),
                (self.tr("3. Сохраните свой вариант", "3. Save your favorite"), self.tr("В «Мои конфиги» нажмите «Сохранить текущую панель» и придумайте имя.", "Open My configurations, tap Save the current dock and give it a name.")),
                (self.tr("4. Поделитесь с другом", "4. Share with a friend"), self.tr("Отправьте файл .fdock кнопкой «Поделиться». Получатель может открыть файл в чате materialless или через «Открыть файл».", "Use Share to send a .fdock file. The recipient can open it in a Materialless chat or with Open a file."))):
            self.head(card, title, description)
        self.note(card, self.tr("Плитки и ползунки сохраняются сразу. Текст и точные числа — кнопкой «Сохранить» или с клавиатуры. «Назад» отменяет незавершённый ввод. На остальных страницах «Готово» закрывает окно.",
                                "Tiles and sliders save immediately. Use Save or your keyboard to save text and exact numbers. Back cancels unfinished input. On other pages, Done closes settings."))
        self.note(card, self.tr("Если изменение не понравилось, нажмите «Отменить последнее изменение» рядом с предпросмотром или «Вернуть предыдущий вид» на главной.",
                                "To undo a change, use Undo the latest change beside the preview, or Restore previous look on the home page."))

    def page_recovery(self):
        card = self.section(self.tr("Восстановление панели", "Restore the dock"))
        if self.p.get_setting(UNDO_KEY, ""):
            self.action(card, self.tr("Вернуть предыдущий вид", "Restore previous look"), "", self.restore_previous, ICON_RESET)
        self.action(card, self.tr("Обновить панель", "Refresh the dock"), self.tr("Если она пропала или выглядит неправильно", "If it disappeared or looks wrong"), self.p.recreate)
        self.action(card, self.tr("Информация для помощи", "Information for support"), self.tr("Скопировать состояние панели", "Copy the dock status"), self.p.show_diagnostics)
        self.action(card, self.tr("Начать оформление заново", "Start over"), self.tr("Сохранённые конфиги останутся", "Your saved configurations will stay"), self.p.confirm_reset, red=True)

class SearchShapePicker:
    """Галерея форм: общий контур для образца, настоящей кнопки и эффекта нажатия."""

    def __init__(self, plugin):
        self.p = plugin
        self.dlg = self.ui = self.root = self.scroll = None
        self._token = None
        self.sample = self.sample_icon = self.caption = self.done = None
        self.cells = []

    def show(self):
        if not self.p._active:
            return
        if self.dlg is not None and self.dlg.isShowing():
            return
        try:
            activity = self.p.ui_activity()
            if activity is None or activity.isFinishing() or activity.isDestroyed():
                return
            token = self._token = object()
            self._undo_saved = False
            ui = self.ui = DockStudio(self.p)
            ui.ctx, ui.ru = activity, _is_ru()
            metrics = activity.getResources().getDisplayMetrics()
            ui.density = metrics.density
            ui.load_colors()
            width = max(1, min(metrics.widthPixels - ui.dp(24), ui.dp(480)))
            height = max(1, min(metrics.heightPixels - ui.dp(64), ui.dp(720)))
            dialog = self.dlg = jclass("android.app.Dialog")(activity)
            dialog.requestWindowFeature(1)  # FEATURE_NO_TITLE
            dialog.setCancelable(True)
            dialog.setCanceledOnTouchOutside(True)
            self.root = self.build_ui(width)
            dialog.setContentView(self.root)
            dialog.setOnDismissListener(_Dismiss(lambda: self.on_dismiss(token)))
            window = dialog.getWindow()
            window.setBackgroundDrawable(jclass("android.graphics.drawable.ColorDrawable")(0))
            window.setDimAmount(0.45)
            self.refresh()
            dialog.show()
            window.setLayout(int(width), int(height))
        except Exception as e:
            self.dismiss()
            self.p.log("shape picker error: " + str(e))

    def build_ui(self, width):
        ui, p = self.ui, self.p
        dp, ctx, c = ui.dp, ui.ctx, ui.c
        LL, FL = jclass("android.widget.LinearLayout"), jclass("android.widget.FrameLayout")
        root = LL(ctx)
        root.setOrientation(1)
        root.setPadding(dp(16), dp(18), dp(16), dp(10))
        root.setBackground(ui.surface(c["card"], 28))
        root.addView(ui.text(ui.tr("Форма поиска", "Search shape"), 22, c["text"], True), LL.LayoutParams(-1, -2))
        description = ui.text(ui.tr("Нажмите на образец, чтобы выбрать форму.", "Tap a sample to select a shape."), 13, c["sub"])
        dlp = LL.LayoutParams(-1, -2)
        dlp.topMargin = dp(4)
        root.addView(description, dlp)

        example = LL(ctx)
        example.setGravity(17)
        example.setPadding(dp(12), dp(14), dp(12), dp(14))
        example.setBackground(ui.rr(c["page"], 22))
        cap = LL(ctx)
        cap.setGravity(17)
        colors = p.compute_colors()
        cap.setBackground(p.bar_background(colors, dp))
        for index, key in enumerate(("chats", "contacts", "profile")):
            slot = FL(ctx)
            slot.setImportantForAccessibility(2)
            slot.addView(ui.icon_view(key, colors["sel"] if index == 0 else colors["unsel"], index == 0),
                         FL.LayoutParams(dp(22), dp(22), 17))
            cap.addView(slot, LL.LayoutParams(0, dp(52), 1.0))
        example.addView(cap, LL.LayoutParams(0, dp(56), 1.0))
        self.sample = FL(ctx)
        self.sample.setImportantForAccessibility(2)
        self.sample_icon = jclass("android.widget.ImageView")(ctx)
        self.sample.addView(self.sample_icon, FL.LayoutParams(dp(24), dp(24), 17))
        size = dp(p.number("search_size"))
        slp = LL.LayoutParams(size, size)
        slp.leftMargin, slp.gravity = dp(p.number("search_gap")), 16
        example.addView(self.sample, slp)
        elp = LL.LayoutParams(-1, -2)
        elp.setMargins(0, dp(14), 0, dp(8))
        root.addView(example, elp)
        self.caption = ui.text("", 14, c["text"], True)
        root.addView(self.caption, LL.LayoutParams(-1, -2))
        note = ui.text(ui.tr("Для отдельной кнопки справа. Цвета и размер — из ваших настроек.",
                             "For the separate button on the right. Uses your colors and size."), 12, c["sub"])
        nlp = LL.LayoutParams(-1, -2)
        nlp.setMargins(0, dp(4), 0, dp(8))
        root.addView(note, nlp)

        self.scroll = jclass("android.widget.ScrollView")(ctx)
        self.scroll.setFillViewport(False)
        self.scroll.setOverScrollMode(2)
        grid = LL(ctx)
        grid.setOrientation(1)
        self.scroll.addView(grid, FL.LayoutParams(-1, -2))
        root.addView(self.scroll, LL.LayoutParams(-1, 0, 1.0))
        font_scale = max(1.0, float(ctx.getResources().getConfiguration().fontScale))
        columns = max(1, min(3, int((width / ui.density - 44) / (100 * font_scale))))
        cell_height = dp(78 + 30 * font_scale)
        dialog = self.dlg
        for start in range(0, len(SEARCH_SHAPES), columns):
            row = LL(ctx)
            row.setOrientation(0)
            for index in range(start, min(start + columns, len(SEARCH_SHAPES))):
                cell = LL(ctx)
                cell.setOrientation(1)
                cell.setGravity(17)
                cell.setPadding(dp(4), dp(8), dp(4), dp(8))
                cell.setFocusable(True)
                sample = FL(ctx)
                sample_size = dp(52)
                sample.setBackground(p.search_background(colors, dp, sample_size, index))
                icon_size = p.search_icon_size(sample_size, dp, index)
                _, foreground = p.search_palette(colors)
                sample.addView(ui.icon_view("search", foreground, False), FL.LayoutParams(icon_size, icon_size, 17))
                sample.setImportantForAccessibility(4)
                cell.addView(sample, LL.LayoutParams(sample_size, sample_size))
                label = ui.text(p.search_shape_label(index), 12, c["text"])
                label.setGravity(17)
                label.setMaxLines(2)
                llp = LL.LayoutParams(-1, -2)
                llp.topMargin = dp(6)
                cell.addView(label, llp)
                cell.setOnClickListener(_Click(lambda i=index, dlg=dialog: self.choose(i, dlg)))
                p.touch_feedback(cell, colors["sel"], dp(18))
                clp = LL.LayoutParams(0, cell_height, 1.0)
                clp.setMargins(dp(3), dp(3), dp(3), dp(3))
                row.addView(cell, clp)
                self.cells.append((index, cell, label))
            for _ in range(columns - row.getChildCount()):
                row.addView(jclass("android.view.View")(ctx), LL.LayoutParams(0, cell_height, 1.0))
            grid.addView(row, LL.LayoutParams(-1, -2))

        self.done = ui.text(ui.tr("Готово", "Done"), 15, c["on_ind"], True)
        self.done.setGravity(17)
        self.done.setBackground(ui.rr(c["ind"], 24))
        self.done.setOnClickListener(_Click(lambda: self.close_dialog(dialog)))
        p.touch_feedback(self.done, c["on_ind"], dp(24))
        blp = LL.LayoutParams(-1, dp(48))
        blp.topMargin = dp(10)
        root.addView(self.done, blp)
        return root

    def refresh(self):
        if self.dlg is None or self.ui is None:
            return
        p, ui = self.p, self.ui
        selected = p.number("search_shape")
        colors, dp = p.compute_colors(), ui.dp
        for index, cell, label in self.cells:
            active = index == selected
            cell.setSelected(active)
            background = ui.surface(ui.c["ind"] if active else ui.c["card"], 20,
                                    ui.c["accent"] if active else ui.c["line"])
            cell.setBackground(background)
            label.setTextColor(_jc(ui.c["on_ind"] if active else ui.c["text"]))
            ui.control(cell, ("shape", index), ui.c["ind"] if active else ui.c["card"], 20)
            name = p.search_shape_label(index)
            label.setText(name)
            cell.setContentDescription(name + (ui.tr(", выбрано", ", selected") if active else ""))
        size = dp(p.number("search_size"))
        self.sample.setBackground(p.search_background(colors, dp, size))
        icon_size = p.search_icon_size(size, dp)
        lp = self.sample_icon.getLayoutParams()
        lp.width = lp.height = icon_size
        self.sample_icon.setLayoutParams(lp)
        _, foreground = p.search_palette(colors)
        self.sample_icon.setImageDrawable(p.stock_icon("search", foreground) or p.make_icon(ICON_SEARCH, foreground, icon_size))
        self.caption.setText(p.search_shape_label(selected) + " · %s dp" % p.number("search_size"))

    def choose(self, index, dialog):
        if not self.p._active or dialog is None or dialog is not self.dlg or not 0 <= index < len(SEARCH_SHAPES):
            return
        if index != self.p.number("search_shape"):
            if not self._undo_saved:
                self.p.remember_config()
                self._undo_saved = True
            self.p.set_setting("search_shape", index, reload_settings=True)
        self.refresh()
        self.p.refresh_studio()

    def close_dialog(self, dialog):
        if dialog is not None and dialog is self.dlg:
            self.dismiss()

    def on_dismiss(self, token=None):
        if token is not None and token is not self._token:
            return
        dialog, self.dlg = self.dlg, None
        self._token = None
        if dialog is not None:
            _cleanup(("shape picker listener cleanup", lambda: dialog.setOnDismissListener(None)))
        for _, cell, _ in self.cells:
            _cleanup(("shape cell cleanup", lambda c=cell: c.setOnClickListener(None)))
        self.cells.clear()
        if self.done is not None:
            _cleanup(("shape picker button cleanup", lambda: self.done.setOnClickListener(None)))
        if self.scroll is not None:
            _cleanup(("shape picker scroll cleanup", self.scroll.removeAllViews))
        if self.root is not None:
            _cleanup(("shape picker content cleanup", self.root.removeAllViews))
        if self.ui is not None:
            self.ui.ctx = None
        self.root = self.scroll = self.ui = None
        self.sample = self.sample_icon = self.caption = self.done = None

    def dismiss(self):
        dialog = self.dlg
        if dialog is not None:
            _cleanup(("shape picker listener detach", lambda: dialog.setOnDismissListener(None)))
        self.on_dismiss()
        if dialog is not None:
            _cleanup(("shape picker dismiss", lambda: dialog.dismiss() if dialog.isShowing() else None))


class StudioSettings:
    def __init__(self, activity):
        self.activity = activity
        self.bridge = jclass("app.exteraless.appearance.FloatingDockStudio")
        self._active = True
        self._lifetime = object()
        self._studio = self._editor = self._shape_picker = None
        self._config_picker = None
        self._dialogs = []
        self._last_editor_error = self._last_ui_error = None
        self._density = float(activity.getResources().getDisplayMetrics().density)
        self._stock = self._panel = None
        self._tabs = []
        self._fab_sources = FAB_FIELDS
        self._icon_src = {}
        self.reload_settings()
        _LOG[0] = self.log

    def discover_fabs(self):
        return self._fab_sources

    def reload_settings(self):
        self.values = json.loads(str(self.bridge.settingsJson()))

    def get_setting(self, key, default=None):
        if key in PRIVATE_SETTINGS:
            value = self.bridge.readStudioState(key)
            return default if value is None else str(value)
        if key in self.values:
            value = self.values[key]
            return str(value) if key in NUMBER_LIMITS and isinstance(DEFAULTS[key], str) else value
        return default

    def set_setting(self, key, value, reload_settings=False):
        if not self._active:
            return
        if key in PRIVATE_SETTINGS:
            self.bridge.writeStudioState(key, str(value))
        else:
            self.replace_settings({key: value})

    def replace_settings(self, values):
        self.bridge.applySettingsJson(json.dumps(values, ensure_ascii=False))
        self.reload_settings()

    def recreate(self, *args):
        self.bridge.rebuild()

    def diagnostics(self):
        return str(self.bridge.diagnostics())

    def ui_activity(self):
        return self.activity

    def log(self, text):
        jclass("org.telegram.messenger.FileLog").d("Floating Dock Studio: " + str(text))

    def close(self):
        self._active = False
        self.cancel_config_picker()
        for editor in (self._studio, self._editor, self._shape_picker):
            if editor is not None:
                editor.dismiss()
        for dialog in list(self._dialogs):
            dialog.dismiss()
        self._dialogs.clear()
        self.activity = None
        _LOG[0] = None

    def tr(self, ru, en):
        return ru if _is_ru() else en

    def post_ui(self, action, delay=0):
        lifetime = self._lifetime

        def job():
            if self._active and self._lifetime is lifetime:
                try:
                    action()
                    self._last_ui_error = None
                except Exception as e:
                    self._last_ui_error = str(e)
                    self.log("UI action failed: " + traceback.format_exc())
        run_on_ui_thread(job, delay)

    def number(self, key):
        low, high = NUMBER_LIMITS[key]
        return max(low, min(high, _to_int(self.get_setting(key, DEFAULTS[key]), _to_int(DEFAULTS[key], low))))

    def button_label(self, key, ru=None):
        custom = " ".join(str(self.get_setting("label_" + key, "") or "").split())[:32]
        return custom or BUTTONS[key][1 if (ru if ru is not None else _is_ru()) else 2]

    def search_shape_label(self, index=None):
        index = self.number("search_shape") if index is None else index
        return self.tr(SEARCH_SHAPES[index][1], SEARCH_SHAPES[index][2])

    def config_summary(self, values):
        keys = _normalize_keys(values.get("order", DEFAULTS["order"]))
        placement = max(0, min(2, _to_int(values.get("search_placement", 1), 1)))
        search = (self.tr("поиск внутри", "search inside"), self.tr("поиск справа", "search beside"), self.tr("без поиска", "search hidden"))[placement]
        labels = [values.get("label_" + key) or BUTTONS[key][1 if _is_ru() else 2] for key in keys[:3]]
        summary = ", ".join(labels)
        if len(keys) > 3:
            summary += self.tr(" и ещё %d", " and %d more") % (len(keys) - 3)
        return summary + " · " + search

    def size_settings(self):
        tr = self.tr
        rows = [("width_dp", tr("Ширина, dp", "Width, dp"), tr("0 — как штатный бар; 120–2000", "0 follows the stock bar; 120–2000")),
                ("height_dp", tr("Высота, dp", "Height, dp"), tr("0 — как штатный бар; 40–160", "0 follows the stock bar; 40–160")),
                ("bottom_offset", tr("Поднять над низом, dp", "Lift above the bottom, dp"), "0–120"),
                ("elevation", tr("Тень, dp", "Shadow, dp"), "0–32"),
                ("icon_size", tr("Размер иконок, dp", "Icon size, dp"), "18–32"),
                ("label_size", tr("Размер подписей, sp", "Label size, sp"), "10–16"),
                ("bar_radius", tr("Скругление панели, dp", "Dock corners, dp"), tr("0 — капсула; 1–48", "0 for a pill; 1–48")),
                ("indicator_radius", tr("Скругление выделения, dp", "Selection corners, dp"), tr("0 — капсула; 1–40", "0 for a pill; 1–40"))]
        return [Header(text=tr("Размеры и форма", "Size and shape"))] + [
            Input(key=k, text=text, default=DEFAULTS[k], subtext=sub) for k, text, sub in rows] + [
            Selector(key="icon_source", text=tr("Иконки", "Icons"), default=0,
                     items=[tr(*name) for name in ENUM_LABELS["icon_source"]]),
            Text(text=tr("Размер ограничивается доступным местом. Если кнопок много, подпись сокращается.",
                         "The available space limits the dock size. Labels shrink when many buttons are enabled.")),
             Text(text=tr("При большом числе кнопок капсула прокручивается по горизонтали. Размеры задают всю строку, включая поиск.",
                          "The dock scrolls horizontally when buttons need more room. Dimensions include the separate search button."))]

    def search_settings(self):
        tr = self.tr
        return [Header(text=tr("Отдельная кнопка поиска", "Separate search button")),
                Text(text=tr("Формы и предпросмотр", "Shape gallery and preview"),
                     subtext=self.search_shape_label(), on_click=self.open_search_shapes),
                Selector(key="search_shape", text=tr("Форма", "Shape"), default=0,
                         items=[tr(shape[1], shape[2]) for shape in SEARCH_SHAPES]),
                Input(key="search_radius", text=tr("Свой радиус, dp", "Custom corner radius, dp"), default="16",
                      subtext=tr("0–40; для формы «Свой радиус»", "0–40; for the Custom corners shape")),
                Input(key="search_size", text=tr("Размер, dp", "Size, dp"), default="52", subtext="44–64"),
                Input(key="search_gap", text=tr("Расстояние до панели, dp", "Gap before search, dp"), default="10", subtext="4–24"),
                Selector(key="search_color_mode", text=tr("Цвет кнопки", "Button color"), default=0,
                         items=[tr("Как панель", "Match the dock"), tr("Акцентная", "Accent"), tr("Свои цвета", "Custom colors")]),
                Input(key="search_background", text=tr("Свой цвет фона", "Custom background color"), default="",
                      subtext=tr("HEX; для режима «Свои цвета». Пусто — автоматически.",
                                 "HEX; for Custom colors mode. Empty is automatic.")),
                Input(key="search_icon_color", text=tr("Свой цвет иконки", "Custom icon color"), default="",
                      subtext=tr("HEX; автоматическая читаемость учитывается", "HEX; automatic contrast applies")),
                Switch(key="search_chats_only", text=tr("Показывать только в «Чатах»", "Show only in Chats"), default=False,
                       subtext=tr("В других разделах отдельный поиск плавно уходит в капсулу, освобождая место.",
                                   "In other sections, separate search slides into the dock and gives it more room.")),
                Header(text=tr("Оформление отдельно от панели", "Style independently of the dock")),
                Input(key="search_icon_dp", text=tr("Размер иконки поиска, dp", "Search icon size, dp"), default="0",
                      subtext=tr("0 — как иконки панели; свой размер 18–32", "0 matches dock icons; custom size 18–32")),
                Input(key="search_elevation", text=tr("Тень поиска, dp", "Search shadow, dp"), default="-1",
                      subtext=tr("−1 — как у панели; 0–32 — своя тень", "−1 matches the dock; 0–32 for a custom shadow")),
                Input(key="search_border_width", text=tr("Толщина обводки поиска, dp", "Search border width, dp"), default="-1",
                      subtext=tr("−1 — как у панели; 0–4 — своя обводка", "−1 matches the dock; 0–4 for a custom border")),
                Input(key="search_border_color", text=tr("Цвет обводки поиска", "Search border color"), default="",
                      subtext=tr("Пусто — цвет обводки панели", "Empty uses the dock border color")),
                Input(key="search_opacity", text=tr("Непрозрачность поиска, %", "Search opacity, %"), default="0",
                      subtext=tr("0 — как у панели; 1–100 — своё значение. Это прозрачность цвета, без размытия.",
                                 "0 matches the dock; 1–100 for a custom value. This changes color opacity without blur.")),
                Text(text=tr("Эти настройки относятся к отдельной кнопке справа. Внутри капсулы поиск выглядит как остальные действия.",
                             "These options affect the separate button on the right. Inside the dock, search follows the other actions."))]

    def color_settings(self):
        tr = self.tr
        rows = [("bar_color", tr("Фон панели", "Dock background")), ("accent_color", tr("Выбранная иконка и текст", "Selected icon and text")),
                ("indicator_color", tr("Фон выбранной вкладки", "Selection background")),
                ("inactive_color", tr("Невыбранные иконки", "Unselected icons")), ("border_color", tr("Цвет обводки", "Border color"))]
        return [Header(text=tr("Цвета", "Colors"))] + [Input(key=k, text=text, default="",
                subtext=tr("HEX: #RGB / #RRGGBB / #AARRGGBB. Пусто — автоматически; альфа задаётся отдельно.",
                           "HEX: #RGB / #RRGGBB / #AARRGGBB. Empty is automatic; set opacity separately.")) for k, text in rows] + [
            Input(key="tint", text=tr("Примесь акцента к фону, %", "Accent tint in the background, %"), default="0", subtext="0–60"),
            Input(key="bar_opacity", text=tr("Непрозрачность фона, %", "Background opacity, %"), default="100", subtext="50–100"),
            Input(key="border_width", text=tr("Толщина обводки, dp", "Border width, dp"), default="0", subtext="0–3"),
            Switch(key="auto_contrast", text=tr("Автоматическая читаемость", "Automatic contrast"), default=True,
                   subtext=tr("Затемнять или осветлять иконки и текст для контраста с фоном", "Adjust icons and text to contrast with their background"))]

    def behavior_settings(self):
        tr = self.tr
        return [Header(text=tr("Нажатия и анимация", "Taps and animation")),
                Switch(key="animations", text=tr("Анимации панели и меню", "Dock and menu animations"), default=True),
                Input(key="animation_ms", text=tr("Длительность, мс", "Duration, ms"), default="320", subtext="0–800"),
                Selector(key="animation_curve", text=tr("Характер анимации", "Animation curve"), default=0,
                         items=[tr(*name) for name in CURVE_NAMES]),
                Switch(key="haptic", text=tr("Виброотклик при нажатии", "Haptic feedback on tap"), default=False,
                       subtext=tr("Учитывает системные настройки вибрации", "Respects the system haptic setting")),
                Selector(key="long_press", text=tr("Долгое нажатие", "Long press"), default=0,
                         items=[tr("Меню в стиле панели", "Dock-style menu"), tr("Редактор кнопок", "Button editor"),
                                tr("Выключено", "Off"), tr("Штатное меню Telegram", "Native Telegram menu")])]

    def label_settings(self):
        return [Header(text=self.tr("Свои названия кнопок", "Custom button labels"))] + [
            Input(key="label_" + key, text=BUTTONS[key][1 if _is_ru() else 2], default="",
                  subtext=self.tr("Пусто — стандартное название; до 32 символов", "Empty uses the default; up to 32 characters"))
            for key in DEFAULT_ORDER]

    def settings_catalog(self):
        entries = {}
        paths = {group: self.tr(ru, en) for group, ru, en in CONFIG_GROUPS}
        for source in (self.size_settings, self.color_settings, self.search_settings, self.behavior_settings, self.label_settings):
            for row in source():
                def value(name, row=row):
                    return row.get(name) if isinstance(row, dict) else getattr(row, name, None)
                key = value("key")
                if key in DEFAULTS:
                    entries[key] = {"title": value("text") or key, "hint": value("subtext") or "", "options": list(value("items") or [])}
        for key in DEFAULTS:
            entry = entries.setdefault(key, {"title": key, "hint": "", "options": []})
            if key in SETTING_LABELS:
                entry["title"] = self.tr(*SETTING_LABELS[key])
            if key in ENUM_LABELS:
                entry["options"] = [self.tr(*name) for name in ENUM_LABELS[key]]
            if key.startswith("btn_"):
                entry["title"] = self.tr("Кнопка «%s»", "Button: %s") % self.button_label(key[4:])
            if key.startswith("button_color_"):
                entry["title"] = self.tr("Цвет иконки «%s»", "Icon color: %s") % self.button_label(key[13:])
            if key.startswith(("icon_normal_", "icon_active_")):
                button = key.split("_", 2)[2]
                entry["title"] = self.tr("Выбранная иконка «%s»", "Selected icon: %s") % self.button_label(button) if key.startswith("icon_active_") else self.tr("Обычная иконка «%s»", "Normal icon: %s") % self.button_label(button)
            entry["key"], entry["path"] = key, paths[_config_group(key)]
            aliases = " ".join(SETTING_LABELS.get(key, ())) + " " + key.replace("_", " ")
            if key.startswith("search_"):
                aliases += " поиск поиска лупа search"
            if key.startswith("label_") or key == "show_labels":
                aliases += " подпись подписи подписей название шрифт текст label text"
            if "icon" in key or key.startswith("button_color_"):
                aliases += " иконка иконки значок значки icon"
            if "color" in key or key in COLOR_KEYS:
                aliases += " цвет цвета палитра color colour"
            if "elevation" in key:
                aliases += " тень тени shadow elevation"
            if key.endswith("_ms") or key == "animations":
                aliases += " скорость длительность время анимация animation duration speed"
            entry["haystack"] = _search_normalize(entry["title"] + " " + entry["path"] + " " + aliases)
        return list(entries.values())

    def find_settings(self, query):
        normalized = _search_normalize(str(query)[:96])
        words = normalized.split()
        results = [entry for entry in self.settings_catalog() if all(word in entry["haystack"] for word in words)]
        def score(entry):
            title = _search_normalize(entry["title"])
            return (0 if title == normalized else 1 if title.startswith(normalized) else 2 if normalized in title else 3,
                    -sum(word in title for word in words), title)
        return sorted(results, key=score)

    def appearance_values(self, index):
        index = _to_int(index, 0)
        if not 1 <= index <= len(APPEARANCE_PRESETS):
            raise ValueError("unknown dock style")
        settings = {k: DEFAULTS[k] for k in APPEARANCE_KEYS}
        settings.update(APPEARANCE_PRESETS[index - 1][2])
        settings["style_preset"] = index
        return settings

    def _dialog(self, title, message, action=None, action_text=None):
        if not self._active:
            return
        from ui.alert import AlertDialogBuilder
        activity = self.ui_activity()
        if activity is None or activity.isFinishing() or activity.isDestroyed():
            return
        lifetime = self._lifetime
        dialog = AlertDialogBuilder(activity)
        dialog.set_title(title)
        dialog.set_message(message)

        def confirm(builder, which):
            if not self.consume_dialog(builder):
                return
            if self._active and self._lifetime is lifetime and action is not None:
                action()

        def dismissed(builder):
            if dialog in self._dialogs:
                self._dialogs.remove(dialog)
        dialog.set_on_dismiss_listener(dismissed)
        dialog.set_positive_button(action_text or self.tr("Готово", "Done"), confirm)
        if action is not None:
            dialog.set_negative_button(self.tr("Отмена", "Cancel"), lambda b, w: b.dismiss())
        self._dialogs.append(dialog)
        try:
            dialog.show()
        except Exception:
            if dialog in self._dialogs:
                self._dialogs.remove(dialog)
            raise

    def current_config(self):
        raw = {k: self.get_setting(k, v) for k, v in DEFAULTS.items()}
        # Старые SDK-поля принимали произвольный текст. Ошибка одного поля
        # не должна лишать пользователя предпросмотра и возможности сброса.
        for key, value in raw.items():
            if key != "order":
                try:
                    raw[key] = _clean_settings({key: value})[key]
                except ValueError:
                    raw[key] = DEFAULTS[key]
        raw["order"] = ",".join(self.enabled_keys())
        return _clean_settings(raw)

    def config_json(self, values=None, name=None):
        data = {"plugin": __id__, "schema": 1, "settings": self.current_config() if values is None else _clean_settings(values)}
        if name:
            data["name"] = _profile_name(name)
        return json.dumps(data, ensure_ascii=False, indent=2)

    def parse_config(self, text):
        data = _config_data(text)
        return _clean_settings(data.get("settings"))

    def local_profiles(self):
        raw = self.get_setting(PROFILE_KEY, "[]")
        if not isinstance(raw, str) or len(raw) > 1000000:
            raise ValueError(self.tr("Не удалось прочитать сохранённые конфиги", "Could not read saved configurations"))
        profiles = json.loads(raw)
        if not isinstance(profiles, list) or len(profiles) > PROFILE_LIMIT:
            raise ValueError("invalid configuration library")
        result, ids = [], set()
        for item in profiles:
            if not isinstance(item, dict) or not isinstance(item.get("id"), str) or item["id"] in ids:
                raise ValueError("invalid configuration entry")
            ids.add(item["id"])
            result.append({"id": item["id"], "name": _profile_name(item.get("name")),
                           "created": str(item.get("created", ""))[:32],
                           "settings": _clean_settings(dict(DEFAULTS, **_clean_settings(item.get("settings"))))})
        return result

    def local_styles(self):
        raw = self.get_setting(STYLE_KEY, "[]")
        if not isinstance(raw, str) or len(raw) > 300000:
            raise ValueError(self.tr("Не удалось прочитать библиотеку стилей", "Could not read the style library"))
        try:
            styles = json.loads(raw)
        except (ValueError, TypeError):
            raise ValueError(self.tr("Библиотека стилей повреждена. Она не изменена.",
                                     "The style library is damaged. It was not changed.")) from None
        if not isinstance(styles, list) or len(styles) > STYLE_LIMIT:
            raise ValueError(self.tr("Некорректная библиотека стилей", "Invalid style library"))
        result, ids, names = [], set(), set()
        for item in styles:
            if not isinstance(item, dict):
                raise ValueError(self.tr("Некорректный сохранённый стиль", "Invalid saved style"))
            ident = item.get("id")
            if not isinstance(ident, str) or not re.fullmatch(r"[0-9a-f]{16}", ident) or ident in ids:
                raise ValueError(self.tr("Некорректный идентификатор стиля", "Invalid style identifier"))
            try:
                name = _profile_name(item.get("name"))
            except ValueError:
                raise ValueError(self.tr("Некорректное название стиля", "Invalid style name")) from None
            if name.casefold() in names:
                raise ValueError(self.tr("В библиотеке повторяются названия стилей", "Style names must be unique"))
            source = item.get("settings")
            if not isinstance(source, dict):
                raise ValueError(self.tr("Некорректное оформление стиля", "Invalid style appearance"))
            clean = _clean_settings(source)
            if not set(clean) & STYLE_KEYS:
                raise ValueError(self.tr("В стиле нет параметров оформления", "The style contains no appearance settings"))
            settings = {key: clean.get(key, DEFAULTS[key]) for key in STYLE_KEYS}
            ids.add(ident)
            names.add(name.casefold())
            result.append({"id": ident, "name": name, "created": str(item.get("created", ""))[:32],
                           "settings": settings})
        return result

    def write_styles(self, styles):
        self.set_setting(STYLE_KEY, json.dumps(styles, ensure_ascii=False, separators=(",", ":")))

    def style(self, style_id):
        for item in self.local_styles():
            if item["id"] == style_id:
                return item
        raise ValueError(self.tr("Этот стиль уже удалён", "This style has been deleted"))

    def save_style(self, name, values=None):
        styles = self.local_styles()
        if len(styles) >= STYLE_LIMIT:
            raise ValueError(self.tr("Сохранено %d стилей. Удалите ненужный, чтобы добавить новый.",
                                     "%d styles saved. Remove one to add another.") % STYLE_LIMIT)
        try:
            base = name = _profile_name(name)
        except ValueError:
            raise ValueError(self.tr("Введите название стиля, например «Мой цвет».", "Enter a style name, such as My colors.")) from None
        names = {item["name"].casefold() for item in styles}
        suffix = 2
        while name.casefold() in names:
            tail = " (%d)" % suffix
            name = base[:40 - len(tail)] + tail
            suffix += 1
        source = dict(DEFAULTS)
        source.update(self.current_config() if values is None else values)
        clean = _clean_settings(source)
        settings = {key: clean[key] for key in STYLE_KEYS}
        item = {"id": secrets.token_hex(8), "name": name, "created": time.strftime("%Y-%m-%d"),
                "settings": settings}
        styles.insert(0, item)
        self.write_styles(styles)
        return item

    def rename_style(self, style_id, name):
        try:
            name = _profile_name(name)
        except ValueError:
            raise ValueError(self.tr("Введите новое название стиля.", "Enter a new style name.")) from None
        styles = self.local_styles()
        if any(item["id"] != style_id and item["name"].casefold() == name.casefold() for item in styles):
            raise ValueError(self.tr("Такое имя уже есть. Выберите другое.", "This name is already in use. Choose another."))
        found = False
        for item in styles:
            if item["id"] == style_id:
                item["name"], found = name, True
        if not found:
            raise ValueError(self.tr("Этот стиль уже удалён", "This style has been deleted"))
        self.write_styles(styles)

    def update_style(self, style_id, values=None):
        source = dict(DEFAULTS)
        source.update(self.current_config() if values is None else values)
        clean = _clean_settings(source)
        settings = {key: clean[key] for key in STYLE_KEYS}
        styles = self.local_styles()
        found = False
        for item in styles:
            if item["id"] == style_id:
                item["settings"], found = settings, True
        if not found:
            raise ValueError(self.tr("Этот стиль уже удалён", "This style has been deleted"))
        self.write_styles(styles)

    def delete_style(self, style_id):
        styles = self.local_styles()
        updated = [item for item in styles if item["id"] != style_id]
        if len(updated) == len(styles):
            raise ValueError(self.tr("Этот стиль уже удалён", "This style has been deleted"))
        self.write_styles(updated)

    def matching_style(self):
        current = self.current_config()
        if current["style_preset"]:
            return None
        for item in self.local_styles():
            if all(current[key] == value for key, value in item["settings"].items()):
                return item
        return None

    def apply_style(self, style_id):
        if not self._active:
            return False
        item = self.style(style_id)
        values = dict(item["settings"], style_preset=0)
        return self.apply_config(values, remember=True)

    def write_profiles(self, profiles):
        self.set_setting(PROFILE_KEY, json.dumps(profiles, ensure_ascii=False, separators=(",", ":")))

    def profile(self, profile_id):
        for item in self.local_profiles():
            if item["id"] == profile_id:
                return item
        raise ValueError(self.tr("Этот конфиг уже удалён", "This configuration has been deleted"))

    def save_profile(self, name, values=None):
        profiles = self.local_profiles()
        if len(profiles) >= PROFILE_LIMIT:
            raise ValueError(self.tr("Сохранено 40 конфигов. Удалите ненужный, чтобы добавить новый.",
                                     "40 configurations saved. Remove one to add another."))
        try:
            base = name = _profile_name(name)
        except ValueError:
            raise ValueError(self.tr("Введите название конфига, например «Моя панель».", "Enter a configuration name, such as My dock.")) from None
        names = {item["name"].casefold() for item in profiles}
        suffix = 2
        while name.casefold() in names:
            tail = " (%d)" % suffix
            name = base[:40 - len(tail)] + tail
            suffix += 1
        settings = self.current_config() if values is None else _clean_settings(dict(DEFAULTS, **values))
        item = {"id": secrets.token_hex(8), "name": name, "created": time.strftime("%Y-%m-%d"), "settings": settings}
        profiles.insert(0, item)
        self.write_profiles(profiles)
        return item

    def rename_profile(self, profile_id, name):
        try:
            name = _profile_name(name)
        except ValueError:
            raise ValueError(self.tr("Введите новое название конфига.", "Enter a new configuration name.")) from None
        profiles = self.local_profiles()
        if any(item["id"] != profile_id and item["name"].casefold() == name.casefold() for item in profiles):
            raise ValueError(self.tr("Такое имя уже есть. Выберите другое.", "This name is already in use. Choose another."))
        found = False
        for item in profiles:
            if item["id"] == profile_id:
                item["name"], found = name, True
        if not found:
            raise ValueError("configuration not found")
        self.write_profiles(profiles)

    def update_profile(self, profile_id):
        profiles = self.local_profiles()
        found = False
        for item in profiles:
            if item["id"] == profile_id:
                item["settings"], found = self.current_config(), True
        if not found:
            raise ValueError("configuration not found")
        self.write_profiles(profiles)

    def delete_profile(self, profile_id):
        profiles = self.local_profiles()
        updated = [item for item in profiles if item["id"] != profile_id]
        if len(updated) == len(profiles):
            raise ValueError("configuration not found")
        self.write_profiles(updated)

    def remember_config(self, label=None):
        history = self.config_history()
        values = self.current_config()
        if not history["undo"] or history["undo"][-1]["settings"] != values:
            history["undo"].append({"settings": values, "label": label or self.tr("До изменения", "Before the change")})
        history["redo"] = []
        self.write_history(history)

    def config_history(self):
        raw = self.get_setting(HISTORY_KEY, "")
        if isinstance(raw, str) and raw and len(raw) <= 1000000:
            try:
                data = json.loads(raw)
                if not isinstance(data, dict) or data.get("schema") != 1:
                    raise ValueError("invalid history")
                result = {}
                for branch in ("undo", "redo"):
                    entries = data.get(branch, [])
                    if not isinstance(entries, list) or len(entries) > HISTORY_LIMIT:
                        raise ValueError("invalid history entries")
                    result[branch] = [{"settings": _clean_settings(dict(DEFAULTS, **_clean_settings(item["settings"]))),
                                       "label": str(item.get("label", ""))[:80]} for item in entries]
                return result
            except (ValueError, TypeError, KeyError, AttributeError):
                self.log("configuration history is damaged; trying the legacy checkpoint")
        legacy = self.get_setting(UNDO_KEY, "")
        if legacy:
            try:
                return {"undo": [{"settings": _clean_settings(dict(DEFAULTS, **self.parse_config(legacy))),
                                   "label": self.tr("Предыдущий вид", "Previous look")}], "redo": []}
            except (ValueError, TypeError):
                self.log("legacy configuration checkpoint is unreadable")
        return {"undo": [], "redo": []}

    def write_history(self, history):
        data = {"schema": 1, "undo": history["undo"][-HISTORY_LIMIT:], "redo": history["redo"][-HISTORY_LIMIT:]}
        self.set_setting(HISTORY_KEY, json.dumps(data, ensure_ascii=False, separators=(",", ":")))
        latest = data["undo"][-1] if data["undo"] else None
        self.set_setting(UNDO_KEY, self.config_json(latest["settings"], latest["label"] or None) if latest else "")

    def history_step(self, redo=False):
        if not self._active:
            return False
        history = self.config_history()
        source, target = ("redo", "undo") if redo else ("undo", "redo")
        current = self.current_config()
        while history[source] and history[source][-1]["settings"] == current:
            history[source].pop()
        if not history[source]:
            return False
        entry = history[source].pop()
        if not self.apply_config(entry["settings"]):
            return False
        history[target].append({"settings": current, "label": self.tr("После изменения", "After the change")})
        self.write_history(history)
        self.refresh_studio()
        return True

    def undo_config(self):
        return self.history_step()

    def redo_config(self):
        return self.history_step(redo=True)

    def recent_colors(self):
        raw = self.get_setting(RECENT_COLORS_KEY, "[]")
        try:
            values = json.loads(raw) if isinstance(raw, str) and len(raw) <= 2048 else []
            if not isinstance(values, list):
                return []
            result = []
            for value in values[:32]:
                if isinstance(value, str) and (rgb := _parse_hex(value)) is not None:
                    color = _hex_color(rgb)
                    if color not in result:
                        result.append(color)
            return result[:12]
        except (ValueError, TypeError):
            return []

    def remember_color(self, value):
        rgb = _parse_hex(value)
        if rgb is not None:
            color = _hex_color(rgb)
            self.set_setting(RECENT_COLORS_KEY, json.dumps(([color] + [item for item in self.recent_colors() if item != color])[:12]))

    def apply_config_parts(self, values, groups):
        selected = _select_config(values, groups, self.current_config())
        return self.apply_config(selected, remember=True) if selected else False

    def apply_profile(self, profile_id):
        item = self.profile(profile_id)
        changed = self.apply_config(item["settings"], remember=True)
        self.refresh_studio()
        return changed

    def refresh_studio(self):
        studio = self._studio
        if studio is not None and studio.dlg is not None:
            studio.render_later()

    def notify(self, message):
        try:
            context = jclass("org.telegram.messenger.ApplicationLoader").applicationContext
            jclass("android.widget.Toast").makeText(context, message, 0).show()
        except Exception:
            self.log(message)

    def open_studio(self, *args, page="home"):
        def job():
            if self._studio is None:
                self._studio = DockStudio(self)
            if self._studio.dlg is None:
                self._studio.page = page
                self._studio.history = []
                self._studio.show()
            else:
                self._studio.restore_page(page)
                self._studio.history = []
        self.post_ui(job)

    def begin_config_import(self, text, fallback_name=""):
        if not self._active:
            return
        values = self.parse_config(text)
        data = _config_data(text)
        name = data.get("name") or os.path.splitext(os.path.basename(fallback_name))[0] or self.tr("От друга", "From a friend")
        name = _profile_name(name)
        if self._studio is None:
            self._studio = DockStudio(self)
        studio = self._studio
        if studio.dlg is not None and studio.page != "import":
            studio.history.append(studio.page_state())
        elif studio.dlg is None:
            studio.history = ["home", "profiles"]
        base = self.current_config()
        studio.incoming = {"name": name, "settings": values, "values": dict(base, **values), "base": base,
                           "groups": {group[0] for group in CONFIG_GROUPS}}
        self._studio.page = "import"
        if self._studio.dlg is None:
            self._studio.show()
        else:
            self._studio.render(scroll_y=0)

    def config_read_job(self, reader, name=""):
        lifetime = self._lifetime

        def work():
            if not self._active or self._lifetime is not lifetime:
                return
            try:
                text = reader()
                self.parse_config(text)

                def show():
                    if self._lifetime is lifetime:
                        self.begin_config_import(text, name)
                self.post_ui(show)
            except Exception as e:
                self.log("configuration read error: " + str(e))
                self.post_ui(lambda: self._dialog(self.tr("Не удалось открыть конфиг", "Could not open configuration"),
                    self.tr("Выберите файл Floating Dock (.fdock). Если он повреждён, попросите друга отправить его заново.",
                            "Choose a Floating Dock file (.fdock). If the file is damaged, ask your friend to send it again."))
                    if self._lifetime is lifetime else None)
        from client_utils import run_on_queue
        run_on_queue(work)

    def read_config_file(self, path, name=""):
        def read():
            with open(path, "rb") as stream:
                data = stream.read(CONFIG_LIMIT + 1)
            if len(data) > CONFIG_LIMIT:
                raise ValueError(self.tr("Файл слишком большой", "The file is too large"))
            return data.decode("utf-8-sig")
        self.config_read_job(read, name)

    def cancel_config_picker(self, defer=False):
        pending, self._config_picker = self._config_picker, None
        if pending is not None:
            center, observer, event, _ = pending
            def remove():
                _cleanup(("file picker observer cleanup", lambda: center.removeObserver(observer, event)))
            if defer:
                run_on_ui_thread(remove)
            else:
                remove()

    def pick_config_file(self):
        self.cancel_config_picker()
        from client_utils import NotificationCenterDelegate
        NC = jclass("org.telegram.messenger.NotificationCenter")
        center, event = NC.getGlobalInstance(), NC.onActivityResultReceived
        request = 40000 + secrets.randbelow(20000)
        lifetime, plugin = self._lifetime, self

        class ResultObserver(NotificationCenterDelegate):
            def didReceivedNotification(self, event_id, account, args):
                pending = plugin._config_picker
                if pending is None or pending[1] is not self or not plugin._active or plugin._lifetime is not lifetime:
                    return
                if int(event_id) != int(event) or len(args) < 2 or int(args[0]) != request:
                    return
                plugin.cancel_config_picker()
                if plugin._active and plugin._lifetime is lifetime and int(args[1]) == -1 and len(args) > 2 and args[2] is not None:
                    uri = args[2].getData()
                    if uri is not None:
                        plugin.read_config_uri(uri)

        observer = ResultObserver()
        center.addObserver(observer, event)
        self._config_picker = (center, observer, event, request)
        try:
            Intent = jclass("android.content.Intent")
            intent = Intent("android.intent.action.OPEN_DOCUMENT")
            intent.addCategory("android.intent.category.OPENABLE")
            intent.setType("*/*")
            self.ui_activity().startActivityForResult(intent, request)
        except Exception:
            self.cancel_config_picker()
            raise

    def read_config_uri(self, uri):
        def read():
            context = jclass("org.telegram.messenger.ApplicationLoader").applicationContext
            stream = context.getContentResolver().openInputStream(uri)
            if stream is None:
                raise ValueError("file is unavailable")
            try:
                result = bytearray()
                buffer = jarray(jbyte)(4096)
                while len(result) <= CONFIG_LIMIT:
                    count = int(stream.read(buffer))
                    if count < 0:
                        break
                    if count == 0:
                        raise ValueError("empty stream read")
                    result.extend(value & 255 for value in buffer[:count])
                if len(result) > CONFIG_LIMIT:
                    raise ValueError(self.tr("Файл слишком большой", "The file is too large"))
                return result.decode("utf-8-sig")
            finally:
                stream.close()
        self.config_read_job(read)

    def share_config(self, profile_id=None):
        item = self.profile(profile_id) if profile_id is not None else {"name": self.tr("Моя панель", "My dock"), "settings": self.current_config()}
        uri = self.bridge.shareFile(self.config_json(item["settings"], item["name"]), item["name"])
        Intent = jclass("android.content.Intent")
        intent = Intent("android.intent.action.SEND")
        intent.setType("application/octet-stream")
        intent.putExtra("android.intent.extra.STREAM", uri)
        intent.putExtra("android.intent.extra.SUBJECT", "Floating Dock · " + item["name"])
        intent.setClipData(jclass("android.content.ClipData").newRawUri("Floating Dock", uri))
        intent.addFlags(1)  # FLAG_GRANT_READ_URI_PERMISSION
        self.ui_activity().startActivity(Intent.createChooser(intent, self.tr("Поделиться конфигом", "Share configuration")))

    def import_config(self, *args):
        def job():
            if not self._active:
                return
            try:
                ctx = jclass("org.telegram.messenger.ApplicationLoader").applicationContext
                clipboard = ctx.getSystemService("clipboard")
                clip = clipboard.getPrimaryClip()
                if clip is None or clip.getItemCount() == 0:
                    raise ValueError(self.tr("Буфер обмена пуст", "The clipboard is empty"))
                self.begin_config_import(str(clip.getItemAt(0).coerceToText(ctx)))
            except Exception as e:
                self.log("clipboard config error: " + str(e))
                self._dialog(self.tr("Не удалось прочитать конфиг", "Could not read configuration"),
                             self.tr("Скопируйте конфиг из сообщения целиком и попробуйте снова. Также можно открыть файл .fdock.",
                                     "Copy the entire configuration from the message and try again. You can also open a .fdock file."))
        self.post_ui(job)

    def apply_config(self, values, remember=False):
        if not self._active:
            return False
        current = self.current_config()
        merged = dict(current)
        merged.update(_clean_settings(values))
        if merged == current:
            return False
        if remember:
            self.remember_config()
        self.replace_settings(merged)
        return True

    def confirm_reset(self, *args):
        def reset():
            if self.current_config() != _clean_settings(dict(DEFAULTS)):
                self.remember_config()
            self.reset_settings()
            self.refresh_studio()
        self.post_ui(lambda: self._dialog(self.tr("Начать оформление заново?", "Start over?"),
            self.tr("Панель станет стандартной. Сохранённые конфиги останутся; предыдущий вид можно вернуть.",
                    "Restore the default dock. Saved configurations stay, and you can restore the previous look."),
            reset, self.tr("Начать заново", "Start over")))

    def reset_settings(self):
        if not self._active:
            return
        self.replace_settings(_clean_settings(dict(DEFAULTS)))
        # Сброс восстанавливает и панель, даже если прежняя цепочка обновлений оборвалась.
        self.recreate()

    def show_diagnostics(self, *args):
        def job():
            from android_utils import copy_to_clipboard
            self._dialog(self.tr("Состояние панели", "Dock status"), self.diagnostics(),
                         lambda: copy_to_clipboard(self.diagnostics()), self.tr("Скопировать", "Copy"))
        self.post_ui(job)

    def open_editor(self, *args):
        if not self._active:
            return
        try:
            if getattr(self, "_editor", None) is None:
                self._editor = ButtonsEditor(self)
            ed = self._editor

            def job():
                if self._active and self._editor is ed:
                    ed.show()
            run_on_ui_thread(job)
        except Exception as e:
            self.log("open_editor error: " + str(e))

    def show_editor_error(self):
        if not self._active:
            return
        builder = None
        try:
            from ui.alert import AlertDialogBuilder
            activity = self.ui_activity()
            if activity is None or activity.isFinishing() or activity.isDestroyed():
                return
            builder = AlertDialogBuilder(activity)
            builder.set_title(self.tr("Не удалось открыть редактор", "Could not open the editor"))
            builder.set_message(self.tr("Попробуйте открыть меню снова. Причина ошибки:\n",
                                        "Try opening the menu again. Error:\n") + str(self._last_editor_error))

            def retry(dialog, which):
                if not self.consume_dialog(dialog):
                    return
                if not self._active:
                    return
                self.open_editor()
            builder.set_positive_button(self.tr("Повторить", "Retry"), retry)
            builder.set_negative_button(self.tr("Закрыть", "Close"), lambda b, w: b.dismiss())
            self.track_dialog(builder)
            builder.show()
        except Exception as e:
            if builder in self._dialogs:
                self._dialogs.remove(builder)
            self.log("editor error dialog unavailable: " + str(e))

    def consume_dialog(self, dialog):
        if dialog not in self._dialogs:
            return False
        # OnDismiss доставляется сообщением Handler, а не синхронно с dismiss().
        # Снимаем подтверждение сейчас и отдельно проверяем уже закрытое окно.
        self._dialogs.remove(dialog)
        native = dialog.get_dialog()
        showing = native is not None and native.isShowing()
        dialog.dismiss()
        return showing

    def track_dialog(self, dialog):
        def dismissed(builder):
            if dialog in self._dialogs:
                self._dialogs.remove(dialog)
        dialog.set_on_dismiss_listener(dismissed)
        self._dialogs.append(dialog)

    def open_search_shapes(self, *args):
        if not self._active:
            return
        if self._shape_picker is None:
            self._shape_picker = SearchShapePicker(self)
        picker = self._shape_picker

        def job():
            if self._active and self._shape_picker is picker:
                picker.show()

        run_on_ui_thread(job)

    def save_buttons(self, keys):
        """Сохраняет выбранные кнопки и их порядок (то, что потом читают enabled_keys / sync_order)."""
        keys = _normalize_keys(keys)
        self.replace_settings(_clean_settings({"order": ",".join(keys)}))
        return keys

    def tab_is_selected(self, tab):
        """У GlassTabView выбранность хранится в isTabSelected(), а не в View.isSelected()."""
        try:
            fn = getattr(tab, "isTabSelected", None)
            if fn is not None:
                return bool(fn())
        except Exception:
            pass
        try:
            return bool(tab.isSelected())
        except Exception:
            return False


    def enabled_keys(self):
        raw = str(self.get_setting("order", ",".join(DEFAULT_ORDER)))
        order = []
        for t in re.split(r"[,\s]+", raw.lower()):
            if t in BUTTONS and t not in order:
                order.append(t)
        for k in DEFAULT_ORDER:
            if k not in order:
                order.append(k)
        keys = [k for k in order if _to_bool(self.get_setting("btn_" + k, BUTTONS[k][3]), BUTTONS[k][3])]
        if self.number("search_placement") != 0:
            keys = [k for k in keys if k != "search"]
        elif "search" not in keys:
            keys.append("search")
        return _normalize_keys(keys)


    def theme_color(self, name, fallback):
        try:
            Theme = jclass("org.telegram.ui.ActionBar.Theme")
            color = int(Theme.getColor(getattr(Theme, name))) & 0xFFFFFFFF
            return _rgb(color) if color >> 24 else fallback
        except Exception:
            return fallback

    def is_dark_theme(self):
        try:
            Theme = jclass("org.telegram.ui.ActionBar.Theme")
            return bool(Theme.isCurrentThemeDark())
        except Exception:
            bg = self.theme_color("key_windowBackgroundWhite", (30, 30, 30))
            return _lum(bg) < 128

    def sample_drawable(self, d):
        """Цвет в центре drawable: рисуем его в bitmap 5x5. Возвращает (rgb, alpha) или None."""
        if d is None:
            return None
        bmp = None
        old = None
        try:
            Bitmap = jclass("android.graphics.Bitmap")
            Config = jclass("android.graphics.Bitmap$Config")
            Rect = jclass("android.graphics.Rect")
            bmp = Bitmap.createBitmap(5, 5, Config.ARGB_8888)
            cv = jclass("android.graphics.Canvas")(bmp)
            old = Rect(d.getBounds())
            d.setBounds(0, 0, 5, 5)
            d.draw(cv)
            px = int(bmp.getPixel(2, 2)) & 0xFFFFFFFF
            return _rgb(px), (px >> 24) & 255
        except Exception as e:
            _log("sample_drawable error: %s" % e)
            return None
        finally:
            try:
                if old is not None:
                    d.setBounds(old)
            except Exception:
                pass
            try:
                if bmp is not None:
                    bmp.recycle()
            except Exception:
                pass

    def native_text_color(self, tab):
        """Текущий цвет подписи стоковой вкладки (поле textView у GlassTabView) -> rgb или None."""
        try:
            TextView = jclass("android.widget.TextView")
            cls = tab.getClass()
            while cls is not None:
                try:
                    fld = cls.getDeclaredField("textView")
                except Exception:
                    cls = cls.getSuperclass()
                    continue
                fld.setAccessible(True)
                tv = fld.get(tab)
                if tv is not None and isinstance(tv, TextView):
                    c = int(tv.getCurrentTextColor()) & 0xFFFFFFFF
                    if (c >> 24) > 0:
                        return _rgb(c)
                return None
        except Exception as e:
            _log("native_text_color error: %s" % e)
        return None

    def native_tab_color(self, selected):
        """Цвет подписи выбранной / невыбранной стоковой вкладки."""
        for t in (self._tabs or []):
            try:
                if self.tab_is_selected(t) != selected:
                    continue
            except Exception:
                continue
            c = self.native_text_color(t)
            if c is not None:
                return c
        return None

    def compute_colors(self):
        # Shipped native dock and both editors share one palette. Pass the
        # preview's draft values, never apply them to the live preferences.
        try:
            keys = ("bar_color", "accent_color", "tint", "indicator_color", "inactive_color",
                    "bar_gradient", "bar_color_end", "auto_contrast", "indicator_style",
                    "indicator_opacity", "border_color", "badge_color", "badge_text_color")
            values = {key: self.get_setting(key, DEFAULTS[key]) for key in keys}
            bridge = jclass("app.exteraless.appearance.FloatingDockStudio")
            result = json.loads(str(bridge.paletteJson(json.dumps(values))))
            return {key: _rgb(int(value)) for key, value in result.items()}
        except Exception:
            # Fallback for an older or temporarily unavailable native bridge.
            pass
        # Цвета берутся так же, как в Expressive Tab: не из одного цвета темы, а с самой стоковой
        # панели — её фон, цвет подписей выбранной/невыбранной вкладки и фон выбранной вкладки.
        # Если чего-то считать не удалось, подставляются цвета темы.
        dark = self.is_dark_theme()
        surface = self.theme_color("key_windowBackgroundWhite", (17, 21, 19) if dark else (255, 255, 255))
        on_surface = self.theme_color("key_windowBackgroundWhiteBlackText",
                                      (225, 227, 224) if dark else (34, 36, 35))
        blue = self.theme_color("key_windowBackgroundWhiteBlueText", (51, 144, 236))

        accent_ov = _parse_hex(self.get_setting("accent_color", ""))
        bar_ov = _parse_hex(self.get_setting("bar_color", ""))
        tint = max(0, min(60, _to_int(self.get_setting("tint", "0"), 0))) / 100.0

        # фон панели: реальный фон стокового бара (если он непрозрачный), иначе цвет окна темы
        container = surface
        try:
            if self._stock is not None:
                smp = self.sample_drawable(self._stock.getBackground())
                if smp is not None and smp[1] > 220:
                    container = smp[0]
        except Exception as e:
            _log("panel bg error: %s" % e)

        # содержимое выбранной вкладки (иконка + подпись) и невыбранных
        sel = accent_ov or self.native_tab_color(True) or \
            self.theme_color("key_glass_tabSelectedText", blue)
        unsel = self.native_tab_color(False) or \
            self.theme_color("key_glass_tabUnselected", _mix(on_surface, surface, 0.18))

        # фон выбранной вкладки: со стока, иначе фон панели с примесью цвета выбранной вкладки
        indicator = None
        if accent_ov is None:
            try:
                for t in (self._tabs or []):
                    if self.tab_is_selected(t):
                        smp = self.sample_drawable(t.getBackground())
                        if smp is not None and smp[1] > 180:
                            indicator = smp[0]
                        break
            except Exception as e:
                _log("selected bg error: %s" % e)

        if bar_ov is not None:
            container = bar_ov
        elif tint > 0:
            container = _mix(container, sel, tint)
        if indicator is None:
            ind_base = sel if accent_ov is not None else self.theme_color("key_glass_tabSelected", sel)
            indicator = _mix(container, ind_base, 0.23 if dark else 0.14)
        indicator = _parse_hex(self.get_setting("indicator_color", "")) or indicator
        unsel = _parse_hex(self.get_setting("inactive_color", "")) or unsel
        end = _parse_hex(self.get_setting("bar_color_end", "")) or _mix(container, sel, 0.18)
        gradient = self.number("bar_gradient")
        backgrounds = [container]
        if gradient:
            backgrounds = [_mix(container, end, step / 16.0) for step in range(17)]
        if _to_bool(self.get_setting("auto_contrast", True), True):
            # На переходе от почти чёрного к белому один цвет текста нечитабелен.
            # При включённой защите смягчаем второй цвет до общего контраста.
            if gradient:
                original_end = end
                for step in range(21):
                    end = _mix(original_end, container, step / 20.0)
                    backgrounds = [_mix(container, end, i / 16.0) for i in range(17)]
                    selected_backgrounds = [_mix(bg, indicator, self.number("indicator_opacity") / 100.0) for bg in backgrounds] if self.number("indicator_style") == 0 else backgrounds
                    if all(max(min(_contrast(fg, bg) for bg in surface) for fg in ((0, 0, 0), (255, 255, 255))) >= 4.5
                           for surface in (backgrounds, selected_backgrounds)):
                        break
            unsel = _readable_on(unsel, backgrounds)
            selected_backgrounds = [_mix(bg, indicator, self.number("indicator_opacity") / 100.0) for bg in backgrounds] if self.number("indicator_style") == 0 else backgrounds
            sel = _readable_on(sel, selected_backgrounds)
        border = _parse_hex(self.get_setting("border_color", "")) or _mix(container, unsel, 0.35)
        badge = _parse_hex(self.get_setting("badge_color", "")) or self.theme_color("key_chats_unreadCounter", sel)
        badge_text = _parse_hex(self.get_setting("badge_text_color", "")) or self.theme_color("key_chats_unreadCounterText", (255, 255, 255))
        return {"bar": container, "indicator": indicator, "sel": sel, "unsel": unsel,
                "bar_end": end if gradient else container,
                "border": border, "badge": badge, "badge_text": _readable(badge_text, badge)}

    def button_icon_color(self, key, colors, selected=False):
        if selected:
            return colors["sel"]
        custom = _parse_hex(self.get_setting("button_color_" + key, ""))
        if custom is None:
            return colors["unsel"]
        if _to_bool(self.get_setting("auto_contrast", True), True):
            backgrounds = [_mix(colors["bar"], colors.get("bar_end", colors["bar"]), step / 16.0) for step in range(17)]
            custom = _readable_on(custom, backgrounds)
        return custom

    def configure_label(self, view):
        font = self.number("label_font")
        weight = self.number("label_weight")
        family = ("sans-serif-medium" if weight == 1 else "sans-serif", "sans-serif-rounded", "monospace")[font]
        typeface = jclass("android.graphics.Typeface").create(family, 1 if weight == 2 else 0)
        if font and weight == 1:
            try:
                typeface = jclass("android.graphics.Typeface").create(typeface, jint(500), False)
            except (AttributeError, TypeError):
                pass  # Android до API 28 использует обычное начертание выбранного семейства.
        view.setTypeface(typeface)
        view.setLetterSpacing(float(self.number("label_tracking") / 100.0))

    def make_icon(self, path_data, rgb, px):
        ShapeDrawable = jclass("android.graphics.drawable.ShapeDrawable")
        PathShape = jclass("android.graphics.drawable.shapes.PathShape")
        d = ShapeDrawable(PathShape(build_path(path_data), 24.0, 24.0))
        d.setIntrinsicWidth(px)
        d.setIntrinsicHeight(px)
        d.getPaint().setAntiAlias(True)
        d.getPaint().setColor(_jc(rgb))
        return d

    def pill(self, rgb, radius_px=0):
        g = jclass("android.graphics.drawable.GradientDrawable")()
        g.setShape(0)
        g.setColor(_jc(rgb))
        g.setCornerRadius(float(radius_px) if radius_px > 0 else 5000.0)
        return g

    def bar_background(self, colors, dp):
        background = self.pill(colors["bar"], dp(self.number("bar_radius")))
        if self.number("bar_gradient"):
            orientations = jclass("android.graphics.drawable.GradientDrawable$Orientation")
            orientation = (orientations.LEFT_RIGHT, orientations.TL_BR, orientations.TOP_BOTTOM)[self.number("bar_gradient") - 1]
            background.setOrientation(orientation)
            background.setColors(jarray(jint)([_jc(colors["bar"]).value, _jc(colors.get("bar_end", colors["bar"])).value]))
        background.setAlpha(round(255 * self.number("bar_opacity") / 100.0))
        background.setStroke(dp(self.number("border_width")), _jc(colors.get("border", colors["unsel"])))
        return background

    def indicator_background(self, colors, dp):
        background = self.pill(colors["indicator"], dp(self.number("indicator_radius")))
        self.style_indicator(background, colors, dp)
        return background

    def indicator_preview(self, colors, dp, width=None, height=None):
        background = self.indicator_background(colors, dp)
        if self.number("indicator_style") < 2:
            return background
        layer = jclass("android.graphics.drawable.LayerDrawable")(jarray(jclass("android.graphics.drawable.Drawable"))([background]))
        thickness = max(1, dp(self.number("indicator_weight")))
        style = self.number("indicator_style")
        length = dp(self.number("indicator_length"))
        layer_width = thickness if style == 5 else thickness + dp(2) if style == 3 else length
        layer_height = length if style == 5 else thickness
        layer.setLayerSize(0, min(width, layer_width) if width is not None else layer_width,
                           min(height, layer_height) if height is not None else layer_height)
        layer.setLayerGravity(0, 19 if style == 5 else 49 if style == 4 else 81)
        return layer

    def style_indicator(self, background, colors, dp):
        style = self.number("indicator_style")
        background.setColor(_jc(colors["indicator"] if style == 0 else colors["sel"], 0 if style == 1 else 255))
        background.setStroke(max(1, dp(self.number("indicator_weight"))) if style == 1 else 0, _jc(colors["sel"]))
        background.setAlpha(round(255 * self.number("indicator_opacity") / 100.0))

    def indicator_rect(self, width, height, dp):
        """Форма выделения в локальных координатах; общая для панели и предпросмотра."""
        style = self.number("indicator_style")
        if style < 2:
            return 0, 0, width, height
        thickness = min(height, max(1, dp(self.number("indicator_weight"))))
        if style == 5:
            length = min(height, max(thickness, dp(self.number("indicator_length"))))
            top = (height - length) // 2
            return 0, top, min(width, thickness), top + length
        length = min(width, thickness + dp(2) if style == 3 else max(thickness, dp(self.number("indicator_length"))))
        left = (width - length) // 2
        top = 0 if style == 4 else max(0, height - thickness)
        return left, top, left + length, top + thickness

    def search_value(self, key, fallback):
        value = self.number(key)
        return self.number(fallback) if value < 0 or (key == "search_opacity" and value == 0) else value

    def search_palette(self, colors):
        mode = self.number("search_color_mode")
        if mode == 0:
            return colors["bar"], colors["unsel"]
        if mode == 1:
            background, foreground = colors.get("search_accent", colors["sel"]), (255, 255, 255)
        else:
            background = _parse_hex(self.get_setting("search_background", "")) or colors["indicator"]
            foreground = _parse_hex(self.get_setting("search_icon_color", "")) or colors["sel"]
        if _to_bool(self.get_setting("auto_contrast", True), True):
            foreground = _readable(foreground, background)
        return background, foreground

    def search_corner_radius(self, size, dp, shape=None):
        shape = self.number("search_shape") if shape is None else shape
        if shape == 0:
            return size / 2.0
        if shape == 1:
            return min(size / 2.0, dp(16))
        if shape == 2:
            return 0.0
        if shape > 4:
            return size / 2.0
        radius = self.number("bar_radius") if shape == 3 else self.number("search_radius")
        return size / 2.0 if shape == 3 and radius == 0 else min(size / 2.0, dp(radius))

    def search_shape_drawable(self, rgb, dp, size, shape=None, border_width=0, border_color=None):
        shape = self.number("search_shape") if shape is None else shape
        if 0 <= shape < len(SEARCH_SHAPES) and SEARCH_SHAPES[shape][3] is not None:
            try:
                path = build_path(SEARCH_SHAPES[shape][3])
                inset = max(0.5, border_width / 2.0)
                scale = max(1.0, size - 2 * inset) / 100.0
                matrix = jclass("android.graphics.Matrix")()
                matrix.setScale(float(scale), float(scale))
                matrix.postTranslate(float(inset), float(inset))
                path.transform(matrix)
                PathShape = jclass("android.graphics.drawable.shapes.PathShape")
                ShapeDrawable = jclass("android.graphics.drawable.ShapeDrawable")
                fill = ShapeDrawable(PathShape(path, float(size), float(size)))
                fill.getPaint().setAntiAlias(True)
                fill.getPaint().setColor(_jc(rgb))
                if border_width > 0:
                    stroke = ShapeDrawable(PathShape(path, float(size), float(size)))
                    paint = stroke.getPaint()
                    paint.setAntiAlias(True)
                    paint.setColor(_jc(border_color or rgb))
                    paint.setStyle(jclass("android.graphics.Paint$Style").STROKE)
                    paint.setStrokeWidth(float(border_width))
                    Drawable = jclass("android.graphics.drawable.Drawable")
                    return jclass("android.graphics.drawable.LayerDrawable")(jarray(Drawable)([fill, stroke]))
                return fill
            except Exception as e:
                self.log("search shape fallback (%s): %s" % (shape, e))
                shape = 0
        background = self.pill(rgb)
        background.setCornerRadius(float(self.search_corner_radius(size, dp, shape)))
        background.setStroke(border_width, _jc(border_color or rgb))
        return background

    def search_background(self, colors, dp, size, shape=None):
        rgb, _ = self.search_palette(colors)
        background = self.search_shape_drawable(rgb, dp, size, shape,
                                                dp(self.search_value("search_border_width", "border_width")),
                                                _parse_hex(self.get_setting("search_border_color", "")) or colors.get("border", colors["unsel"]))
        background.setAlpha(round(255 * self.search_value("search_opacity", "bar_opacity") / 100.0))
        return background

    def search_icon_size(self, size, dp, shape=None):
        shape = self.number("search_shape") if shape is None else shape
        requested = dp(max(18, self.number("search_icon_dp")) if self.number("search_icon_dp") else self.number("icon_size"))
        fraction = 0.40 if shape == 12 else 0.48  # У сердца меньше места в нижних углах.
        return min(requested, int(size * (fraction if shape > 4 else 0.65)))

    def search_feedback(self, view, colors, dp, size, shape=None):
        _, foreground = self.search_palette(colors)
        self.touch_feedback(view, foreground, self.search_corner_radius(size, dp, shape),
                            lambda: self.search_shape_drawable(foreground, dp, size, shape))

    def touch_feedback(self, view, color, radius, shape_factory=None):
        try:
            view.setForeground(None)
            states = jclass("android.graphics.drawable.StateListDrawable")()
            # Press feedback is motion; only keyboard focus uses a drawable.
            highlight = shape_factory() if shape_factory is not None else self.pill(color)
            if shape_factory is None:
                highlight.setCornerRadius(float(radius))
            highlight.setAlpha(28)
            states.addState(jarray(jint)([16842910, 16842908]), highlight)  # enabled, focused
            states.addState(jarray(jint)([]), jclass("android.graphics.drawable.ColorDrawable")(0))
            view.setForeground(states)
            view.setOnTouchListener(_Touch(lambda target, event: self.touch_scale_feedback(target, event)))
        except Exception as e:
            try:
                view.setForeground(None)
            except Exception:
                pass
            self.log("touch feedback unavailable: " + str(e))

    @staticmethod
    def touch_scale_feedback(view, event):
        action = int(event.getActionMasked())
        if action == 0:  # DOWN
            scale, duration = 0.96, 90
        elif action in (1, 3, 5, 6):  # UP, CANCEL, POINTER_DOWN, POINTER_UP
            scale, duration = 1.0, 120
        else:
            return False
        try:
            animator = view.animate()
            animator.cancel()
            animator.scaleX(float(scale)).scaleY(float(scale)).setDuration(duration).start()
        except Exception:
            try:
                view.setScaleX(float(scale))
                view.setScaleY(float(scale))
            except Exception:
                pass
        return False

    def set_bar_width(self, width):
        for view in (self._bar, self._bar_host):
            view.setMinimumWidth(width)
            lp = view.getLayoutParams()
            if lp.width != width:
                lp.width = width
                view.setLayoutParams(lp)

    def sync_indicator(self):
        host, indicator = self._bar_host, self._indicator
        if host is None or indicator is None or self._bar is None or len(self._prog) != len(self._slots):
            return
        progress = [max(0.0, min(1.0, p)) for p in self._prog]
        total = sum(progress)
        indicator.setAlpha(round(255 * self.number("indicator_opacity") / 100.0 * min(1.0, total)))
        width, height = host.getWidth(), host.getHeight()
        if total < 0.000001 or width <= 0 or height <= 0:
            return
        bounds = [0.0] * 4
        for i, value in enumerate(progress):
            if value <= 0:
                continue
            slot = self._slots[i]
            col = slot.getChildAt(0)
            left = self._bar.getLeft() + slot.getLeft() + col.getLeft()
            top = self._bar.getTop() + slot.getTop() + col.getTop()
            rect = (left, top, left + col.getWidth(), top + col.getHeight())
            local = self.indicator_rect(col.getWidth(), col.getHeight(), lambda value: int(value * self._density))
            rect = (left + local[0], top + local[1], left + local[2], top + local[3])
            for axis in range(4):
                bounds[axis] += rect[axis] * value / total
        left = max(0, min(width - 1, round(bounds[0])))
        top = max(0, min(height - 1, round(bounds[1])))
        right = max(left + 1, min(width, round(bounds[2])))
        bottom = max(top + 1, min(height, round(bounds[3])))
        rect = (left, top, right, bottom)
        if rect != self._indicator_bounds or (width, height) != self._indicator_size:
            # LayerDrawable меняет границы без нового измерения или раскладки View.
            # Фон и кнопки находятся внутри одного ScrollView и прокручиваются вместе.
            self._indicator_layer.setLayerInset(0, left, top, width - right, height - bottom)
            # setLayerInset() только сохраняет отступы; сам по себе он не обновляет
            # дочерние bounds. Применяем их сейчас, до отрисовки текущего кадра.
            indicator.setBounds(left, top, right, bottom)
            host.invalidate()
            self._indicator_bounds = rect
            self._indicator_size = (width, height)

    def row_reserve(self, dp, count=None):
        count = len(self._slots) if count is None else count
        return 2 * dp(self.number("bar_padding")) + max(0, count - 1) * dp(self.number("button_gap"))

    def minimum_row_width(self, dp):
        label = min(max(self._label_full_ws, default=0), dp(self.number("label_max_width") or 112))
        return dp(44) * len(self._slots) + self.row_reserve(dp) + (dp(self.number("label_gap")) + label if label else 0)

    def layout_weights(self, inner, dp, label_inner=None):
        """Конечная ширина выбранной вкладки вмещает иконку и доступную часть подписи."""
        n = len(self._slots)
        if not n:
            self._sel_w = []
            return
        inner = max(1, inner)
        min_other = min(float(dp(44)), inner / float(n))
        padding = max(0, min(dp(12), int((min_other - self._icon_px - dp(4)) / 2)))
        base = self._icon_px + dp(4) + padding * 2
        label_inner = inner if label_inner is None else max(1, label_inner)
        final_other = min(float(dp(44)), label_inner / float(n))
        final_padding = max(0, min(dp(12), int((final_other - self._icon_px - dp(4)) / 2)))
        final_base = self._icon_px + dp(4) + final_padding * 2
        gap = dp(self.number("label_gap"))
        final_room = max(0, int(label_inner - (n - 1) * final_other - final_base - gap))
        if self.number("label_max_width"):
            final_room = min(final_room, dp(self.number("label_max_width")))
        self._sel_w = []
        for i in range(n):
            self._slots[i].getChildAt(0).setPadding(padding, 0, padding, 0)
            room = max(0, int(inner - (n - 1) * min_other - base - gap))
            final_lw = min(self._label_full_ws[i], final_room)
            tv = self._views[i][2]
            tlp = tv.getLayoutParams()
            if tlp.width != final_lw:
                tlp.width = final_lw
                tv.setLayoutParams(tlp)
            lw = min(final_lw, room)
            self._label_ws[i] = lw
            c = float(base + (gap + lw if lw else 0))
            self._sel_w.append(max(float(inner) / n, c))

    def sync_search_interaction(self):
        if self._search is None or self._panel is None:
            return
        enabled = (self._search_target > 0.5 and self._search_progress >= 0.98 and
                   self._stock_alpha > 0.01 and self._panel.getVisibility() == 0 and self._panel.isEnabled())
        if enabled != self._search_interactive:
            self._search_interactive = enabled
            self._search.setEnabled(enabled)
            self._search.setClickable(enabled)
            self._search.setFocusable(enabled)
            self._search.setImportantForAccessibility(0 if enabled else 4)

    def apply_search_progress(self, progress, relayout=False):
        if self._search is None or self._search_holder is None:
            return
        p = self._search_progress = max(0.0, min(1.0, progress))
        total = self._search_size + self._search_gap
        occupied = int(round(total * p))
        hlp = self._search_holder.getLayoutParams()
        if hlp.width != occupied:
            hlp.width = occupied
            self._search_holder.setLayoutParams(hlp)
        self._search_holder.setVisibility(0 if p > 0.0 else 4)
        self._search.setAlpha(float(p * p * (3.0 - 2.0 * p)))
        style = self.number("search_motion")
        self._search.setTranslationX(float(-self._search_size * 0.45 * (1.0 - p)) if style == 0 else 0.0)
        scale = 0.7 + 0.3 * p if style == 1 else 1.0
        self._search.setScaleX(float(scale))
        self._search.setScaleY(float(scale))
        self.sync_search_interaction()

        width = self._lp.width - occupied
        slp = self._scroller.getLayoutParams()
        if slp.width != width:
            slp.width = width
            self._scroller.setLayoutParams(slp)
        def dp(value):
            return int(value * self._density)

        row_w = max(width, self.minimum_row_width(dp))
        blp = self._bar.getLayoutParams()
        if blp.width != row_w:
            self.set_bar_width(row_w)
        inner = row_w - self.row_reserve(dp)
        if inner != self._row_inner or relayout:
            self._row_inner = inner
            final_width = self._lp.width - int(round(total * self._search_target))
            final_inner = max(final_width, self.minimum_row_width(dp)) - self.row_reserve(dp)
            self.layout_weights(inner, dp, label_inner=final_inner)
            self._applied = None
            self.apply_progress()

    def set_search_visible(self, visible, force=False):
        if self._search is None or visible is None:
            return
        target = 1.0 if visible else 0.0
        if not force and target == self._search_target:
            return
        old, self._search_anim = self._search_anim, None
        if old is not None:
            old.cancel()
        self._search_target = target
        start = self._search_progress
        if force or not self.motion_duration("search"):
            self.apply_search_progress(target, relayout=True)
            return
        self.apply_search_progress(start, relayout=True)
        panel, gen = self._panel, self._gen
        anim = jclass("android.animation.ValueAnimator").ofFloat(0.0, 1.0)
        self.configure_animation(anim, "search")

        def update(fraction):
            if not self._active or panel is not self._panel or gen != self._gen or self._search_anim is not anim:
                return
            self.apply_search_progress(start + (target - start) * fraction)
            if fraction >= 1.0 and self._sel >= 0:
                self.scroll_to_selection()

        anim.addUpdateListener(_AnimUpdate(update, lambda: self.set_search_visible(target, force=True)
            if self._active and panel is self._panel and gen == self._gen else None))
        self._search_anim = anim
        anim.start()

    def apply_progress(self):
        if len(self._prog) != len(self._slots):
            return
        last = self._applied
        if last is None or len(last) != len(self._prog):
            last = self._applied = [None] * len(self._prog)
        progress = [max(0.0, min(1.0, value)) for value in self._prog]
        n = len(progress)
        if not n:
            return
        icon_scale, icon_lift = self.selected_icon_transform(self._lp.height, self._icon_px, self._density)
        minimum = min(float(int(44 * self._density)), float(self._row_inner) / n)
        widths = [minimum + (selected - minimum) * p for selected, p in zip(self._sel_w, progress, strict=True)]
        spare = max(0.0, self._row_inner - sum(widths)) / max(0.000001, n - sum(progress))
        for i, slot in enumerate(self._slots):
            p = progress[i]
            # Сначала резервируем место обеим раскрытым подписям, остаток отдаём другим
            # кнопкам. Прямая интерполяция относительных весов сжимает короткую подпись.
            weight = widths[i] + spare * (1.0 - p)
            lp = slot.getLayoutParams()
            if abs(float(lp.weight) - weight) >= 0.0005:
                lp.weight = float(weight)
                slot.setLayoutParams(lp)
            # Подписи обновляем только у меняющихся вкладок.
            if last[i] is not None and abs(last[i] - p) < 0.0005:
                continue
            last[i] = p
            wrap, img, tv = self._views[i]
            scale = 1.0 + (icon_scale - 1.0) * p
            img.setScaleX(float(scale))
            img.setScaleY(float(scale))
            img.setTranslationY(float(-icon_lift * p))
            pair = self._icon_pairs[i] if i < len(self._icon_pairs) else None
            if pair is not None:
                pair[0].setAlpha(round(255 * (1.0 - p)))
                pair[1].setAlpha(round(255 * p))
            if self._colors:
                tv.setTextColor(_jc(_mix(self._colors["unsel"], self._colors["sel"], p)))
            label_holder = self._label_holders[i]
            tlp = label_holder.getLayoutParams()
            tlp.width = int(self._label_ws[i] * p)
            tlp.leftMargin = int(self._dp6 * p) if self._label_ws[i] else 0
            label_holder.setLayoutParams(tlp)
            # TextView сохраняет конечную ширину: ellipsis не пересчитывается на каждом кадре.
            a = max(0.0, min(1.0, (p - 0.15) / 0.85))
            tv.setAlpha(float(a * a * (3.0 - 2.0 * a)))
            tv.setTranslationX(float(-self._dp6 * (1.0 - p)))
        self.sync_indicator()

    def selected_icon_transform(self, height_px, icon_px, density):
        scale = min(self.number("icon_scale") / 100.0, max(1.0, height_px / max(1, icon_px)))
        lift = min(self.number("icon_lift") * density, max(0.0, (height_px - icon_px * scale) / 2.0))
        return scale, lift

    def animate_to(self, targets):
        old, self._anim = self._anim, None
        try:
            if old is not None:
                old.cancel()
        except Exception:
            pass
        start = list(self._prog)
        panel, gen = self._panel, self._gen
        if not self.motion_duration("selection"):
            self._prog = targets
            self.apply_progress()
            return
        if len(start) == len(targets) and all(abs(a - b) < 0.001 for a, b in zip(start, targets, strict=True)):
            return

        VA = jclass("android.animation.ValueAnimator")
        anim = VA.ofFloat(0.0, 1.0)
        self.configure_animation(anim)

        def upd(f):
            if not self._active or gen != self._gen or panel is not self._panel or self._anim is not anim:
                return
            self._prog = [a + (b - a) * f for a, b in zip(start, targets, strict=True)]
            self.apply_progress()
            if f >= 1.0 and self._sel >= 0:
                self.scroll_to_selection()

        def recover():
            if self._active and panel is self._panel and gen == self._gen:
                self._anim = None
                self._prog = targets
                self.apply_progress()

        anim.addUpdateListener(_AnimUpdate(upd, recover))
        self._anim = anim
        anim.start()

    def motion_duration(self, channel="selection"):
        if not _to_bool(self.get_setting("animations", True), True) or not _to_bool(self.get_setting("animate_" + channel, True), True):
            return 0
        # Публичный API учитывает системное отключение анимаций; отсутствие API допустимо.
        try:
            if not jclass("android.animation.ValueAnimator").areAnimatorsEnabled():
                return 0
        except (AttributeError, TypeError):
            pass
        duration = self.number("animation_ms")
        return (self.number(channel + "_ms") or duration) if duration else 0

    def configure_animation(self, anim, channel="selection"):
        anim.setDuration(self.motion_duration(channel))
        try:
            # мягкий старт и мягкая остановка (Material «standard»), вместо резкого рывка в начале
            curve = self.number("animation_curve")
            if curve == 0:
                interpolator = jclass("android.view.animation.PathInterpolator")(0.4, 0.0, 0.2, 1.0)
            elif curve == 1:
                interpolator = jclass("android.view.animation.DecelerateInterpolator")(1.6)
            elif curve == 2:
                interpolator = jclass("android.view.animation.LinearInterpolator")()
            elif curve == 3:
                interpolator = jclass("android.view.animation.PathInterpolator")(0.16, 1.0, 0.3, 1.0)
            else:
                interpolator = jclass("android.view.animation.PathInterpolator")(0.2, 0.0, 0.0, 1.0)
            anim.setInterpolator(interpolator)
        except Exception:
            anim.setInterpolator(jclass("android.view.animation.DecelerateInterpolator")(1.6))

    def refresh_selection(self, force=False, idx=None, repaint_only=False):
        if self._panel is None or self._colors is None:
            return
        if force and self._anim is not None:
            old = self._anim
            self._anim = None
            old.cancel()
        # кнопки из NO_LABEL_KEYS (избранное) не получают выделение и подпись — остаются на прежней вкладке
        if idx is not None and 0 <= idx < len(self._keys) and self._keys[idx] in NO_LABEL_KEYS:
            idx = None
        if idx is not None:
            if idx < -1 or idx >= len(self._keys):
                return
            self._sel = idx
        c = self._colors
        prev = getattr(self, "_painted", None)
        if prev == self._sel and not force and not repaint_only:
            return
        if force or repaint_only or prev is None:
            todo = list(range(len(self._views)))
        else:
            todo = [i for i in {prev, self._sel} if 0 <= i < len(self._views)]
        for i in todo:
            wrap, img, tv = self._views[i]
            sel = (i == self._sel)
            self._slots[i].setSelected(sel)
            pair = []
            for active in (False, True):
                rgb = self.button_icon_color(self._keys[i], c, active)
                d = self.stock_icon(self._keys[i], rgb, active) if i < len(self._keys) else None
                pair.append(d if d is not None else self.make_icon(self._icons[i], rgb, self._icon_px))
            self._icon_pairs[i] = pair
            img.setImageDrawable(jclass("android.graphics.drawable.LayerDrawable")(jarray(
                jclass("android.graphics.drawable.Drawable"))(pair)))
        self._applied = None
        self._painted = self._sel
        if repaint_only:
            self.apply_progress()
            return
        targets = [1.0 if i == self._sel else 0.0 for i in range(len(self._views))]
        if force or len(self._prog) != len(targets):
            self._prog = targets
            self._applied = None
            self.apply_progress()
        else:
            self.animate_to(targets)
        if prev != self._sel and self._sel >= 0:
            self.scroll_to_selection()

    def scroll_to_selection(self):
        panel, gen = self._panel, self._gen

        def job():
            if not self._active or panel is not self._panel or gen != self._gen or self._sel < 0:
                return
            slot, scroller = self._slots[self._sel], self._scroller
            if scroller is None:
                return
            left = slot.getLeft()
            right = left + slot.getWidth()
            scroll = scroller.getScrollX()
            scroll_to = scroller.smoothScrollTo if self.motion_duration("selection") else scroller.scrollTo
            if left < scroll:
                scroll_to(left, 0)
            elif right > scroll + scroller.getWidth():
                scroll_to(max(0, right - scroller.getWidth()), 0)
        run_on_ui_thread(job, 32)

    def haptic(self, view):
        if view is not None and _to_bool(self.get_setting("haptic", False)):
            view.performHapticFeedback(1)  # VIRTUAL_KEY; системные настройки учитываются Android.


    def dismiss_popup(self):
        menu, self._menu = self._menu, None
        self._menu_touch_anchor = None
        popup, self._popup = self._popup, None
        if menu is not None:
            _cleanup(("menu close", menu.close))
        if popup is not None:
            _cleanup(("popup dismiss", popup.dismiss))

    def on_menu_anchor_touch(self, view, event, panel):
        if not self._active or panel is not self._panel:
            return False
        self.touch_scale_feedback(view, event)
        action = int(event.getActionMasked())
        menu = self._menu
        if menu is not None and menu.anchor is view and menu.dragging:
            return menu.drag(event)
        if action == 0:
            self._menu_touch_anchor = view
        elif action in (1, 3, 5, 6):
            self._menu_touch_anchor = None
        return False

    def current_account(self):
        return int(jclass("org.telegram.messenger.UserConfig").selectedAccount)


    def show_tab_menu(self, key, anchor):
        if not self._active or anchor is None or not anchor.isAttachedToWindow() or not anchor.isShown():
            return False
        bounds = jclass("android.graphics.Rect")()
        anchor.getWindowVisibleDisplayFrame(bounds)
        if bounds.width() <= 0 or bounds.bottom <= bounds.top or anchor.getWidth() <= 0 or anchor.getHeight() <= 0:
            return False
        touch_anchor = self._menu_touch_anchor
        self.dismiss_popup()
        self._menu_touch_anchor = touch_anchor
        ctx = anchor.getContext()
        density = ctx.getResources().getDisplayMetrics().density

        def dp(value):
            return int(value * density)
        ui = DockStudio(self)
        ui.ctx, ui.density, ui.ru = ctx, density, _is_ru()
        ui.load_colors()
        colors = ui.c
        text_color = colors["text"]
        LL, TV = jclass("android.widget.LinearLayout"), jclass("android.widget.TextView")
        card = LL(ctx)
        card.setOrientation(1)
        card.setPadding(dp(10), dp(10), dp(10), dp(10))
        background = ui.surface(colors["card"], self.number("menu_radius"))
        heading = TV(ctx)
        heading.setText(self.button_label(key))
        heading.setTextSize(2, 18.0)
        heading.setTypeface(jclass("android.graphics.Typeface").create("sans-serif-medium", 0))
        heading.setTextColor(_jc(text_color))
        heading.setPadding(dp(12), dp(8), dp(12), dp(12))
        ui.accessibility(heading, "setAccessibilityHeading", True)
        card.addView(heading, LL.LayoutParams(-1, -2))
        entries = self.menu_entries(key)
        lifetime, account = self._lifetime, self.current_account()
        popup = jclass("android.widget.PopupWindow")(ctx)

        def choose(entry):
            if popup is not self._popup or lifetime is not self._lifetime or not self._active:
                return
            self.dismiss_popup()
            if self.current_account() == account:
                entry["action"]()

        rows = []
        for entry in entries:
            row = LL(ctx)
            row.setOrientation(0)
            row.setGravity(16)
            row.setPadding(dp(10), dp(8), dp(10), dp(8))
            row.setMinimumHeight(dp(self.number("menu_row_height")))
            row.setFocusable(True)
            selected = entry.get("selected", False)
            emphasized = selected or entry["id"] == "editor"
            rgb = colors["on_ind"] if emphasized else text_color
            if emphasized:
                row.setBackground(ui.rr(colors["ind"], 18))
            if selected:
                row.setSelected(True)
                ui.accessibility(row, "setStateDescription", self.tr("Текущий аккаунт", "Current account"))
            self.touch_feedback(row, rgb, dp(18))
            icon_style = self.number("menu_icon_style")
            if icon_style != 2:
                if icon_style == 0:
                    icon = ui.icon_badge(BUTTONS[entry["icon"]][0], colors["on_ind"], colors["ind"])
                else:
                    icon = jclass("android.widget.ImageView")(ctx)
                    icon.setImageDrawable(self.make_icon(BUTTONS[entry["icon"]][0], rgb, dp(24)))
                    icon.setPadding(dp(6), dp(6), dp(6), dp(6))
                    icon.setImportantForAccessibility(2)
                row.addView(icon, LL.LayoutParams(dp(36), dp(36)))
            label = TV(ctx)
            label.setText(entry["label"])
            label.setTextColor(_jc(rgb))
            label.setTextSize(2, 16.0)
            label.setMaxLines(3)
            label.setEllipsize(jclass("android.text.TextUtils$TruncateAt").END)
            lp = LL.LayoutParams(0, -2, 1.0)
            lp.leftMargin = dp(12) if icon_style != 2 else 0
            row.addView(label, lp)
            row.setContentDescription(str(label.getText()))
            row.setOnClickListener(_Click(lambda e=entry: choose(e)))
            card.addView(row, LL.LayoutParams(-1, -2))
            rows.append((row, entry))

        scroll = jclass("android.widget.ScrollView")(ctx)
        scroll.setBackground(background)
        scroll.setClipToOutline(True)
        scroll.setOverScrollMode(2)
        scroll.addView(card)
        position = jarray(jint)(2)
        anchor.getLocationOnScreen(position)
        margin = min(dp(12), bounds.width() // 4)
        width = min(dp(self.number("menu_width")), bounds.width() - 2 * margin)
        height_limit = max(1, min(bounds.bottom - bounds.top, max(dp(48), position[1] - bounds.top - dp(16))))
        Measure = jclass("android.view.View$MeasureSpec")
        scroll.measure(Measure.makeMeasureSpec(width, 1073741824), Measure.makeMeasureSpec(height_limit, -2147483648))
        height = min(height_limit, scroll.getMeasuredHeight())
        x = max(bounds.left + margin, min(position[0] + anchor.getWidth() // 2 - width // 2, bounds.right - width - margin))
        y = max(bounds.top, min(position[1] - height - dp(8), bounds.bottom - height))
        popup.setContentView(scroll)
        popup.setWidth(width)
        popup.setHeight(height)
        popup.setFocusable(self._menu_touch_anchor is not anchor)
        popup.setOutsideTouchable(True)
        popup.setBackgroundDrawable(jclass("android.graphics.drawable.ColorDrawable")(0))
        popup.setElevation(float(dp(self.number("elevation"))))
        popup.setInputMethodMode(2)  # INPUT_METHOD_NOT_NEEDED
        popup.setAnimationStyle(0)
        menu = DockMenu(self, popup, scroll, rows, choose, anchor, width, height)

        def dismissed():
            if self._popup is popup:
                self._popup = None
                self._menu_touch_anchor = None
            if self._menu is menu:
                self._menu = None
            _cleanup(("dismissed menu cleanup", menu.close))
            _cleanup(("popup listener cleanup", lambda: popup.setOnDismissListener(None)),
                     ("popup content cleanup", lambda: popup.setContentView(None)))
        popup.setOnDismissListener(_PopupDismiss(dismissed))
        self._popup = popup
        self._menu = menu
        try:
            menu.prepare(max(0, min(width, position[0] + anchor.getWidth() / 2.0 - x)))
            popup.showAtLocation(anchor, 51, int(x), int(y))
            menu.start()
            return True
        except Exception:
            self.dismiss_popup()
            raise


    def stock_icon(self, key, rgb, selected=False):
        """Иконка из ресурсов приложения: пак exteraGram (если подменяет) или стоковая. None — не нашли."""
        if key in BUTTONS:
            family = self.number("icon_normal_" + key)
            if selected:
                family = self.number("icon_active_" + key) or family
            if not family:
                family = {2: 1, 3: 3}.get(self.number("icon_source"), 0)
            if family:
                path = ICON_OUTLINE[key] if family == 1 else ICON_GEOMETRIC[key] if family == 3 else BUTTONS[key][0]
                return self.make_icon(path, rgb, max(1, int(self.number("icon_size") * getattr(self, "_density", 1.0))))
        if self.number("icon_source") == 1:
            return None
        try:
            LA = jclass("org.telegram.ui.LaunchActivity")
            AL = jclass("org.telegram.messenger.ApplicationLoader")
            act = getattr(LA, "instance", None)
            ctx = self._panel.getContext() if self._panel is not None else act
            theme = ctx.getTheme()
            # у LaunchActivity Resources обёрнуты ExteraResources — именно они подменяют иконки паком
            res_w = act.getResources() if act is not None else ctx.getResources()
            # «чистые» ресурсы приложения — эталон стоковой иконки, чтобы понять, подменил ли пак её
            res_p = AL.applicationContext.getResources()
            pkg = ctx.getPackageName()

            def sig(d):
                return (str(d.getClass().getName()), int(d.getIntrinsicWidth()), int(d.getIntrinsicHeight()))

            names = (ICON_RES_ACTIVE.get(key, []) if selected else []) + ICON_RES.get(key, [])
            fallback = None
            found = None
            for name in names:
                rid = res_w.getIdentifier(name, "drawable", pkg)
                if not rid:
                    continue
                ref = None
                try:
                    ref = res_p.getDrawable(rid, theme)
                except Exception:
                    pass
                outs = []
                # exteraGram подменяет иконки в одном из этих методов Resources — пробуем оба
                for tag in ("getDrawable", "getDrawableForDensity"):
                    try:
                        if tag == "getDrawable":
                            d0 = res_w.getDrawable(rid, theme)
                        else:
                            d0 = res_w.getDrawableForDensity(rid, 0, theme)
                        if d0 is not None:
                            outs.append((tag, d0))
                    except Exception as e:
                        self.log("%s(%s) failed: %s" % (tag, name, e))
                if not outs:
                    continue
                hit = None
                if ref is not None:
                    for tag, d0 in outs:
                        if sig(d0) != sig(ref):
                            hit = (name, tag, d0, ref)
                            break
                if hit is not None:
                    found = hit  # пак подменил эту иконку — берём её
                    break
                if fallback is None:
                    fallback = (name, outs[-1][0], outs[-1][1], ref)  # первая найденная стоковая
            chosen = found or fallback
            if chosen is not None:
                name, tag, d, ref = chosen
                kind = "пак" if found is not None else "сток"
                constant_state = d.getConstantState()
                if constant_state is not None:
                    d = constant_state.newDrawable(res_w, theme)
                d = d.mutate()
                d.setState(jarray(jint)([16842910, 16842913] if selected else [16842910]))
                d.setAlpha(255)
                mode = jclass("android.graphics.PorterDuff$Mode").SRC_IN
                d.setColorFilter(jclass("android.graphics.PorterDuffColorFilter")(_jc(rgb), mode))
                if not self.drawable_has_pixels(d):
                    self.log("empty icon (%s): %s; using built-in" % (key, name))
                    return None
                mark = (name, tag, kind)
                if self._icon_src.get((key, selected)) != mark:
                    self._icon_src[(key, selected)] = mark
                    self.log("icon %s%s <- R.drawable.%s via %s [%s] new=%s ref=%s" % (
                        key, "*" if selected else "", name, tag, kind, sig(d),
                        sig(ref) if ref is not None else None))
                return d
            if self._icon_src.get((key, selected)) != "none":
                self._icon_src[(key, selected)] = "none"
                self.log("icon %s: стоковый drawable не найден (%s), берём встроенный" % (key, ",".join(names)))
        except Exception as e:
            self.log("stock_icon error (%s): %s" % (key, e))
        return None

    def drawable_has_pixels(self, drawable):
        bitmap = None
        old = None
        try:
            old = jclass("android.graphics.Rect")(drawable.getBounds())
            bitmap = jclass("android.graphics.Bitmap").createBitmap(
                24, 24, jclass("android.graphics.Bitmap$Config").ARGB_8888)
            drawable.setBounds(0, 0, 24, 24)
            drawable.draw(jclass("android.graphics.Canvas")(bitmap))
            pixels = jarray(jint)(24 * 24)
            bitmap.getPixels(pixels, 0, 24, 0, 0, 24, 24)
            return any((int(pixel) >> 24) & 255 for pixel in pixels)
        except Exception as e:
            self.log("icon pixel probe failed: " + str(e))
            return False
        finally:
            if old is not None:
                _cleanup(("icon bounds restore", lambda: drawable.setBounds(old)))
            if bitmap is not None:
                _cleanup(("icon probe bitmap cleanup", bitmap.recycle))


_session = None


def _get_session(activity):
    global _session
    if _session is not None and _session.activity != activity:
        close(activity=_session.activity)
    if _session is None:
        _session = StudioSettings(activity)
    else:
        _session.reload_settings()
    return _session


def mount_fragment(activity, host, page, key):
    # Each navigation entry owns its session and invalidates callbacks on removal.
    session = StudioSettings(activity)
    studio = session._studio = DockStudio(session)
    studio.page = page
    try:
        studio.mount_fragment(host)
        if key:
            studio.open_setting(key)
        return session
    except Exception:
        dispose_fragment(session)
        raise


def fragment_view(session):
    return session._studio.root


def fragment_has_back(session):
    return session._studio.has_inner_back()


def fragment_back(session):
    session._studio.back()


def dispose_fragment(session):
    if session._studio is not None:
        session._studio.unmount_fragment()
        session._studio = None
    session.close()


def show(activity, page, key):
    session = _get_session(activity)
    if session._studio is None:
        session._studio = DockStudio(session)
    studio = session._studio
    studio.history = []
    if studio.dlg is None:
        studio.page = page
        studio.show()
    else:
        studio.restore_page(page)
    if studio.dlg is None:
        return False
    if key:
        studio.open_setting(key)
    return True


def open_file(activity, path, name):
    _get_session(activity).read_config_file(path, name)


def close(activity):
    global _session
    if _session is not None and _session.activity == activity:
        current, _session = _session, None
        current.close()
