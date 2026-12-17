package io.jvmdebate.agents;

import io.jvmdebate.LlamaClient;
import io.jvmdebate.telemetry.MemoryGuardrail;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import io.jvmdebate.prediction.VarianceAwarePredictor;
import io.jvmdebate.policy.ResourceAdaptiveController;
import io.jvmdebate.policy.QualityGainEstimator;

import io.jvmdebate.benchmark.BenchmarkStrategy;

public final class MultiPersonaDebateEngine {

    private final BenchmarkStrategy strategy;

    public MultiPersonaDebateEngine() {
        this(BenchmarkStrategy.ADAPTIVE_DEBATE);
    }

    public MultiPersonaDebateEngine(
        BenchmarkStrategy strategy
    ) {
        this.strategy =
            java.util.Objects.requireNonNull(strategy);
    }


    private String researchRunId;
    private final VarianceAwarePredictor predictor =
        new VarianceAwarePredictor();

    private final ResourceAdaptiveController controller =
        new ResourceAdaptiveController(predictor);

    private final QualityGainEstimator qualityEstimator =
        new QualityGainEstimator();

    private static final int TOKEN_BUDGET = 1024;

    private void checkOptionalAgent(
        AgentPersona role,
        String question,
        String candidate,
        List<AgentResult> agents,
        long start,
        long deadline
    ) {

        if (agents.stream().anyMatch(a -> a.outputTokens() < 0)) {
            throw new IllegalStateException(
                "TOKEN_METRICS_UNAVAILABLE"
            );
        }

        int usedTokens = agents.stream()
            .mapToInt(AgentResult::outputTokens)
            .sum();

        if (strategy == BenchmarkStrategy.SINGLE_AGENT) {
            throw new IllegalStateException(
                "SINGLE_AGENT_COMPLETE"
            );
        }

        if (strategy == BenchmarkStrategy.FIXED_DEBATE) {
            return;
        }

        if (strategy == BenchmarkStrategy.STATIC_THRESHOLD) {

            if (remaining(start, deadline) < 25000) {
                throw new IllegalStateException(
                    "STATIC_TIME_LIMIT"
                );
            }

            return;
        }

        var decision = controller.decide(
            role,
            guard.sample(),
            remaining(start, deadline),
            deadline,
            TOKEN_BUDGET - usedTokens,
            TOKEN_BUDGET,
            qualityEstimator.estimate(
                role, question, candidate
            )
        );

        System.out.printf(
            "[POLICY] Role=%s | Execute=%s | "
            + "Predicted=%.2f ms | Utility=%.4f | "
            + "Reason=%s%n",
            role.name(),
            decision.execute(),
            decision.predictedLatencyMs(),
            decision.utility(),
            decision.reason()
        );

        var policyEvent =
            new io.jvmdebate.telemetry.PolicyDecisionEvent();

        policyEvent.runId = researchRunId;
        policyEvent.role = role.name();
        policyEvent.execute = decision.execute();
        policyEvent.reason = decision.reason();
        policyEvent.utility = decision.utility();
        policyEvent.predictedLatencyMs =
            decision.predictedLatencyMs();

        policyEvent.remainingMs =
            remaining(start, deadline);

        policyEvent.availableRamBytes =
            guard.sample().freeSystemBytes();

        policyEvent.contextSize =
            decision.contextSize();

        policyEvent.commit();

        if (!decision.execute()) {
            throw new IllegalStateException(
                decision.reason()
            );
        }
    }


    private final LlamaClient client =
        new LlamaClient();

    private final MemoryGuardrail guard =
        new MemoryGuardrail();

    public record AgentResult(
        String role,
        String answer,
        int inputTokens,
        int outputTokens,
        double latencyMs,
        String doneReason
    ) {}

    public record DebateResult(
        String question,
        String finalAnswer,
        String status,
        String stopReason,
        long elapsedMs,
        long deadlineMs,
        boolean deadlineMet,
        List<AgentResult> agents
    ) {}


