package app.materialless.pluginsettingstest;

import android.app.AlertDialog;
import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import android.text.TextUtils;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import org.json.*;
import java.util.*;

public class PluginSettingsTest extends Instrumentation {
    final String pluginId = "music";
    final ArrayList<JSONObject> rows = new ArrayList<>();
    final Map<Object,JSONObject> rowsByItem = new IdentityHashMap<>();
    String lastJson, subPageJson;
    PluginsController.SettingsAdmission settingsAdmission;
    AlertDialog settingsEditDialog;
    int[] subPageIndex;
    String[] subPageOwners;
    final List<String> failures = new ArrayList<>();
    int passed, dialogs, selected;
    class RadioColorCell extends RadioButton {
        RadioColorCell(Context c) { super(c); }
        void setCheckColor(int a, int b) {}
        void setTextAndValue(String text, boolean checked) {
            setText(text); setChecked(checked);
            if (isChecked()) selected = Integer.parseInt(text);
        }
    }
    static class PluginsController {
        static final PluginsController engine = new PluginsController();
        static PluginsController getInstance() { return engine; }
        static class SettingsAdmission {}
        SettingsAdmission current = new SettingsAdmission();
        SettingsAdmission capturePluginSettingsAdmission(String id) { return current; }
        boolean isPluginSettingsAdmissionCurrent(SettingsAdmission admission) { return admission != null && admission == current; }
        String json;
        String getPluginSettingsJson(String id) { return json; }
        void notifySettingChanged(String id,String key,String value) { throw new AssertionError("write on open"); }
    }
    static class FileLog { static void e(Object error) {} }
    static class AndroidUtilities { static int dp(int n) { return n; } }
    static class Theme {
        static int key_radioBackground, key_dialogRadioBackgroundChecked, key_listSelector;
        static int getColor(int key) { return 0; }
        static android.graphics.drawable.Drawable createSelectorDrawable(int color, int mask) { return null; }
    }
    static class LayoutHelper {
        static final int MATCH_PARENT=-1, WRAP_CONTENT=-2;
        static LinearLayout.LayoutParams createLinear(int w,int h) { return new LinearLayout.LayoutParams(w,h); }
    }
    static class R { static class string { static int Cancel; } }
    String getString(int id) { return "Cancel"; }
    AlertDialog showDialog(AlertDialog dialog, android.content.DialogInterface.OnDismissListener listener) { dialogs++; return dialog; }
    Context getParentActivity() { return getTargetContext(); }
    boolean applySettingFromUi(PluginsController.SettingsAdmission admission,String key,String value) { throw new AssertionError("write on open"); }
    void scheduleVisibilityCheck() {}
    void refreshItems() {}
    // METHODS

    void check(boolean ok,String label) { if (ok) passed++; else failures.add(label); }
    void load(String json) {
        PluginsController.engine.json = json;
        rowsByItem.put(new Object(), new JSONObject());
        reloadRows();
        check(rowsByItem.isEmpty(), "recycled row still bound");
    }
    void exercise() throws Exception {
        String a = "{row_id:'A',text:'Song',sub_page:[{key:'gain'}]}", b = "{row_id:'B',text:'Song',sub_page:[{key:'volume'}]}";
        load("[" + a + "]");
        for (String bad : new String[]{null, "null", "[broken", "[false]"}) {
            load(bad);
            check(rows.size()==1 && rows.get(0).optString("row_id").equals("A"), "lost rows on failed load " + bad);
        }
        load("[]"); check(rows.isEmpty(),"empty response retained actions");
        load("[" + a + "]");
        PluginsController.engine.current = null;
        load(null); check(rows.isEmpty() && lastJson == null, "retired owner kept rows");
        PluginsController.engine.current = new PluginsController.SettingsAdmission();
        subPageIndex = new int[]{0}; subPageOwners = new String[]{"A"};
        load("[" + b + "," + a + "]");
        check(rows.size()==1 && rows.get(0).optString("key").equals("gain"), "page failed to follow owner");
        load(null); check(rows.size()==1 && rows.get(0).optString("key").equals("gain"),"failed load lost page");
        load("[" + b + "]"); check(rows.isEmpty(), "opened sibling with same text");
        load("[" + a + "]"); load("[{row_id:'A',text:'Song'}]");
        check(rows.isEmpty(), "removed page still interactive");
        subPageOwners = new String[]{"parent","B"}; subPageIndex = new int[]{1,0};
        load("[{row_id:'parent',sub_page:[" + a + "," + b + "]}]");
        check(rows.size()==1 && rows.get(0).optString("key").equals("volume"), "nested owners lost");
        subPageOwners = null; subPageIndex = new int[]{3};
        load("[" + a + "]"); check(rows.isEmpty(), "missing index selected first page");
        for (Object value : new Object[]{1, 0, -1, 7, JSONObject.NULL, "bad"}) {
            JSONObject item = new JSONObject("{type:'selector',items:['0','1'],default:1}").put("value",value);
            selected = -1; dialogs=0;
            showSelectorDialog(item,"quality");
            int expected = Integer.valueOf(0).equals(value) ? 0 : 1;
            check(dialogs==1 && selected==expected && rowValue(item).equals(String.valueOf(expected)), "inconsistent selection for " + value);
        }
        JSONObject item = new JSONObject("{type:'selector',items:['0','1'],value:8,default:5}");
        selected=-1; showSelectorDialog(item,"quality");
        check(selected==0 && "0".equals(rowValue(item)), "bad default left no selection");
        dialogs=0; item.put("items",new JSONArray()); showSelectorDialog(item,"quality");
        check(dialogs==0 && rowValue(item).isEmpty(), "empty selector opened");
    }
    @Override public void onCreate(Bundle args) { start(); }
    @Override public void onStart() {
        runOnMainSync(() -> { try { exercise(); } catch (Throwable e) { failures.add(android.util.Log.getStackTraceString(e)); } });
        Bundle result = new Bundle();
        result.putString("stream",failures.isEmpty() ? passed + " Android plugin settings checks passed" : failures.toString());
        finish(failures.isEmpty() ? -1 : 0, result);
    }
}
