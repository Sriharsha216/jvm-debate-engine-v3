package io.jvmdebate.prediction;

import java.util.EnumMap;
import java.util.Map;
import io.jvmdebate.agents.AgentPersona;

public final class VarianceAwarePredictor {

    private final double alpha;
    private final double safetyMultiplier;

    private static final double INITIAL_MEAN = 15000;
    private static final double INITIAL_VARIANCE = 25000000;

    private final Map<AgentPersona, Statistics> statistics =
        new EnumMap<>(AgentPersona.class);

    private static final class Statistics {

        double mean = INITIAL_MEAN;
        double variance = INITIAL_VARIANCE;
        long samples = 0;
    }

    public record Prediction(
        String role,
        double expectedLatencyMs,
        double standardDeviationMs,
        double conservativeLatencyMs,
        long samples
    ) {}

    public VarianceAwarePredictor() {
        this(0.3, 2.0);
    }

    public VarianceAwarePredictor(
        double alpha,
        double safetyMultiplier
    ) {

        if (!Double.isFinite(alpha)
                || alpha <= 0 || alpha > 1
                || !Double.isFinite(safetyMultiplier)
                || safetyMultiplier < 0) {

            throw new IllegalArgumentException(
                "Invalid predictor parameters."
            );
        }

        this.alpha = alpha;
        this.safetyMultiplier = safetyMultiplier;

        for (AgentPersona role : AgentPersona.values()) {
            statistics.put(role, new Statistics());
        }
    }

    public synchronized void observe(
        AgentPersona role,
        double actualLatencyMs
    ) {

        if (role == null
                || !Double.isFinite(actualLatencyMs)
                || actualLatencyMs <= 0) {

            throw new IllegalArgumentException(
                "Invalid latency observation."
            );
        }

        Statistics s = statistics.get(role);

        double difference =
            actualLatencyMs - s.mean;

        s.variance = (1 - alpha) *
            (s.variance
            + alpha * difference * difference);

        s.mean += alpha * difference;

        s.samples++;
    }

    public synchronized Prediction predict(
        AgentPersona role
    ) {

        Statistics s = statistics.get(role);

        double deviation =
            Math.sqrt(Math.max(0, s.variance));

        double conservative =
            s.mean + safetyMultiplier * deviation;

        return new Prediction(
            role.name(),
            s.mean,
            deviation,
            conservative,
            s.samples
        );
    }

    public synchronized boolean canExecute(
        AgentPersona role,
        long remainingMs,
        long reserveMs
    ) {

        if (remainingMs <= 0 || reserveMs < 0) {
            return false;
        }

        return predict(role).conservativeLatencyMs()
            <= (double) remainingMs - reserveMs;
    }

    
    public record SavedStatistics(
        double mean,
        double variance,
        long samples
    ) {}

    public synchronized Map<String, SavedStatistics> exportState() {

        Map<String, SavedStatistics> state =
            new java.util.LinkedHashMap<>();

        for (var entry : statistics.entrySet()) {

            var s = entry.getValue();

            state.put(
                entry.getKey().name(),
                new SavedStatistics(
                    s.mean,
                    s.variance,
                    s.samples
                )
            );
        }

        return state;
    }

    public synchronized void restoreState(
        Map<String, SavedStatistics> state
    ) {

        for (AgentPersona role : AgentPersona.values()) {

            var saved = state.get(role.name());

            if (saved == null
                    || !Double.isFinite(saved.mean())
                    || !Double.isFinite(saved.variance())
                    || saved.mean() <= 0
                    || saved.variance() < 0
                    || saved.samples() < 0) {

                throw new IllegalArgumentException(
                    "Invalid predictor state"
                );
            }
        }

        for (AgentPersona role : AgentPersona.values()) {

            var saved = state.get(role.name());
            var current = statistics.get(role);

            current.mean = saved.mean();
            current.variance = saved.variance();
            current.samples = saved.samples();
        }
    }
public static void main(String[] args) {

        var predictor = new VarianceAwarePredictor();

        double[] testSamples = {
            12000, 15000, 11000, 26000,
            18000, 14000, 16000, 13000
        };

        System.out.println(
            "=== V3.0 VARIANCE-AWARE EWMA ==="
        );

        System.out.println(
            "SYNTHETIC UNIT CHECK - NOT LIVE BENCHMARK"
        );

        for (double latency : testSamples) {

            predictor.observe(
                AgentPersona.CRITIC,
                latency
            );

            var p = predictor.predict(
                AgentPersona.CRITIC
            );

            System.out.printf(
                "Samples=%d | Actual=%.2fs | "
                + "Mean=%.2fs | SD=%.2fs | "
                + "Safe Estimate=%.2fs%n",
                p.samples(),
                latency / 1000,
                p.expectedLatencyMs() / 1000,
                p.standardDeviationMs() / 1000,
                p.conservativeLatencyMs() / 1000
            );
        }

        System.out.println(
            "Critic within 30s budget: "
            + predictor.canExecute(
                AgentPersona.CRITIC, 30000, 2000
            )
        );

        System.out.println(
            "Critic within 5s budget: "
            + predictor.canExecute(
                AgentPersona.CRITIC, 5000, 2000
            )
        );
    }
}