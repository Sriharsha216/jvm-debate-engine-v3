package io.jvmdebate.benchmark;

import io.jvmdebate.agents.MultiPersonaDebateEngine;
import io.jvmdebate.evaluation.AnswerEvaluator;
import io.jvmdebate.telemetry.*;
import io.jvmdebate.export.CsvMetricsWriter;

import java.nio.file.*;
import java.util.*;
import java.security.MessageDigest;

public final class RecoveryBenchmarkCli {

    public static void main(String[] args)
            throws Exception {

        if (args.length < 1) {
            System.out.println(
                "Usage: BenchmarkCli <dataset.json> "
                + "[repetitions] [deadlineMs] [seed]"
            );
            return;
        }

        Path dataset = Path.of(args[0]);

        int repetitions = args.length > 1
            ? Integer.parseInt(args[1]) : 1;

        long deadline = args.length > 2
            ? Long.parseLong(args[2]) : 60000;

        int seed = args.length > 3
            ? Integer.parseInt(args[3]) : 42;

        if (repetitions <= 0 || deadline <= 0) {
            throw new IllegalArgumentException(
                "Invalid experiment settings"
            );
        }

        var questions =
            new DatasetLoader().load(dataset);

        var evaluator = new AnswerEvaluator();

        
        boolean dryRun = Boolean.getBoolean("recovery.dryRun");
        var guard = new MemoryGuardrail();
    

        if (!dryRun && guard.sample().maximumContext() == 0) {
            System.out.println(
                "BENCHMARK NOT STARTED: CRITICAL_MEMORY"
            );
            return;
        }

        boolean resume = args.length > 4
                && !args[4].equalsIgnoreCase("NEW");

        String experimentId = resume
                ? UUID.fromString(args[4]).toString()
                : UUID.randomUUID().toString();

        Path output = Path.of(
            "results", experimentId
        );

        Files.createDirectories(output);

        String checksum = HexFormat.of().formatHex(
            MessageDigest.getInstance("SHA-256")
                .digest(Files.readAllBytes(dataset))
        );

        var manifest = new LinkedHashMap<String, Object>();

        
        manifest.put("experimentId", experimentId);
        manifest.put("recoveryType", "APPROXIMATE_LOG_REPLAY");
        
        manifest.put("recoveredPrefix", 630);

        for (String name : List.of(
                "recovered-keys.tsv",
                "predictor-states.json")) {

            manifest.put(name + "Sha256",
                HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256")
                        .digest(Files.readAllBytes(
                            Path.of("recovery", name)
                        ))
                )
            );
        }
    
        manifest.put("parentExperimentId",
            "51d9ee8c-1389-4417-95f0-6f2964b3d536");
    
        manifest.put("dataset", dataset.toString());
        manifest.put("datasetSha256", checksum);
        manifest.put("questions", questions.size());
        manifest.put("repetitions", repetitions);
        manifest.put("deadlineMs", deadline);
        manifest.put("seed", seed);
        manifest.put("model", "llama3.2:1b");
        manifest.put("javaVersion",
            System.getProperty("java.version"));
        manifest.put("os",
            System.getProperty("os.name"));
        manifest.put("qualityEstimator",
            "PROVISIONAL_HEURISTIC");

        var gson = new com.google.gson.GsonBuilder()
            .setPrettyPrinting().create();

        Path manifestPath = output.resolve("manifest.json");

        if (resume) {

            if (!Files.isRegularFile(manifestPath)) {
                throw new IllegalStateException(
                    "Resume manifest not found"
                );
            }

            var previous = com.google.gson.JsonParser
                .parseString(Files.readString(manifestPath));

            if (!previous.equals(gson.toJsonTree(manifest))) {
                throw new IllegalStateException(
                    "Experiment configuration mismatch"
                );
            }

            if (!Files.isDirectory(output.resolve("checkpoints"))) {
                throw new IllegalStateException(
                    "No compatible checkpoint directory"
                );
            }

        } else {

            Files.writeString(
                manifestPath,
                gson.toJson(manifest),
                StandardOpenOption.CREATE_NEW
            );
        }

        var recovery = new ExperimentRecovery(
            output.resolve("checkpoints")
        );

        Path csvPath = output.resolve("ieee-runs.csv");

        Files.deleteIfExists(csvPath);

        System.out.println("EXPERIMENT ID: " + experimentId);
        System.out.println("SAVED RUNS: " + recovery.completedRuns());

