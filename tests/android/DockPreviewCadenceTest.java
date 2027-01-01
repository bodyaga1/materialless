import android.app.Activity;
import android.app.Dialog;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

public class DockPreviewCadenceTest extends Instrumentation {
    public static class Host extends Activity {
        LinearLayout root;
        @Override public void onCreate(Bundle b) {
            super.onCreate(b);
            root = new LinearLayout(this);
            setContentView(root);
        }
    }

    private static int dp(float v) { return Math.round(v); }
    private static String tr(String ru, String en) { return en; }
    private static TextView option(Context context, String label) {
        TextView view = new TextView(context);
        view.setText(label);
        return view;
    }

    // Only the synthetic fixture keys and initial values are present; no preference access.
    private static class FloatingDockConfig {
        static int num(String key) { return 64; }
        static String str(String key) { return "#112233"; }
        // HEX_VALIDATION
    }
    private static class Theme { static final int key_windowBackgroundWhiteBlueText = 1; }
    private static int getThemedColor(int key) { return Color.BLUE; }
    private static class FloatingDockStyle {
        static GradientDrawable pill(int color, int radius) {
            GradientDrawable drawable = new GradientDrawable();
            drawable.setColor(color);
            drawable.setCornerRadius(radius);
            return drawable;
        }
    }
    private static class Row {
        final String key, title;
        Row(String key) { this.key = key; title = key; }
    }
    // Real native scheduling inherited from View; only the expensive dock renderer is replaced.
    private static class NativeDockPreview extends View {
        final ArrayList<Object> drafts = new ArrayList<>();
        NativeDockPreview(Context context) { super(context); setMinimumHeight(24); }
        void setDraft(Map<String, Object> values) { drafts.add(values.values().iterator().next()); }
    }

    // THROTTLE
    // NUMERIC_VALIDATION

    private abstract static class Editor {
        final Context ctx;
        final LinearLayout box;
        final NativeDockPreview sink;
        Dialog dialog;
        Runnable cleanup;
        boolean dismissed;
        Editor(Host host) {
            ctx = host;
            box = new LinearLayout(host);
            box.setOrientation(LinearLayout.VERTICAL);
            sink = new NativeDockPreview(host);
        }
        abstract EditText text();
        abstract Object latest();
        abstract String first();
        abstract String second();
        abstract String invalid();
        abstract void drag();
        abstract Object dragValue();
        abstract void checkSynced(DockPreviewCadenceTest test);
        void input(String value) { text().setText(value); }
        void show() {
            dialog = new Dialog(ctx);
            dialog.setContentView(box);
            dialog.setOnDismissListener(d -> { cleanup.run(); dismissed = true; });
            dialog.show();
        }
    }

    private static class NumericEditor extends Editor {
        final Row r = new Row("height_dp");
        final int[] limits = {0, 160};
        final EditText edit;
        final SeekBar slider;
        final NativeDockPreview preview;
        SeekBar.OnSeekBarChangeListener listener;
        NumericEditor(Host host) {
            super(host);
            preview = sink;
            edit = new EditText(ctx);
            edit.setSingleLine(true);
            edit.setText("64");
            slider = new SeekBar(ctx);
            // NUMERIC_SETUP
            box.addView(preview, -1, 24);
            box.addView(slider, -1, 48);
            box.addView(edit, -1, -2);
        }
        EditText text() { return edit; }
        String first() { return "73"; }
        String second() { return "90"; }
        String invalid() { return "12"; }
        Object latest() { return 90; }
        void drag() {
            // Call the actual registered fromUser branch; no coordinate-dependent touch simulation.
            slider.setProgress(1);
            listener.onProgressChanged(slider, 1, true);
        }
        Object dragValue() { return 40; }
        void checkSynced(DockPreviewCadenceTest test) {
            test.check(slider.getProgress() == 90, "numeric slider did not follow typed value");
        }
    }

