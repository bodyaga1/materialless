package app.materialless.slidertest;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.widget.SeekBar;
import android.widget.TextView;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

class AndroidUtilities { static int dp(int value) { return value * 2; } }
class LocaleController { static String getString(int id) { return "Setting change was not applied"; } }
class R { static class string { static int PluginsSettingNotConfirmed; } }
class Theme {
    interface ResourcesProvider {}
    static int key_windowBackgroundWhiteBlackText, key_windowBackgroundWhiteGrayText, key_switchTrackChecked;
    static int getColor(int key) { return 0xff364691; }
}
class RecyclerListView {}
class UniversalAdapter {}
class UniversalRecyclerView {}
class UItem {
    int id;
    Object object;
    Object object2;
    UItem(Object row) { object = row; }
    abstract static class UItemFactory<T> {
        abstract T createView(Context context, RecyclerListView list, int account, int guid, Theme.ResourcesProvider provider);
        abstract void bindView(View v, UItem item, boolean divider, UniversalAdapter a, UniversalRecyclerView list);
        abstract boolean isClickable();
        abstract boolean equals(UItem a, UItem b);
        abstract boolean contentsEquals(UItem a, UItem b);
    }
}
class PluginsController {
    static final PluginsController instance = new PluginsController();
    static PluginsController getInstance() { return instance; }
    final List<String> changes = new ArrayList<>();
    boolean busy;
    static class SettingsAdmission {
        final String id;
        SettingsAdmission(String id) { this.id = id; }
    }
    enum SettingEditResult { CONFIRMED, NOT_ADMITTED, NOT_CONFIRMED }
    boolean isPluginSettingsAdmissionCurrent(SettingsAdmission admission) { return admission != null; }
    SettingEditResult notifyBoundSettingChangedFromUi(SettingsAdmission admission, String key, String value) {
        if (busy || admission == null) return SettingEditResult.NOT_ADMITTED;
        changes.add(admission.id + "/" + key + "=" + value); return SettingEditResult.CONFIRMED;
    }
    void reloadSettingsScreen(String id) { changes.add("reload " + id); }
}

public class PluginSliderTest extends Instrumentation {
    final List<String> failures = new ArrayList<>();
    int passed;
    SeekBar slider;
    void check(boolean ok, String label) { if (ok) passed++; else failures.add(label); }
    JSONObject row(String id, String key, int value) throws Exception {
        return new JSONObject().put("plugin_id",id).put("key",key).put("text",key).put("min",0)
                .put("max",10).put("step",3).put("integral",true).put("value",value);
    }
    void bind(PluginSliderCell cell, JSONObject row) {
        cell.bind(row, new PluginsController.SettingsAdmission(row.optString("plugin_id")));
    }
    void touch(int action, float location) {
        MotionEvent event = MotionEvent.obtain(0, 100, action, location * slider.getWidth(), slider.getHeight() / 2f, 0);
        slider.dispatchTouchEvent(event);
        event.recycle();
    }
    void exercise() throws Exception {
        var context = new android.view.ContextThemeWrapper(getTargetContext(), android.R.style.Theme_Material_Light_NoActionBar);
        PluginSliderCell cell = new PluginSliderCell(context);
        List<String> changes = PluginsController.instance.changes;
        slider = (SeekBar) cell.getChildAt(2);
        TextView title = (TextView) cell.getChildAt(0);
        bind(cell, row("one", "Volume", 10));
        cell.measure(View.MeasureSpec.makeMeasureSpec(850, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(240, View.MeasureSpec.EXACTLY));
        cell.layout(0,0,850,240);
        check(slider.getProgress()==slider.getMax(), "max label at tick " + slider.getProgress()+"/"+slider.getMax());
        check(changes.isEmpty(), "initial bind emitted changes");
        touch(MotionEvent.ACTION_DOWN,.2f);
        touch(MotionEvent.ACTION_MOVE,.75f);
        check(changes.isEmpty() && title.getText().toString().endsWith("9"), "drag did not stay local");
        touch(MotionEvent.ACTION_UP,1);
        check(changes.equals(List.of("one/Volume=10", "reload one")), "bad final value " + changes);
        changes.clear();
        touch(MotionEvent.ACTION_DOWN,.2f);
        touch(MotionEvent.ACTION_MOVE,.5f);
        bind(cell, row("two", "Speed", 3));
        touch(MotionEvent.ACTION_UP,1);
        check(changes.isEmpty() && title.getText().toString().endsWith("3") && slider.getProgress()==1, "stale drag crossed bindings " + changes);
        changes.clear();
        bind(cell, row("two", "Speed", 3));
        touch(MotionEvent.ACTION_DOWN,.8f);
        touch(MotionEvent.ACTION_CANCEL,.8f);
        check(changes.isEmpty() && slider.getProgress()==1 && title.getText().toString().endsWith("3"), "cancel committed " + changes);
        changes.clear();
        bind(cell, row("three", "Other", 5).put("step",0));
        check(!slider.isEnabled() && title.getText().toString().startsWith("Other") && slider.getProgress()==0, "invalid row kept previous contents");
        bind(cell, row("four", "Decimal", 0).put("integral",false).put("step",.1).put("max",1));
        touch(MotionEvent.ACTION_DOWN,.31f);
        touch(MotionEvent.ACTION_UP,.31f);
        check(changes.equals(List.of("four/Decimal=0.3","reload four")), "decimal noise " + changes);
        changes.clear();
        PluginsController.instance.busy=true;
        bind(cell, row("busy","Volume",3));
        touch(MotionEvent.ACTION_DOWN,.8f);
        touch(MotionEvent.ACTION_UP,.8f);
        check(changes.isEmpty() && slider.getProgress()==1 && title.getText().toString().endsWith("3"), "busy setting change appeared committed");
        PluginsController.instance.busy=false;
        check(!new PluginSliderCell.Factory().contentsEquals(new UItem(row("one","Volume",3)), new UItem(row("two","Volume",3))), "owner ignored by diff");
    }
    @Override public void onCreate(Bundle args) { start(); }
    @Override public void onStart() {
        runOnMainSync(() -> {try { exercise(); } catch (Throwable e) { failures.add(android.util.Log.getStackTraceString(e)); }});
        Bundle report = new Bundle();
        report.putString("stream", failures.isEmpty() ? passed + " Android slider checks passed" : failures.toString());
        finish(failures.isEmpty() ? -1 : 0, report);
    }
}
