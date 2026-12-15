package io.jvmdebate.telemetry;

import jdk.jfr.*;

@Name("io.jvmdebate.InferenceCall")
@Label("AI Inference Call")
@Category({"JVM Debate", "Inference"})
@StackTrace(false)
public class InferenceCallEvent extends Event {

    public String runId;
    public String role;
    public String status;

    public int inputTokens;
    public int outputTokens;

    @Timespan(Timespan.MILLISECONDS)
    public long latencyMs;

    public boolean virtualThread;
}