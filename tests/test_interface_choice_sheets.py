"""Five interface settings use the expressive edge-to-edge choice sheet; other dialogs do not."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

MAIN = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless"


def test_interface_entrypoints_and_sheet_geometry():
    activity = (MAIN / "settings/MateriallessSettingsActivity.java").read_text()
    helper = java_block(activity, "private void showInterfaceChoice(")
    assert "BuiltInFeatures.expressiveSettings()" in helper
    assert "ExpressiveChoiceSheet.create(" in helper and "createSingleChoiceDialog" in helper
    assert "getParentActivity() == null" in helper
    for name in ("chooseCardSize", "chooseScrollBlurStrength", "choosePlateStyle", "chooseSplashSpeed", "chooseMusicPlayerStyle"):
        method = java_block(activity, "private void " + name + "()")
        assert "showInterfaceChoice(" in method
        assert "this::" + name in activity
    assert "ExpressiveChoiceDialog.create(" in java_block(activity, "private void chooseLongRoundDuration(")
    host = (MAIN / "settingslist/ExpressiveActionSheet.java").read_text()
    for part in ("fullWidth = true", "occupyNavigationBar = true", "drawNavigationBar = false",
                 "backgroundPaddingLeft = backgroundPaddingTop = 0", "shape(colors.surface, 40, 0)"):
        assert part in host
    sheet = (MAIN / "settingslist/ExpressiveChoiceSheet.java").read_text()
    assert "new ExpressiveActionSheet(context, provider, title)" in sheet
    assert "new ExpressiveStyle(provider)" in sheet
    assert "button.setSelected(active)" in sheet and "active ? colors.primary" in sheet
    assert "setCompoundDrawables" not in sheet and "setCompoundDrawablePadding" not in sheet
    assert "baseline_check_24" not in sheet
    assert "sheet.dismiss();\n                onChoice.accept(choice);" in sheet
    assert "sheet.addCenteredChoice(LocaleController.getString(R.string.Cancel), false, true, null)" in sheet
    assert "sheet.isDismissed()" in sheet


@pytest.mark.skipif(not shutil.which("java"), reason="Java required")
def test_choice_sheet_select_and_cancel(tmp_path):
    source = (MAIN / "settingslist/ExpressiveChoiceSheet.java").read_text()
    create = java_block(source, "public static ExpressiveActionSheet create(")
    probe = tmp_path / "ChoiceSheetProbe.java"
    probe.write_text("""import java.util.*;
import java.util.function.IntConsumer;
class ChoiceSheetProbe {
    static int dp(int d){return d;}
    static class Context {Resources getResources(){return new Resources();}}
    static class Resources {Drawable getDrawable(int id){return new Drawable();}}
    static class Drawable {int tint; Drawable mutate(){return this;}void setTint(int c){tint=c;}void setBounds(int a,int b,int c,int d){}}
    static class R {static class drawable {static final int baseline_check_24=1;} static class string {static final int Cancel=2;}}
    static class LocaleController {static String getString(int n){return "Cancel";}}
    static class Theme {static class ResourcesProvider {int color=7;}}
    static class Gravity {static final int CENTER_VERTICAL=1, START=2;}
    static class TextView {
        boolean selected,checked; int fill,startPadding,endPadding,compoundPadding; String text; java.util.function.Consumer<TextView> click;
        TextView(String s){text=s;}
        void setGravity(int n){}void setMinHeight(int n){}void setPaddingRelative(int a,int b,int c,int d){startPadding=a;endPadding=c;}
        void setSelected(boolean b){selected=b;}void setBackground(int c){fill=c;}
        void setCompoundDrawablePadding(int n){compoundPadding=n;}void setCompoundDrawablesRelative(Object... d){checked=d[2]!=null;}
        void setOnClickListener(java.util.function.Consumer<TextView> l){click=l;}void tap(){click.accept(this);}
    }
    static class ExpressiveStyle {
        int primary,surface=2,text=3;
        ExpressiveStyle(Theme.ResourcesProvider p){primary=p.color;}
        static int ink(int c){return c;}
        static int mix(int a,int b,float f){return (a+b)/2;}
        static int ripple(int a,int b){return a;}static int shape(int c,int a,int b){return c;}
        static TextView label(Context c,String s,int size,int ink,boolean bold){return new TextView(s);}
    }
    static class ExpressiveActionSheet {
        boolean dismissed;List<TextView> rows=new ArrayList<>(); Runnable cancel;
        ExpressiveActionSheet(Context c,Theme.ResourcesProvider p,CharSequence title){}
        void addContentView(TextView row){rows.add(row);}
        void addCenteredChoice(String label, boolean primary, boolean textOnly, Runnable action){cancel=()->{dismiss();if(action!=null)action.run();};}
        boolean isDismissed(){return dismissed;}void dismiss(){dismissed=true;}
    }
    CREATE
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        Context c=new Context(); Theme.ResourcesProvider p=new Theme.ResourcesProvider();
        for(int theme:new int[]{7,13}){p.color=theme;
        for(int count:new int[]{2,3}) {
            String[] options=new String[count]; Arrays.fill(options,"Option");
            for(int selected=0;selected<count;selected++){
                List<Integer> chosen=new ArrayList<>();
                ExpressiveActionSheet result=create(c,p,"Choice",options,selected,chosen::add);
                check(result.rows.size()==count && chosen.isEmpty());
                for(int n=0;n<count;n++){
                    TextView row=result.rows.get(n);
                    check(row.selected==(n==selected) && !row.checked);
                    check(row.startPadding==20 && row.endPadding==20 && row.compoundPadding==0);
                    if(n==selected)check(row.fill==theme);
                    else check(row.fill!=theme);
                }
                result.cancel.run();
                result.rows.get(selected).tap();
                check(result.dismissed && chosen.isEmpty());
                for(int i=0;i<count;i++){
                    result=create(c,p,"Choice",options,selected,chosen::add);
                    result.rows.get(i).tap();
                    check(result.dismissed && chosen.equals(List.of(i)));
                    result.rows.get((i+1)%count).tap();
                    check(chosen.equals(List.of(i)));chosen.clear();
                }
            }
        }}
    }
}
""".replace("CREATE", create))
    subprocess.run(["java", str(probe)], check=True, timeout=30)
