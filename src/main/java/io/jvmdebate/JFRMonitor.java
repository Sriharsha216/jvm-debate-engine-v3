package io.jvmdebate;

import jdk.jfr.Recording;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordingFile;

import java.nio.file.Path;
import java.nio.file.Files;
import java.time.Duration;
import java.util.Map;
import java.util.TreeMap;
import java.util.Scanner;
import java.util.UUID;

import com.google.gson.GsonBuilder;

public class JFRMonitor {

    public record RecordingResult(
        String status,
        String mode,
        String filename,
        double fileSizeKB,
        double durationMs,
        long totalEvents,
        Map<String, Long> events,
        AdaptiveDebateEngine.DebateResult debate
    ) {}

    public synchronized RecordingResult execute(
            String question) throws Exception {

        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException(
                "Question cannot be empty."
            );
        }

        Path directory = Path.of("recordings");

        Files.createDirectories(directory);

        Path output = directory.resolve(
            "debate-" + UUID.randomUUID() + ".jfr"
        );

        AdaptiveDebateEngine.DebateResult debate;

        long start = System.nanoTime();

        try (Recording recording = new Recording()) {

            recording.setName("Live AI Adaptive Debate Recording");

            recording.enable("jdk.CPULoad")
                     .withPeriod(Duration.ofSeconds(1));

            recording.enable("jdk.GarbageCollection");

            recording.enable("jdk.GCHeapSummary");

            recording.enable("jdk.ThreadStart");

            recording.enable("jdk.ThreadEnd");

            recording.enable("jdk.JavaMonitorEnter")
                     .withThreshold(Duration.ofMillis(10));

            recording.enable("jdk.ObjectAllocationSample");

            recording.enable("jdk.ExecutionSample")
                     .withPeriod(Duration.ofMillis(20));

            recording.enable("jdk.JVMInformation");

            recording.setMaxSize(50L * 1024 * 1024);

            recording.start();

            start = System.nanoTime();

            System.out.println("[JFR] Recording started.");

            try {

                AdaptiveDebateEngine engine =
                    new AdaptiveDebateEngine(AIProviderManager.Mode.LIVE);

                debate = engine.execute(
                    question,
                    "adaptive"
                );

            } finally {

                recording.stop();

                recording.dump(output);

                System.out.println(
                    "[JFR] Recording saved."
                );
            }
        }

        double duration =
            (System.nanoTime() - start) / 1_000_000.0;

        Map<String, Long> events = readEvents(output);

        long totalEvents = events.values()
                                 .stream()
                                 .mapToLong(Long::longValue)
                                 .sum();

        return new RecordingResult(
            "COMPLETED",
            "LIVE",
            output.getFileName().toString(),
            Files.size(output) / 1024.0,
            duration,
            totalEvents,
            events,
            debate
        );
    }

    private static Map<String, Long> readEvents(
            Path file) throws Exception {

        Map<String, Long> eventCounts =
            new TreeMap<>();

        try (RecordingFile recordingFile =
                new RecordingFile(file)) {

            while (recordingFile.hasMoreEvents()) {

                RecordedEvent event =
                    recordingFile.readEvent();

                String eventName =
                    event.getEventType().getName();

                eventCounts.merge(
                    eventName,
                    1L,
                    Long::sum
                );
            }
        }

        return eventCounts;
    }

    public static void analyze(Path file)
            throws Exception {

        Map<String, Long> events = readEvents(file);

        System.out.println(
            new GsonBuilder()
                .setPrettyPrinting()
                .create()
                .toJson(events)
        );
    }

    public static void main(String[] args)
            throws Exception {

        Scanner scanner = new Scanner(System.in);

        System.out.print("Enter your question: ");

        String question = scanner.nextLine();

        RecordingResult result =
            new JFRMonitor().execute(question);

        System.out.println(
            new GsonBuilder()
                .setPrettyPrinting()
                .create()
                .toJson(result)
        );
    }
}
