"""Host-side layout-wiring probe, using the QR sheet's real constructor.

Android is not rendered here. The vertical size model uses the explicit
LayoutParams, margins, and only 1dp per explicit text line as a conservative
lower bound. It tests that the application wires all actions into one
scrollable viewport instead of clipping the contents at the sheet's height.
"""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "TMessagesProj/src/main/java/app/exteraless/components/QRCodeSheet.java"
BOTTOM_SHEET = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/ActionBar/BottomSheet.java"


def test_qr_result_actions_reachable_in_landscape_and_long_text(tmp_path):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    source = SOURCE.read_text(encoding="utf-8")
    constructor = java_block(source, "public QRCodeSheet(BaseFragment")
    start = constructor.index("LinearLayout root =")
    layout = constructor[start:constructor.rindex("}")]
    # Before the fix the sheet inherits the parent's normal swipe policy;
    # after the fix exercise its actual override, including the parent gate.
    swipe_signature = "protected boolean canDismissWithSwipe()"
    parent_swipe = java_block(BOTTOM_SHEET.read_text(encoding="utf-8"), swipe_signature)
    swipe = java_block(source, swipe_signature) if swipe_signature in source else ""
    fixture = r'''
import java.util.ArrayList;
public class QrLayoutProbe {
    static final int TYPE_URL=0, TYPE_WIFI=1, TYPE_TEXT=2, TYPE_LOGIN=3;
    static final String LOGIN_TOKEN_PREFIX="tg://login?token=";
    final int type;
    final String content;
    String password="example";
    ScrollView scroll;
    View customView;
    boolean canDismissWithSwipe=true;
    final Context context=new Context();

    void build() {
        // PRODUCTION_LAYOUT
    }
    void setCustomView(View view) {customView=view;}
    // PRODUCTION_SWIPE

    QrLayoutProbe(int type,String content) {this.type=type;this.content=content;build();}
    static String getString(int resource) {return resource==R.string.Copy?"Copy":"Label";}
    int titleFor(int type) {return 1;}
    CharSequence describe() {return content;}
    Bitmap createQR(String ignored) {return new Bitmap();}
    void dismiss() {}
    void openWifiSettings(Context ignored) {}
    void copy(String content,String ignored) {}
    void acceptLoginToken() {}

    static class Context {}
    static class Bitmap {}
    static class Outline {void setRoundRect(int a,int b,int c,int d,int e) {}}
    static abstract class ViewOutlineProvider {public abstract void getOutline(View view,Outline outline);}
    static class TextUtils {static boolean isEmpty(CharSequence c){return c==null||c.length()==0;}}
    static class TypedValue {static final int COMPLEX_UNIT_DIP=1;}
    static class Gravity {static final int CENTER=17,CENTER_HORIZONTAL=1;}
    static class AndroidUtilities {static Object bold(){return null;} static int dp(int value){return value;}}
    static class Theme {
        static final int key_dialogTextBlack=1,key_dialogTextGray2=2,key_windowBackgroundWhiteBlueText4=3;
        static int getColor(int key){return key;}
    }
    static class R {
        static class string {
            static final int Open=1,QrWifiOpenSettings=2,QrWifiCopyPassword=3,QrWifiPasswordCopied=4,
                QrLoginConfirm=5,QrLoginHint=6,Allow=7,Copy=8,TextCopied=9;
        }
        static class drawable {static final int msg_openin=1,msg_settings=2,msg_copy=3,msg2_devices=4;}
    }
    static class Browser {static void openUrl(Context c,Uri uri) {}}
    static class Uri {static Uri parse(String ignored){return new Uri();}}
    static class Params {
        final int height, top, bottom;
        Params(int h,int t,int b){height=h;top=t;bottom=b;}
    }
    static class LayoutHelper {
        static final int MATCH_PARENT=-1,WRAP_CONTENT=-2;
        static Params createLinear(int w,int h,int... margins){
            int offset=margins.length==5?1:0;
            return new Params(h,margins.length>=4?margins[offset+1]:0,
                    margins.length>=4?margins[offset+3]:0);
        }
    }
    static class View {
        Params params;
        int getMeasuredWidth(){return 200;}
        int getMeasuredHeight(){return 200;}
        void setOnClickListener(Listener l){}
        int intrinsicHeight(){return 0;}
        int naturalHeight(){
            return params==null?intrinsicHeight():params.top+params.bottom+
                      (params.height>=0?params.height:intrinsicHeight());
        }
    }
    interface Listener {void onClick(View view);}
    static class LinearLayout extends View {
        static final int VERTICAL=1;
        final ArrayList<View> children=new ArrayList<>();
        LinearLayout(Context c){}
        void setOrientation(int orientation){}
        void addView(View child,Params params){child.params=params;children.add(child);}
        @Override int intrinsicHeight(){return children.stream().mapToInt(View::naturalHeight).sum();}
    }
    static class ScrollView extends View {
        View child;
        boolean nested;
        int viewport,offset;
        ScrollView(Context context){}
        void setNestedScrollingEnabled(boolean value){nested=value;}
        void setVerticalScrollBarEnabled(boolean enabled){}
        void addView(View child){this.child=child;}
        boolean canScrollVertically(int direction){
            return child!=null && (direction<0?offset>0:offset<Math.max(0,child.naturalHeight()-viewport));
        }
    }
    static class TextView extends View {
        CharSequence value="";
        TextView(Context context){}
        void setTextSize(int unit,int size){}
        void setTypeface(Object typeface){}
        void setTextColor(int color){}
        void setGravity(int gravity){}
        void setText(CharSequence text){value=text;}
        @Override int intrinsicHeight(){return value.toString().split("\n",-1).length;}
    }
    static class ImageView extends View {
        enum ScaleType{FIT_XY}
        ImageView(Context context){}
        void setScaleType(ScaleType type){}
        void setImageBitmap(Bitmap bitmap){}
        void setOutlineProvider(ViewOutlineProvider provider){}
        void setClipToOutline(boolean clip){}
    }
    static class TextCell extends TextView {
        TextCell(Context context){super(context);}
        void setTextAndIcon(CharSequence text,int icon,boolean divider){setText(text);}
        void setColors(int text,int icon){}
    }

    void assertReachable(int viewport) {
        LinearLayout root = customView instanceof ScrollView?
            (LinearLayout)((ScrollView)customView).child:(LinearLayout)customView;
        if(root==null || !(((TextView)root.children.get(root.children.size()-1)).value.equals("Copy"))) {
            throw new AssertionError("The Copy action must remain last in the same contents");
        }
        int contentHeight=root.naturalHeight();
        if(contentHeight<=viewport) {
            throw new AssertionError("Invalid fixture: cannot prove clipping even at the conservative height");
        }
        if(!(customView instanceof ScrollView)) {
            throw new AssertionError("Copy clipped: minimum sheet content="+contentHeight+
                "dp; available viewport="+viewport+"dp; custom view has no scroll container");
        }
        ScrollView view=(ScrollView)customView;
        view.viewport=viewport;
        if(!view.nested||canDismissWithSwipe()||!view.canScrollVertically(1)) {
            throw new AssertionError("Scroll must consume movement while content is clipped");
        }
        view.offset=contentHeight-viewport;
        if(canDismissWithSwipe() || !view.canScrollVertically(-1) || view.canScrollVertically(1)) {
            throw new AssertionError("At the bottom Copy must be reachable and the gesture back to the top must scroll");
        }
        view.viewport=contentHeight+10;
        view.offset=0;
        if(!canDismissWithSwipe()) {
            throw new AssertionError("A short sheet must retain the normal swipe dismissal");
        }
        canDismissWithSwipe=false;
        if(canDismissWithSwipe()) throw new AssertionError("Parent dismissal flag must still be honored");
    }
    public static void main(String[] args) {
        new QrLayoutProbe(TYPE_URL,"https://example.com").assertReachable(280);
        new QrLayoutProbe(TYPE_TEXT,"x\n".repeat(400)).assertReachable(640);
        new QrLayoutProbe(TYPE_WIFI,"Example\nexample").assertReachable(320);
    }
}
'''
    # Use a minimal parent class for the inherited flag so the override's
    # super call is compiled and exercised, not replaced with a constant.
    fixture = fixture.replace(
        "public class QrLayoutProbe {",
        "class ParentSheet { boolean canDismissWithSwipe=true; " + parent_swipe +
        " }\npublic class QrLayoutProbe extends ParentSheet {",
    ).replace("    boolean canDismissWithSwipe=true;\n", "")
    java_file = tmp_path / "QrLayoutProbe.java"
    java_file.write_text(fixture.replace("// PRODUCTION_LAYOUT", layout)
                        .replace("// PRODUCTION_SWIPE", swipe), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", str(java_file)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "QrLayoutProbe"], check=True)
