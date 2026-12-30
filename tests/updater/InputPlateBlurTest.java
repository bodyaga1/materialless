public class InputPlateBlurTest {
    static class View { void invalidate(){} }
    static class ChatActivityEnterView extends View {
        boolean inParent, isStories;
        boolean hasForwardPlateInParent(){return inParent;}
        int getWidth(){return 900;} int getHeight(){return 120;}
    }
    static class Canvas {
        int depth, color, strokes, blurredFrames;
        boolean hardware = true;
        int save(){return ++depth;}
        int saveLayer(int l,int t,int r,int b,Paint paint){return save();}
        int saveLayerAlpha(int l,int t,int r,int b,int alpha){return save();}
        void drawRect(int l,int t,int r,int b,Paint paint){color=paint.color;}
        void translate(float x,float y){}
        void drawRenderNode(RenderNode node){blurredFrames++;}
        void restoreToCount(int to){if(to>depth)throw new AssertionError(); depth=to-1;}
        void clipPath(Path path){} void drawPaint(Paint paint){color=paint.color;}
        void drawPath(Path path, Paint paint){strokes++;}
        boolean isHardwareAccelerated(){return hardware;}
    }
    static class RectF {float left,top,right,bottom;void set(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;}}
    static class Path {enum Direction {CW}void addRoundRect(RectF rect,float[] radii,Direction direction){} void rewind(){}}
    static class Shader {enum TileMode{CLAMP}}
    @interface TargetApi {int value();}
    static class RenderEffect {
        static RenderEffect createBlurEffect(float x,float y,Shader.TileMode mode){return new RenderEffect();}
    }
    static class RenderNode {
        RenderNode(String name){}
        void setPosition(int l,int t,int r,int b){}
        void setRenderEffect(RenderEffect effect){}
        Canvas beginRecording(){return new Canvas();}
        void endRecording(){}
    }
    static class LinearGradient extends Shader {static int created; LinearGradient(int x,int y,int x2,int y2,int[] colors,float[] stops,TileMode mode){created++;}}
    static class PorterDuff {enum Mode{DST_IN}}
    static class PorterDuffXfermode {PorterDuffXfermode(PorterDuff.Mode mode){}}
    static class Paint {void setXfermode(PorterDuffXfermode mode){}void setShader(Shader shader){}static int ANTI_ALIAS_FLAG=1;enum Style{STROKE,FILL} Paint(int flags){}int color;void setColor(int c){color=c;}void setStyle(Style s){}void setStrokeWidth(float w){}}
    static class Color {static final int WHITE=-1,BLACK=0xff000000;}
    static class ColorUtils {static int blendARGB(int a,int b,float t){return a+1;}static int setAlphaComponent(int c,int a){return a<<24|c&0xffffff;}}
    static class Build {static class VERSION{static int SDK_INT=37;}}
    static class GlassEngine {static final GlassEngine settings=new GlassEngine();static GlassEngine getCurrentGlassSettings(){return settings;} boolean isBlurEnabled=true,isLiquidGlassEnabled=true;}
    static class Theme {static int key_featuredStickers_addButton;static int getColor(int k){return 0xff123456;}static boolean isCurrentThemeDark(){return true;}}
    static class AndroidUtilities {static float dpf2(float dp){return dp;}}
    interface BlurredBackgroundColorProvider {int getShadowColor();int getBackgroundColor();int getStrokeColorTop();int getStrokeColorBottom();}
    static class Drawable {int draws;void setBounds(int l,int t,int r,int b){}void draw(Canvas canvas){draws++;}}
    static class BlurredBackgroundDrawable extends Drawable {
        boolean liquid,fail,display=true;
        void setRadius(float... radius){} void setRadius(float a,float b,float c,float d,boolean z){}
        void setShadowAlpha(float alpha){} void updateColors(){}
        void setLiquidGlassEffectAllowed(boolean state){liquid=state;} boolean isLiquidGlassEffectAllowed(){return liquid;}
        boolean shouldHaveDisplayList(){return display;}
        @Override void draw(Canvas canvas){draws++; if(fail){canvas.save();throw new RuntimeException("unavailable");}}
    }
    static class BlurredBackgroundDrawableViewFactory {final BlurredBackgroundDrawable glass=new BlurredBackgroundDrawable();BlurredBackgroundDrawable create(View view,Object colors){return glass;}}
    static class State {boolean plateInDraw=true;Drawable plateDrawable=new Drawable();int plateTopInset,plateExtra,plateArgb=0xc7304050;float[] plateRadii=new float[8];PlateStyle plateGlass;BlurredBackgroundDrawableViewFactory glassFactory;}
    static class BuiltInFeatures {static boolean blur=true;static int style;static int plateStyle(){return style;}static boolean inputPlateBlur(){return blur;}}
    static class FileLog {static int failures;static void e(Throwable error){failures++;}}
    static final boolean BLUR=true;
    static final java.util.Map<ChatActivityEnterView,State> STATES=new java.util.HashMap<>();
    static State state(ChatActivityEnterView v){return STATES.computeIfAbsent(v, k -> new State());}
    static State existing(ChatActivityEnterView v){return STATES.get(v);}
    static boolean enabled(){return true;}
    static Object field(Object view,String name){return null;}
    // PRODUCTION_DRAW
    static void expect(boolean value,String message){if(!value)throw new AssertionError(message);}
    public static void main(String[] args){
        ChatActivityEnterView view=new ChatActivityEnterView();
        Canvas c=new Canvas();
        var normal=new BlurredBackgroundDrawableViewFactory();var liquid=new BlurredBackgroundDrawableViewFactory();
        setGlassFactory(view,PlateStyle.factory(normal,liquid));
        drawPlate(view,c);
        expect(normal.glass.draws==1&&c.blurredFrames==1&&c.color!=state(view).plateArgb&&c.depth==0&&c.strokes==0,"classic edge blur");
        view.inParent=true;
        drawPlate(view,c);
        expect(normal.glass.draws==1&&state(view).plateDrawable.draws==0,"double forward plate");
        view.inParent=false;
        view.isStories=true;
        drawPlate(view,c);
        expect(normal.glass.draws==1&&state(view).plateDrawable.draws==0,"global chat plate must never draw on story reply");
        view.isStories=false;
        BuiltInFeatures.blur=false;
        drawPlate(view,c);
        expect(normal.glass.draws==1&&state(view).plateDrawable.draws==1,"disabled blur");
        BuiltInFeatures.blur=true;BuiltInFeatures.style=1;
        setGlassFactory(view,PlateStyle.factory(normal,liquid));
        drawPlate(view,c);
        expect(liquid.glass.liquid&&liquid.glass.draws==1&&c.color>>>24==132,"liquid factory or tint");
        GlassEngine.settings.isLiquidGlassEnabled=false;
        drawPlate(view,c);
        expect(!liquid.glass.liquid&&c.color>>>24==213,"power saver fallback");
        BuiltInFeatures.style=2;GlassEngine.settings.isLiquidGlassEnabled=true;
        drawPlate(view,c);
        expect(!liquid.glass.liquid&&c.color>>>24==213&&c.strokes==3,"frost");
        c.hardware=false;drawPlate(view,c);
        expect(c.color>>>24==255&&liquid.glass.draws==3,"software fallback");
        c.hardware=true;GlassEngine.settings.isBlurEnabled=false;drawPlate(view,c);
        expect(c.color>>>24==255&&liquid.glass.draws==3,"no capture");
        GlassEngine.settings.isBlurEnabled=true;liquid.glass.fail=true;
        drawPlate(view,c);drawPlate(view,c);
        expect(c.depth==0&&c.color>>>24==255&&FileLog.failures==1,"canvas or repeated failure");
        setGlassFactory(view,normal);drawPlate(view,c);
        expect(normal.glass.draws==2&&c.color>>>24==213,"new factory after failure");
        normal.glass.display=false;drawPlate(view,c);
        expect(c.depth==0&&c.color>>>24==255,"static source");
        var edgeFactory = new BlurredBackgroundDrawableViewFactory();
        PlateStyle edge = new PlateStyle(view, edgeFactory);
        edge.drawEdgeBlur(c, 0, 0, 900, 120, true, false);
        expect(edgeFactory.glass.draws == 0 && c.depth == 0, "Disabled edge blur");
        edge.drawEdgeBlur(c, 0, 0, 900, 120, false, true);
        expect(edgeFactory.glass.draws == 1 && c.depth == 0, "Edge blur draws and restores the canvas");
        int masks = LinearGradient.created;
        edge.drawEdgeBlur(c, 0, 0, 900, 120, false, true);
        expect(LinearGradient.created == masks, "Reuses an unchanged edge mask");
        edge.drawEdgeBlur(c, 0, 0, 900, 125, false, true);
        expect(LinearGradient.created == masks + 1, "Recreates the mask when its height changes");
        System.out.println("Input plate blur setting: all checks passed");
    }
}
