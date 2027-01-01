"""Message conversion uses the real local parser (without network or Android)."""
from pathlib import Path
import shutil
import subprocess
import pytest

ROOT = Path(__file__).resolve().parents[1]
MATH = ROOT / "TMessagesProj/src/main/java/app/exteraless/math"

@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_real_parser(tmp_path):
    probe = tmp_path / "ConversionProbe.java"
    probe.write_text(r'''
package app.exteraless.math;
import java.time.*;
import java.util.*;

public class ConversionProbe {
    static int calls = 0;
    static InlineOptions opts() {
        InlineOptions o = new InlineOptions();
        o.units = true;
        o.localCurrency = "RUB";
        o.localZone = ZoneId.of("Europe/Moscow");
        o.now = ZonedDateTime.of(2026, 12, 31, 12, 0, 0, 0, ZoneId.of("UTC"));
        o.rates = new InlineOptions.Rates() {
            public boolean supports(String code) {return List.of("USD","RUB","EUR","XTR","GRAM","CAD").contains(code);}
            public Double rate(String from, String to) {
                calls++;
                return "USD".equals(from) ? 80.0 : "EUR".equals(from) ? 90.0 : "CAD".equals(from) ? 50.0 : null;
            }
        };
        return o;
    }
    static void same(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) throw new AssertionError("expected " + expected + ", got " + actual);
    }
    static MessageConversions.Highlight one(String text, String expected, InlineOptions o) {
        int initial = calls;
        var list = MessageConversions.find(text, o);
        same(initial, calls);
        same(1,list.size());
        var h = list.get(0);
        same(expected, text.substring(h.start,h.end));
        return h;
    }
    static void check(String text,String expected,String value,InlineOptions o) {
        var h=one(text,expected,o);
        same(value,MessageConversions.convert(h,o,false).replace('\u00a0',' '));
    }
    static void none(String text,InlineOptions o) {
        var list=MessageConversions.find(text,o);
        if (!list.isEmpty()) throw new AssertionError("false positive "+text+": " + text.substring(list.get(0).start,list.get(0).end));
    }
    public static void main(String[] args) {
        InlineOptions o=opts();
        check("Size: 10 miles today!", "10 miles", "≈ 16.09 km",o);
        check("Weather −40°F", "−40°F", "≈ -40 °C",o);
        check("Costs $100.", "$100", "≈ 8000 ₽",o);
        check("Ценник 100 долларов.", "100 долларов", "≈ 8000 ₽",o);
        check("Buy CAD100", "CAD100", "≈ 5000 ₽",o);
        check("Buy C$ 10", "C$ 10", "≈ 500 ₽",o);
        check("€100–200", "€100–200", "≈ 9000 ₽ – ≈ 18000 ₽",o);
        check("Стоит 100–200 USD", "100–200 USD", "≈ 8000 ₽ – ≈ 16000 ₽",o);
        check("от 100 до 200 USD", "100 до 200 USD", "≈ 8000 ₽ – ≈ 16000 ₽",o);
        check("Price $1,200.50", "$1,200.50", "≈ 96040 ₽",o);
        check("Price $1.5k", "$1.5k", "≈ 120000 ₽",o);
        check("Meeting 18:00 UTC", "18:00 UTC", "21:00",o);
        check("Call 23:30 GMT", "23:30 GMT", "02:30 (+1)",o);
        check("Call 18:00–20:00 UTC", "18:00–20:00 UTC", "21:00 – 23:00",o);
        check("Call 23:00–01:00 UTC", "23:00–01:00 UTC", "02:00 (+1) – 04:00 (+1)",o);
        check("В 17:00 по Нью-Йорку", "17:00 по Нью-Йорку", "01:00 (+1)",o);
        check("Meet at 6pm EST", "6pm EST", "02:00 (+1)",o);
        check("19:30 (UTC−1)", "19:30 (UTC−1)", "23:30",o);
        var h = one("6pm EST", "6pm EST", o);
        same("2:00 am (+1)", MessageConversions.convert(h,o,true));
        o.imperial=true;
        check("10 km", "10 km", "≈ 6.21 mi",o);
        check("100 km/h", "100 km/h", "≈ 62.14 mph",o);
        check("10 m/s", "10 m/s", "≈ 22.37 mph",o);
        none("-10 km",o);
        none("10 miles",o);
        none("5 minutes",o);
        none("5 stars",o);
        none("100 ₽",o);
        none("Meeting 18:00",o);
        none("В 18:00 мск",o);
        none("257:00 UTC",o);
        none("23:99 UTC",o);
        none("23:30:55 UTC",o);
        none("https://example.com/100USD",o);
        none("www.example.com/$100",o);
        none("id_100USD",o);
        none("@USD100",o);
        none("10 km/hours",o);
        none("0123-456-100$foo",o);
        none("10 USD/kg",o);
        none("1e13 USD",o);
        none("123456789012345678 USD",o);
        o.units=false;
        o.localZone=null;
        o.rates=null;
        none("100 USD 18:00 UTC 10 km",o);
        o=opts();
        same(60, MessageConversions.find("$1 ".repeat(1000),o).size());
        same(0, MessageConversions.find("$1 ".repeat(6000),o).size());
    }
}
''', encoding="utf-8")
    files = [str(MATH / f"{name}.java") for name in ("InlineOptions", "InlineUnits", "InlineCurrencies", "InlineTime", "MathExpression", "MessageConversions")]
    subprocess.run(["javac", "-d", str(tmp_path), *files, str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "app.exteraless.math.ConversionProbe"], check=True)


def test_tap_integration_and_privacy_boundaries():
    src = (MATH / "MessageInlineHighlights.java").read_text()
    assert "span instanceof ClickableSpan" in src and "style.isMono() || style.isSpoiler()" in src
    assert "span instanceof ReplacementSpan" in src and "span instanceof CodeHighlighting.Span" in src
    assert src.count("ExchangeRates.fetch(") == 1
    assert "!DialogObject.isEncryptedDialog(message.getDialogId())" in src
    assert "matchesAccountSession(session)" in src and "cell.getMessageObject() != cellMessage" in src
    assert "cell.removeOnAttachStateChangeListener(this)" in src and "cell.getViewTreeObserver().addOnPreDrawListener(this)" in src
    assert "CalcmulaCurrency" not in src
    math = (MATH / "InlineResults.java").read_text()
    assert "if (allowRefresh) requestRates(onUpdated);" in math
    assert "new CachedRates(account, null, false)" in math
    cell = (ROOT / "TMessagesProj/src/main/java/org/telegram/ui/Cells/ChatMessageCell.java").read_text()
    assert cell.count("MessageInlineHighlights.linksAt(buffer, off, block.textLayout, x, y)") == 2
    assert cell.count("MessageInlineHighlights.show(this,") == 2
    assert "MessageInlineHighlights.draw(canvas, block.textLayout," in cell
    msg = (ROOT / "TMessagesProj/src/main/java/org/telegram/messenger/MessageObject.java").read_text()
    assert "MessageInlineHighlights.strip(messageText)" in msg
    assert "MessageInlineHighlights.decorate(messageText, currentAccount)" in msg
    assert "MessageInlineHighlights.decorate(caption, currentAccount)" in msg
    assert "captionHighlightsRevision" in msg
    config = (ROOT / "TMessagesProj/src/main/kotlin/app/exteraless/chats/ChatsConfig.kt").read_text()
    assert '"OEChatsInlineMathHighlights", ConfigItem.configTypeBool, false' in config
