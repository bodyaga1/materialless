"""Grouping is permanent for the materialless redesign, not a restored user flag."""
from pathlib import Path
import subprocess
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"


def test_header_grouping_ignores_saved_false(tmp_path):
    source = (ROOT / "app/exteraless/features/BuiltInFeatures.java").read_text()
    method = java_block(source, "public static boolean groupHeaderButtons()")
    probe = tmp_path / "Grouping.java"
    probe.write_text("""class Grouping {
        static boolean redesign;
        static boolean redesignsEnabled(){return redesign;}
        static boolean original; static boolean headerRedesignsEnabled(){return redesign&&!original;}
        """ + method + """
        public static void main(String[] args) {
            redesign=true; if(!groupHeaderButtons())throw new AssertionError();
            original=true; if(groupHeaderButtons())throw new AssertionError(); original=false;
            redesign=false; if(groupHeaderButtons())throw new AssertionError();
        }
    }""")
    subprocess.run(["javac",str(probe)],check=True)
    subprocess.run(["java","-cp",str(tmp_path),"Grouping"],check=True)
    settings=(ROOT/"app/exteraless/settings/MateriallessSettingsActivity.java").read_text()
    assert 'toggle("groupHeaderButtons"' not in settings
    bar=(ROOT/"org/telegram/ui/ActionBar/SimpleActionBar.java").read_text()
    assert "final boolean groupActions = !individualActions && solidButtons" in bar

def test_header_surface_and_blur_scope_are_independent(tmp_path):
    header = (ROOT / "app/exteraless/appearance/HeaderPlate.java").read_text()
    draw = java_block(header, "protected void onDraw(Canvas canvas)")
    probe = tmp_path / "Surface.java"
    probe.write_text("""class Surface {
        static class Canvas {}
        static class BuiltInFeatures {
            static boolean stack, blur, surface, bottom, inputBlur;
            static boolean chatHeaderStackBlur(){return stack;}
            static boolean headerPlateBlur(){return blur;}
            static boolean headerSurface(){return surface;}
            static boolean headerPlate(){return false;}
            static boolean bottomSurface(){return bottom;}
            static boolean inputPlateBlur(){return inputBlur;}
        }
        static class ChatHeaderUiHelper {static boolean isSeparateButtonsStyle(){return true;}
            static int getPlateBottomRadius(){return 28;}static int getInputEdgeMargin(){return 14;}}
        static class InputPlate {static int surfaceColor(){return 0;}}
        static class AndroidUtilities {static int dp(int d){return d;}}
        boolean drawBackdrop=true, roundedTop, chatHeaderStack=true, edgeOnly=true;
        float plateBottom=240, chatHeaderBottom=100;int fillAlpha=199;
        static float BOTTOM_RADIUS_PX_1080=102;
        int getWidth(){return 400;}static int chatStackFadeTail(){return 18;}
        class Plate {
            int calls, end, fade; boolean fill,blur;
            void drawEdgeBlur(Canvas c,int l,int t,int r,int b,boolean edge,boolean blur,int fade){
                calls++;end=b;this.blur=blur;this.fade=fade;fill=false;
            }
            void draw(Canvas c,int l,int t,int r,int b,float top,float bottom,int color,int alpha,boolean blur){
                calls++;end=b;this.blur=blur;fill=true;
            }
        }
        Plate plate=new Plate();
        """ + draw.replace("org.telegram.messenger.AndroidUtilities", "AndroidUtilities") + """
        static void check(boolean b){if(!b)throw new AssertionError();}
        public static void main(String[] args) {
            for(int flags=0;flags<8;flags++){
                Surface p=new Surface();BuiltInFeatures.surface=(flags&1)!=0;
                BuiltInFeatures.blur=(flags&2)!=0;BuiltInFeatures.stack=(flags&4)!=0;
                p.onDraw(new Canvas());
                boolean active=BuiltInFeatures.surface||BuiltInFeatures.blur||BuiltInFeatures.stack;
                check(p.plate.calls==(active?1:0));
                if(active){check(p.plate.fill==BuiltInFeatures.surface);
                    check(p.plate.blur==(BuiltInFeatures.blur||BuiltInFeatures.stack));
                    check(p.plate.end==(BuiltInFeatures.stack?240:100));}
            }
        }
    }""")
    subprocess.run(["javac",str(probe)],check=True)
    subprocess.run(["java","-cp",str(tmp_path),"Surface"],check=True)


