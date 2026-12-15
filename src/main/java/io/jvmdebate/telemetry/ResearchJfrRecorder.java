package io.jvmdebate.telemetry;

import jdk.jfr.Recording;
import java.nio.file.*;
import java.time.Duration;

public final class ResearchJfrRecorder
        implements AutoCloseable {

    private final Recording recording;
    private final Path destination;

    public ResearchJfrRecorder(Path destination)
            throws Exception {

        this.destination = destination.toAbsolutePath();

        Files.createDirectories(
            this.destination.getParent()
        );

        recording = new Recording();

        recording.setName("V3 Research Recording");

        recording.enable("io.jvmdebate.InferenceCall")
            .withThreshold(Duration.ZERO);

        recording.enable("io.jvmdebate.PolicyDecision");

        recording.enable("jdk.CPULoad")
            .withPeriod(Duration.ofSeconds(1));

        recording.enable("jdk.GarbageCollection");
        recording.enable("jdk.GCPhasePause");
        recording.enable("jdk.GCHeapSummary");
        recording.enable("jdk.ThreadPark");
        recording.enable("jdk.VirtualThreadPinned");
        recording.enable("jdk.ObjectAllocationSample");

        recording.setToDisk(true);
        recording.setDestination(this.destination);
        recording.setDumpOnExit(true);

        recording.start();
    }

    public Path destination() {
        return destination;
    }

    @Override
    public void close() {
        try {
            if (recording.getState()
                    == jdk.jfr.RecordingState.RUNNING) {
                recording.stop();
            }
        } finally {
            recording.close();
        }
    }
}