        var csv = new CsvMetricsWriter(
            output.resolve("ieee-runs.csv"),
            "experiment_id",
            "question_id",
            "dataset",
            "strategy",
            "repetition",
            "seed",
            "correct",
            "valid_answer",
            "deadline_met",
            "correct_within_deadline",
            "elapsed_ms",
            "input_tokens",
            "output_tokens",
            "completed_calls",
            "status",
            "stop_reason",
            "p50_ms",
            "p95_ms",
            "p99_ms",
            "gc_pause_ms",
            "available_ram_before_bytes",
            "available_ram_after_bytes"
        );

        var engines =
            new EnumMap<BenchmarkStrategy,
                MultiPersonaDebateEngine>(
                    BenchmarkStrategy.class
                );

        for (var strategy :
                BenchmarkStrategy.values()) {

            engines.put(
                strategy,
                new MultiPersonaDebateEngine(strategy)
            );
        }


        
        var recoveredKeys = new HashSet<String>(
            Files.readAllLines(
                Path.of("recovery/recovered-keys.tsv")
            )
        );

        if (recoveredKeys.size() != 630) {
            throw new IllegalStateException(
                "Expected 630 unique recovered keys"
            );
        }

        var remainingKeys = new HashSet<>(recoveredKeys);

        var stateJson = com.google.gson.JsonParser
            .parseString(Files.readString(
                Path.of("recovery/predictor-states.json")
            )).getAsJsonObject();

        int completed = 0;
        int skippedRecovered = 0;
        boolean recoveryLoaded = false;
    
        int newRuns = 0;

        int batchLimit = args.length > 5
            ? Integer.parseInt(args[5])
            : Integer.MAX_VALUE;

        if (batchLimit <= 0) {
            throw new IllegalArgumentException(
                "Invalid batch limit"
            );
        }


        int total = questions.size()
            * repetitions
            * BenchmarkStrategy.values().length;

