package io.jvmdebate.concurrent;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public enum ExecutionBackend {

    PLATFORM,
    VIRTUAL;

    public ExecutorService createExecutor(int workers) {

        if (workers <= 0) {
            throw new IllegalArgumentException(
                "Worker count must be positive"
            );
        }

        return switch (this) {
            case PLATFORM ->
                Executors.newFixedThreadPool(workers);

            case VIRTUAL ->
                Executors.newVirtualThreadPerTaskExecutor();
        };
    }
}