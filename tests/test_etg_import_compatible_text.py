"""The ETG consent count is compatible values, not the number of keys in the file."""
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "TMessagesProj/src/main/res"


def test_etg_compatible_count_and_empty_localizations():
    # Each current locale must acknowledge compatibility and limit the
    # overwrite wording to the matching values. Some languages inflect
    # "compatible" differently in the count and empty messages.
    markers = {
        "values": ("compatible settings", "only their current values", "compatible exteragram settings"),
        "values-ru-rRU": ("совместимых настроек", "только соответствующие текущие значения", "совместимых настроек exteragram"),
        "values-ar": ("الإعدادات المتوافقة", "قيمها الحالية فقط", "متوافقة"),
        "values-es": ("ajustes compatibles", "solo se reemplazarán sus valores actuales", "ajustes compatibles"),
        "values-pl-rPL": ("zgodne ustawienia", "tylko ich bieżące wartości", "zgodnych ustawień"),
        "values-zh-rCN": ("兼容设置", "只会替换这些设置的当前值", "兼容的 exteragram 设置"),
    }
    for directory, (count_marker, overwrite_marker, empty_marker) in markers.items():
        strings = ET.parse(RES / directory / "strings_oe_general.xml").getroot()
        entries = {}
        for name in ("OEGeneralImportEtgConfirm", "OEGeneralImportEtgEmpty", "OEGeneralImportEtgDone"):
            matches = [item for item in strings.findall("string") if item.attrib.get("name") == name]
            assert len(matches) == 1, (directory, name)
            entries[name] = "".join(matches[0].itertext()).strip()
        confirm = entries["OEGeneralImportEtgConfirm"]
        empty = entries["OEGeneralImportEtgEmpty"]
        assert confirm.count("%1$d") == 1 and entries["OEGeneralImportEtgDone"].count("%1$d") == 1, directory
        assert "%" not in empty, directory
        assert count_marker in confirm.casefold() and overwrite_marker in confirm.casefold(), directory
        assert empty_marker in empty.casefold(), directory
