package io.jvmdebate.policy;

public final class UtilityFunction {

    public record Score(
        double qualityGain,
        double latencyCost,
        double tokenCost,
        double memoryCost,
        double utility
    ) {}

    public Score calculate(
        double qualityGain,
        double predictedLatency,
        long deadline,
        int requestedTokens,
        int tokenBudget,
        long availableRam,
        long totalRam
    ) {
        if (deadline <= 0 || tokenBudget <= 0
                || totalRam <= 0
                || requestedTokens < 0
                || predictedLatency < 0
                || !Double.isFinite(predictedLatency)
                || !Double.isFinite(qualityGain)) {
            throw new IllegalArgumentException(
                "Invalid utility inputs"
            );
        }

        double latencyCost =
            predictedLatency / deadline;

        double tokenCost =
            (double) requestedTokens / tokenBudget;

        double memoryCost = 1.0 - Math.clamp(
            (double) availableRam / totalRam,
            0.0, 1.0
        );

        double utility =
            qualityGain
            - 0.30 * latencyCost
            - 0.20 * tokenCost
            - 0.10 * memoryCost;

        return new Score(
            qualityGain,
            latencyCost,
            tokenCost,
            memoryCost,
            utility
        );
    }
}