from pathlib import Path
import subprocess
from java_source import java_block

SOURCE = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/tw/nekomimi/nekogram/ui/components/GroupedIconsView.java"

def test_grouped_action_row_distributes_space_evenly(tmp_path):
    method = java_block(SOURCE.read_text(), "protected void onLayout(boolean changed")
    probe = tmp_path / "IconSpacing.java"
    probe.write_text("""
class View {
    static final int LAYOUT_DIRECTION_RTL = 1;
    int width, left;
    View(int w) { width = w; }
    int getMeasuredWidth() { return width; }
    int getLeft() { return left; }
    void offsetLeftAndRight(int x) { left += x; }
}
class Row {
    View[] children;
    boolean rtl;
    int getChildCount() { return children.length; }
    View getChildAt(int i) { return children[i]; }
    int getLayoutDirection() { return rtl ? 1 : 0; }
    protected void onLayout(boolean c,int l,int t,int r,int b) {}
}
public class IconSpacing extends Row {
METHOD
    public static void main(String[] args) {
        for (int w=192; w<801; w++) for (boolean rtl:new boolean[]{false,true}) {
            IconSpacing row=new IconSpacing();
            row.rtl=rtl;
            row.children=new View[]{new View(48),new View(48),new View(48),new View(48)};
            row.onLayout(true,0,0,w,56);
            int last=0; int min=999, max=0;
            for(int i=0;i<4;i++) {
                View v=row.children[rtl?3-i:i];
                int gap=v.left-last;
                min=Math.min(min,gap); max=Math.max(max,gap);
                last=v.left+v.width;
            }
            min=Math.min(min,w-last); max=Math.max(max,w-last);
            if(min<0 || max-min>1) throw new AssertionError(w+" "+rtl);
        }
    }
}
""".replace("METHOD",method))
    subprocess.run(["javac", "-d", str(tmp_path), str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "IconSpacing"], check=True)
