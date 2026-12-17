package io.jvmdebate.evaluation;

import io.jvmdebate.benchmark.BenchmarkQuestion;
import java.math.BigDecimal;

public final class AnswerEvaluator {

    public record Evaluation(
        boolean correct,
        boolean valid,
        String extractedAnswer
    ) {}

    public Evaluation evaluate(
            BenchmarkQuestion question,
            String response) {

        var extracted = AnswerNormalizer.extract(
            response, question.answerType()
        );

        if (extracted.isEmpty()) {
            return new Evaluation(false, false, "");
        }

        String actual = extracted.get();
        String expected = question.expectedAnswer().trim();

        boolean correct;

        try {
            correct = switch (question.answerType()) {
                case "NUMERIC" ->
                    new BigDecimal(actual).compareTo(
                        new BigDecimal(expected.replace(",", ""))
                    ) == 0;

                case "CHOICE" ->
                    actual.equalsIgnoreCase(expected);

                default -> false;
            };
        } catch (NumberFormatException e) {
            correct = false;
        }

        return new Evaluation(correct, true, actual);
    }
}
