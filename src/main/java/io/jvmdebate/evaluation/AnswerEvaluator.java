package io.jvmdebate.evaluation;

import io.jvmdebate.benchmark.BenchmarkQuestion;
import java.math.BigDecimal;
import java.util.Locale;
import java.util.regex.Pattern;

public final class AnswerEvaluator {

    private static final Pattern FINAL =
        Pattern.compile(
            "(?im)^\\s*FINAL\\s*:\\s*([^\\r\\n]+)"
        );

    public record Evaluation(
        boolean correct,
        boolean valid,
        String extractedAnswer
    ) {}

    public Evaluation evaluate(
        BenchmarkQuestion question,
        String response
    ) {

        if (response == null || response.isBlank()) {
            return new Evaluation(false, false, "");
        }

        var matcher = FINAL.matcher(response);

        String extracted = null;

        while (matcher.find()) {
            extracted = matcher.group(1).trim();
        }

        if (extracted == null) {
            return new Evaluation(false, false, "");
        }

        return switch (question.answerType()) {

            case "NUMERIC" ->
                numeric(
                    extracted,
                    question.expectedAnswer()
                );

            case "CHOICE" ->
                choice(
                    extracted,
                    question.expectedAnswer()
                );

            default ->
                new Evaluation(false, false, extracted);
        };
    }

    private Evaluation numeric(
        String actual,
        String expected
    ) {

        try {
            if (!actual.matches(
                "[+-]?(?:\\d+|\\d{1,3}(?:,\\d{3})+)(?:\\.\\d+)?"
            )) {
                return new Evaluation(
                    false, false, actual
                );
            }

            var a = new BigDecimal(
                actual.replace(",", "")
            );

            var b = new BigDecimal(
                expected.replace(",", "").trim()
            );

            return new Evaluation(
                a.compareTo(b) == 0,
                true,
                actual
            );

        } catch (NumberFormatException e) {
            return new Evaluation(
                false, false, actual
            );
        }
    }

    private Evaluation choice(
        String actual,
        String expected
    ) {

        String normalized =
            actual.trim().toUpperCase(Locale.ROOT);

        boolean valid =
            normalized.matches("[A-Z]");

        return new Evaluation(
            valid && normalized.equalsIgnoreCase(
                expected.trim()
            ),
            valid,
            normalized
        );
    }
}