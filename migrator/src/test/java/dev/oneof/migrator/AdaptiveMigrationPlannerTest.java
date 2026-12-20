package dev.oneof.migrator;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdaptiveMigrationPlannerTest {
    @Test
    void trainsTheFixed128By64By64ArchitectureOnTheCuratedCorpus() {
        AdaptiveMigrationPlanner.TrainingSummary summary =
                new AdaptiveMigrationPlanner().trainingSummary();

        assertEquals(25, summary.examples());
        assertEquals(240, summary.epochs());
        assertEquals(128, AdaptiveMigrationPlanner.INPUT_COUNT);
        assertEquals(64, AdaptiveMigrationPlanner.HIDDEN_COUNT);
        assertEquals(12, AdaptiveMigrationPlanner.OUTPUT_COUNT);
        assertTrue(summary.finalLoss() < summary.initialLoss(),
                "Training loss did not decrease: " + summary.initialLoss() + " -> " + summary.finalLoss());
    }

    @Test
    void cpuWorkerOverrideIsClampedToAvailableProcessors() {
        String previous = System.getProperty("oneof.cpu.workers");
        try {
            System.setProperty("oneof.cpu.workers", "1");
            assertEquals(1, AdaptiveMigrationPlanner.workerCount());

            System.setProperty("oneof.cpu.workers", "999999");
            assertEquals(Math.max(1, Runtime.getRuntime().availableProcessors()),
                    AdaptiveMigrationPlanner.workerCount());

            System.setProperty("oneof.cpu.workers", "not-a-number");
            assertEquals(Math.max(1, Runtime.getRuntime().availableProcessors()),
                    AdaptiveMigrationPlanner.workerCount());
        } finally {
            if (previous == null) {
                System.clearProperty("oneof.cpu.workers");
            } else {
                System.setProperty("oneof.cpu.workers", previous);
            }
        }
    }
}
