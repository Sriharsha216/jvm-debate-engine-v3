package io.jvmdebate.telemetry;

import java.lang.management.ManagementFactory;
import com.sun.management.OperatingSystemMXBean;

public final class MemoryGuardrail {

    private static final long GIB = 1024L * 1024 * 1024;
    private static final long MIB = 1024L * 1024;

    private final OperatingSystemMXBean os =
        (OperatingSystemMXBean)
        ManagementFactory.getOperatingSystemMXBean();

    public enum State {
        NORMAL,
        CONSTRAINED,
        CRITICAL
    }

    public record Snapshot(
        long timestamp,
        long totalSystemBytes,
        long freeSystemBytes,
        long usedHeapBytes,
        long maxHeapBytes,
        double heapUtilization,
        State state,
        int maximumContext,
        boolean optionalInferenceAllowed
    ) {}

    public static State classify(
        long freeBytes, double heapRatio
    ) {
        if (freeBytes < GIB || heapRatio >= 0.90) {
            return State.CRITICAL;
        }

        if (freeBytes < 2 * GIB || heapRatio >= 0.75) {
            return State.CONSTRAINED;
        }

        return State.NORMAL;
    }

    public Snapshot sample() {

        Runtime runtime = Runtime.getRuntime();

        long total = os.getTotalMemorySize();
        long free = os.getFreeMemorySize();

        long usedHeap =
            runtime.totalMemory() - runtime.freeMemory();

        long maxHeap = runtime.maxMemory();

        double heapRatio =
            (double) usedHeap / maxHeap;

        State state = classify(free, heapRatio);

        int context = switch (state) {
            case NORMAL -> 4096;
            case CONSTRAINED -> 2048;
            case CRITICAL -> 0;
        };

        return new Snapshot(
            System.currentTimeMillis(),
            total,
            free,
            usedHeap,
            maxHeap,
            heapRatio,
            state,
            context,
            state == State.NORMAL
        );
    }

    public static void main(String[] args) {

        MemoryGuardrail guard = new MemoryGuardrail();

        Snapshot s = guard.sample();

        System.out.println(
            "=== V3.0 MEMORY GUARDRAIL ==="
        );

        System.out.printf(
            "System RAM       : %d MiB%n",
            s.totalSystemBytes() / MIB
        );

        System.out.printf(
            "Available RAM    : %d MiB%n",
            s.freeSystemBytes() / MIB
        );

        System.out.printf(
            "JVM Used Heap    : %d MiB%n",
            s.usedHeapBytes() / MIB
        );

        System.out.printf(
            "JVM Max Heap     : %d MiB%n",
            s.maxHeapBytes() / MIB
        );

        System.out.printf(
            "Heap Utilization : %.2f%%%n",
            s.heapUtilization() * 100
        );

        System.out.println(
            "Memory State     : " + s.state()
        );

        System.out.println(
            "Maximum Context  : " + s.maximumContext()
        );

        System.out.println(
            "Optional Agents  : "
            + s.optionalInferenceAllowed()
        );
    }
}