    private static boolean requiresFinalFormat(String question) {
        return question.endsWith(
            "End your answer with FINAL: followed by one number."
        ) || question.endsWith(
            "End your answer with FINAL: followed by one option letter."
        );
    }


    private static boolean validCandidate(
        String question, String answer
    ) {
        if (answer == null || answer.isBlank()) {
            return false;
        }

        if (!requiresFinalFormat(question)) {
            return true;
        }

        String type = question.endsWith("one option letter.")
            ? "CHOICE" : "NUMERIC";

        return io.jvmdebate.evaluation.AnswerNormalizer
            .extract(answer, type).isPresent();
    }

    private long remaining(long start, long budget) {
        return budget - TimeUnit.NANOSECONDS.toMillis(
            System.nanoTime() - start
        );
    }

    private AgentResult execute(
        AgentPersona persona,
        String prompt,
        long start,
        long budget,
        int seed
    ) throws Exception {

        long timeLeft = remaining(start, budget);

        if (timeLeft <= 0) {
            throw new IllegalStateException(
                "DEADLINE_EXHAUSTED"
            );
        }

        var memory = guard.sample();

        int safeContext = memory.maximumContext();

        if (safeContext <= 0) {
            throw new IllegalStateException(
                "MEMORY_GUARD: Critical memory pressure."
            );
        }

        var event =
            new io.jvmdebate.telemetry.InferenceCallEvent();

        event.runId = researchRunId;
        event.role = persona.name();
        event.virtualThread =
            Thread.currentThread().isVirtual();

        event.inputTokens = -1;
        event.outputTokens = -1;
        event.status = "FAILED";

        LlamaClient.GenerationResult result;

        event.begin();

        try {
            result = client.generatePersona(
                persona,
                prompt,
                safeContext,
                timeLeft,
                seed
            );

            event.status = "SUCCESS";
            event.inputTokens = result.inputTokens();
            event.outputTokens = result.outputTokens();
            event.latencyMs = Math.round(result.latencyMs());

        } catch (java.net.http.HttpTimeoutException e) {
            event.status = "TIMEOUT";
            throw e;

        } finally {
            event.end();
            event.commit();
        }

        predictor.observe(persona, result.latencyMs());

        return new AgentResult(
            persona.name(),
            result.answer(),
            result.inputTokens(),
            result.outputTokens(),
            result.latencyMs(),
            result.doneReason()
        );
    }

    public synchronized DebateResult debate(
        String question,
        long deadlineMs,
        int seed
    ) {
        return debate(
            question, deadlineMs, seed,
            java.util.UUID.randomUUID().toString()
        );
    }

