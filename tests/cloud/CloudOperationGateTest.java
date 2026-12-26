package tw.nekomimi.nekogram.helpers;

import static tw.nekomimi.nekogram.helpers.CloudOperationGate.Result.*;

/** Standalone test of the actual production request gate (no Telegram network). */
public final class CloudOperationGateTest {
    private static int assertions;
    private static void expect(boolean condition, String reason) {
        assertions++;
        if (!condition) throw new AssertionError(reason);
    }
    private static void result(CloudOperationGate.Result actual, CloudOperationGate.Result expected) {
        expect(actual == expected, "expected " + expected + " but was " + actual);
    }

    private static void ordinarySequence() {
        var gate = new CloudOperationGate();
        expect(gate.begin(0) == null, "unauthenticated");
        var op = gate.begin(100);
        expect(op != null && gate.owns(op), "owner");
        expect(gate.begin(100) == null && gate.begin(200) == null, "only one active");
        var first = gate.arm(op, true);
        expect(first != null && gate.arm(op, false) == null, "only one pending step");
        expect(!gate.finish(op), "cannot retire a pending operation");
        expect(gate.dispatch(first), "first enqueue");
        expect(!gate.dispatch(first), "duplicate enqueue");
        result(gate.reply(first, true), CONTINUE);
        var second = gate.arm(op, true);
        expect(gate.dispatch(second), "second enqueue");
        result(gate.reply(first, true), STALE);
        result(gate.timeout(first), STALE);
        expect(gate.isBusy() && gate.owns(op), "old callback must not retire newer request");
        result(gate.reply(second, true), CONTINUE);
        expect(gate.finish(op), "finish");
        expect(!gate.finish(op) && !gate.isBusy(), "retire once");
        var third = gate.begin(200);
        expect(gate.arm(op, true) == null && !gate.owns(op), "old operation cannot act");
        expect(gate.finish(third), "new owner may finish");
    }

    private static void cases(boolean mutating, boolean dispatch, boolean ack, boolean timeoutFirst) {
        var gate = new CloudOperationGate();
        var op = gate.begin(100);
        var request = gate.arm(op, mutating);
        if (dispatch) expect(gate.dispatch(request), "dispatch");
        if (timeoutFirst) {
            var expires = gate.timeout(request);
            if (dispatch && mutating) {
                result(expires, UNKNOWN);
                expect(gate.isUncertain() && gate.isBusy(), "uncertain writes stay blocked");
                expect(gate.begin(100) == null && gate.begin(200) == null, "global fence");
                expect(gate.arm(op, false) == null && !gate.finish(op), "cannot bypass pending mutation");
                result(gate.timeout(request), STALE);
                result(gate.reply(request, ack), ack ? LATE : STALE);
                if (!ack) {
                    expect(gate.isUncertain(), "opaque response cannot release");
                    result(gate.reply(request, true), STALE);
                    expect(gate.isBusy() && gate.isUncertain(), "duplicate contradictory ACK cannot release");
                    return; // the first actual reply was opaque; no proven terminal ACK remains
                }
            } else {
                result(expires, TIMEOUT);
                expect(!gate.dispatch(request), "late bot resolution cannot dispatch");
                var newOp = gate.begin(200);
                expect(newOp != null, "new owner after safe timeout");
                var newRequest = gate.arm(newOp, true);
                expect(gate.dispatch(newRequest), "new send");
                result(gate.reply(request, ack), STALE);
                result(gate.timeout(request), STALE);
                expect(gate.owns(newOp), "late read cannot retire newer op");
                result(gate.reply(newRequest, true), CONTINUE);
                expect(gate.finish(newOp), "finish new owner");
            }
        } else {
            var reply = gate.reply(request, ack);
            if (dispatch && mutating && !ack) {
                result(reply, UNKNOWN);
                expect(gate.isBusy() && gate.isUncertain(), "ambiguous result fenced");
                result(gate.reply(request, false), STALE);
                result(gate.timeout(request), STALE);
                result(gate.reply(request, true), STALE);
                expect(gate.isBusy() && gate.isUncertain(), "duplicate contradictory ACK cannot release");
                return;
            } else {
                result(reply, CONTINUE);
                expect(gate.owns(op), "continuation still owns");
                result(gate.reply(request, ack), STALE);
                expect(gate.finish(op), "normal finish");
            }
        }
        expect(!gate.isBusy() && !gate.isUncertain() && !gate.owns(op), "no stale ownership");
        result(gate.reply(request, true), STALE);
        result(gate.timeout(request), STALE);
        expect(!gate.dispatch(request), "cannot dispatch retired ticket");
    }

    private static void definitiveUnsent(boolean afterTimeout) {
        var gate = new CloudOperationGate();
        var operation = gate.begin(42);
        var request = gate.arm(operation, true);
        expect(gate.dispatch(request), "provisionally entered guarded transport");
        if (afterTimeout) result(gate.timeout(request), UNKNOWN);
        result(gate.definitelyUnsent(request), afterTimeout ? LATE : CONTINUE);
        if (!afterTimeout) expect(gate.finish(operation), "known-unsent allows normal terminal completion");
        expect(!gate.isBusy(), "definitive local no-send frees the physical lane");
        var replacement = gate.begin(43);
        var next = gate.arm(replacement, true);
        expect(gate.dispatch(next), "replacement dispatch");
        result(gate.definitelyUnsent(request), STALE);
        result(gate.reply(request, true), STALE);
        expect(gate.owns(replacement), "stale contradictory receipts cannot release replacement");
        result(gate.reply(next, false), UNKNOWN);
        result(gate.definitelyUnsent(next), STALE);
        expect(gate.isUncertain(), "not-sent cannot retroactively replace an already-delivered opaque RPC response");
    }

    public static void main(String[] args) {
        ordinarySequence();
        definitiveUnsent(false);
        definitiveUnsent(true);
        for (int mask = 0; mask < 16; mask++) {
            cases((mask & 1) != 0, (mask & 2) != 0, (mask & 4) != 0, (mask & 8) != 0);
        }
        System.out.println("CloudOperationGate: " + assertions + " assertions passed");
    }
}
