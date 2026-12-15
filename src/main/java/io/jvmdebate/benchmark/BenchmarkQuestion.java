package io.jvmdebate.benchmark;

public record BenchmarkQuestion(
    String id,
    String dataset,
    String question,
    String expectedAnswer,
    String answerType
) {

    public String inferencePrompt() {

        String instruction = switch (answerType) {
            case "NUMERIC" ->
                "End your answer with FINAL: followed by one number.";
            case "CHOICE" ->
                "End your answer with FINAL: followed by one option letter.";
            default ->
                throw new IllegalArgumentException(
                    "Unsupported answer type"
                );
        };

        return question + "\n\n" + instruction;
    }
}