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
    draw=java_block(bottom,"private void drawComposer(@NonNull Canvas canvas)")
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


def test_connected_surfaces_morph_without_overlap_or_hit_target_changes(tmp_path):
    """Run the actual connected renderer against lightweight Canvas/glyph probes."""
    source = (ROOT / "app/exteraless/appearance/HeaderButtonPills.java").read_text()
    actual = "\n".join(line for line in source.splitlines() if not line.startswith(("package ", "import ")))
    actual = actual.replace("public final class HeaderButtonPills", "final class HeaderButtonPills")
    probe = tmp_path / "ConnectedButtons.java"
    probe.write_text("""import java.util.*;
    class View {float tx;int writes;void setTranslationX(float x){tx=x;writes++;}}
    class Paint {static final int ANTI_ALIAS_FLAG=1;Paint(int f){}void setColor(int c){}void setAlpha(int a){}}
    class Color {static int alpha(int c){return 255;}}
    class RectF {
        float l,t,r,b;
        void set(float l,float t,float r,float b){this.l=l;this.t=t;this.r=r;this.b=b;}
        RectF copy(){RectF x=new RectF();x.set(l,t,r,b);return x;}
    }
    class Path {
        enum Direction {CW}
        RectF box;float[] corners;
        void rewind(){}
        void addRoundRect(RectF r,float[] corners,Direction dir){box=r.copy();this.corners=corners.clone();}
    }
    class Canvas {
        record Shape(RectF rect,float left,float right){}
        List<Shape> shapes=new ArrayList<>();
        void drawRoundRect(RectF r,float x,float y,Paint p){shapes.add(new Shape(r.copy(),x,x));}
        void drawPath(Path p,Paint fill){shapes.add(new Shape(p.box.copy(),p.corners[0],p.corners[2]));}
    }
    class Theme {interface ResourcesProvider{}}
    class AndroidUtilities {static int dp(int d){return d;}}
    class ChatHeaderUiHelper {
        static float cap=23;
        static int getHeaderButtonFillColor(Theme.ResourcesProvider p){return 0xff222222;}
        static float localCornerRadius(Theme.ResourcesProvider p,float r){return Math.min(cap,r);}
        static int getHeaderOutlineColor(Theme.ResourcesProvider p){return 0;}
        static void drawHeaderOutline(Canvas c,Paint paint,RectF rect,float r,int color,float a){}
    }
    """ + actual + """
    class ConnectedButtons {
        static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
        static Canvas frame(HeaderButtonPills group,View[] icons,float[] presses,float[] alphas,boolean rtl,int distance,float radius) {
            group.reset();
            for(int j=0;j<icons.length;j++){
                int i=rtl?icons.length-j-1:j;
                group.add(i*distance,radius,23,alphas[i],presses[i],icons[i]);
            }
            Canvas c=new Canvas();group.draw(c,30,1,null);return c;
        }
        public static void main(String[] args) {
            HeaderButtonPills g=new HeaderButtonPills();View[] icons={new View(),new View(),new View()};
            Canvas rest=frame(g,icons,new float[]{0,0,0},new float[]{1,1,1},false,52,23);
            check(rest.shapes.size()==3,"each connected control owns one shape");
            check(rest.shapes.get(0).left()==23 && rest.shapes.get(0).right()==6,"leading corner contract");
            check(rest.shapes.get(1).left()==6 && rest.shapes.get(1).right()==6,"middle corner contract");
            check(rest.shapes.get(2).left()==6 && rest.shapes.get(2).right()==23,"trailing corner contract");
            float seam=rest.shapes.get(0).rect().r;
            // Popup takes the middle anchor's paint. Its slot and neighbour seams
            // remain exactly where they were; the overlay can start at those bounds.
            g.reset();
            g.add(0,23,23,1,0,icons[0]);
            g.add(52,23,23,0,0,icons[1],true);
            g.add(104,23,23,1,0,icons[2]);
            Canvas popup=new Canvas();g.draw(popup,30,1,null);
            RectF anchor=new RectF();
            check(popup.shapes.size()==2 && g.getBounds(52,anchor),"overlay lost reserved anchor bounds");
            check(anchor.l==rest.shapes.get(1).rect().l&&anchor.r==rest.shapes.get(1).rect().r,"popup starts at wrong rectangle");
            check(popup.shapes.get(0).rect().r==seam&&popup.shapes.get(1).rect().l==rest.shapes.get(2).rect().l,
                "neighbour jumped after popup took anchor");
            for(int step=0;step<=20;step++){
                float p=step/20f;Canvas c=frame(g,icons,new float[]{p,0,0},new float[]{1,1,1},false,52,23);
                check(c.shapes.get(0).rect().r>=seam,"press expanded away from the adjacent button");
                check(c.shapes.get(0).rect().r<=seam+5.01f,"unbounded press width");
                check(c.shapes.get(1).rect().l-c.shapes.get(0).rect().r>=1.99f,"seam overlap");
                for(Canvas.Shape shape:c.shapes)check(shape.rect().b-shape.rect().t==46,"row height changed on press");
            }
            check(Math.abs(icons[1].tx)>.5f && Math.abs(icons[1].tx)<=5,"neighbour glyph never followed the morph");
            Random rng=new Random(9);
            for(boolean rtl:new boolean[]{false,true})for(int size:new int[]{24,36,52})for(int k=0;k<500;k++){
                float[] press={rng.nextFloat(),rng.nextFloat(),rng.nextFloat()};
                float[] alpha={.05f+rng.nextFloat()*.95f,.05f+rng.nextFloat()*.95f,.05f+rng.nextFloat()*.95f};
                Canvas c=frame(g,icons,press,alpha,rtl,size,Math.min(23,size/2f));
                check(c.shapes.size()==3,"narrow action mode dropped a button");
                for(int i=1;i<c.shapes.size();i++)check(c.shapes.get(i).rect().l>=c.shapes.get(i-1).rect().r+1.99f,"reordered/fading seam overlaps");
                for(Canvas.Shape sh:c.shapes)check(sh.rect().b-sh.rect().t==46&&sh.rect().r>sh.rect().l,"invalid narrow selection shape");
            }
            ChatHeaderUiHelper.cap=5;Canvas custom=frame(g,icons,new float[]{1,0,0},new float[]{1,1,1},false,52,23);
            for(Canvas.Shape shape:custom.shapes)check(shape.left()<=5&&shape.right()<=5,"local radius overriden");
            g.reset();g.draw(new Canvas(),30,0,null);
            for(View icon:icons)check(icon.tx==0,"hidden/search mode retained glyph shift");
            frame(g,icons,new float[]{1,0,0},new float[]{1,1,1},false,52,23);g.clear();
            for(View icon:icons)check(icon.tx==0,"detached mode retained glyph shift");
        }
    }""")
    subprocess.run(["javac", str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "ConnectedButtons"], check=True)
    item=(ROOT/"org/telegram/ui/ActionBar/ActionBarMenuItem.java").read_text()
    press=java_block(item, "public void setPressed(boolean pressed)")
    assert "MaterialSpring.Speed.FAST" in press and "animateTo(pressed ? 1f : 0f)" in press
    assert "super.setPressed(pressed)" in press
    assert "usesConnectedHeaderPress()" in press