    private static class ColorEditor extends Editor {
        final Row row = new Row("background_color");
        final EditText hex;
        final View sample;
        final NativeDockPreview live;
        SeekBar[] sliders;
        final SeekBar.OnSeekBarChangeListener[] listeners = new SeekBar.OnSeekBarChangeListener[3];
        ColorEditor(Host host) {
            super(host);
            live = sink;
            hex = new EditText(ctx);
            hex.setSingleLine(true);
            sample = new View(ctx);
            box.addView(live, -1, 24);
            box.addView(sample, -1, 44);
            box.addView(hex, -1, -2);
            // COLOR_SETUP
        }
        EditText text() { return hex; }
        String first() { return "#112233"; }
        String second() { return "#FF0000"; }
        String invalid() { return "#not-color"; }
        Object latest() { return "#FF0000"; }
        void drag() {
            input("#FF0000");
            sliders[0].setProgress(180);
            listeners[0].onProgressChanged(sliders[0], 180, true);
        }
        Object dragValue() { return "#00FFFF"; }
        void checkSynced(DockPreviewCadenceTest test) {
            test.check(sliders[0].getProgress() == 0 && sliders[1].getProgress() == 100
                    && sliders[2].getProgress() == 100, "native HSV sliders did not follow typed red");
            GradientDrawable drawable = (GradientDrawable) sample.getBackground();
            test.check(drawable.getColor().getDefaultColor() == Color.RED, "color sample did not follow text");
        }
    }

    private int checks;
    private void check(boolean yes, String message) {
        if (!yes) throw new AssertionError(message);
        checks++;
    }

    private void ui(Runnable action) {
        Throwable[] error = {null};
        runOnMainSync(() -> { try { action.run(); } catch (Throwable t) { error[0] = t; } });
        if (error[0] != null) throw new AssertionError(error[0]);
    }

    private void await(CountDownLatch latch, String label) throws InterruptedException {
        check(latch.await(10, TimeUnit.SECONDS), "timed out waiting for " + label);
    }

    private void quietAfter(long delay) throws InterruptedException {
        CountDownLatch marker = new CountDownLatch(1);
        ui(() -> new Handler(Looper.getMainLooper()).postDelayed(marker::countDown, delay));
        await(marker, "main queue barrier");
    }

    private void exercise(Host host, boolean color) throws InterruptedException {
        Editor[] result = {null};
        ui(() -> {
            result[0] = color ? new ColorEditor(host) : new NumericEditor(host);
            result[0].show();
        });
        Editor editor = result[0];
        try {
            // The color watcher schedules its initial value before attaching to a Dialog window.
            CountDownLatch attached = new CountDownLatch(1);
            ui(() -> editor.sink.postDelayed(attached::countDown, 250));
            await(attached, "attached preview");
            ui(() -> {
                check(editor.sink.isAttachedToWindow(), "preview was not attached");
                check(editor.sink.drafts.equals(color ? List.of("#112233") : List.of()),
                        "initial draft scheduling");
                editor.sink.drafts.clear();
            });

            // Schedule a same-queue ordering marker after the first request and before
            // the next input. No assertion depends on how quickly the emulator runs.
            CountDownLatch burst = new CountDownLatch(1);
            ArrayList<Object> atFirstDeadline = new ArrayList<>();
            ui(() -> {
                editor.input(editor.first());
                check(editor.sink.drafts.isEmpty(), "draft delivered synchronously");
                editor.sink.postDelayed(() -> { atFirstDeadline.addAll(editor.sink.drafts); burst.countDown(); }, 100);
                editor.input(editor.second());
                check(editor.sink.drafts.isEmpty(), "burst delivered synchronously");
            });
            await(burst, "first deadline ordering");
            check(atFirstDeadline.equals(List.of(editor.latest())), "first deadline not preserved");
            quietAfter(250);
            ui(() -> {
                check(editor.sink.drafts.equals(List.of(editor.latest())), "burst delivered multiple drafts");
                editor.checkSynced(this);
                editor.sink.drafts.clear();
                editor.input(editor.first());
                editor.input(editor.invalid());
            });
            quietAfter(250);
            ui(() -> {
                check(editor.sink.drafts.isEmpty(), "invalid latest text rendered");
                editor.drag();
            });
            quietAfter(250);
            ui(() -> {
                check(editor.sink.drafts.equals(List.of(editor.dragValue())), "native drag callback did not deliver valid draft");
                editor.sink.drafts.clear();
                editor.input(editor.first());
                editor.dialog.dismiss();
            });
            quietAfter(250);
            ui(() -> {
                check(editor.dismissed && !editor.sink.isAttachedToWindow(), "dismiss listener/attachment");
                check(editor.sink.drafts.isEmpty(), "queued draft rendered after dialog dismissal");
                // Even if a retired watcher fires and its detached view is attached again,
                // the closed guard must not enqueue new rendering.
                editor.input(editor.second());
                ((ViewGroup) editor.sink.getParent()).removeView(editor.sink);
                host.root.addView(editor.sink, -1, 24);
            });
            quietAfter(250);
            ui(() -> check(editor.sink.drafts.isEmpty(), "retired watcher queued a new draft"));
        } finally {
            ui(() -> {
                if (editor.dialog.isShowing()) editor.dialog.dismiss();
                if (editor.sink.getParent() == host.root) host.root.removeView(editor.sink);
            });
        }
    }

