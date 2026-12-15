package io.jvmdebate.policy;

import io.jvmdebate.agents.AgentPersona;

public final class QualityGainEstimator {

    public double estimate(
        AgentPersona role,
        String question,
        String candidate
    ) {

        if (role == AgentPersona.PROPOSER) {
            return 1.0;
        }

        if (candidate == null || candidate.isBlank()) {
            return 0.0;
        }

        // Provisional heuristic, not measured accuracy.
        double gain = switch (role) {
            case PROPOSER -> 1.0;
            case CRITIC -> 0.25;
            case SYNTHESIZER -> 0.20;
        };

        if (question.length() > 250) {
            gain += 0.05;
        }

        if (candidate.length() < 40) {
            gain += 0.05;
        }

        return Math.min(gain, 1.0);
    }
}