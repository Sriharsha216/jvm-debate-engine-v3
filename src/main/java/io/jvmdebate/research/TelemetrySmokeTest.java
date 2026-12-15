package io.jvmdebate.research;

import io.jvmdebate.telemetry.*;
import io.jvmdebate.export.CsvMetricsWriter;
import java.nio.file.Path;
import java.util.UUID;

public final class TelemetrySmokeTest {

    public static void main(String[] args)
            throws Exception {

        String id = UUID.randomUUID().toString();

        Path recording = Path.of(
            "recordings",
            "smoke-" + id + ".jfr"
        );

        System.out.println(
            "SYNTHETIC TELEMETRY TEST - NOT LIVE INFERENCE"
        );

        try (var recorder =
                 new ResearchJfrRecorder(recording)) {

            for (int i = 0; i < 5; i++) {

                var event = new InferenceCallEvent();

                event.runId = id;
                event.role = "TEST";
                event.status = "SUCCESS";
                event.inputTokens = 10;
                event.outputTokens = 20;

                event.begin();
                Thread.sleep(20 + i * 10);
                event.end();
                event.commit();
            }

            var policy = new PolicyDecisionEvent();

            policy.runId = id;
            policy.role = "TEST";
            policy.execute = false;
            policy.reason = "SYNTHETIC_TEST";
            policy.commit();
        }

        var metrics = new JfrMetricsExtractor()
            .extract(recording);

        if (metrics.inferenceCalls() != 5
                || metrics.successfulCalls() != 5
                || metrics.skippedDecisions() != 1
                || !Double.isFinite(metrics.p95Ms())) {

            throw new AssertionError(
                "Unexpected telemetry metrics"
            );
        }

        var csv = new CsvMetricsWriter(
            Path.of("results", "smoke-" + id + ".csv"),
            "run_id",
            "data_type",
            "calls",
            "p50_ms",
            "p95_ms",
            "p99_ms",
            "gc_collections",
            "gc_pause_ms"
        );

        csv.append(
            id,
            "SYNTHETIC_TEST",
            metrics.inferenceCalls(),
            metrics.p50Ms(),
            metrics.p95Ms(),
            metrics.p99Ms(),
            metrics.gcCollections(),
            metrics.gcPauseMs()
        );

        System.out.println(metrics);
        System.out.println("JFR FILE: " + recording);
        System.out.println("CSV EXPORT: SUCCESS");
        System.out.println("ALL TELEMETRY TESTS PASSED");
    }
}