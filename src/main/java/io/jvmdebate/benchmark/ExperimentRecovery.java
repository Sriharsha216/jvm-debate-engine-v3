package io.jvmdebate.benchmark;

import io.jvmdebate.agents.MultiPersonaDebateEngine;
import io.jvmdebate.prediction.VarianceAwarePredictor;

import com.google.gson.*;
import com.google.gson.reflect.TypeToken;

import java.nio.file.Path;
import java.util.Map;

public final class ExperimentRecovery {

    private final CheckpointManager checkpoints;
    private final Gson gson = new Gson();

    public ExperimentRecovery(Path directory)
            throws Exception {

        checkpoints = new CheckpointManager(directory);
    }

    public boolean completed(
        String questionId,
        BenchmarkStrategy strategy,
        int repetition
    ) throws Exception {

        return checkpoints.completed(
            new CheckpointManager.RunKey(
                questionId,
                strategy.name(),
                repetition
            )
        );
    }

    public void save(
        String questionId,
        BenchmarkStrategy strategy,
        int repetition,
        MultiPersonaDebateEngine engine,
        JsonObject trace
    ) throws Exception {

        JsonObject record = new JsonObject();

        record.add("trace", trace);

        record.add(
            "predictorState",
            gson.toJsonTree(
                engine.exportPredictorState()
            )
        );

        checkpoints.save(
            new CheckpointManager.RunKey(
                questionId,
                strategy.name(),
                repetition
            ),
            record
        );
    }

    public JsonObject restore(
        String questionId,
        BenchmarkStrategy strategy,
        int repetition,
        MultiPersonaDebateEngine engine
    ) throws Exception {

        var record = checkpoints.load(
            new CheckpointManager.RunKey(
                questionId,
                strategy.name(),
                repetition
            )
        );

        var type = new TypeToken<
            Map<String,
                VarianceAwarePredictor.SavedStatistics>
        >() {}.getType();

        Map<String,
            VarianceAwarePredictor.SavedStatistics
        > state = gson.fromJson(
            record.get("predictorState"),
            type
        );

        engine.restorePredictorState(state);

        return record.getAsJsonObject("trace");
    }

    public long completedRuns() throws Exception {
        return checkpoints.count();
    }
}