"""Onboarding strings are selected by LocaleController and format templates are complete."""
import re
import xml.etree.ElementTree as ET
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "TMessagesProj/src/main/res"
BASE = ROOT / "TMessagesProj/src/main/java/app/exteraless/onboarding"

def resources(locale):
    result = {}
    files = sorted((RES / locale).glob("strings_oe_onboarding*.xml"))
    assert files, locale
    for file in files:
        for element in ET.parse(file).getroot():
            key = element.attrib["name"]
            assert key not in result, (locale, key)
            result[key] = element.text
    return result

def test_full_english_russian_key_parity_and_format_arguments():
    en, ru = resources("values"), resources("values-ru-rRU")
    assert en.keys() == ru.keys()
    for key in en:
        assert en[key].strip() and ru[key].strip(), key
        assert sorted(re.findall(r"%\d+\$[ds]", en[key])) == sorted(re.findall(r"%\d+\$[ds]", ru[key])), key
    assert set(re.findall(r"%\d+\$d", en["OBStepProgress"])) == {"%1$d", "%2$d"}
    for receipt in ("OBKnownImportReceipt", "OBLatestImportReceipt"):
        assert set(re.findall(r"%\d+\$d", en[receipt])) == {"%1$d", "%2$d", "%3$d"}

def test_selected_app_locale_and_resource_use():
    src = "\n".join((BASE / name).read_text() for name in
                    ("MateriallessOnboardingActivity.java", "OnboardingPersonalization.java"))
    assert "org.telegram.messenger.LocaleController.getString" in src
    assert "org.telegram.messenger.LocaleController.formatString" in src
    assert "FloatingDockConfig.tr" not in src and "Locale.getDefault" not in src
    keys = set(re.findall(r"R\.string\.(OB\w+)", src))
    # Retain previously localized compatibility strings when their host UI no longer
    # uses them; all new and old call sites must still resolve in both catalogs.
    assert keys <= resources("values").keys()
