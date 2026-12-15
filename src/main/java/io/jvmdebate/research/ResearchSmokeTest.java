package io.jvmdebate.research;

import io.jvmdebate.agents.AgentPersona;
import io.jvmdebate.concurrent.*;
import io.jvmdebate.policy.*;
import io.jvmdebate.prediction.VarianceAwarePredictor;
import io.jvmdebate.telemetry.MemoryGuardrail;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

public final class ResearchSmokeTest {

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

        System.out.println(
            "=== V3 RESEARCH SMOKE TEST ==="
        );

        var predictor = new VarianceAwarePredictor();

        double before = predictor.predict(
            AgentPersona.CRITIC
        ).expectedLatencyMs();

        predictor.observe(
            AgentPersona.CRITIC, 30000
        );

        check(
            predictor.predict(AgentPersona.CRITIC)
                .expectedLatencyMs() > before,
            "EWMA responds to latency increase"
        );

        check(
            !predictor.canExecute(
                AgentPersona.CRITIC, 1000, 2000
            ),
            "Insufficient deadline rejected"
        );

        var utility = new UtilityFunction();

        var score = utility.calculate(
            0.4, 10000, 60000,
            256, 1024,
            3L * 1024 * 1024 * 1024,
            8L * 1024 * 1024 * 1024
        );

        check(
            score.utility() > 0,
            "Positive utility calculation"
        );

        check(
            utility.calculate(
                0.0, 10000, 60000,
                256, 1024, 1, 8
            ).utility() < 0,
            "Negative utility calculation"
        );

        var controller =
            new ResourceAdaptiveController(predictor);

        long gib = 1024L * 1024 * 1024;

        var critical = new MemoryGuardrail.Snapshot(
            0, 8 * gib, gib / 2,
            0, gib, 0,
            MemoryGuardrail.State.CRITICAL,
            0, false
        );

        check(
            controller.decide(
                AgentPersona.CRITIC, critical,
                60000, 60000, 1024, 1024, 0.4
            ).reason().equals("CRITICAL_MEMORY"),
            "Critical memory blocks inference"
        );

        for (ExecutionBackend backend :
                ExecutionBackend.values()) {

            var admission =
                new InferenceAdmissionController(1);

            AtomicInteger active = new AtomicInteger();
            AtomicInteger peak = new AtomicInteger();

            try (var executor =
                     backend.createExecutor(4)) {

                List<Future<Boolean>> results =
                    new ArrayList<>();

                for (int i = 0; i < 8; i++) {

                    results.add(executor.submit(() ->
                        admission.execute(() -> {

                            int current =
                                active.incrementAndGet();

                            peak.accumulateAndGet(
                                current, Math::max
                            );

                            try {
                                Thread.sleep(20);

                                return Thread.currentThread()
                                    .isVirtual();
                            } finally {
                                active.decrementAndGet();
                            }

                        }, 5000)
                    ));
                }

                for (var result : results) {
                    check(
                        result.get() ==
                            (backend == ExecutionBackend.VIRTUAL),
                        backend + " correct thread type"
                    );
                }
            }

            check(
                peak.get() == 1,
                backend + " bounded concurrency"
            );

            check(
                admission.availablePermits() == 1,
                backend + " permit recovery"
            );
        }

        var memory = new MemoryGuardrail().sample();

        System.out.println(
            "Actual host memory state: " + memory.state()
        );

        System.out.println(
            "ALL SMOKE TESTS PASSED"
        );
    }
}