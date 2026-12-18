package com.chibichops.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TimeFormatterTest {

    @Test
    void formatsMinutesAndHours() {
        assertEquals("00:00", TimeFormatter.format(0));
        assertEquals("00:00", TimeFormatter.format(-500));
        assertEquals("01:05", TimeFormatter.format(65_999));
        assertEquals("59:59", TimeFormatter.format(3_599_000));
        assertEquals("1:00:00", TimeFormatter.format(3_600_000));
        assertEquals("12:03:04", TimeFormatter.format(43_384_000));
    }

    @Test
    void preciseFormatAddsHundredths() {
        assertEquals("00:00.00", TimeFormatter.formatPrecise(0));
        assertEquals("01:05.99", TimeFormatter.formatPrecise(65_999));
        assertEquals("1:00:00.05", TimeFormatter.formatPrecise(3_600_050));
        assertEquals("00:00.00", TimeFormatter.formatPrecise(-20));
    }

    @Test
    void timecodeAlwaysHasHoursAndHundredths() {
        assertEquals("00:00:00.00", TimeFormatter.formatTimecode(0));
        assertEquals("00:03:45.00", TimeFormatter.formatTimecode(225_000));
        assertEquals("01:02:03.45", TimeFormatter.formatTimecode(3_723_456));
        assertEquals("00:00:00.00", TimeFormatter.formatTimecode(-1));
    }
}
