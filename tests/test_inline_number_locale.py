"""Run actual inline arithmetic against localized decimal input and output."""
from pathlib import Path
import shutil
import subprocess

import pytest

JAVA = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/app/exteraless/math'


def test_inline_reuses_locale_numbers_without_calculating_only_the_suffix(tmp_path):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    source = r'''
import app.exteraless.math.InlineOptions;
import app.exteraless.math.MathExpression;

public class InlineNumberLocaleProbe {
    static void expect(String expression, char separator, String wanted) {
        InlineOptions options = new InlineOptions();
        options.decimalSeparator = separator;
        options.units = true;
        MathExpression.Suggestion suggestion = MathExpression.suggestionAt(expression, expression.length(), options);
        String actual = suggestion == null ? null : suggestion.value.replace('\u00a0', ' ');
        if (!java.util.Objects.equals(wanted, actual)) {
            throw new AssertionError(expression + ": expected " + wanted + "; got " + actual);
        }
    }

    static void expectBoth(String expression, char separator, String wanted) {
        expect(expression, separator, wanted);
        MathExpression.Suggestion simple = MathExpression.suggestionAt(expression, expression.length(), separator);
        String actual = simple == null ? null : simple.value;
        if (!java.util.Objects.equals(wanted, actual)) {
            throw new AssertionError("plain overload " + expression + ": expected " + wanted + "; got " + actual);
        }
    }

    public static void main(String[] args) {
        char arabic = java.text.DecimalFormatSymbols.getInstance(java.util.Locale.forLanguageTag("ar-EG")).getDecimalSeparator();
        char persian = java.text.DecimalFormatSymbols.getInstance(java.util.Locale.forLanguageTag("fa-IR")).getDecimalSeparator();
        char english = java.text.DecimalFormatSymbols.getInstance(java.util.Locale.US).getDecimalSeparator();
        char russian = java.text.DecimalFormatSymbols.getInstance(java.util.Locale.forLanguageTag("ru-RU")).getDecimalSeparator();
        // Existing formatter emits this separator, so pasted/chained results must not lose their integer prefix.
        expect("7 / 2 =", arabic, "3٫5");
        expect("1٫5 + 2 =", arabic, "3٫5");
        expect("١٫٥ + ٢ =", arabic, "3٫5");
        expect("۱٫۵ + ۲ =", persian, "3٫5");
        expect("١٢ + ٣ =", arabic, "15");
        expect("٫5 + 2 =", arabic, "2٫5");
        expect("٠٫٥ + ٢ =", arabic, "2٫5");
        expect("٠,١٢٥ + ١ =", ',', "1,125");
        expect("1٫5 + 0.5 =", arabic, "2");
        expect("5٫5 m to cm =", arabic, "550 cm");
        expect("1٫2٫3 + 4 =", arabic, null);
        // Grouped/invalid numbers must not be interpreted as smaller suffixes.
        expect("1٬234 + 5 =", arabic, null);
        expect("١٬٢٣٤ + ٥ =", arabic, null);
        // A space or tab after a malformed separator must never turn its suffix into a new number.
        expectBoth("1٫ 5 + 2 =", arabic, null);
        expectBoth("1٬ 234 + 5 =", arabic, null);
        expectBoth("١٫ ٥ + ٢ =", arabic, null);
        expectBoth("۱٬\t۲۳۴ + ۵ =", persian, null);
        expectBoth("1٬234 + 5*2 =", arabic, null);
        expectBoth("note 1٫ 5 + 2 =", arabic, null);
        expectBoth("1٫\u202f5 + 2 =", arabic, null);
        expectBoth("1٬\u2009234 + 5 =", arabic, null);
        expectBoth("1٫\u200f5 + 2 =", arabic, null);
        expectBoth("1٫\u061c5 + 2 =", arabic, null);
        expectBoth("1٫\u2067 5 + 2 =", arabic, null);
        expectBoth("1٫\n5 + 2 =", arabic, "7");
        // Fallback after ordinary prose remains useful, including a legitimate leading decimal mark.
        expectBoth("note ٫5 + 2 =", arabic, "2٫5");
        expectBoth("note 1٫5 + 2 =", arabic, "3٫5");
        expectBoth("пример 0,5 + 2 =", russian, "2,5");
        expectBoth("note 0.5 + 2 =", english, "2.5");
        expect("1,234 + 5 =", '.', null);
        expect("١,٢٣٤ + ٥ =", ',', null);
        // Existing ASCII and comma-decimal syntax, operation precedence, and date guard.
        expect("0.5 + 2 =", english, "2.5");
        expect("0,5 + 2 =", russian, "2,5");
        expect("1.5 + 2 =", arabic, "3.5");
        expect("2 + 3*4 =", '.', "14");
        expect("max(12, 40, 7) =", '.', "40");
        expect("max(12; 40; 7) =", ',', "40");
        expect("01.02.2026 =", '.', null);
        expect("5 kg + 3 km =", '.', null);

        MathExpression.Suggestion simple = MathExpression.suggestionAt("1٫5 + 2 =", "1٫5 + 2 =".length(), arabic);
        if (simple == null || !"3٫5".equals(simple.value)) throw new AssertionError("plain arithmetic overload disagrees");

        String existing = "1 + 2 = ٫5";
        InlineOptions options = new InlineOptions();
        options.decimalSeparator = arabic;
        if (MathExpression.suggestionAt(existing, existing.indexOf('=') + 1, options) != null
                || MathExpression.suggestionAt(existing, existing.indexOf('=') + 1, arabic) != null) {
            throw new AssertionError("already-written localized fractional result replaced with suggestion");
        }
        String middle = "1٫ 5 + 2 = remaining text";
        int caret = middle.indexOf('=') + 1;
        if (MathExpression.suggestionAt(middle, caret, options) != null
                || MathExpression.suggestionAt(middle, caret, arabic) != null) {
            throw new AssertionError("malformed numeric suffix suggested at the active caret");
        }
    }
}'''
    probe = tmp_path / 'InlineNumberLocaleProbe.java'
    probe.write_text(source, encoding='utf-8')
    classes = [JAVA / (name + '.java') for name in (
        'MathExpression', 'InlineOptions', 'InlineUnits', 'InlineCurrencies', 'InlineTime',
    )]
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', str(tmp_path), *map(str, classes), str(probe)],
                   check=True, timeout=30)
    subprocess.run(['java', '-cp', str(tmp_path), 'InlineNumberLocaleProbe'], check=True, timeout=30)
