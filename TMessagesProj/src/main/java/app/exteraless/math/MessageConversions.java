/*
 * Adapted from exteraGram's inline/highlight/Highlights.kt (13.5.0, 216aa7de).
 * Copyright @exteraGram, 2022-2026; GPL v3 or later and additional terms in
 * ADDITIONAL_TERMS.exteragram.md. https://github.com/exteraSquad/exteraGram
 */
package app.exteraless.math;

import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Detect foreign quantities in displayed text, without evaluating arbitrary expressions or obtaining rates. */
public final class MessageConversions {
    private static final String DASHES = "-–—−";
    private static final Pattern NUMBER = Pattern.compile("(?<![\\d.,])((?!0)[0-9]{1,3}(?:[ \\u00a0\\u202f.,][0-9]{3})+(?![0-9])|[0-9]+)(?:[.,]([0-9]{1,8})(?![0-9]))?");
    private static final Pattern CLOCK = Pattern.compile("([0-9]{1,2})(?:[:.]([0-9]{2}))?(?:[ \\u00a0\\u202f]?([ap](?:m|\\.m\\.)))?(?![\\d.:])", Pattern.CASE_INSENSITIVE);
    private static final Pattern OFFSET = Pattern.compile("(?:utc|gmt|msk|мск)[ \\u00a0\\u202f]*[+−-] ?[0-9]{1,2}(?::?[0-9]{2})?(?![0-9])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final int MAX_TEXT = 16384, MAX_HIGHLIGHTS = 60;
    private static final String[] IMPERIAL = {"in", "ft", "yd", "mi", "oz", "lb", "floz", "gal", "ft2", "mi2", "acre", "mph", "F"};
    private static final String[] METRIC = {"mm", "cm", "m", "km", "mg", "g", "kg", "t", "ml", "l", "m2", "km2", "ha", "kmh", "ms", "C", "K", "knot"};

    private MessageConversions() {}

    public static final class Highlight {
        public final int start, end;
        private final double value;
        private final String currency;
        private final InlineUnits.Unit unit;
        private final ZoneId zone;
        private final LocalTime time;
        private final Highlight from, to;

        private Highlight(int start, int end, double value, String currency, InlineUnits.Unit unit, ZoneId zone, LocalTime time, Highlight from, Highlight to) {
            this.start = start; this.end = end; this.value = value; this.currency = currency; this.unit = unit;
            this.zone = zone; this.time = time; this.from = from; this.to = to;
        }

        public boolean isCurrency() { return from != null ? from.isCurrency() : currency != null; }
        public boolean isTime() { return from != null ? from.isTime() : zone != null; }
    }

    private static Highlight amount(int start, int end, double value, String currency, InlineUnits.Unit unit) {
        return new Highlight(start, end, value, currency, unit, null, null, null, null);
    }

    private static Highlight time(int start, int end, LocalTime time, ZoneId zone) {
        return new Highlight(start, end, 0, null, null, zone, time, null, null);
    }

    private static Highlight range(Highlight from, Highlight to) {
        return new Highlight(from.start, to.end, 0, null, null, null, null, from, to);
    }

    public static List<Highlight> find(CharSequence text, InlineOptions options) {
        if (text == null || text.length() == 0 || text.length() > MAX_TEXT ||
                (!options.units && options.rates == null && options.localZone == null)) return Collections.emptyList();
        List<Highlight> result = new ArrayList<>();
        Matcher matcher = NUMBER.matcher(text);
        Highlight pending = null;
        int consumed = 0;
        while (matcher.find() && result.size() < MAX_HIGHLIGHTS) {
            final int start = matcher.start(), end = matcher.end();
            if (start < consumed || !boundaryBefore(text, start) &&
                    (options.rates == null || currencyBefore(text, start, consumed, options) == null)) continue;
            final double value = parseNumber(matcher);
            if (!Double.isFinite(value) || value >= 1e12) continue;
            Highlight found = readTime(text, start, options);
            if (found == null) found = readAmount(text, start, end, value, consumed, options);
            if (found == null) {
                pending = amount(start, end, value, null, null);
                continue;
            }
            if (!outsideToken(text, found.start, found.end)) {
                pending = null;
                continue;
            }
            // Shared unit: 100–200 USD. An explicit matching unit or zone: 60°F – 72°F.
            if (pending != null && pending.end <= found.start) {
                if (found.isTime()) {
                    Matcher firstClock = CLOCK.matcher(text).region(pending.start, found.start);
                    if (firstClock.lookingAt() && firstClock.group(2) != null) {
                        LocalTime first = parseClock(firstClock);
                        Highlight firstTime = first == null ? null : time(pending.start, firstClock.end(), first, found.zone);
                        if (firstTime != null && separator(text, firstTime, found)) found = range(firstTime, found);
                    }
                } else if (pending.value > 0 && pending.value < found.value && found.start == start && separator(text, pending, found)) {
                    found = range(amount(pending.start, pending.end, pending.value, found.currency, found.unit), found);
                }
            }
            if (found.from == null && !result.isEmpty()) {
                Highlight previous = result.get(result.size() - 1);
                if (previous.from == null && compatible(previous, found) && separator(text, previous, found)) {
                    result.remove(result.size() - 1);
                    found = range(previous, found);
                }
            }
            // A leading currency symbol covers a following plain upper endpoint: $100–200.
            if (found.isCurrency() && found.from == null && found.start < start) {
                int next = dashEnd(text, found.end);
                if (next >= 0) {
                    Matcher second = NUMBER.matcher(text).region(next, text.length());
                    if (second.lookingAt()) {
                        double last = parseNumber(second);
                        Highlight explicit = readAmount(text, next, second.end(), last, next, options);
                        int tokenStart = skipSpaces(text, second.end());
                        Token suffix = options.rates == null ? null : currencyAt(text, tokenStart, options);
                        if (explicit == null && suffix == null && last > found.value && last < 1e12 &&
                                boundaryAfter(text, second.end()) && outsideToken(text, found.start, second.end())) {
                            found = range(found, amount(next, second.end(), last, found.currency, null));
                        }
                    }
                }
            }
            if (outsideToken(text, found.start, found.end) &&
                    (found.from != null || found.start == 0 || "-−".indexOf(text.charAt(found.start - 1)) < 0 ||
                            found.isTime())) {
                result.add(found);
                consumed = found.end;
            }
            pending = null;
        }
        return result;
    }

    private static boolean compatible(Highlight a, Highlight b) {
        return a.zone != null ? a.zone.equals(b.zone) : a.currency != null ?
                a.currency.equals(b.currency) && a.value < b.value :
                a.unit != null && a.unit == b.unit && a.value < b.value;
    }

    private static boolean separator(CharSequence text, Highlight from, Highlight to) {
        if (dashEnd(text, from.end) == to.start) return true;
        String middle = text.subSequence(from.end, to.start).toString().trim().toLowerCase(Locale.ROOT);
        if (!middle.equals("to") && !middle.equals("до") && !middle.equals("and") && !middle.equals("и") && !middle.equals("і")) return false;
        int start = from.start - 1;
        if (start < 0 || !space(text.charAt(start))) return false;
        while (start > 0 && Character.isLetter(text.charAt(start - 1))) start--;
        String opener = text.subSequence(start, from.start).toString().trim().toLowerCase(Locale.ROOT);
        return (middle.equals("to") && opener.equals("from")) ||
                (middle.equals("до") && (opener.equals("от") || opener.equals("с") || opener.equals("со") || opener.equals("від") || opener.equals("з"))) ||
                (middle.equals("and") && opener.equals("between")) || (middle.equals("и") && opener.equals("между")) ||
                (middle.equals("і") && opener.equals("між"));
    }

    private static int dashEnd(CharSequence text, int from) {
        int at = skipSpaces(text, from);
        if (at >= text.length() || DASHES.indexOf(text.charAt(at)) < 0) return -1;
        at = skipSpaces(text, at + 1);
        return at < text.length() ? at : -1;
    }

    private static double parseNumber(Matcher matcher) {
        String integer = matcher.group(1).replaceAll("[^0-9]", "");
        if (integer.length() > 12) return Double.NaN;
        try {
            return Double.parseDouble(integer + (matcher.group(2) != null ? "." + matcher.group(2) : ""));
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    private static Highlight readAmount(CharSequence text, int start, int end, double value, int consumed, InlineOptions options) {
        int suffix = skipSpaces(text, end);
        int suffixEnd = wordEnd(text, suffix);
        String word = text.subSequence(suffix, suffixEnd).toString();
        // Upstream short multipliers apply to money, not ambiguous standalone metres.
        if (suffix == end && !word.isEmpty()) {
            double multiplier;
            switch (word.toLowerCase(Locale.ROOT)) {
                case "k": case "к": multiplier = 1e3; break;
                case "m": case "mln": case "млн": multiplier = 1e6; break;
                case "b": case "bn": case "млрд": multiplier = 1e9; break;
                default: multiplier = 0;
            }
            int next = skipSpaces(text, suffixEnd);
            if (multiplier != 0 && options.rates != null &&
                    (currencyAt(text, next, options) != null || currencyBefore(text, start, consumed, options) != null)) {
                value *= multiplier;
                end = suffixEnd;
                suffix = next;
                suffixEnd = wordEnd(text, suffix);
                word = text.subSequence(suffix, suffixEnd).toString();
            }
        }
        if (value >= 1e12) return null;
        if (options.rates != null && options.localCurrency != null && value > 0) {
            Token trailing = currencyAt(text, suffix, options);
            Token leading = currencyBefore(text, start, consumed, options);
            String currency = trailing == null ? null : trailing.code;
            int first = start, last = trailing == null ? end : trailing.end;
            if (leading != null && (trailing == null && boundaryAfter(text, end) || leading.code.equals(currency))) {
                currency = leading.code;
                first = leading.start;
            } else if (leading != null && trailing != null && !leading.code.equals(currency)) {
                return null;
            }
            if (currency != null && !currency.equals(options.localCurrency) &&
                    (!"XTR".equals(currency) || value > 5 && value == Math.floor(value)) && boundaryAfter(text, last)) {
                return amount(first, last, value, currency, null);
            }
        }
        if (!options.units || suffix >= text.length()) return null;
        InlineUnits.Unit unit = null;
        int last = suffixEnd;
        char c = text.charAt(suffix);
        if (c == '°') {
            int scale = skipSpaces(text, suffix + 1);
            if (scale < text.length()) { unit = InlineUnits.temperature(text.charAt(scale)); last = scale + 1; }
        } else if (Character.isLetter(c)) {
            if (suffixEnd < text.length() && (text.charAt(suffixEnd) == '/' || space(text.charAt(suffixEnd)))) {
                int next = suffixEnd + 1, nextEnd = wordEnd(text, next);
                if (nextEnd > next) {
                    unit = InlineUnits.compound(word, text.charAt(suffixEnd), text.subSequence(next, nextEnd).toString());
                    if (unit != null) last = nextEnd;
                }
            }
            if (unit == null && word.length() > 1) {
                unit = InlineUnits.word(word);
                if (unit != null && word.length() <= 3 && word.matches("[A-Z]+") && !system(unit, true)) unit = null;
            }
        } else {
            unit = InlineUnits.symbol(c); last = suffix + 1;
        }
        if (unit == null || !boundaryAfter(text, last) || !system(unit, !options.imperial)) return null;
        if (unit.kind == InlineUnits.Kind.TEMPERATURE && start > 0 && "-−".indexOf(text.charAt(start - 1)) >= 0) {
            if (start > 1 && Character.isLetterOrDigit(text.charAt(start - 2))) return null;
            start--; value = -value;
        } else if (value <= 0) return null;
        InlineUnits.Unit target = targetUnit(unit, value, options.imperial);
        return target != null && system(target, options.imperial) ? amount(start, last, value, null, unit) : null;
    }

    private static InlineUnits.Unit targetUnit(InlineUnits.Unit unit, double value, boolean imperial) {
        if (imperial && ("ms".equals(unit.code) || "knot".equals(unit.code))) return InlineUnits.word("mph");
        if (imperial && "K".equals(unit.code)) return InlineUnits.temperature('F');
        return InlineUnits.implicitTarget(unit, value, imperial);
    }

    private static boolean system(InlineUnits.Unit unit, boolean imperial) {
        for (String code : imperial ? IMPERIAL : METRIC) if (code.equals(unit.code)) return true;
        return false;
    }

    private static final class Token {
        final String code; final int start, end;
        Token(String code, int start, int end) { this.code = code; this.start = start; this.end = end; }
    }

    private static boolean supported(String code, InlineOptions options) {
        return code != null && options.rates.supports(code);
    }

    private static Token currencyAt(CharSequence text, int start, InlineOptions options) {
        if (start >= text.length()) return null;
        char symbol = text.charAt(start);
        String code = InlineCurrencies.symbol(symbol);
        int end = start + 1;
        if (code != null) {
            if (end < text.length() && text.charAt(end) == '\uFE0F') end++;
        } else if (Character.isLetter(symbol)) {
            end = wordEnd(text, start);
            String word = text.subSequence(start, end).toString();
            code = currencyWord(word, false);
            if (code == null && end < text.length() && space(text.charAt(end))) {
                int next = end + 1, nextEnd = wordEnd(text, next);
                String phrase = word + " " + text.subSequence(next, nextEnd);
                code = currencyWord(phrase, false);
                if (code != null) end = nextEnd;
            }
        }
        return supported(code, options) && boundaryAfter(text, end) ? new Token(code, start, end) : null;
    }

    private static String currencyWord(String word, boolean leading) {
        String code = InlineCurrencies.word(word);
        if (code == null) return null;
        boolean uppercase = word.matches("[A-Z]+");
        if (leading && !uppercase) return null;
        if (uppercase && (" ALL TOP CUP MAD SOS PEN BAM COP MOP ".contains(" " + word + " ") ||
                leading && (" AMD PHP TRY GEL ".contains(" " + word + " ")))) return null;
        if (!uppercase && ("GRAM".equals(code) || "GBP".equals(code) && word.equalsIgnoreCase("GBP") ||
                "AMD".equals(code) && word.equalsIgnoreCase("AMD") || "KGS".equals(code) && word.equalsIgnoreCase("KGS"))) return null;
        return code;
    }

    private static Token currencyBefore(CharSequence text, int start, int consumed, InlineOptions options) {
        int end = start;
        while (end > consumed && space(text.charAt(end - 1))) end--;
        if (end <= consumed) return null;
        int index = end - 1;
        if (text.charAt(index) == '\uFE0F' && index > consumed) index--;
        char symbol = text.charAt(index);
        String code = InlineCurrencies.symbol(symbol);
        int first = index;
        if (symbol == '$') {
            while (first > consumed && Character.isLetter(text.charAt(first - 1))) first--;
            String prefix = text.subSequence(first, index).toString();
            switch (prefix) {
                case "": case "US": code = "USD"; break;
                case "A": case "AU": code = "AUD"; break;
                case "C": case "CA": code = "CAD"; break;
                case "HK": code = "HKD"; break;
                case "NZ": code = "NZD"; break;
                case "S": code = "SGD"; break;
                case "R": code = "BRL"; break;
                case "MX": code = "MXN"; break;
                case "NT": code = "TWD"; break;
                default: return null;
            }
        } else if (code == null && Character.isLetter(symbol)) {
            while (first > consumed && Character.isLetter(text.charAt(first - 1))) first--;
            code = currencyWord(text.subSequence(first, end).toString(), true);
        }
        return supported(code, options) && boundaryBefore(text, first) ? new Token(code, first, end) : null;
    }

    private static Highlight readTime(CharSequence text, int start, InlineOptions options) {
        if (options.localZone == null) return null;
        Matcher clock = CLOCK.matcher(text).region(start, text.length());
        if (!clock.lookingAt() || clock.group(2) == null && clock.group(3) == null) return null;
        LocalTime time = parseClock(clock);
        if (time == null) return null;
        int index = skipSpaces(text, clock.end());
        boolean parenthesis = index < text.length() && text.charAt(index) == '(';
        if (parenthesis) index = skipSpaces(text, index + 1);
        int zoneStart = index;
        int end = -1;
        ZoneId zone = null;
        Matcher offset = OFFSET.matcher(text).region(zoneStart, text.length());
        if (offset.lookingAt()) {
            zone = InlineTime.highlightZone(offset.group());
            end = offset.end();
        } else {
            int wordEnd = wordEnd(text, zoneStart);
            String first = text.subSequence(zoneStart, wordEnd).toString();
            if (!first.isEmpty()) {
                // A named city needs an explicit marker ("по Москве", "New York time").
                if (first.equalsIgnoreCase("по")) {
                    int from = skipSpaces(text, wordEnd), to = from;
                    for (int i = 0; i < 3 && to < text.length(); i++) {
                        to = cityEnd(text, to);
                        ZoneId candidate = InlineTime.highlightZone(text.subSequence(from, to).toString());
                        if (candidate != null) { zone = candidate; end = to; }
                        int next = skipSpaces(text, to);
                        if (next == to) break;
                        to = next;
                    }
                } else {
                    if (first.length() <= 4 && first.toUpperCase(Locale.ROOT).equals(first) ||
                            first.equalsIgnoreCase("utc") || first.equalsIgnoreCase("gmt") || first.equalsIgnoreCase("msk") || first.equalsIgnoreCase("мск") ||
                            clock.group(3) != null && first.length() == 3) {
                        zone = InlineTime.highlightZone(first); end = wordEnd;
                    }
                    int to = zoneStart;
                    for (int i = 0; i < 3; i++) {
                        to = cityEnd(text, to);
                        int next = skipSpaces(text, to), nextEnd = wordEnd(text, next);
                        if (next == to || next >= text.length()) break;
                        if (text.subSequence(next, nextEnd).toString().equalsIgnoreCase("time")) {
                            ZoneId candidate = InlineTime.highlightZone(text.subSequence(zoneStart, to).toString());
                            if (candidate != null) { zone = candidate; end = nextEnd; }
                            break;
                        }
                        to = next;
                    }
                }
            }
        }
        if (zone == null || end < 0) return null;
        if (parenthesis) {
            int closing = skipSpaces(text, end);
            if (closing >= text.length() || text.charAt(closing) != ')') return null;
            end = closing + 1;
        }
        if (!boundaryAfter(text, end)) return null;
        Highlight found = time(start, end, time, zone);
        return convert(found, options, false) != null ? found : null;
    }

    private static LocalTime parseClock(Matcher clock) {
        int hour = Integer.parseInt(clock.group(1)), minute = clock.group(2) == null ? 0 : Integer.parseInt(clock.group(2));
        if (clock.group(3) != null) {
            if (hour < 1 || hour > 12) return null;
            hour = hour % 12 + (Character.toLowerCase(clock.group(3).charAt(0)) == 'p' ? 12 : 0);
        }
        return hour <= 23 && minute <= 59 ? LocalTime.of(hour, minute) : null;
    }

    /** Format using the same numeric engine as the input field, but never call a bot. */
    public static String convert(Highlight highlight, InlineOptions options, boolean twelveHour) {
        if (highlight.from != null) {
            String from = convert(highlight.from, options, twelveHour);
            String to = highlight.from.time != null && highlight.to.time != null && highlight.to.time.isBefore(highlight.from.time)
                    ? formatTime(highlight.to, options, twelveHour, 1)
                    : convert(highlight.to, options, twelveHour);
            return from == null || to == null ? null : from + " – " + to;
        }
        if (highlight.currency != null) {
            if (options.rates == null || options.localCurrency == null ||
                    highlight.currency.equals(options.localCurrency)) return null;
            Double rate = options.rates.rate(highlight.currency, options.localCurrency);
            String number = rate == null || rate <= 0 ? null : MathExpression.formatMoney(highlight.value * rate,
                    InlineCurrencies.fractionDigits(options.localCurrency), options.decimalSeparator, options.grouping);
            return number == null ? null : "≈ " + number + '\u00a0' + InlineCurrencies.label(options.localCurrency);
        }
        if (highlight.unit != null) {
            if (!options.units || !system(highlight.unit, !options.imperial)) return null;
            InlineUnits.Unit target = targetUnit(highlight.unit, highlight.value, options.imperial);
            if (target == null || !system(target, options.imperial)) return null;
            String value = MathExpression.formatMeasure(target.fromBase(highlight.unit.toBase(highlight.value)), options.decimalSeparator, options.grouping);
            return value == null ? null : "≈ " + value + '\u00a0' + target.label(options.cyrillicLabels);
        }
        return formatTime(highlight, options, twelveHour, 0);
    }

    private static String formatTime(Highlight highlight, InlineOptions options, boolean twelveHour, int sourceDayOffset) {
        if (options.localZone == null) return null;
        ZonedDateTime now = options.now == null ? ZonedDateTime.now(options.localZone) : options.now;
        ZonedDateTime from = ZonedDateTime.of(now.withZoneSameInstant(highlight.zone).toLocalDate().plusDays(sourceDayOffset), highlight.time, highlight.zone);
        ZonedDateTime to = from.withZoneSameInstant(options.localZone);
        if (from.getOffset().equals(to.getOffset())) return null;
        String local = twelveHour ? String.format(Locale.ROOT, "%d:%02d %s", (to.getHour() + 11) % 12 + 1, to.getMinute(), to.getHour() >= 12 ? "pm" : "am") :
                String.format(Locale.ROOT, "%02d:%02d", to.getHour(), to.getMinute());
        long day = to.toLocalDate().toEpochDay() - from.toLocalDate().toEpochDay() + sourceDayOffset;
        return day == 0 ? local : local + " (" + (day > 0 ? "+" : "") + day + ")";
    }

    private static int wordEnd(CharSequence text, int start) {
        int end = start;
        while (end < text.length() && (Character.isLetter(text.charAt(end)) || end > start && (Character.isDigit(text.charAt(end)) || text.charAt(end) == '²'))) end++;
        return end;
    }

    private static int cityEnd(CharSequence text, int start) {
        int end = start;
        while (end < text.length() && (Character.isLetter(text.charAt(end)) || text.charAt(end) == '-')) end++;
        return end;
    }

    private static boolean space(char c) { return c == ' ' || c == '\u00a0' || c == '\u202f'; }
    private static int skipSpaces(CharSequence text, int from) {
        while (from < text.length() && space(text.charAt(from))) from++;
        return from;
    }
    private static boolean boundaryBefore(CharSequence text, int at) {
        return at == 0 || !Character.isLetterOrDigit(text.charAt(at - 1)) && "@#_/:.".indexOf(text.charAt(at - 1)) < 0;
    }
    private static boolean boundaryAfter(CharSequence text, int at) {
        return at >= text.length() || !Character.isLetterOrDigit(text.charAt(at)) && "_/@%#".indexOf(text.charAt(at)) < 0;
    }

    /** Catch raw URL/path/identifier fragments even before Telegram linkification. */
    private static boolean outsideToken(CharSequence text, int start, int end) {
        if (!boundaryBefore(text, start) || !boundaryAfter(text, end)) return false;
        int a = start, b = end;
        while (a > 0 && !Character.isWhitespace(text.charAt(a - 1)) && !space(text.charAt(a - 1))) a--;
        while (b < text.length() && !Character.isWhitespace(text.charAt(b)) && !space(text.charAt(b))) b++;
        String context = text.subSequence(a, b).toString().toLowerCase(Locale.ROOT);
        return !context.contains("://") && !context.startsWith("www.") && !context.contains("@") && !context.contains("#") &&
                !context.contains("\\") && (b <= end || text.charAt(end) != '/');
    }
}
