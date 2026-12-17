package io.jvmdebate;

import org.junit.jupiter.api.Test;
import io.jvmdebate.evaluation.AnswerNormalizer;
import static org.junit.jupiter.api.Assertions.*;

class AnswerNormalizerTest {

    @Test
    void currencyNormalization() {
        assertEquals("50",
            AnswerNormalizer.extract(
                "FINAL: $50", "NUMERIC"
            ).orElseThrow());
    }

    @Test
    void commaNormalization() {
        assertEquals("1200",
            AnswerNormalizer.extract(
                "FINAL: 1,200", "NUMERIC"
            ).orElseThrow());
    }

    @Test
    void decimalNormalization() {
        assertEquals("12.5",
            AnswerNormalizer.extract(
                "FINAL: 12.500", "NUMERIC"
            ).orElseThrow());
    }

    @Test
    void choiceNormalization() {
        assertEquals("B",
            AnswerNormalizer.extract(
                "FINAL: b", "CHOICE"
            ).orElseThrow());
    }

    @Test
    void rejectIncompleteAnswer() {
        assertTrue(AnswerNormalizer.extract(
            "The answer is probably", "NUMERIC"
        ).isEmpty());
    }

    @Test
    void rejectMultipleNumbers() {
        assertTrue(AnswerNormalizer.extract(
            "FINAL: 50 or 60", "NUMERIC"
        ).isEmpty());
    }

    @Test
    void rejectInvalidChoice() {
        assertTrue(AnswerNormalizer.extract(
            "FINAL: A or B", "CHOICE"
        ).isEmpty());
    }

    @Test
    void useLastFinalAnswer() {
        assertEquals("60",
            AnswerNormalizer.extract(
                "FINAL: 50\nFINAL: 60", "NUMERIC"
            ).orElseThrow());
    }

    @Test
    void rejectMalformedNumber() {
        assertTrue(AnswerNormalizer.extract(
            "FINAL: 1,2,3", "NUMERIC"
        ).isEmpty());
    }
}
