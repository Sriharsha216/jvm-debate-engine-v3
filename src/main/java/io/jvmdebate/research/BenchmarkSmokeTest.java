package io.jvmdebate.research;

import io.jvmdebate.benchmark.*;
import io.jvmdebate.evaluation.AnswerEvaluator;
import java.nio.file.Path;

public final class BenchmarkSmokeTest {

    private static void check(
        boolean condition, String name
    ) {

        if (!condition) {
            throw new AssertionError(name);
        }

        System.out.println("[PASS] " + name);
    }

    public static void main(String[] args)
            throws Exception {

        var questions = new DatasetLoader().load(
            Path.of("datasets/development.json")
        );

        var evaluator = new AnswerEvaluator();

        check(
            questions.size() == 3,
            "Dataset loading"
        );

        check(
            evaluator.evaluate(
                questions.get(0), "FINAL: 96"
            ).correct(),
            "Numeric exact match"
        );

        check(
            evaluator.evaluate(
                questions.get(0), "FINAL: 96.0"
            ).correct(),
            "Numeric equivalent value"
        );

        check(
            !evaluator.evaluate(
                questions.get(0), "FINAL: 95"
            ).correct(),
            "Incorrect numeric answer rejected"
        );

        check(
            evaluator.evaluate(
                questions.get(1), "FINAL: B"
            ).correct(),
            "Multiple choice evaluation"
        );

        check(
            !evaluator.evaluate(
                questions.get(1), "FINAL: A"
            ).correct(),
            "Incorrect choice rejected"
        );

        check(
            !evaluator.evaluate(
                questions.get(0), "I do not know"
            ).valid(),
            "Malformed response rejected"
        );

        check(
            BenchmarkStrategy.values().length == 4,
            "Four benchmark strategies"
        );

        System.out.println(
            "ALL BENCHMARK SMOKE TESTS PASSED"
        );
    }
}