        for (int rep = 0; rep < repetitions; rep++) {

            var order = new ArrayList<>(questions);

            Collections.shuffle(
                order, new Random(seed + rep)
            );

            for (var question : order) {

                var strategies = new ArrayList<>(
                    Arrays.asList(
                        BenchmarkStrategy.values()
                    )
                );

                Collections.shuffle(
                    strategies,
                    new Random(
                        seed + rep + question.id().hashCode()
                    )
                );

                
                for (var strategy : strategies) {

                    String recoveredKey =
                        question.id() + "\t"
                        + strategy.name() + "\t"
                        + (rep + 1);

                    if (skippedRecovered < 630) {

                        if (!remainingKeys.remove(recoveredKey)) {
                            throw new IllegalStateException(
                                "Recovered prefix mismatch: "
                                + recoveredKey
                            );
                        }

                        skippedRecovered++;
                        completed++;

                        System.out.printf(
                            "[RECOVERED %d/%d] %s | %s%n",
                            completed, total,
                            question.id(), strategy
                        );

                        continue;
                    }

                    if (!recoveryLoaded) {

                        if (!remainingKeys.isEmpty()) {
                            throw new IllegalStateException(
                                "Unmatched recovered keys"
                            );
                        }

                        var stateType =
                            new com.google.gson.reflect.TypeToken<
                                Map<String,
                                io.jvmdebate.prediction
                                .VarianceAwarePredictor
                                .SavedStatistics>
                            >() {}.getType();

                        for (var s : BenchmarkStrategy.values()) {

                            Map<String,
                                io.jvmdebate.prediction
                                .VarianceAwarePredictor
                                .SavedStatistics> restored =
                                gson.fromJson(
                                    stateJson.get(s.name()),
                                    stateType
                                );

                            engines.get(s)
                                .restorePredictorState(restored);
                        }

                        recoveryLoaded = true;

                        System.out.println(
                            "RECOVERY PREFIX VERIFIED: 630"
                        );

                        System.out.println(
                            "APPROXIMATE PREDICTOR STATE LOADED"
                        );

                        System.out.println(
                            "NEXT RUN: " + (completed + 1)
                        );

                        if (dryRun) {
                            System.out.println(
                                "DRY RUN COMPLETE: NO INFERENCE"
                            );
                            return;
                        }
                    }
    

                    if (recovery.completed(
                            question.id(), strategy, rep + 1)) {

                        var saved = recovery.restore(
                            question.id(),
                            strategy,
                            rep + 1,
                            engines.get(strategy)
                        );

                        var row = saved.getAsJsonArray("csvRow");

                        Object[] values = new Object[row.size()];

                        for (int i = 0; i < row.size(); i++) {
                            values[i] = row.get(i).isJsonNull()
                                ? null
                                : row.get(i).getAsString();
                        }

                        csv.append(values);

                        completed++;

                        System.out.printf(
                            "[RESUMED %d/%d] %s | %s%n",
                            completed, total,
                            question.id(), strategy
                        );

                        continue;
                    }

                    if (newRuns >= batchLimit) {
                        System.out.println("BATCH COMPLETE");
                        System.out.println(
                            "Total saved runs: " + completed
                        );
                        System.out.println(
                            "Experiment ID: " + experimentId
                        );
                        return;
                    }

                    var before = guard.sample();

                    if (before.maximumContext() == 0) {
                        System.out.println(
                            "EXPERIMENT HALTED: CRITICAL_MEMORY"
                        );
                        System.out.println(
                            "Completed runs: " + completed
                        );
                        return;
                    }

                    String runId =
                        UUID.randomUUID().toString();

                    Path jfr = output.resolve(
                        runId + ".jfr"
                    );

                    MultiPersonaDebateEngine.DebateResult
                        result;

                    try (var recorder =
                             new ResearchJfrRecorder(jfr)) {

                        result = engines.get(strategy)
                            .debate(
                                question.inferencePrompt(),
                                deadline,
                                seed + rep, runId
                            );
                    }


                    String failure = result.stopReason();

                    if (failure.contains("ConnectException")
                            || failure.contains("UnknownHostException")
                            || failure.contains("SocketException")
                            || failure.contains("INTERRUPTED")) {

                        throw new IllegalStateException(
                            "INFRASTRUCTURE_FAILURE: "
                            + failure
                            + " | Run not checkpointed"
                        );
                    }

                    var after = guard.sample();


                    var evaluation = evaluator.evaluate(
                        question,
                        result.finalAnswer()
                    );

                    var metrics =
                        new JfrMetricsExtractor()
                            .extract(jfr);

                    Integer inputTokens =
                        result.agents().stream()
                            .anyMatch(a -> a.inputTokens() < 0)
                        ? null
                        : result.agents().stream()
                            .mapToInt(a -> a.inputTokens())
                            .sum();

                    Integer outputTokens =
                        result.agents().stream()
                            .anyMatch(a -> a.outputTokens() < 0)
                        ? null
                        : result.agents().stream()
                            .mapToInt(a -> a.outputTokens())
                            .sum();

                    Object[] csvRow = {
                        experimentId,
                        question.id(),
                        question.dataset(),
                        strategy,
                        rep + 1,
                        seed + rep,
                        evaluation.correct(),
                        evaluation.valid(),
                        result.deadlineMet(),
                        evaluation.correct()
                            && result.deadlineMet(),
                        result.elapsedMs(),
                        inputTokens,
                        outputTokens,
                        result.agents().size(),
                        result.status(),
                        result.stopReason(),
                        metrics.p50Ms(),
                        metrics.p95Ms(),
                        metrics.p99Ms(),
                        metrics.gcPauseMs(),
                        before.freeSystemBytes(),
                        after.freeSystemBytes()
                    };

                    var trace =
                        new LinkedHashMap<String, Object>();

                    trace.put("runId", runId);
                    trace.put("questionId", question.id());
                    trace.put("strategy", strategy);
                    trace.put("repetition", rep + 1);
                    trace.put("result", result);
                    trace.put("evaluation", evaluation);

                    Files.writeString(
                        output.resolve(runId + ".json"),
                        gson.toJson(trace)
                    );

                    var savedTrace = gson.toJsonTree(trace)
                        .getAsJsonObject();

                    var savedRow = new com.google.gson.JsonArray();

                    for (Object value : csvRow) {

                        if (value == null
                            || (value instanceof Double d
                                && !Double.isFinite(d))) {

                            savedRow.add(
                                com.google.gson.JsonNull.INSTANCE
                            );

                        } else {
                            savedRow.add(String.valueOf(value));
                        }
                    }

                    savedTrace.add("csvRow", savedRow);

                    if (Thread.currentThread().isInterrupted()) {
                        System.out.println("RUN INTERRUPTED");
                        return;
                    }

                    recovery.save(
                        question.id(),
                        strategy,
                        rep + 1,
                        engines.get(strategy),
                        savedTrace
                    );

                    csv.append(csvRow);

                    completed++;
                    newRuns++;

                    System.out.printf(
                        "[%d/%d] %s | %s | "
                        + "Correct=%s | Latency=%d ms%n",
                        completed,
                        total,
                        question.id(),
                        strategy,
                        evaluation.correct(),
                        result.elapsedMs()
                    );
                }
            }
        }

        System.out.println("BENCHMARK COMPLETE");
        System.out.println("RESULTS: " + output);
    }
}