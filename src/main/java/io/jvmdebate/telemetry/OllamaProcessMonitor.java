package io.jvmdebate.telemetry;

import java.util.*;
import java.util.concurrent.TimeUnit;

public final class OllamaProcessMonitor {

    public record ProcessMemory(
        long pid,
        String name,
        long workingSetBytes,
        long privateBytes
    ) {}

    public List<ProcessMemory> sample()
            throws Exception {

        String command = """
            Get-Process -Name 'ollama*' -ErrorAction SilentlyContinue |
            ForEach-Object {
                '{0}|{1}|{2}|{3}' -f
                $_.Id,
                $_.ProcessName,
                $_.WorkingSet64,
                $_.PrivateMemorySize64
            }
            """;

        Process process = new ProcessBuilder(
            "powershell.exe",
            "-NoProfile",
            "-NonInteractive",
            "-Command",
            command
        ).redirectErrorStream(true).start();

        try {
            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException(
                    "Process monitoring timeout"
                );
            }

            String output = new String(
                process.getInputStream().readAllBytes()
            );

            if (process.exitValue() != 0) {
                throw new IllegalStateException(output);
            }

            List<ProcessMemory> results =
                new ArrayList<>();

            for (String line : output.split("\\R")) {

                if (line.isBlank()) continue;

                String[] parts = line.split("\\|");

                if (parts.length != 4) {
                    throw new IllegalStateException(
                        "Unexpected monitor output: " + line
                    );
                }

                results.add(new ProcessMemory(
                    Long.parseLong(parts[0].trim()),
                    parts[1].trim(),
                    Long.parseLong(parts[2].trim()),
                    Long.parseLong(parts[3].trim())
                ));
            }

            return List.copyOf(results);

        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    public static void main(String[] args)
            throws Exception {

        var processes =
            new OllamaProcessMonitor().sample();

        if (processes.isEmpty()) {
            System.out.println(
                "No Ollama processes detected."
            );
        }

        for (var p : processes) {
            System.out.printf(
                "PID=%d | %s | WorkingSet=%.2f MiB | "
                + "Private=%.2f MiB%n",
                p.pid(),
                p.name(),
                p.workingSetBytes() / 1048576.0,
                p.privateBytes() / 1048576.0
            );
        }
    }
}