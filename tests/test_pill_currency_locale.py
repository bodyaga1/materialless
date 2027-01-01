"""Currency pill values follow the chosen in-app language, not a hardcoded locale."""
from pathlib import Path
import re
import shutil
import subprocess

import pytest

ROOT = Path(__file__).resolve().parents[1]
CURRENCIES = ROOT / "TMessagesProj/src/main/java/app/exteraless/pillstack/PillCurrencies.java"


def test_currency_pill_formats_using_the_current_app_locale(tmp_path):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    source = CURRENCIES.read_text(encoding="utf-8")
    fields = "\n".join(f"static final int {name}={i};" for i, name in enumerate(
        sorted(set(re.findall(r"R\.string\.(\w+)", source))), 1))
    production = re.sub(r"^(package |import org\.telegram\.messenger\.).*\n", "", source, flags=re.MULTILINE)
    currency_file = tmp_path / "PillCurrencies.java"
    currency_file.write_text(production, encoding="utf-8")
    harness = """
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.Locale;
class PillStackConfig { static final String CURRENCY_AUTO="AUTO"; }
class FileLog { static void e(Exception e) {} }
class LocaleController {
    static Locale locale;
    static LocaleController getInstance(){return new LocaleController();}
    Locale getCurrentLocale(){return locale;}
    static String getString(int resource){return String.valueOf(resource);}
}
class R { static class string { // RESOURCE_FIELDS
} }
public class CurrencyLocaleProbe {
    static String price(String amount,String code){
        return PillCurrencies.formatFiatPrice(new BigDecimal(amount),code);
    }
    static void expect(String expected,String actual){
        if(!expected.equals(actual))
            throw new AssertionError("Expected "+expected+", actual "+actual);
    }
    static String normalizeSpaces(String value){
        return value.replace((char)0x00a0,' ').replace((char)0x202f,' ');
    }
    public static void main(String[] args){
        Locale.setDefault(Locale.US);
        LocaleController.locale=Locale.forLanguageTag("ru-RU");
        expect("95 240,13 ₽",normalizeSpaces(price("95240.125","RUB")));
        expect("$95 240,13",normalizeSpaces(price("95240.125","USD")));
        expect("¥1 235",normalizeSpaces(price("1234.5","JPY")));
        Locale.setDefault(Locale.forLanguageTag("ru-RU"));
        LocaleController.locale=Locale.US;
        expect("95,240.13 ₽",price("95240.125","RUB"));
        expect("$95,240.13",price("95240.125","usd"));
        expect("¥1,235",price("1234.5","JPY"));
        LocaleController.locale=Locale.forLanguageTag("ar-EG");
        NumberFormat localized=NumberFormat.getNumberInstance(LocaleController.locale);
        localized.setGroupingUsed(true);
        localized.setMinimumFractionDigits(2);
        localized.setMaximumFractionDigits(2);
        expect(localized.format(new BigDecimal("95240.13"))+" ₽",price("95240.125","RUB"));
        LocaleController.locale=null;
        expect("$95,240.13",price("95240.125","USD"));
        if(PillCurrencies.formatFiatPrice(null,"USD")!=null||PillCurrencies.formatFiatPrice(BigDecimal.ONE,"")!=null)
            throw new AssertionError("Invalid input behavior changed");
    }
}
"""
    probe = tmp_path / "CurrencyLocaleProbe.java"
    probe.write_text(harness.replace("// RESOURCE_FIELDS", fields), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", str(currency_file), str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "CurrencyLocaleProbe"], check=True)
