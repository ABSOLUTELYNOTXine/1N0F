package dev.oneof.migrator;

import dev.oneof.core.model.MigrationPlan;

import java.io.IOException;

public final class MigrationBlockedException extends IOException {
    private final MigrationPlan plan;

    public MigrationBlockedException(MigrationPlan plan) {
        super("Strict migration stopped: " + plan.blockerCount() + " blocker(s) must be resolved.");
        this.plan = plan;
    }

    public MigrationPlan plan() {
        return plan;
    }
}
