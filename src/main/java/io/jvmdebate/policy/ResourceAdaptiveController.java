package io.jvmdebate.policy;

import io.jvmdebate.agents.AgentPersona;
import io.jvmdebate.prediction.VarianceAwarePredictor;
import io.jvmdebate.telemetry.MemoryGuardrail;

public final class ResourceAdaptiveController {

    private final VarianceAwarePredictor predictor;
    private final UtilityFunction utility =
        new UtilityFunction();

    public ResourceAdaptiveController(
        VarianceAwarePredictor predictor
    ) {
        this.predictor = predictor;
    }

    public record Decision(
        boolean execute,
        String reason,
        double predictedLatencyMs,
        double utility,
        int contextSize
    ) {}

    public Decision decide(
        AgentPersona role,
        MemoryGuardrail.Snapshot memory,
        long remainingMs,
        long deadlineMs,
        int remainingTokens,
        int totalTokenBudget,
        double estimatedQualityGain
    ) {

        var prediction = predictor.predict(role);

        double latency =
            prediction.conservativeLatencyMs();

        if (memory.maximumContext() == 0) {
            return new Decision(
                false, "CRITICAL_MEMORY",
                latency, 0, 0
            );
        }

        if (!memory.optionalInferenceAllowed()
                && role != AgentPersona.PROPOSER) {
            return new Decision(
                false, "MEMORY_LIMIT",
                latency, 0,
                memory.maximumContext()
            );
        }

        if (remainingTokens < role.maxTokens()) {
            return new Decision(
                false, "TOKEN_LIMIT",
                latency, 0,
                memory.maximumContext()
            );
        }

        if (!predictor.canExecute(
                role, remainingMs, 2000)) {
            return new Decision(
                false, "PREDICTIVE_TIME_LIMIT",
                latency, 0,
                memory.maximumContext()
            );
        }

        var score = utility.calculate(
            estimatedQualityGain,
            latency,
            deadlineMs,
            role.maxTokens(),
            totalTokenBudget,
            memory.freeSystemBytes(),
            memory.totalSystemBytes()
        );

        boolean execute = score.utility() > 0;

        return new Decision(
            execute,
            execute ? "CONTINUE" : "LOW_UTILITY",
            latency,
            score.utility(),
            memory.maximumContext()
        );
    }
}