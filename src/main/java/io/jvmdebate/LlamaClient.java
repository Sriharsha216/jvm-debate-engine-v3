package io.jvmdebate;

import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import com.google.gson.*;

public class LlamaClient implements AIProvider {

    private static final String MODEL = "llama3.2:1b";

    private static final String ENDPOINT =
        "http://127.0.0.1:11434/api/generate";

    private final HttpClient client = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .build();

    private final TokenAnalytics tokenAnalytics =
        new TokenAnalytics();

    private final InferenceTimePredictor generatorPredictor =
        new InferenceTimePredictor();

    private final InferenceTimePredictor reviewerPredictor =
        new InferenceTimePredictor();

    public InferenceTimePredictor.Summary
            getGeneratorPrediction() {

        return generatorPredictor.snapshot();
    }

    public InferenceTimePredictor.Summary
            getReviewerPrediction() {

        return reviewerPredictor.snapshot();
    }

    public TokenAnalytics.Summary getTokenSummary() {

        return tokenAnalytics.snapshot();
    }

    public void resetTokenAnalytics() {

        tokenAnalytics.reset();
    }

    public static final class ContextOverflowException
            extends IllegalArgumentException {

        private final ContextWindowGuard.Assessment assessment;

        public ContextOverflowException(
                ContextWindowGuard.Assessment assessment) {

            super(
                "Estimated context capacity exceeded by "
                + Math.max(0, -assessment.remainingTokens())
                + " tokens."
            );

            this.assessment = assessment;
        }

        public ContextWindowGuard.Assessment assessment() {

            return assessment;
        }
    }

    public record GenerationResult(
        String answer,
        int inputTokens,
        int outputTokens,
        double latencyMs,
        String doneReason
    ) {}

    @Override
    public String generate(String prompt) throws Exception {

        return generateDetailed(
            prompt, 256, 2048, null
        ).answer();
    }

    public String generate(
            String prompt,
            TokenBudgetManager.TokenBudget budget)
            throws Exception {

        return generateDetailed(
            prompt,
            budget.generatorTokens(),
            budget.contextTokens(),
            null
        ).answer();
    }

    public String generate(
            String prompt,
            TokenBudgetManager.TokenBudget budget,
            long timeoutMs) throws Exception {

        return generateDetailed(
            prompt,
            budget.generatorTokens(),
            budget.contextTokens(),
            null,
            timeoutMs
        ).answer();
    }

    public String generateStructured(
            String prompt,
            TokenBudgetManager.TokenBudget budget,
            long timeoutMs) throws Exception {

        return generateStructured(
            prompt,
            budget.reviewerTokens(),
            budget.contextTokens(),
            timeoutMs
        );
    }

    public String generateStructured(String prompt)
            throws Exception {

        return generateStructured(prompt, 384, 2048);
    }

    public String generateStructured(
            String prompt,
            TokenBudgetManager.TokenBudget budget)
            throws Exception {

        return generateStructured(
            prompt,
            budget.reviewerTokens(),
            budget.contextTokens()
        );
    }

    public String generateStructured(
            String prompt,
            int outputBudget,
            int contextBudget)
            throws Exception {

        return generateStructured(
            prompt,
            outputBudget,
            contextBudget,
            300_000
        );
    }

    public String generateStructured(
            String prompt,
            int outputBudget,
            int contextBudget,
            long timeoutMs)
            throws Exception {

        JsonObject schema = JsonParser.parseString("""
            {
              "type": "object",
              "properties": {
                "verdict": {
                  "type": "string",
                  "enum": ["AGREE", "MINOR", "MAJOR"]
                },
                "feedback": {
                  "type": "string",
                  "minLength": 1
                },
                "correctedAnswer": {
                  "type": "string",
                  "minLength": 1
                }
              },
              "required": [
                "verdict",
                "feedback", "correctedAnswer"
              ],
              "additionalProperties": false
            }
            """).getAsJsonObject();

        return generateDetailed(
            prompt,
            outputBudget,
            contextBudget,
            schema,
            timeoutMs
        ).answer();
    }

    public GenerationResult generateDetailed(
            String prompt,
            int outputBudget,
            int contextBudget,
            JsonObject schema) throws Exception {

        return generateDetailed(
            prompt,
            outputBudget,
            contextBudget,
            schema,
            300_000
        );
    }