    public synchronized DebateResult debate(
        String question,
        long deadlineMs,
        int seed,
        String externalRunId
    ) {

        if (question == null || question.isBlank()
                || deadlineMs <= 0) {
            throw new IllegalArgumentException(
                "Invalid debate request."
            );
        }

        researchRunId = java.util.Objects.requireNonNull(externalRunId);
        long start = System.nanoTime();

        List<AgentResult> agents = new ArrayList<>();

        String finalAnswer = "";
        String status = "NO_ANSWER";
        String reason = "NOT_STARTED";

        try {

            if (guard.sample().maximumContext() == 0) {
                throw new IllegalStateException(
                    "MEMORY_GUARD: Critical memory pressure."
                );
            }

            AgentResult proposer = execute(
                AgentPersona.PROPOSER,
                question,
                start,
                deadlineMs,
                seed
            );

            agents.add(proposer);

            if (proposer.answer().isBlank()) {
                throw new IllegalStateException(
                    "EMPTY_PROPOSER_RESPONSE"
                );
            }

            finalAnswer = proposer.answer();

            status = "PARTIAL";

            if (strategy == BenchmarkStrategy.SINGLE_AGENT) {
                long elapsed = TimeUnit.NANOSECONDS.toMillis(
                    System.nanoTime() - start
                );

                return new DebateResult(
                    question,
                    finalAnswer,
                    "COMPLETED",
                    "SINGLE_AGENT_COMPLETE",
                    elapsed,
                    deadlineMs,
                    elapsed <= deadlineMs,
                    List.copyOf(agents)
                );
            }


            String criticPrompt =
                "Question:\n" + question
                + "\n\nProposed answer:\n"
                + proposer.answer();

            checkOptionalAgent(
                AgentPersona.CRITIC,
                question, finalAnswer,
                agents, start, deadlineMs
            );

            AgentResult critic = execute(
                AgentPersona.CRITIC,
                criticPrompt,
                start,
                deadlineMs,
                seed + 1
            );


            agents.add(critic);

            // Recover a usable candidate without another inference.
            if (requiresFinalFormat(question)
                    && !validCandidate(question, finalAnswer)
                    && validCandidate(question, critic.answer())
                    && "stop".equalsIgnoreCase(critic.doneReason())) {

                finalAnswer = critic.answer();

                System.out.println(
                    "[RECOVERY] Using valid critic candidate"
                );
            }


            String synthesisPrompt =
                "Question:\n" + question
                + "\n\nProposal:\n" + proposer.answer()
                + "\n\nCritical feedback:\n"
                + critic.answer()
                + (requiresFinalFormat(question)
                    ? "\n\nFollow the original question's FINAL format."
                      + "\nPreserve the proposal if no supported correction exists."
                    : "");

            checkOptionalAgent(
                AgentPersona.SYNTHESIZER,
                question, finalAnswer,
                agents, start, deadlineMs
            );

            AgentResult synthesis = execute(
                AgentPersona.SYNTHESIZER,
                synthesisPrompt,
                start,
                deadlineMs,
                seed + 2
            );

            agents.add(synthesis);

            if (synthesis.answer().isBlank()) {
                throw new IllegalStateException(
                    "EMPTY_SYNTHESIS_RESPONSE"
                );
            }

            boolean synthesisUsable =
                validCandidate(question, synthesis.answer())
                && !"length".equalsIgnoreCase(synthesis.doneReason());

            if (!synthesisUsable
                    && validCandidate(question, finalAnswer)) {

                status = "COMPLETED";
                reason = finalAnswer.equals(proposer.answer())
                    ? "FORMAT_FALLBACK_TO_PROPOSER"
                    : "FORMAT_FALLBACK_TO_CRITIC";

            } else {
                finalAnswer = synthesis.answer();
                status = "COMPLETED";
                reason = "ALL_PERSONAS_EXECUTED";
            }

        } catch (InterruptedException e) {

            Thread.currentThread().interrupt();
            reason = "INTERRUPTED";

        } catch (Exception e) {

            reason = e.getClass().getSimpleName()
                + ": " + e.getMessage();
        }

        long elapsed = TimeUnit.NANOSECONDS.toMillis(
            System.nanoTime() - start
        );

        return new DebateResult(
            question,
            finalAnswer,
            status,
            reason,
            elapsed,
            deadlineMs,
            elapsed <= deadlineMs,
            List.copyOf(agents)
        );
    }

    
    public synchronized java.util.Map<
        String, VarianceAwarePredictor.SavedStatistics
    > exportPredictorState() {

        return predictor.exportState();
    }

    public synchronized void restorePredictorState(
        java.util.Map<
            String,
            VarianceAwarePredictor.SavedStatistics
        > state
    ) {

        predictor.restoreState(state);
    }
public static void main(String[] args) {

        var engine = new MultiPersonaDebateEngine();

        String question = args.length > 0
            ? String.join(" ", args)
            : "Does using virtual threads always "
              + "improve Java application performance?";

        var result = engine.debate(
            question,
            120_000,
            42
        );

        System.out.println(
            "\n=== V3.0 DEBATE RESULT ==="
        );

        System.out.println(
            new com.google.gson.GsonBuilder()
                .setPrettyPrinting()
                .create()
                .toJson(result)
        );
    }
}