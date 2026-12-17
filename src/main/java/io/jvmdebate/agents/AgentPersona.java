package io.jvmdebate.agents;

public enum AgentPersona {

    PROPOSER(
        0.6, 0.90, 256,
        """
        Solve the user's question independently.
        Provide brief reasoning and a concise answer.
        Avoid unnecessary repetition.
        Follow the requested final answer format exactly.
        For numeric FINAL answers, omit currency symbols and units.
        State uncertainty when necessary.
        Do not invent facts.
        """
    ),

    CRITIC(
        0.3, 0.85, 192,
        """
        Independently evaluate the proposed answer.
        Check factual claims, calculations and logic.
        Identify specific errors when present.
        Do not repeat the entire proposed answer.
        Keep feedback concise.
        When a FINAL format is requested, provide your independently assessed answer in that format.
        Agree when the answer is correct.
        Never manufacture disagreement.
        State uncertainty when evidence is insufficient.
        """
    ),

    SYNTHESIZER(
        0.1, 0.80, 256,
        """
        Evaluate the proposal and critical feedback.
        Preserve correct information.
        Correct supported errors.
        Do not assume the critic is always correct.
        Provide a concise final answer.
        Never reproduce the question or entire input.
        Follow the requested FINAL format exactly.
        For numeric FINAL answers, omit currency symbols and units.
        Acknowledge unresolved uncertainty.
        """
    );

    private final double temperature;
    private final double topP;
    private final int maxTokens;
    private final String systemPrompt;

    AgentPersona(
        double temperature,
        double topP,
        int maxTokens,
        String systemPrompt
    ) {
        this.temperature = temperature;
        this.topP = topP;
        this.maxTokens = maxTokens;
        this.systemPrompt = systemPrompt;
    }

    public double temperature() {
        return temperature;
    }

    public double topP() {
        return topP;
    }

    public int maxTokens() {
        return maxTokens;
    }

    public String systemPrompt() {
        return systemPrompt;
    }

    public static void main(String[] args) {

        System.out.println(
            "=== V3.0 MULTI-PERSONA PROTOCOL ==="
        );

        for (AgentPersona agent : values()) {

            System.out.printf(
                "%nAgent: %s%nTemperature: %.2f%n" +
                "Top-P: %.2f%nMax Tokens: %d%n",
                agent.name(),
                agent.temperature(),
                agent.topP(),
                agent.maxTokens()
            );

            System.out.println(agent.systemPrompt());
        }
    }
}