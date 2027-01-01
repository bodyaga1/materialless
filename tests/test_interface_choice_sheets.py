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
    assert "LocaleController.getString(R.string.Cancel), 16, colors.primary, true" in sheet
    assert "cancel.setFocusable(true)" in sheet and "sheet.addContentView(cancel)" in sheet
    assert "shape(Color.TRANSPARENT, 20, 20)" in sheet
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
    static class ColorStateList {
        final int value; ColorStateList(int value){this.value=value;}
        static ColorStateList valueOf(int value){return new ColorStateList(value);}
    }
    static class GradientDrawable extends Drawable {
        final int color,top,bottom;
        GradientDrawable(int color,int top,int bottom){this.color=color;this.top=top;this.bottom=bottom;}
    }
    static class RippleDrawable extends Drawable {
        final ColorStateList rippleColor; final GradientDrawable content,mask;
        RippleDrawable(ColorStateList color,Drawable content,Drawable mask){
            rippleColor=color;this.content=(GradientDrawable)content;this.mask=(GradientDrawable)mask;
        }
        int visibleFeedbackAlpha(boolean focused,boolean pressed){
            if(!focused&&!pressed)return 0;
            int maskAlpha=(mask==null?content.color:mask.color)>>>24;
            return (rippleColor.value>>>24)*maskAlpha/255;
        }
    }
    static class R {static class drawable {static final int baseline_check_24=1;} static class string {static final int Cancel=2;}}
    static class LocaleController {static String getString(int n){return "Cancel";}}
    static class Theme {static class ResourcesProvider {int color=7;}}
    static class Gravity {static final int CENTER_VERTICAL=1, START=2,CENTER=3;}
    static class Color {static final int TRANSPARENT=0,WHITE=0xffffffff;}
    static class TextView {
        boolean selected,checked,focusable; int fill,startPadding,endPadding,compoundPadding,minHeight; RippleDrawable background; String text; java.util.function.Consumer<TextView> click;
        TextView(String s){text=s;}
        void setGravity(int n){}void setMinHeight(int n){minHeight=n;}void setFocusable(boolean b){focusable=b;}void setPaddingRelative(int a,int b,int c,int d){startPadding=a;endPadding=c;}void setPadding(int a,int b,int c,int d){setPaddingRelative(a,b,c,d);}
        void setSelected(boolean b){selected=b;}void setBackground(Drawable d){background=(RippleDrawable)d;fill=background.content.color;}
        void setCompoundDrawablePadding(int n){compoundPadding=n;}void setCompoundDrawablesRelative(Object... d){checked=d[2]!=null;}
        void setOnClickListener(java.util.function.Consumer<TextView> l){click=l;}void tap(){click.accept(this);}
        void keyboardTap(){if(focusable)tap();}
    }
    static class ExpressiveStyle {
        int primary,surface=2,text=3;
        ExpressiveStyle(Theme.ResourcesProvider p){primary=p.color;}
        static int ink(int c){return c;}
        static int mix(int a,int b,float f){return (a+b)/2;}
        static RippleDrawable ripple(GradientDrawable a,int b){return new RippleDrawable(ColorStateList.valueOf((b&0xffffff)|0x23000000),a,null);}
        static GradientDrawable shape(int c,int a,int b){return new GradientDrawable(c,a,b);}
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
                check(result.rows.size()>=count && chosen.isEmpty());
                for(int n=0;n<count;n++){
                    TextView row=result.rows.get(n);
                    if(!row.focusable)throw new AssertionError("Appearance choice cannot receive keyboard focus on Android 7");
                    check(row.selected==(n==selected) && !row.checked&&row.minHeight>=48);
                    check(row.startPadding==20 && row.endPadding==20 && row.compoundPadding==0);
                    if(n==selected)check(row.fill==theme);
                    else check(row.fill!=theme);
                }
                check(result.rows.size()==count+1);
                TextView cancel=result.rows.get(count);
                check(cancel.text.equals("Cancel")&&cancel.focusable&&cancel.minHeight==56&&cancel.fill==Color.TRANSPARENT&&cancel.startPadding==12&&cancel.endPadding==12);
                if(cancel.background.mask==null||cancel.background.mask.color!=Color.WHITE)throw new AssertionError("Transparent sheet cancel lacks an opaque ripple mask");
                check(cancel.background.content.color==Color.TRANSPARENT&&cancel.background.content.top==20&&cancel.background.content.bottom==20);
                check(cancel.background.mask.top==20&&cancel.background.mask.bottom==20);
                check(cancel.background.visibleFeedbackAlpha(false,false)==0&&cancel.background.visibleFeedbackAlpha(true,false)==0x23&&cancel.background.visibleFeedbackAlpha(false,true)==0x23);
                check((cancel.background.rippleColor.value&0xffffff)==(theme&0xffffff));
                cancel.keyboardTap();
                result.rows.get(selected).tap();
                check(result.dismissed && chosen.isEmpty());
                for(int i=0;i<count;i++){
                    result=create(c,p,"Choice",options,selected,chosen::add);
                    result.rows.get(i).keyboardTap();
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

@pytest.mark.skipif(not shutil.which("java"), reason="Java required")
def test_centered_choice_dialog_keyboard_select_and_cancel(tmp_path):
    source = (MAIN / "settingslist/ExpressiveChoiceDialog.java").read_text()
    create = java_block(source, "public static AlertDialog create(")
    probe = tmp_path / "ChoiceDialogProbe.java"
    probe.write_text("""import java.util.*;
import java.util.function.IntConsumer;
class ChoiceDialogProbe {
    static int dp(int d){return d;}
    static class Context {Resources getResources(){return new Resources();}}
    static class Resources {Drawable getDrawable(int id){return new Drawable();}}
    static class Drawable {Drawable mutate(){return this;}void setTint(int c){}void setBounds(int a,int b,int c,int d){}}
    static class ColorStateList {
        final int value; ColorStateList(int value){this.value=value;}
        static ColorStateList valueOf(int value){return new ColorStateList(value);}
    }
    static class GradientDrawable extends Drawable {
        final int color,top,bottom;
        GradientDrawable(int color,int top,int bottom){this.color=color;this.top=top;this.bottom=bottom;}
    }
    static class RippleDrawable extends Drawable {
        final ColorStateList rippleColor; final GradientDrawable content,mask;
        RippleDrawable(ColorStateList color,Drawable content,Drawable mask){
            rippleColor=color;this.content=(GradientDrawable)content;this.mask=(GradientDrawable)mask;
        }
        int visibleFeedbackAlpha(boolean focused,boolean pressed){
            if(!focused&&!pressed)return 0;
            int maskAlpha=(mask==null?content.color:mask.color)>>>24;
            return (rippleColor.value>>>24)*maskAlpha/255;
        }
    }
    static class R {static class drawable {static final int baseline_check_24=1;} static class string {static final int Cancel=2;}}
    static class LocaleController {static String getString(int n){return "Cancel";}}
    static class Theme {static class ResourcesProvider {}}
    static class Gravity {static final int CENTER=3;}
    static class Color {static final int TRANSPARENT=0,WHITE=0xffffffff;}
    static class TextView {
        boolean selected,checked,focusable; int minHeight; CharSequence text; RippleDrawable background;
        java.util.function.Consumer<TextView> click;
        TextView(CharSequence s){text=s;}
        void setGravity(int n){}void setMinHeight(int n){minHeight=n;}void setPadding(int a,int b,int c,int d){}
        void setFocusable(boolean b){focusable=b;}void setSelected(boolean b){selected=b;}
        void setBackground(Drawable d){background=(RippleDrawable)d;}void setCompoundDrawablesRelative(Object... d){checked=d[2]!=null;}
        void setOnClickListener(java.util.function.Consumer<TextView> l){click=l;}
        void tap(){click.accept(this);}
        void keyboardTap(){if(focusable)tap();}
    }
    static class LinearLayout {
        static final int VERTICAL=1;
        List<TextView> rows=new ArrayList<>();
        LinearLayout(Context c){}
        void setOrientation(int n){}void setPadding(int a,int b,int c,int d){}
        void addView(TextView v,Object params){rows.add(v);}
    }
    static class LayoutHelper {static Object createLinear(int... params){return null;}}
    static class ExpressiveStyle {
        int primary=7,surface=2,text=3;
        ExpressiveStyle(Theme.ResourcesProvider p){}
        static int ink(int c){return c;}
        static int mix(int a,int b,float f){return (a+b)/2;}
        static RippleDrawable ripple(GradientDrawable a,int b){return new RippleDrawable(ColorStateList.valueOf((b&0xffffff)|0x23000000),a,null);}
        static GradientDrawable shape(int c,int a,int b){return new GradientDrawable(c,a,b);}
        static TextView label(Context c,CharSequence s,int size,int ink,boolean bold){return new TextView(s);}
    }
    static class AlertDialog {
        boolean showing;LinearLayout content;
        static class Builder {
            AlertDialog dialog=new AlertDialog();
            Builder(Context c,Theme.ResourcesProvider p){}
            Builder setView(LinearLayout v){dialog.content=v;return this;}
            Builder setBlurredBackground(boolean b){return this;}
            AlertDialog create(){return dialog;}
        }
        void setBackgroundColor(int c){}
        boolean isShowing(){return showing;}
        void show(){showing=true;}
        void dismiss(){showing=false;}
    }
    CREATE
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args) {
        Context c=new Context();Theme.ResourcesProvider p=new Theme.ResourcesProvider();
        String[] options={"One","Two","Three"};
        for(int selected=0;selected<options.length;selected++){
            List<Integer> chosen=new ArrayList<>();
            AlertDialog dialog=create(c,p,"Duration",options,selected,chosen::add);
            dialog.show();
            check(dialog.content.rows.size()==options.length+2,"dialog layout changed");
            check(!dialog.content.rows.get(0).focusable,"decorative title became keyboard target");
            for(int i=0;i<options.length;i++){
                TextView row=dialog.content.rows.get(i+1);
                check(row.focusable,"duration choice inaccessible to keyboard on Android 7");
                check(row.selected==(i==selected)&&row.checked==(i==selected)&&row.minHeight>=48,"selection semantics lost");
            }
            TextView cancel=dialog.content.rows.get(options.length+1);
            check(cancel.focusable&&cancel.minHeight>=48,"duration cancel inaccessible to keyboard");
            check(cancel.background.mask!=null&&cancel.background.mask.color==Color.WHITE,"Transparent dialog cancel lacks an opaque ripple mask");
            check(cancel.background.content.color==Color.TRANSPARENT&&cancel.background.content.top==24&&cancel.background.content.bottom==24,"Unfocused dialog cancel background changed");
            check(cancel.background.mask.top==24&&cancel.background.mask.bottom==24,"Dialog mask differs from existing corner radius");
            check(cancel.background.visibleFeedbackAlpha(false,false)==0&&cancel.background.visibleFeedbackAlpha(true,false)==0x23&&cancel.background.visibleFeedbackAlpha(false,true)==0x23,"Dialog focus or press feedback disappears");
            cancel.keyboardTap();dialog.content.rows.get(1).tap();
            check(!dialog.isShowing()&&chosen.isEmpty(),"cancel applied choice");
            for(int i=0;i<options.length;i++){
                dialog=create(c,p,"Duration",options,selected,chosen::add);dialog.show();
                dialog.content.rows.get(i+1).keyboardTap();
                dialog.content.rows.get((i+1)%options.length+1).tap();
                check(!dialog.isShowing()&&chosen.equals(List.of(i)),"keyboard choice failed or applied twice");
                chosen.clear();
            }
        }
    }
}
""".replace("CREATE", create))
    subprocess.run(["java", str(probe)], check=True, timeout=30)
