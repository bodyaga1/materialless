"""Timezone conversion must never silently select or normalize an invalid local wall time."""
from pathlib import Path
import shutil
import subprocess

import pytest

JAVA = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/app/exteraless/math'


def test_inline_time_requires_a_unique_source_wall_time(tmp_path):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    source = r'''
import app.exteraless.math.InlineOptions;
import app.exteraless.math.MathExpression;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Objects;

public class InlineTimeDstProbe {
    static final ZonedDateTime SPRING = ZonedDateTime.parse("2026-03-08T12:00:00Z");
    static final ZonedDateTime FALL = ZonedDateTime.parse("2026-11-01T12:00:00Z");

    static void expect(ZonedDateTime clock, String localZone, String expression, String wanted) {
        InlineOptions options = new InlineOptions();
        options.localZone = ZoneId.of(localZone);
        options.now = clock;
        MathExpression.Suggestion suggestion = MathExpression.suggestionAt(expression, expression.length(), options);
        String actual = suggestion == null ? null : suggestion.value;
        if (!Objects.equals(wanted, actual)) {
            throw new AssertionError(clock + " " + expression + ": expected " + wanted + "; got " + actual);
        }
    }

    public static void main(String[] args) {
        // New York jumps from 01:59 to 03:00. Don't substitute 03:30 for a nonexistent 02:30.
        expect(SPRING, "UTC", "02:30 new york in utc =", null);
        expect(SPRING, "UTC", "02:30 по нью-йорку в utc =", null);
        expect(SPRING, "America/New_York", "02:30 in utc =", null);
        expect(SPRING, "UTC", "01:30 new york in utc =", "06:30");
        expect(SPRING, "UTC", "03:30 new york in utc =", "07:30");
        expect(SPRING.plusDays(1), "UTC", "02:30 new york in utc =", "06:30");

        // Explicit offsets are unique even at the same clock reading.
        expect(SPRING, "UTC", "02:30 utc-05:00 in utc =", "07:30");
        expect(SPRING, "UTC", "02:30 utc-04:00 in utc =", "06:30");

        // New York repeats 01:00–01:59. An unqualified 01:30 has two possible UTC instants.
        expect(FALL, "UTC", "01:30 new york in utc =", null);
        expect(FALL, "UTC", "1:30am new york in utc =", null);
        expect(FALL, "America/New_York", "01:30 in utc =", null);
        expect(FALL, "UTC", "00:30 new york in utc =", "04:30");
        expect(FALL, "UTC", "02:30 new york in utc =", "07:30");
        expect(FALL, "UTC", "01:30 utc-04:00 in utc =", "05:30");
        expect(FALL, "UTC", "01:30 utc-05:00 in utc =", "06:30");
        expect(FALL, "UTC", "1:30am utc-04:00 in utc =", "5:30 am");

        // The target may be in an overlap: conversion from a known UTC instant remains unique.
        expect(FALL, "UTC", "05:30 utc in new york =", "01:30");
        expect(FALL, "UTC", "06:30 utc in new york =", "01:30");
        expect(FALL, "UTC", "23:30 new york in utc =", "04:30 (+1)");
        expect(FALL, "UTC", "01:00 utc in new york =", "21:00 (-1)");
        expect(SPRING, "UTC", "now in new york =", "08:00");
        expect(SPRING, "UTC", "сейчас в нью-йорке =", "08:00");
        expect(SPRING, "UTC", "6pm =", "18:00");

        // Different transition dates in Europe.
        expect(ZonedDateTime.parse("2026-03-29T12:00:00Z"), "UTC", "02:30 berlin in utc =", null);
        expect(ZonedDateTime.parse("2026-10-25T12:00:00Z"), "UTC", "02:30 berlin in utc =", null);

        // Source-local date, not UTC date, determines the applicable rules before midnight.
        expect(ZonedDateTime.parse("2026-03-08T02:00:00Z"), "UTC", "02:30 new york in utc =", "07:30");

        // A zone with no DST transition remains unaffected.
        expect(SPRING, "UTC", "02:30 tokyo in utc =", "17:30 (-1)");
    }
}'''
    probe = tmp_path / 'InlineTimeDstProbe.java'
    probe.write_text(source, encoding='utf-8')
    classes = [JAVA / (name + '.java') for name in (
        'MathExpression', 'InlineOptions', 'InlineUnits', 'InlineCurrencies', 'InlineTime',
    )]
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', str(tmp_path), *map(str, classes), str(probe)],
                   check=True, timeout=30)
    subprocess.run(['java', '-cp', str(tmp_path), 'InlineTimeDstProbe'], check=True, timeout=30)
