package io.jvmdebate.telemetry;

import jdk.jfr.*;

@Name("io.jvmdebate.PolicyDecision")
@Label("Adaptive Policy Decision")
@Category({"JVM Debate", "Policy"})
@StackTrace(false)
public class PolicyDecisionEvent extends Event {

    public String runId;
    public String role;
    public String reason;

    public boolean execute;
    public double utility;
    public double predictedLatencyMs;

    @Timespan(Timespan.MILLISECONDS)
    public long remainingMs;

    @DataAmount(DataAmount.BYTES)
    public long availableRamBytes;

    public int contextSize;
}