package org.ipan.nrgyrent.telegram.utils;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class ParseUtilsTest {
    private final ParseUtils parseUtils = new ParseUtils();

    @ParameterizedTest
    @CsvSource({
            "'0', 0",
            "'1', 1000000",
            "' 10.5 ', 10500000",
            "'10,5', 10500000",
            "'0.1234', 123000",
            "'0.1236', 124000",
            "'.5', 500000",
            "'1000000', 1000000000000"
    })
    void parsesValidTrxAmounts(String input, long expectedSun) {
        assertEquals(expectedSun, parseUtils.parseTrxStrToSunLong(input));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "   ",
            "-1",
            "-0.01",
            "+1",
            "abc",
            "10 USDT",
            "1.2.3",
            "1.",
            ".",
            "1e5",
            "1e10000000",
            "9223372036855",
            "99999999999999999999",
            "123456789012345678901234567890123"
    })
    void rejectsInvalidNegativeOverflowAndScientificNotation(String input) {
        assertThrows(IllegalArgumentException.class, () -> parseUtils.parseTrxStrToSunLong(input));
    }

    @Test
    void escapeMarkdownHandlesNullSafely() {
        assertEquals("", ParseUtils.escapeMarkdown(null));
        assertEquals("", ParseUtils.escapeMarkdown2(null));
        assertEquals("a\\_b\\*c", ParseUtils.escapeMarkdown("a_b*c"));
    }
}
