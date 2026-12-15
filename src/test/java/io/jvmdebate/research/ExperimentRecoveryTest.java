package io.jvmdebate.research;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

import io.jvmdebate.benchmark.*;
import io.jvmdebate.agents.*;
import io.jvmdebate.prediction.VarianceAwarePredictor;

import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.LinkedHashMap;

class ExperimentRecoveryTest {

    @TempDir
    Path directory;

    @Test
    void recoverCompletedExperiment()
            throws Exception {

        var engine = new MultiPersonaDebateEngine(
            BenchmarkStrategy.ADAPTIVE_DEBATE
        );

        var state = new LinkedHashMap<>(
            engine.exportPredictorState()
        );

        state.put(
            AgentPersona.CRITIC.name(),
            new VarianceAwarePredictor.SavedStatistics(
                24000, 4000000, 5
            )
        );

        engine.restorePredictorState(state);

        var recovery = new ExperimentRecovery(directory);

        var trace = new JsonObject();
        trace.addProperty("status", "UNIT_TEST");

        recovery.save(
            "test-001",
            BenchmarkStrategy.ADAPTIVE_DEBATE,
            1,
            engine,
            trace
        );

        var reopened = new ExperimentRecovery(directory);

        var restoredEngine = new MultiPersonaDebateEngine(
            BenchmarkStrategy.ADAPTIVE_DEBATE
        );

        assertTrue(
            reopened.completed(
                "test-001",
                BenchmarkStrategy.ADAPTIVE_DEBATE,
                1
            )
        );

        var restoredTrace = reopened.restore(
            "test-001",
            BenchmarkStrategy.ADAPTIVE_DEBATE,
            1,
            restoredEngine
        );

        assertEquals(trace, restoredTrace);

        assertEquals(
            engine.exportPredictorState(),
            restoredEngine.exportPredictorState()
        );

        assertEquals(1, reopened.completedRuns());
    }
}