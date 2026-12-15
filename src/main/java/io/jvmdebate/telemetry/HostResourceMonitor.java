package io.jvmdebate.telemetry;

import java.lang.management.ManagementFactory;
import com.sun.management.OperatingSystemMXBean;
import java.time.Instant;

public final class HostResourceMonitor {

    private final OperatingSystemMXBean os =
        (OperatingSystemMXBean)
        ManagementFactory.getOperatingSystemMXBean();

    private final MemoryGuardrail guard =
        new MemoryGuardrail();

    public record Snapshot(
        Instant timestamp,
        double systemCpuPercent,
        double jvmCpuPercent,
        long totalRamBytes,
        long availableRamBytes,
        long usedHeapBytes,
        long committedVirtualMemoryBytes,
        long totalSwapBytes,
        long freeSwapBytes,
        int processors,
        int livePlatformThreads,
        String memoryState,
        int maximumContext
    ) {}

    private static double percent(double value) {
        return value < 0 ? Double.NaN : value * 100;
    }

    public Snapshot sample() {

        var memory = guard.sample();

        return new Snapshot(
            Instant.now(),
            percent(os.getCpuLoad()),
            percent(os.getProcessCpuLoad()),
            memory.totalSystemBytes(),
            memory.freeSystemBytes(),
            memory.usedHeapBytes(),
            os.getCommittedVirtualMemorySize(),
            os.getTotalSwapSpaceSize(),
            os.getFreeSwapSpaceSize(),
            os.getAvailableProcessors(),
            ManagementFactory.getThreadMXBean()
                .getThreadCount(),
            memory.state().name(),
            memory.maximumContext()
        );
    }

    public static void main(String[] args)
            throws InterruptedException {

        HostResourceMonitor monitor =
            new HostResourceMonitor();

        System.out.println(
            "=== V3.0 LIVE HOST TELEMETRY ==="
        );

        monitor.sample();
        Thread.sleep(1000);

        for (int i = 0; i < 5; i++) {

            Snapshot s = monitor.sample();

            System.out.printf(
                "CPU=%.2f%% | JVM CPU=%.2f%% | " +
                "Available RAM=%d MiB | Heap=%d MiB | " +
                "Platform Threads=%d | State=%s | Context=%d%n",
                s.systemCpuPercent(),
                s.jvmCpuPercent(),
                s.availableRamBytes() / 1048576,
                s.usedHeapBytes() / 1048576,
                s.livePlatformThreads(),
                s.memoryState(),
                s.maximumContext()
            );

            Thread.sleep(1000);
        }
    }
}