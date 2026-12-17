package io.jvmdebate.benchmark;

import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import com.google.gson.*;

public final class CheckpointManager {

    private final Path directory;
    private final Gson gson = new Gson();

    public record RunKey(
        String questionId,
        String strategy,
        int repetition
    ) {}

    public CheckpointManager(Path directory)
            throws Exception {

        this.directory = directory.toAbsolutePath();
        Files.createDirectories(this.directory);
    }

    private Path path(RunKey key) {

        String filename =
            key.questionId() + "__"
            + key.strategy() + "__"
            + key.repetition();

        if (!filename.matches("[A-Za-z0-9_-]+")) {
            throw new IllegalArgumentException(
                "Invalid checkpoint identifier"
            );
        }

        return directory.resolve(filename + ".json");
    }

    public synchronized boolean completed(
        RunKey key
    ) throws Exception {

        Path file = path(key);

        if (!Files.isRegularFile(file)) {
            return false;
        }

        JsonObject record = JsonParser.parseString(
            Files.readString(file)
        ).getAsJsonObject();

        return record.has("key")
            && key.equals(gson.fromJson(
                record.get("key"), RunKey.class
            ))
            && record.has("result")
            && record.get("result").isJsonObject();
    }

    public synchronized void save(
        RunKey key,
        JsonObject result
    ) throws Exception {

        Path target = path(key);

        String backupRoot = System.getenv("JVM_RESEARCH_BACKUP");

        Path backupDirectory = null;

        if (backupRoot != null && !backupRoot.isBlank()) {
            backupDirectory = Path.of(backupRoot)
                .resolve(directory.getParent()
                    .getFileName().toString())
                .resolve("checkpoints");

            Files.createDirectories(backupDirectory);
        }


        if (completed(key)) {
            throw new IllegalStateException(
                "Checkpoint already exists"
            );
        }

        JsonObject record = new JsonObject();

        record.add("key", gson.toJsonTree(key));
        record.add("result", result);

        Path temporary = Files.createTempFile(
            directory, "checkpoint-", ".tmp"
        );

        try {

            Files.writeString(
                temporary,
                gson.toJson(record),
                StandardCharsets.UTF_8
            );

            Files.move(
                temporary,
                target,
                StandardCopyOption.ATOMIC_MOVE
            );

            if (backupDirectory != null) {
                Path backup = backupDirectory.resolve(
                    target.getFileName()
                );

                Path staging = Files.createTempFile(
                    backupDirectory, "backup-", ".tmp"
                );

                try {
                    Files.copy(target, staging,
                        StandardCopyOption.REPLACE_EXISTING);

                    if (Files.mismatch(target, staging) != -1) {
                        throw new IllegalStateException(
                            "Backup verification failed"
                        );
                    }

                    Files.move(staging, backup,
                        StandardCopyOption.REPLACE_EXISTING);

                    System.out.println(
                        "[BACKUP] " + backup.getFileName()
                    );

                } finally {
                    Files.deleteIfExists(staging);
                }
            }

        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    
    public synchronized JsonObject load(RunKey key)
            throws Exception {

        if (!completed(key)) {
            throw new IllegalStateException(
                "Checkpoint unavailable"
            );
        }

        return JsonParser.parseString(
            Files.readString(path(key))
        ).getAsJsonObject()
         .getAsJsonObject("result");
    }
public synchronized long count()
            throws Exception {

        try (var files = Files.list(directory)) {
            return files.filter(
                p -> p.toString().endsWith(".json")
            ).count();
        }
    }
}