def test_bottom_surface_and_blur_are_reachable_in_chat():
    chat=(ROOT/"org/telegram/ui/ChatActivity.java").read_text()
    bottom=(ROOT/"org/telegram/ui/Components/chat/ChatInputViewsContainer.java").read_text()
    assert "BuiltInFeatures.bottomSurface()" in chat[chat.index("final var plateFactory"):chat.index("final var plateFactory")+650]
    draw=java_block(bottom,"protected void dispatchDraw(@NonNull Canvas canvas)",after="private final Rect tmpRect")
    assert "final boolean drawSurface = drawInputBackground" in draw
    assert "&& app.exteraless.features.BuiltInFeatures.bottomSurface();" in draw
    assert "if (drawSurface && actionPlate != null)" in draw
    assert "Math.max(actionPlateVisibility, composer)" in draw
    assert "actionPlate.drawEdgeBlur" in draw


def test_unified_surface_preferences_keep_legacy_values_and_apply_atomically(tmp_path):
    source = (ROOT / "app/exteraless/features/BuiltInFeatures.java").read_text()
    methods = "\n".join(java_block(source, key) for key in (
        "public static boolean headerPlateBlur()", "public static boolean chatHeaderStackBlur()",
        "public static int headerBlurMode()", "public static void setHeaderSurfaceOptions(",
        "public static void setComposerSurfaceOptions("))
    probe = tmp_path / "SurfacePreferences.java"
    probe.write_text("""import java.util.*;
    class SurfacePreferences {
        static final String HEADER_SURFACE="header_surface",HEADER_PLATE="header_plate",
            HEADER_PLATE_BLUR="header_plate_blur",CHAT_HEADER_STACK_BLUR="chat_header_stack_blur",
            BOTTOM_SURFACE="bottom_surface",INPUT_PLATE="input_plate",INPUT_PLATE_BLUR="input_plate_blur";
        static boolean redesign=true;
        static Map<String,Boolean> values=new HashMap<>();
        static int commits;
        static boolean redesignsEnabled(){return redesign;}
        static boolean original; static boolean headerRedesignsEnabled(){return redesign&&!original;}
        static boolean bool(String key,boolean fallback){return values.getOrDefault(key,fallback);}
        static class Prefs {
            Prefs edit(){return this;}
            Map<String,Boolean> staged=new HashMap<>();
            Prefs putBoolean(String key, boolean value){staged.put(key,value);return this;}
            void apply(){values.putAll(staged);commits++;}
        }
        static Prefs prefs(){return new Prefs();}
    """ + methods + """
        static void check(boolean b){if(!b)throw new AssertionError();}
        public static void main(String[] args) {
            check(headerBlurMode()==2);
            for(int flags=0;flags<4;flags++){
                values.put(HEADER_PLATE_BLUR,(flags&1)!=0);
                values.put(CHAT_HEADER_STACK_BLUR,(flags&2)!=0);
                check(headerBlurMode()==((flags&2)!=0?2:(flags&1)!=0?1:0));
            }
            check(commits==0); // merely opening a picker never writes preferences
            for(int i=0;i<3;i++){
                setHeaderSurfaceOptions(i==1,i==2,i);
                check(headerBlurMode()==i);
                check(values.get(HEADER_SURFACE)==(i==1));
                check(values.get(HEADER_PLATE)==(i==2));
                check(values.get(HEADER_PLATE_BLUR)==(i>0));
                check(values.get(CHAT_HEADER_STACK_BLUR)==(i==2));
            }
            check(commits==3);
            setHeaderSurfaceOptions(false,false,4); check(commits==3);
            for(int flags=0;flags<8;flags++){
                setComposerSurfaceOptions((flags&1)!=0,(flags&2)!=0,(flags&4)!=0);
                check(values.get(BOTTOM_SURFACE)==((flags&1)!=0));
                check(values.get(INPUT_PLATE)==((flags&2)!=0));
                check(values.get(INPUT_PLATE_BLUR)==((flags&4)!=0));
            }
            check(commits==11);
            original=true;check(headerBlurMode()==0); check(commits==11); original=false;check(headerBlurMode()==2);
            redesign=false;check(headerBlurMode()==0);
        }
    }""")
    subprocess.run(["javac",str(probe)],check=True)
    subprocess.run(["java","-cp",str(tmp_path),"SurfacePreferences"],check=True)
