package io.jvmdebate.research;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

import io.jvmdebate.agents.AgentPersona;
import io.jvmdebate.prediction.VarianceAwarePredictor;
import io.jvmdebate.telemetry.MemoryGuardrail;
import io.jvmdebate.telemetry.JfrMetricsExtractor;
import io.jvmdebate.policy.UtilityFunction;
import io.jvmdebate.concurrent.*;
import io.jvmdebate.benchmark.*;
import io.jvmdebate.evaluation.AnswerEvaluator;

import java.nio.file.Path;
import java.util.List;
import com.google.gson.JsonObject;

class ResearchValidationTest {

    @TempDir
    Path temporary;

    @Test
    void criticalMemoryProtection() {

        long gib = 1024L * 1024 * 1024;

        assertEquals(
            MemoryGuardrail.State.CRITICAL,
            MemoryGuardrail.classify(gib / 2, 0.2)
        );
    }

    @Test
    void constrainedMemoryProtection() {

        long gib = 1024L * 1024 * 1024;

        assertEquals(
            MemoryGuardrail.State.CONSTRAINED,
            MemoryGuardrail.classify(
                gib + gib / 2, 0.2
            )
        );
    }

    @Test
    void ewmaMathematicalAccuracy() {

        var predictor =
            new VarianceAwarePredictor(0.3, 2.0);

        predictor.observe(
            AgentPersona.CRITIC, 30000
        );

        var result = predictor.predict(
            AgentPersona.CRITIC
        );

        assertEquals(
            19500,
            result.expectedLatencyMs(),
            0.001
        );

        assertEquals(
            Math.sqrt(64750000),
            result.standardDeviationMs(),
            0.001
        );
    }

    @Test
    void independentPersonaStatistics() {

        var predictor =
            new VarianceAwarePredictor();

        predictor.observe(
            AgentPersona.CRITIC, 30000
        );

        assertEquals(
            15000,
            predictor.predict(
                AgentPersona.PROPOSER
            ).expectedLatencyMs(),
            0.001
        );
    }

    @Test
    void insufficientDeadlineRejected() {

        var predictor =
            new VarianceAwarePredictor();

        assertFalse(
            predictor.canExecute(
                AgentPersona.CRITIC,
                1000,
                2000
            )
        );
    }

    @Test
    void utilityCalculation() {

        var score = new UtilityFunction()
            .calculate(
                0.4,
                10000,
                60000,
                256,
                1024,
                3,
                8
            );

        assertEquals(
            0.2375,
            score.utility(),
            0.000001
        );
    }

    @Test
    void numericAnswerEvaluation() {

        var question = new BenchmarkQuestion(
            "test-1",
            "UNIT_TEST",
            "What is 12 times 8?",
            "96",
            "NUMERIC"
        );

        var evaluator = new AnswerEvaluator();

        assertTrue(
            evaluator.evaluate(
                question, "FINAL: 96.0"
            ).correct()
        );

        assertFalse(
            evaluator.evaluate(
                question, "FINAL: 95"
            ).correct()
        );

        assertFalse(
            evaluator.evaluate(
                question, "No answer"
            ).valid()
        );
    }

    @Test
    void percentileCalculation() {

        var values = List.of(
            10.0, 20.0, 30.0, 40.0, 50.0
        );

        assertEquals(
            30.0,
            JfrMetricsExtractor.percentile(
                values, 0.50
            ),
            0.001
        );

        assertEquals(
            50.0,
            JfrMetricsExtractor.percentile(
                values, 0.95
            ),
            0.001
        );
    }

    @Test
    void virtualThreadAndPermitRecovery()
            throws Exception {

        var admission =
            new InferenceAdmissionController(1);

        try (var executor =
                 ExecutionBackend.VIRTUAL
                     .createExecutor(2)) {

            var result = executor.submit(() ->
                admission.execute(
                    () -> Thread.currentThread()
                        .isVirtual(),
                    5000
                )
            );

            assertTrue(result.get());
        }

        assertEquals(
            1,
            admission.availablePermits()
        );
    }

    @Test
    void checkpointRecoveryAndDuplicates()
            throws Exception {

        var manager =
            new CheckpointManager(temporary);

        var key =
            new CheckpointManager.RunKey(
                "test-1",
                "ADAPTIVE_DEBATE",
                1
            );

        assertFalse(manager.completed(key));

        var data = new JsonObject();

        data.addProperty(
            "dataType", "UNIT_TEST"
        );

        manager.save(key, data);

        var reopened =
            new CheckpointManager(temporary);

        assertTrue(reopened.completed(key));

        assertThrows(
            IllegalStateException.class,
            () -> reopened.save(key, data)
        );
    }
}