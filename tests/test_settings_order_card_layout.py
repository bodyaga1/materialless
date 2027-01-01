"""The reorder editor should fit measured labels and keep uniform drag slots."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

SOURCE = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/settings/MaterialSettingsListActivity.java"


@pytest.mark.skipif(not shutil.which("java"), reason="Java source launcher required")
def test_order_card_measures_uniform_rows_without_clipping(tmp_path):
    source = SOURCE.read_text()
    # Read the production row parameters. Before the fix the stock LinearLayout
    # had no specialized measure pass and the explicit 56dp clipped tall labels.
    row_params = next(line.strip() for line in source.splitlines() if "LinearLayout.LayoutParams rowParams =" in line)
    measure = (java_block(source, "protected void onMeasure(", "private final class OrderList")
               if "private final class OrderList" in source else "")
    probe = tmp_path / "OrderLayoutProbe.java"
    probe.write_text("""
import java.util.ArrayList;
class OrderLayoutProbe {
    static final int ROW_DP = 56;
    static int dp(float v) { return Math.round(v); }
    static class ViewGroup {
        static class LayoutParams {
            static final int WRAP_CONTENT = -2;
            int width, height;
            LayoutParams(int w, int h) { width = w; height = h; }
        }
    }
    static class View {
        int wanted, measured;
        ViewGroup.LayoutParams lp;
        View(int height, ViewGroup.LayoutParams lp) { wanted = height; this.lp = lp; }
        ViewGroup.LayoutParams getLayoutParams() { return lp; }
        int getMeasuredHeight() { return measured; }
        void forceLayout() {}
        void measure() { measured = lp.height == ViewGroup.LayoutParams.WRAP_CONTENT ? wanted : lp.height; }
    }
    static class LinearLayout {
        static class LayoutParams extends ViewGroup.LayoutParams {
            LayoutParams(int w, int h) { super(w, h); }
        }
        final ArrayList<View> children = new ArrayList<>();
        protected void onMeasure(int width, int height) {
            for (View child : children) child.measure();
        }
    }
    final ArrayList<View> rowViews = new ArrayList<>();
    final class OrderList extends LinearLayout {
        MEASURE
    }
    final OrderList list = new OrderList();
    View add(int desiredHeight) {
        PARAMS
        View v = new View(Math.max(dp(ROW_DP), desiredHeight), rowParams);
        rowViews.add(v); list.children.add(v); return v;
    }
    void verify(int expected) {
        list.onMeasure(320, 0);
        for (View row : rowViews) {
            if (row.getMeasuredHeight() < row.wanted || row.getMeasuredHeight() != expected)
                throw new AssertionError("clipped label/unequal drag slot: " + row.getMeasuredHeight() + " wanted " + row.wanted + " expected " + expected);
        }
    }
    public static void main(String[] args) {
        OrderLayoutProbe p = new OrderLayoutProbe();
        View a = p.add(48);
        View b = p.add(50);
        View c = p.add(55);
        p.verify(56); // normal one-line and two-line labels
        View heading = new View(28, new LinearLayout.LayoutParams(-1, -2));
        p.list.children.add(1, heading);
        a.wanted = 82;
        b.wanted = 110; // narrow width with a large, wrapped title + detail
        c.wanted = 62;
        p.verify(110);
        if (heading.measured != 28) throw new AssertionError("heading was resized");
        a.wanted = b.wanted = c.wanted = 56;
        p.verify(56); // a subsequent wider/font-smaller layout shrinks again
        p.rowViews.clear();
        p.list.children.clear(); p.verify(56);
    }
}
""".replace("MEASURE", measure).replace("PARAMS", row_params))
    subprocess.run(["java", str(probe)], check=True, timeout=30)
