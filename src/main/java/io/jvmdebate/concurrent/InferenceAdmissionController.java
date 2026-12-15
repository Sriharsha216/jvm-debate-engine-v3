package io.jvmdebate.concurrent;

import java.util.concurrent.Callable;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class InferenceAdmissionController {

    private final Semaphore permits;

    public InferenceAdmissionController(int maxConcurrent) {

        if (maxConcurrent <= 0) {
            throw new IllegalArgumentException(
                "Invalid concurrency limit"
            );
        }

        permits = new Semaphore(maxConcurrent, true);
    }

    public <T> T execute(
        Callable<T> task,
        long timeoutMs
    ) throws Exception {

        if (timeoutMs <= 0) {
            throw new TimeoutException(
                "No admission time remaining"
            );
        }

        boolean acquired = permits.tryAcquire(
            timeoutMs,
            TimeUnit.MILLISECONDS
        );

        if (!acquired) {
            throw new TimeoutException(
                "Inference admission timeout"
            );
        }

        try {
            return task.call();
        } finally {
            permits.release();
        }
    }

    public int availablePermits() {
        return permits.availablePermits();
    }

    public int queuedRequests() {
        return permits.getQueueLength();
    }
}