package io.jvmdebate.research;

import io.jvmdebate.benchmark.CheckpointManager;
import java.nio.file.*;
import com.google.gson.JsonObject;

public final class CheckpointSmokeTest {

    public static void main(String[] args)
            throws Exception {

        Path directory = Files.createTempDirectory(
            "jvmdebate-checkpoint-"
        );

        var manager = new CheckpointManager(directory);

        var key = new CheckpointManager.RunKey(
            "test-001",
            "ADAPTIVE_DEBATE",
            1
        );

        if (manager.completed(key)) {
            throw new AssertionError(
                "Unexpected checkpoint"
            );
        }

        var result = new JsonObject();

        result.addProperty(
            "dataType", "SYNTHETIC_TEST"
        );

        manager.save(key, result);

        if (!manager.completed(key)) {
            throw new AssertionError(
                "Checkpoint not saved"
            );
        }

        System.out.println(
            "[PASS] Checkpoint persistence"
        );

        var reopened =
            new CheckpointManager(directory);

        if (!reopened.completed(key)
                || reopened.count() != 1) {

            throw new AssertionError(
                "Checkpoint recovery failed"
            );
        }

        System.out.println(
            "[PASS] Checkpoint recovery"
        );

        boolean rejected = false;

        try {
            reopened.save(key, result);
        } catch (IllegalStateException expected) {
            rejected = true;
        }

        if (!rejected) {
            throw new AssertionError(
                "Duplicate checkpoint accepted"
            );
        }

        System.out.println(
            "[PASS] Duplicate prevention"
        );

        System.out.println(
            "ALL CHECKPOINT TESTS PASSED"
        );
    }
}