    private void exerciseOverdueDismiss(Host host, boolean color) throws InterruptedException {
        Editor[] result = {null};
        ui(() -> {
            result[0] = color ? new ColorEditor(host) : new NumericEditor(host);
            result[0].show();
        });
        Editor editor = result[0];
        try {
            CountDownLatch attached = new CountDownLatch(1);
            ui(() -> editor.sink.postDelayed(attached::countDown, 250));
            await(attached, "overdue-dismiss preview attachment");
            CountDownLatch ordered = new CountDownLatch(1);
            boolean[] raceWindow = {false};
            ui(() -> {
                check(editor.sink.isAttachedToWindow(), "overdue-dismiss preview was not attached");
                check(editor.sink.drafts.equals(color ? List.of("#112233") : List.of()),
                        "overdue-dismiss initial draft");
                editor.sink.drafts.clear();
                editor.input(editor.second());
                // The probe shares the attached View's Handler and was queued immediately
                // after the 100 ms draft. Deliberately hold the UI thread until both are due.
                // Dialog dismissal detaches the window synchronously but posts its listener.
                editor.sink.getHandler().postDelayed(() -> {
                    raceWindow[0] = !editor.sink.isAttachedToWindow() && !editor.dismissed;
                    ordered.countDown();
                }, 100);
                SystemClock.sleep(150);
                check(editor.sink.drafts.isEmpty(), "main-thread hold did not preserve queued request");
                editor.dialog.dismiss();
                check(!editor.sink.isAttachedToWindow() && !editor.dismissed,
                        "native Dialog did not create an asynchronous dismissal window");
            });
            await(ordered, "overdue draft / OnDismiss message ordering");
            check(raceWindow[0], "native queue did not expose detached-before-listener interval");
            quietAfter(250);
            ui(() -> {
                check(editor.dismissed && editor.sink.drafts.isEmpty(),
                        "overdue draft rendered before asynchronous OnDismiss");
                // Reattach the same view without new input; a parked retry must be retired.
                if (editor.sink.getParent() instanceof ViewGroup parent) parent.removeView(editor.sink);
                host.root.addView(editor.sink, -1, 24);
            });
            quietAfter(250);
            ui(() -> check(editor.sink.drafts.isEmpty(), "overdue retry survived dismissal and reattachment"));
        } finally {
            ui(() -> {
                if (editor.dialog.isShowing()) editor.dialog.dismiss();
                if (editor.sink.getParent() == host.root) host.root.removeView(editor.sink);
            });
        }
    }

    @Override public void onCreate(Bundle args) { start(); }
    @Override public void onStart() {
        Bundle report = new Bundle();
        Throwable error = null;
        Host host = null;
        try {
            host = (Host) startActivitySync(new Intent(getTargetContext(), Host.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            exercise(host, false);
            exercise(host, true);
            exerciseOverdueDismiss(host, false);
            exerciseOverdueDismiss(host, true);
        } catch (Throwable t) {
            error = t;
        } finally {
            if (host != null) { Host launched = host; ui(launched::finish); }
        }
        report.putString("stream", error == null ? checks + " Android dock preview cadence checks passed\n"
                : android.util.Log.getStackTraceString(error));
        finish(error == null ? -1 : 0, report);
    }
}
