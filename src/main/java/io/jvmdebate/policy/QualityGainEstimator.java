package io.jvmdebate.policy;

import io.jvmdebate.agents.AgentPersona;
import io.jvmdebate.evaluation.AnswerNormalizer;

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

        boolean numeric = question.endsWith(
            "FINAL: followed by one number."
        );

        boolean choice = question.endsWith(
            "FINAL: followed by one option letter."
        );

        boolean benchmark = numeric || choice;

        boolean valid = !benchmark ||
            AnswerNormalizer.extract(
                candidate,
                numeric ? "NUMERIC" : "CHOICE"
            ).isPresent();

        double gain = switch (role) {
            case PROPOSER -> 1.0;
            case CRITIC -> 0.25;
            case SYNTHESIZER -> 0.20;
        };

        // Provisional format-recovery priority.
        if (benchmark && !valid) {
            gain += 0.30;
        }

        if (question.length() > 250) {
            gain += 0.05;
        }

        if (candidate.length() < 40) {
            gain += 0.05;
        }

        return Math.min(gain, 1.0);
    }
}