    public GenerationResult generateDetailed(
            String prompt,
            int outputBudget,
            int contextBudget,
            JsonObject schema,
            long timeoutMs) throws Exception {

        if (timeoutMs <= 0) {

            throw new IllegalArgumentException(
                "Request timeout must be positive."
            );
        }

        if (outputBudget <= 0
                || contextBudget <= outputBudget) {

            throw new IllegalArgumentException(
                "Invalid token budget."
            );
        }

        // Expand structured-review context only when needed.
        if (schema != null && contextBudget < 4096) {

            var initialAssessment =
                ContextWindowGuard.assess(
                    prompt, outputBudget, contextBudget
                );

            if (!initialAssessment.safe()) {

                int originalContext = contextBudget;
                contextBudget = 4096;

                System.out.println(
                    "[DYNAMIC CONTEXT] "
                    + originalContext + " -> "
                    + contextBudget
                );
            }
        }

        var contextAssessment =
            ContextWindowGuard.assess(
                prompt,
                outputBudget,
                contextBudget
            );

        System.out.println("\n[CONTEXT VALIDATION]");

        System.out.println(
            "Estimated Input Tokens: "
            + contextAssessment.estimatedInputTokens()
        );

        System.out.println(
            "Estimated Total Tokens: "
            + contextAssessment.estimatedTotalTokens()
        );

        System.out.println(
            "Context Capacity: "
            + contextAssessment.contextCapacity()
        );

        System.out.println(
            "Remaining Context: "
            + contextAssessment.remainingTokens()
        );

        System.out.println(
            "Context Safe: "
            + contextAssessment.safe()
        );

        if (!contextAssessment.safe()) {

            throw new ContextOverflowException(
                contextAssessment
            );
        }

        JsonObject payload = new JsonObject();

        payload.addProperty("model", MODEL);
        payload.addProperty("prompt", prompt);
        payload.addProperty("stream", false);

        if (schema != null) {
            payload.add("format", schema);
        }

        JsonObject options = new JsonObject();

        options.addProperty(
            "temperature",
            schema == null ? 0.3 : 0.0
        );

        options.addProperty(
            "num_predict", outputBudget
        );

        options.addProperty(
            "num_ctx", contextBudget
        );

        payload.add("options", options);

        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create(ENDPOINT))
            .timeout(Duration.ofMillis(timeoutMs))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(
                payload.toString()
            ))
            .build();

        long start = System.nanoTime();

        HttpResponse<String> response = client.send(
            request,
            HttpResponse.BodyHandlers.ofString()
        );

        double latency =
            (System.nanoTime() - start) / 1_000_000.0;

        if (response.statusCode() != 200) {

            throw new IllegalStateException(
                "Ollama API Error: "
                + response.statusCode()
                + " " + response.body()
            );
        }

        JsonObject result = JsonParser.parseString(
            response.body()
        ).getAsJsonObject();

        if (!result.has("response")) {

            throw new IllegalStateException(
                "Ollama returned no response."
            );
        }

        String answer =
            result.get("response").getAsString();

        int inputTokens =
            result.has("prompt_eval_count")
                ? result.get("prompt_eval_count").getAsInt()
                : -1;

        int outputTokens =
            result.has("eval_count")
                ? result.get("eval_count").getAsInt()
                : -1;

        String doneReason =
            result.has("done_reason")
                ? result.get("done_reason").getAsString()
                : "unknown";

        System.out.println("\n[OLLAMA METRICS]");

        System.out.println("Model: " + MODEL);

        System.out.printf(
            "Latency: %.2f ms%n", latency
        );

        System.out.println(
            "Input Tokens: " + inputTokens
        );

        System.out.println(
            "Output Tokens: " + outputTokens
        );

        System.out.println(
            "Output Budget: " + outputBudget
        );

        System.out.println(
            "Context Budget: " + contextBudget
        );

        System.out.println(
            "Done Reason: " + doneReason
        );

        System.out.println(
            "Request Timeout: " + timeoutMs + " ms"
        );

        System.out.println("API Cost: Rs. 0");

        GenerationResult generationResult =
            new GenerationResult(
                answer,
                inputTokens,
                outputTokens,
                latency,
                doneReason
            );

        tokenAnalytics.record(
            generationResult,
            outputBudget
        );

        InferenceTimePredictor predictor =
            schema == null
                ? generatorPredictor
                : reviewerPredictor;

        predictor.record(latency);

        System.out.println("\n[LIVE LATENCY PREDICTION]");

        System.out.println(
            "Agent: "
            + (schema == null ? "GENERATOR" : "REVIEWER")
        );

        System.out.println(
            "Observed Latency: " + latency + " ms"
        );

        System.out.println(
            "Prediction Samples: "
            + predictor.snapshot().samples()
        );

        System.out.println(
            "Predicted Next Call: "
            + predictor.predictNextCallMs()
            + " ms"
        );

        return generationResult;
    }

    public static void main(String[] args)
            throws Exception {

        LlamaClient llama = new LlamaClient();

        System.out.println(
            "[STRUCTURED REVIEW TEST]"
        );

        String prompt = """
            Review this answer for factual accuracy.

            Question: What is a JVM?

            Proposed answer:
            JVM executes Java bytecode.

            Return a JSON object containing:
            verdict: AGREE, MINOR or MAJOR.
            correctedAnswer: A complete accurate answer
            in two simple sentences.

            Both fields are required.
            """;

        String response =
            llama.generateStructured(prompt);

        System.out.println("\n[JSON RESPONSE]");
        System.out.println(response);

        JsonObject parsed =
            JsonParser.parseString(response)
                .getAsJsonObject();

        String verdict =
            parsed.get("verdict").getAsString();

        String correctedAnswer =
            parsed.get("correctedAnswer").getAsString();

        if (!java.util.Set.of(
                "AGREE", "MINOR", "MAJOR"
            ).contains(verdict)
                || correctedAnswer.isBlank()) {

            throw new IllegalStateException(
                "Invalid structured review."
            );
        }

        System.out.println("\n[VERDICT]");
        System.out.println(verdict);

        System.out.println("\n[CORRECTED ANSWER]");
        System.out.println(correctedAnswer);

        System.out.println("\n[TOKEN ANALYTICS]");

        System.out.println(
            new GsonBuilder()
                .setPrettyPrinting()
                .serializeNulls()
                .create()
                .toJson(llama.getTokenSummary())
        );

        System.out.println(
            "\n[STATUS] Structured output successful."
        );
    }

    public synchronized GenerationResult generatePersona(
            io.jvmdebate.agents.AgentPersona persona,
            String prompt,
            int requestedContext,
            long timeoutMs,
            int seed) throws Exception {

        if (persona == null || prompt == null
                || prompt.isBlank() || timeoutMs <= 0) {
            throw new IllegalArgumentException(
                "Invalid persona request."
            );
        }

        if (requestedContext != 2048
                && requestedContext != 4096) {
            throw new IllegalArgumentException(
                "Context must be 2048 or 4096."
            );
        }

        var guard =
            new io.jvmdebate.telemetry.MemoryGuardrail();

        var memory = guard.sample();

        if (memory.maximumContext() == 0) {
            throw new IllegalStateException(
                "MEMORY_GUARD: Critical memory pressure."
            );
        }

        if (persona !=
                io.jvmdebate.agents.AgentPersona.PROPOSER
                && !memory.optionalInferenceAllowed()) {
            throw new IllegalStateException(
                "MEMORY_GUARD: Optional inference restricted."
            );
        }

        int context = Math.min(
            requestedContext,
            memory.maximumContext()
        );

        int outputBudget = persona.maxTokens();

        var assessment = ContextWindowGuard.assess(
            persona.systemPrompt() + "\n" + prompt,
            outputBudget,
            context
        );

        if (!assessment.safe()) {
            throw new ContextOverflowException(assessment);
        }

        JsonObject payload = new JsonObject();

        payload.addProperty("model", MODEL);
        payload.addProperty("system", persona.systemPrompt());
        payload.addProperty("prompt", prompt);
        payload.addProperty("stream", false);
        payload.addProperty("keep_alive", "10m");

        JsonObject options = new JsonObject();

        options.addProperty(
            "temperature", persona.temperature()
        );

        options.addProperty("top_p", persona.topP());
        options.addProperty("num_predict", outputBudget);
        options.addProperty("num_ctx", context);
        options.addProperty("seed", seed);

        payload.add("options", options);

        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create(ENDPOINT))
            .timeout(Duration.ofMillis(timeoutMs))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(
                payload.toString()
            ))
            .build();

        long start = System.nanoTime();

        HttpResponse<String> response = client.send(
            request,
            HttpResponse.BodyHandlers.ofString()
        );

        double latency =
            (System.nanoTime() - start) / 1_000_000.0;

        if (response.statusCode() != 200) {
            throw new IllegalStateException(
                "Ollama API Error: "
                + response.statusCode()
                + " " + response.body()
            );
        }

        JsonObject result = JsonParser.parseString(
            response.body()
        ).getAsJsonObject();

        if (!result.has("response")
                || !result.has("done")
                || !result.get("done").getAsBoolean()) {
            throw new IllegalStateException(
                "Incomplete Ollama response."
            );
        }

        String answer =
            result.get("response").getAsString();

        int inputTokens = result.has("prompt_eval_count")
            ? result.get("prompt_eval_count").getAsInt()
            : -1;

        int outputTokens = result.has("eval_count")
            ? result.get("eval_count").getAsInt()
            : -1;

        String doneReason = result.has("done_reason")
            ? result.get("done_reason").getAsString()
            : "unknown";

        GenerationResult generation =
            new GenerationResult(
                answer,
                inputTokens,
                outputTokens,
                latency,
                doneReason
            );

        tokenAnalytics.record(generation, outputBudget);

        System.out.printf(
            "[V3 AGENT] %s | Temp=%.2f | TopP=%.2f | "
            + "Context=%d | Seed=%d | Latency=%.2f ms%n",
            persona.name(),
            persona.temperature(),
            persona.topP(),
            context,
            seed,
            latency
        );

        return generation;
    }
}




