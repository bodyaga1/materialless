package tw.nekomimi.nekogram.helpers;

/** Main-thread-only admission and per-request ownership for cloud settings. */
final class CloudOperationGate {
    enum Result { CONTINUE, STALE, TIMEOUT, UNKNOWN, LATE }

    static final class Operation {
        final long userId;
        private Step current;
        private Operation(long userId) { this.userId = userId; }
    }

    static final class Step {
        private final Operation owner;
        private final boolean mutating;
        private boolean dispatched;
        private boolean uncertain;
        private boolean replied;
        private Step(Operation owner, boolean mutating) {
            this.owner = owner;
            this.mutating = mutating;
        }
    }

    private Operation active;

    Operation begin(long userId) {
        if (active != null || userId <= 0) return null;
        return active = new Operation(userId);
    }

    boolean owns(Operation operation) { return operation != null && active == operation; }

    boolean isBusy() { return active != null; }

    boolean isUncertain() {
        return active != null && active.current != null && active.current.uncertain;
    }

    Step arm(Operation operation, boolean mutating) {
        if (!owns(operation) || operation.current != null) return null;
        return operation.current = new Step(operation, mutating);
    }

    private boolean ownsStep(Step step) {
        return step != null && owns(step.owner) && step.owner.current == step;
    }

    /** Called once immediately before the Java transport enqueue, not at bot lookup. */
    boolean dispatch(Step step) {
        if (!ownsStep(step) || step.dispatched || step.uncertain) return false;
        step.dispatched = true;
        return true;
    }

    Result timeout(Step step) {
        if (!ownsStep(step) || step.uncertain) return Result.STALE;
        if (step.dispatched && step.mutating) {
            step.uncertain = true;
            return Result.UNKNOWN;
        }
        step.owner.current = null;
        active = null;
        return Result.TIMEOUT;
    }

    /**
     * A positive ACK is the existing transport's success response. A post-enqueue opaque
     * mutation error cannot prove nonapplication. Keep the lane fail-closed in this process.
     */
    Result reply(Step step, boolean positiveAck) {
        if (!ownsStep(step) || step.replied) return Result.STALE;
        step.replied = true;
        if (step.uncertain) {
            if (!positiveAck) return Result.STALE;
            step.owner.current = null;
            active = null;
            return Result.LATE;
        }
        if (step.dispatched && step.mutating && !positiveAck) {
            step.uncertain = true;
            return Result.UNKNOWN;
        }
        step.owner.current = null;
        return Result.CONTINUE;
    }

    /** Trust only a separate local transport signal stating that the RPC was never enqueued. */
    Result definitelyUnsent(Step step) {
        if (!ownsStep(step) || step.replied) return Result.STALE;
        step.replied = true;
        step.owner.current = null;
        if (step.uncertain) {
            active = null;
            return Result.LATE;
        }
        return Result.CONTINUE;
    }

    boolean finish(Operation operation) {
        if (!owns(operation) || operation.current != null) return false;
        active = null;
        return true;
    }
}
