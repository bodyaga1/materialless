"""Regression: the native list ripple must be clipped to the rendered dialog card."""
from pathlib import Path
import subprocess

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
CELL = (ROOT / "org/telegram/ui/Cells/DialogCell.java").read_text()
LIST = (ROOT / "org/telegram/ui/Components/RecyclerListView.java").read_text()
STYLE = (ROOT / "app/exteraless/appearance/ChatCardStyle.java").read_text()


def test_native_ripple_is_drawn_once_in_card_space():
    draw = java_block(LIST, "private boolean drawChildWithLinkedHighlight(")
    assert "child == selectorView && child instanceof DialogCell cell && cell.isCardStyle()" in draw
    assert "getClickChildPosition(child) == selectorPosition" in draw
    assert "canvas.concat(child.getMatrix())" in draw
    assert "cell.drawCardSelector(canvas, selectorDrawable);" in draw
    assert draw.index("super.drawChild(canvas, child, drawingTime)") < draw.index("cell.drawCardSelector(")
    assert "canvas.restoreToCount(save)" in draw
    assert "if (selectorView instanceof DialogCell cell && cell.isCardStyle()) return;" in java_block(LIST, "private void drawSelectors2(")
    assert "selectorDrawable.setHotspot(event.getX(), event.getY())" in LIST
    assert "selectorDrawable.draw(canvas);" in java_block(LIST, "private void drawSelector(Canvas canvas)")
    on_draw = java_block(CELL, "protected void onDraw(Canvas canvas)", after="public void drawCardSelector(")
    assert "if (cardSelectorOutline != null) cardSelectorOutline.reset();" in on_draw
    assert "cardLast ? 1f : 0f, cardRenderedColor, selected, cardSelectorOutline, cardRadiusPreset());" in on_draw


def test_actual_card_path_radii_and_ripple_transform_match(tmp_path):
    card = java_block(STYLE, "public static void drawCard(Canvas canvas", after="/** Retain the exact")
    card += "\n" + java_block(STYLE, "public static void drawCard(Canvas canvas", after="drawCard(canvas, rect, first, last, color, selection, outline, getRadiusPreset());")
    card += "\n" + java_block(STYLE, "public static float outerRadiusDp(") + "\n" + java_block(STYLE, "public static float innerRadiusDp(")
    selector = java_block(CELL, "public void drawCardSelector(")
    source = """
class DialogCardSelectorProbe {
    static float density=1;
    static final float BIG_RADIUS_DP=28f, SMALL_RADIUS_DP=10f;
    static final int RADIUS_SUBTLE=0,RADIUS_STANDARD=1,RADIUS_ROUND=2;
    static int getRadiusPreset(){return RADIUS_STANDARD;}
    static final float[] radii=new float[8];
    static final Paint paint=new Paint();
    static class AndroidUtilities {
        static int dp(float d){return (int)Math.ceil(d*density);}
        static float lerp(float a,float b,float t){return a+(b-a)*t;}
    }
    static class RectF {
        float left,top,right,bottom;
        RectF(float l,float t,float r,float b){left=l;top=t;right=r;bottom=b;}
        float width(){return right-left;}
        float height(){return bottom-top;}
    }
    static class Rect {
        int left=11,top=31;
    }
    static class Path {
        enum Direction {CW}
        RectF bounds; float[] corners;
        void reset(){bounds=null;}
        boolean isEmpty(){return bounds==null;}
        void addRoundRect(RectF rect,float[] r,Direction d){bounds=rect;corners=r.clone();}
    }
    static class Paint {void setColor(int c){}}
    static class Canvas {
        Path drawn,clipped; float clipT,clipB,tx,ty,clipX;
        void drawPath(Path p,Paint paint){drawn=p;}
        void clipRect(float l,float t,float r,float b){check(l==0 && r==width);clipT=t;clipB=b;}
        void translate(float x,float y){tx+=x;ty+=y;}
        void clipPath(Path p){clipped=p;clipX=tx;}
    }
    static class Drawable {
        final Rect bounds=new Rect(); int draws;
        Rect getBounds(){return bounds;}
        void draw(Canvas c){draws++;check(c.clipped==c.drawn);check(c.clipX==translationX);}
    }
    static Path cardSelectorOutline;
    static boolean visibleOnScreen=true;
    static long currentDialogId=1;
    static Object customDialog;
    static int width=300;
    static float translationX=-35,translateY=7,collapseOffset=11,cardSelectorClipTop=5,cardSelectorClipBottom=92;
    static int getMeasuredWidth(){return width;}
    static void check(boolean b){if(!b)throw new AssertionError();}
    static void near(float a,float b){check(Math.abs(a-b)<.001f);}
    CARD
    SELECTOR
    public static void main(String[] args) {
        DialogCardSelectorProbe probe=new DialogCardSelectorProbe();
        for(float d:new float[]{.75f,1,1.5f,2,2.625f,3.5f}) {
            density=d;
            for(float leading:new float[]{0f,.3f,1f}) for(float last:new float[]{0f,1f})
                for(float selected:new float[]{0f,.3f,1f}) for(int compact:new int[]{50,300}) for(int radius:new int[]{0,1,2}) {
                Canvas canvas=new Canvas();
                Drawable ripple=new Drawable();
                cardSelectorOutline=new Path();
                RectF rect=new RectF(0,-translateY+collapseOffset,compact,100-translateY+collapseOffset);
                drawCard(canvas,rect,leading,last,0,selected,cardSelectorOutline,radius);
                float target=Math.min(rect.width(),rect.height())/2;
                float small=AndroidUtilities.dp(innerRadiusDp(radius)),big=AndroidUtilities.dp(outerRadiusDp(radius));
                float top=AndroidUtilities.lerp(AndroidUtilities.lerp(small,big,leading),target,selected);
                float bottom=AndroidUtilities.lerp(AndroidUtilities.lerp(small,big,last),target,selected);
                for(int i=0;i<8;i++)near(cardSelectorOutline.corners[i],i<4?top:bottom);
                probe.drawCardSelector(canvas,ripple);
                check(ripple.draws==1 && canvas.clipped==cardSelectorOutline);
                near(canvas.tx,translationX-ripple.bounds.left);
                near(canvas.ty,-ripple.bounds.top-translateY+collapseOffset);
                near(canvas.clipT,cardSelectorClipTop);near(canvas.clipB,cardSelectorClipBottom);
                visibleOnScreen=false;
                probe.drawCardSelector(canvas,ripple);
                check(ripple.draws==1);
                visibleOnScreen=true;
                cardSelectorOutline.reset();
                probe.drawCardSelector(canvas,ripple);
                check(ripple.draws==1); // no overlay for hidden/archive paths
            }
        }
    }
}
""".replace("CARD", card).replace("SELECTOR", selector)
    java = tmp_path / "DialogCardSelectorProbe.java"
    java.write_text(source)
    subprocess.run(["javac", str(java)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "DialogCardSelectorProbe"], check=True)


def test_forum_rail_highlight_changes_color_not_card_outline():
    draw = java_block(CELL, "protected void onDraw(Canvas canvas)", after="public void drawCardSelector(")
    highlight = java_block(draw, "if (forumRailSelected && inForumRail)")
    assert "cardRenderedColor = ColorUtils.blendARGB" in highlight
    assert "selected =" not in highlight
    assert "float selected = cardSelection.set(cardChecked)" in draw
    assert "cardRenderedColor, selected, cardSelectorOutline, cardRadiusPreset()" in draw
