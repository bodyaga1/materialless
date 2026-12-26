import java.util.Objects;

/** Actual checked font Apply handlers against synthetic result/lifecycle/UI witnesses. */
public class FontApplyCallersFixture {
    static void same(Object actual, Object expected, String label) {
        if (!Objects.equals(actual, expected)) throw new AssertionError(label + ": " + actual + " != " + expected);
    }
    static void require(boolean value, String label) { if (!value) throw new AssertionError(label); }
    static void reset() {
        InterfaceFonts.reset(); BulletinFactory.last = null; BulletinFactory.count = 0;
        AndroidUtilities.clears=0;AndroidUtilities.throwClear=false;Theme.refreshes=0;Theme.throwRefresh=false;
    }
    static void assertOpen(FontEditor editor, InterfaceFonts.Preview original, String text) {
        require(editor.preview == original, "failed Apply retains exact preview");
        same(editor.pendingWeight, 2, "pending weight retained");
        same(editor.layout.rebuilds, 0, "no rebuild on failed Apply");
        same(editor.finishes, 0, "no close on failed Apply");
        same(BulletinFactory.last, text, "truthful failure feedback");
    }
    static void editor(String scenario, boolean ru) {
        reset(); FontEditor editor = new FontEditor(ru); InterfaceFonts.Preview original = editor.preview;
        String invalid = ru ? "Не удалось применить выбранный шрифт" : "Could not apply the selected font";
        String uncertain = ru ? "Не удалось подтвердить сохранение шрифта. Часть изменений может не сохраниться. Попробуйте снова."
                : "Could not confirm saving the font. Some changes may not persist. Try again.";
        switch (scenario) {
            case "loading": editor.loading = true; editor.apply(); same(InterfaceFonts.calls,0,"no write while loading"); assertOpen(editor, original, null); return;
            case "invalid-low": editor.selection = -1; editor.apply(); same(InterfaceFonts.calls,0,"no write invalid family low"); assertOpen(editor, original, invalid); return;
            case "invalid-high": editor.selection = InterfaceFonts.LAST_FAMILY + 1; editor.apply(); same(InterfaceFonts.calls,0,"no write invalid family high"); assertOpen(editor, original, invalid); return;
            case "rejected": InterfaceFonts.result = InterfaceFonts.ApplyResult.REJECTED; editor.apply(); assertOpen(editor, original, invalid); break;
            case "unconfirmed": InterfaceFonts.result = InterfaceFonts.ApplyResult.UNCONFIRMED; editor.apply(); assertOpen(editor, original, uncertain); break;
            case "throw-weight": editor.throwWeight = true; editor.apply(); same(InterfaceFonts.calls,0,"weight failure before apply"); assertOpen(editor, original, uncertain); return;
            case "throw-apply": InterfaceFonts.throwApply = true; editor.apply(); assertOpen(editor, original, uncertain); break;
            case "format-error": editor.formatError(); same(BulletinFactory.last, ru ? "Выберите файл TTF или OTF до 16 МБ" : "Choose a TTF or OTF file up to 16 MB", "file format picker feedback separate"); same(InterfaceFonts.calls, 0, "picker error not apply"); return;
            case "success": editor.apply(); same(editor.preview,null,"exact applied preview consumed"); same(editor.layout.rebuilds,1,"success rebuilds"); same(editor.finishes,1,"success closes"); same(BulletinFactory.count,0,"no false error"); break;
            case "success-other": editor.selection = 1; editor.apply(); require(editor.preview==original, "unselected preview remains for destroy cleanup"); same(InterfaceFonts.lastPreview,null,"no incidental preview applied"); same(editor.finishes,1,"other family applied closes"); return;
            case "retry": InterfaceFonts.result = InterfaceFonts.ApplyResult.UNCONFIRMED; editor.apply(); assertOpen(editor,original,uncertain); InterfaceFonts.result = InterfaceFonts.ApplyResult.APPLIED; editor.apply(); same(InterfaceFonts.calls,2,"explicit retry same selection"); same(InterfaceFonts.lastPreview,original,"same preview retained for retry"); same(editor.preview,null,"confirmed retry consumes preview"); same(editor.layout.rebuilds,1,"only confirmed retry rebuilds"); same(editor.finishes,1,"only confirmed retry closes"); return;
            case "destroyed-during-apply": InterfaceFonts.after=()->editor.isFinished=true; editor.apply(); same(editor.layout.rebuilds,0,"destroyed owner not rebuilt"); same(editor.finishes,0,"destroyed owner not closed again"); return;
            default: throw new AssertionError(scenario);
        }
        same(InterfaceFonts.calls,1,"exact one apply"); same(InterfaceFonts.lastFamily,InterfaceFonts.CUSTOM,"selected family pinned"); same(InterfaceFonts.lastWeight,2,"pending requested weight used"); same(InterfaceFonts.lastPreview,original,"exact selected preview forwarded");
    }
    static void resetRow(String scenario) {
        reset(); AppearanceRow row = new AppearanceRow(); ConfigItem item = new ConfigItem(); TextCheckCell cell = new TextCheckCell();
        switch (scenario) {
            case "success": break;
            case "success-off": item.value=true;cell.checked=true;break;
            case "toggle-false": item.confirmed=false;break;
            case "toggle-false-memory": item.confirmed=false;item.mutateOnFailure=true;break;
            case "toggle-throw": item.throwChecked=true;break;
            case "toggle-throw-memory": item.throwChecked=true;item.mutateOnFailure=true;break;
            case "toggle-read-fail": item.throwObserved=true;break;
            case "toggle-initial-read-fail": item.throwRead=true;break;
            case "rejected": InterfaceFonts.result=InterfaceFonts.ApplyResult.REJECTED; break;
            case "unconfirmed": InterfaceFonts.result=InterfaceFonts.ApplyResult.UNCONFIRMED;break;
            case "throw-weight": InterfaceFonts.throwWeight=true; break;
            case "throw-apply": InterfaceFonts.throwApply=true;break;
            case "clear-throw": InterfaceFonts.result=InterfaceFonts.ApplyResult.UNCONFIRMED;AndroidUtilities.throwClear=true;break;
            case "refresh-throw": InterfaceFonts.result=InterfaceFonts.ApplyResult.UNCONFIRMED;Theme.throwRefresh=true;break;
            case "detached": InterfaceFonts.result=InterfaceFonts.ApplyResult.UNCONFIRMED;row.activity=null;break;
            case "unrelated": row.toggle(item,cell,false,true,false);same(item.legacyToggles,1,"unrelated row retains legacy setter");same(item.checkedToggles,0,"unrelated row not changed to checked mode");same(InterfaceFonts.calls,0,"unrelated row not reset");same(row.restarts,1,"unrelated restart behavior preserved");same(cell.checked,true,"unrelated toggle preserved");same(AndroidUtilities.clears,0,"unrelated row does not refresh font cache");same(Theme.refreshes,0,"unrelated row does not refresh theme fonts");return;
            default: throw new AssertionError(scenario);
        }
        row.toggle(item,cell,true,true,false);
        boolean noToggleReceipt=scenario.startsWith("toggle-");
        boolean success=scenario.equals("success")||scenario.equals("success-off");
        same(item.legacyToggles,0,"system-font row does not use async legacy toggle");
        same(item.checkedToggles,scenario.equals("toggle-initial-read-fail")?0:1,"one checked toggle when readable");
        boolean expectedChecked = !(scenario.equals("success-off") || scenario.equals("toggle-false") || scenario.equals("toggle-throw")
                || scenario.equals("toggle-read-fail") || scenario.equals("toggle-initial-read-fail"));
        same(cell.checked,expectedChecked,"row uses observed toggle state or retains prior if unobservable");
        same(row.rebuilds,0,"normal reset does not invent rebuild");same(row.restarts,success?1:0,"restart only confirmed toggle and font reset");
        same(AndroidUtilities.clears,success?0:1,"failed mode/reset clears typeface cache even if no font write admitted");
        same(Theme.refreshes,success||scenario.equals("clear-throw")?0:1,"failed mode/reset refreshes theme paints unless cache clear threw");
        same(BulletinFactory.last,success||scenario.equals("detached")?null:R.string.OBAppearanceSavePartial,"uncertain row warns partial without false success");
        if (noToggleReceipt||scenario.equals("throw-weight")) same(InterfaceFonts.calls,0,"no font reset without confirmed mode");
        else {same(InterfaceFonts.calls,1,"reset exactly once");same(InterfaceFonts.lastFamily,InterfaceFonts.DEFAULT,"reset default family");same(InterfaceFonts.lastWeight,1,"preserve stored default weight");same(InterfaceFonts.lastPreview,null,"no preview for reset");}
    }
    public static void main(String[] args) { if (args[0].equals("editor")) editor(args[1],args[2].equals("ru")); else resetRow(args[1]); }
}
class FontEditor {
    final boolean ru; boolean loading,isFinished,throwWeight; int selection=InterfaceFonts.CUSTOM,previewSlot=InterfaceFonts.CUSTOM,pendingWeight=2,finishes;
    InterfaceFonts.Preview preview=new InterfaceFonts.Preview(); Object activity=new Object(); Layout layout=new Layout();
    FontEditor(boolean ru){this.ru=ru;} Object getParentActivity(){return activity;} Layout getParentLayout(){return layout;}
    int weightFor(int selected){if(throwWeight)throw new IllegalStateException("synthetic weight error");return pendingWeight;}
    String tr(String russian,String english){return ru?russian:english;} void finishFragment(){finishes++;}
    void apply(){applySelectedFont();} void formatError(){error();}
    // PRODUCTION_EDITOR
}
class AppearanceRow {
    boolean isFinished; Object activity=new Object(); int rebuilds,restarts;
    Object getParentActivity(){return activity;} String getString(String value){return value;}
    void rebuildAll(){rebuilds++;} void showRestartHint(){restarts++;}
    void toggle(ConfigItem item, View view, boolean clearTypefaces, boolean restart, boolean rebuild){
        // PRODUCTION_RESET
    }
}
class InterfaceFonts {
    static final int DEFAULT=0,CUSTOM=5,LAST_FAMILY=18;
    enum ApplyResult {APPLIED,REJECTED,UNCONFIRMED} static class Preview {}
    static ApplyResult result; static int calls,lastFamily,lastWeight;static Preview lastPreview;static boolean throwApply,throwWeight;static Runnable after;
    static void reset(){result=ApplyResult.APPLIED;calls=0;lastFamily=lastWeight=-1;lastPreview=null;throwApply=throwWeight=false;after=null;}
    static int weight(int family){if(throwWeight)throw new IllegalStateException("synthetic read");return 1;}
    static ApplyResult applyChecked(int family,int weight,Preview preview){calls++;lastFamily=family;lastWeight=weight;lastPreview=preview;if(throwApply)throw new IllegalStateException("synthetic apply");if(after!=null)after.run();return result;}
}
class Layout {int rebuilds;void rebuildAllFragmentViews(boolean a,boolean b){rebuilds++;}}
class View {} class TextCheckCell extends View {boolean checked;void setChecked(boolean value){checked=value;}}
class ConfigItem {
    int legacyToggles,checkedToggles;boolean value,confirmed=true,mutateOnFailure,throwChecked,throwRead,throwObserved;
    boolean Bool(){if(throwRead||throwObserved&&checkedToggles>0)throw new IllegalStateException("synthetic observed read failure");return value;}
    boolean toggleConfigBool(){legacyToggles++;value=!value;return value;}
    boolean setConfigBoolChecked(boolean requested){checkedToggles++;if(confirmed&&!throwChecked||mutateOnFailure)value=requested;if(throwChecked)throw new IllegalStateException("synthetic mode save exception");return confirmed;}
}
class BulletinFactory {static String last;static int count;static BulletinFactory of(Object owner){return new BulletinFactory();}Bulletin createErrorBulletin(CharSequence s){last=s.toString();count++;return new Bulletin();}}
class Bulletin {void show(){}}
class R {static class string {static final String OBAppearanceSavePartial="partial appearance";}}

class AndroidUtilities {static int clears;static boolean throwClear;static void clearTypefaceCache(){clears++;if(throwClear)throw new IllegalStateException("synthetic cache clear failure");}}
class Theme {static int refreshes;static boolean throwRefresh;static void refreshInterfaceFonts(){refreshes++;if(throwRefresh)throw new IllegalStateException("synthetic font paint refresh failure");}}
