package io.jvmdebate.telemetry;

import jdk.jfr.consumer.*;
import java.nio.file.Path;
import java.util.*;

public final class JfrMetricsExtractor {

    public record Metrics(
        long totalEvents,
        long inferenceCalls,
        long successfulCalls,
        long policyDecisions,
        long skippedDecisions,
        double p50Ms,
        double p95Ms,
        double p99Ms,
        long gcCollections,
        double gcPauseMs,
        long threadParks,
        long virtualThreadPinnedEvents,
        long sampledAllocationWeightBytes
    ) {}

    public static double percentile(
        List<Double> values, double p
    ) {

        if (p <= 0 || p > 1 || !Double.isFinite(p)) {
            throw new IllegalArgumentException(
                "Invalid percentile"
            );
        }

        if (values.isEmpty()) {
            return Double.NaN;
        }

        var sorted = new ArrayList<>(values);
        Collections.sort(sorted);

        int index = (int) Math.ceil(
            p * sorted.size()
        ) - 1;

        return sorted.get(index);
    }

    public Metrics extract(Path path)
            throws Exception {

        long total = 0;
        long calls = 0;
        long successful = 0;
        long decisions = 0;
        long skipped = 0;
        long gc = 0;
        long parks = 0;
        long pinned = 0;
        long allocationWeight = 0;

        double gcPauseMs = 0;

        List<Double> latencies =
            new ArrayList<>();

        try (var file = new RecordingFile(path)) {

            while (file.hasMoreEvents()) {

                var event = file.readEvent();
                total++;

                switch (event.getEventType().getName()) {

                    case "io.jvmdebate.InferenceCall" -> {
                        calls++;

                        if ("SUCCESS".equals(
                                event.getString("status"))) {

                            successful++;

                            latencies.add(
                                event.getDuration()
                                    .toNanos() / 1_000_000.0
                            );
                        }
                    }

                    case "io.jvmdebate.PolicyDecision" -> {
                        decisions++;

                        if (!event.getBoolean("execute")) {
                            skipped++;
                        }
                    }

                    case "jdk.GarbageCollection" -> gc++;

                    case "jdk.GCPhasePause" ->
                        gcPauseMs += event.getDuration()
                            .toNanos() / 1_000_000.0;

                    case "jdk.ThreadPark" -> parks++;

                    case "jdk.VirtualThreadPinned" ->
                        pinned++;

                    case "jdk.ObjectAllocationSample" -> {
                        if (event.hasField("weight")) {
                            allocationWeight +=
                                event.getLong("weight");
                        }
                    }

                    default -> {}
                }
            }
        }

        return new Metrics(
            total, calls, successful,
            decisions, skipped,
            percentile(latencies, 0.50),
            percentile(latencies, 0.95),
            percentile(latencies, 0.99),
            gc, gcPauseMs, parks, pinned,
            allocationWeight
        );
    }
}