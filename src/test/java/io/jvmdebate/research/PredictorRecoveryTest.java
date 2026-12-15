package io.jvmdebate.research;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import io.jvmdebate.agents.AgentPersona;
import io.jvmdebate.prediction.VarianceAwarePredictor;

class PredictorRecoveryTest {

    @Test
    void restoredPredictorMatchesOriginal() {

        var original = new VarianceAwarePredictor();

        original.observe(AgentPersona.CRITIC, 30000);
        original.observe(AgentPersona.CRITIC, 18000);
        original.observe(AgentPersona.PROPOSER, 12000);

        var restored = new VarianceAwarePredictor();

        restored.restoreState(original.exportState());

        for (var role : AgentPersona.values()) {

            assertEquals(
                original.predict(role),
                restored.predict(role)
            );
        }

        original.observe(AgentPersona.CRITIC, 22000);
        restored.observe(AgentPersona.CRITIC, 22000);

        assertEquals(
            original.predict(AgentPersona.CRITIC),
            restored.predict(AgentPersona.CRITIC)
        );
    }

    @Test
    void invalidStateRejected() {

        var predictor = new VarianceAwarePredictor();

        assertThrows(
            IllegalArgumentException.class,
            () -> predictor.restoreState(
                java.util.Map.of()
            )
        );
    }
}