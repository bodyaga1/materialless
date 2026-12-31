"""Run the shared profile/studio grid binder with real style encoding."""
from pathlib import Path
import subprocess
import shutil

import pytest
from java_source import java_block

SRC = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/settingslist"


@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_action_grid_follows_selected_layout_for_all_action_types(tmp_path):
    binder = java_block((SRC / "ExpressiveProfile.java").read_text(), "public void bindTiles(LinearLayout grid)")
    (tmp_path / "GridCheck.java").write_text("""
import java.util.*;
import app.exteraless.settingslist.ProfileStudioStyle;

public class GridCheck {
    static final int MATCH_PARENT = -1, WRAP_CONTENT = -2, CARD_GAP_DP = 12;
    static final int KEY_EDIT_INFO=16, KEY_LEAVE=9, KEY_STORY=12;
    static class Config { float fontScale=1; }
    static class Resources {
        final Config config=new Config();
        Config getConfiguration() { return config; }
    }
    static class LinearLayout {
        static final int VERTICAL = 1;
        static class LayoutParams {
            int width, height, margin, top;
            float weight;
            void setMarginStart(int value) { margin = value; }
        }
        final List<LinearLayout> children = new ArrayList<>();
        final List<LayoutParams> params = new ArrayList<>();
        final Resources resources=new Resources();
        Resources getResources() { return resources; }
        int key, orientation;
        LinearLayout(Object context) {}
        Object getContext() { return null; }
        void removeAllViews() { children.clear(); params.clear(); }
        void setOrientation(int value) { orientation = value; }
        void setPadding(int l, int t, int r, int b) {}
        int getChildCount() { return children.size(); }
        void addView(LinearLayout child, LayoutParams lp) { children.add(child); params.add(lp); }
    }
    static int dp(int value) { return value; }
    static LinearLayout.LayoutParams row(int w, int h, float weight, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams();
        p.width=w; p.height=h; p.weight=weight; p.top=top; return p;
    }
    static LinearLayout tile(Object ctx, int key) {
        LinearLayout result = new LinearLayout(ctx); result.key=key; return result;
    }
    int studioStyle;
    final ArrayList<Integer> tiles = new ArrayList<>();
""" + binder + """
    void check(LinearLayout grid, boolean list) {
        studioStyle = ProfileStudioStyle.withList(studioStyle, list);
        bindTiles(grid);
        int columns = list ? 1 : 2;
        if (grid.getChildCount() != (tiles.size()+columns-1)/columns)
            throw new AssertionError("incorrect row count: " + tiles);
        int index=0;
        for (int i=0; i<grid.getChildCount(); i++) {
            LinearLayout pair=grid.children.get(i);
            if (pair.getChildCount()!=Math.min(columns,tiles.size()-index))
                throw new AssertionError("unexpected full-width tile: " + tiles);
            if (grid.params.get(i).top!=(i==0?0:CARD_GAP_DP))
                throw new AssertionError("row gap");
            for(int j=0;j<pair.getChildCount();j++) {
                if(pair.children.get(j).key!=tiles.get(index++))
                    throw new AssertionError("action lost/reordered");
                LinearLayout.LayoutParams lp=pair.params.get(j);
                if(lp.width!=0 || lp.weight!=1 || lp.margin!=(j==0?0:CARD_GAP_DP))
                    throw new AssertionError("unequal columns or bad spacing");
            }
        }
    }
    public static void main(String[] args) {
        GridCheck g=new GridCheck();
        LinearLayout grid=new LinearLayout(null);
        // Every combination of action keys, including Story/Edit/Leave and
        // repeated grid -> list -> grid rebinding of the same view.
        g.tiles.add(KEY_STORY); g.tiles.add(KEY_EDIT_INFO);
        for(float fontScale:new float[]{1,1.4f,2}) {
            grid.resources.config.fontScale=fontScale;
            g.check(grid,false); g.check(grid,true); g.check(grid,false);
        }
        int[] keys={1,6,5,2,10,11,KEY_STORY,3,4,14,15,17,13,KEY_EDIT_INFO,8,30,KEY_LEAVE};
        grid.resources.config.fontScale=1;
        for(int mask=0;mask<(1<<keys.length);mask++) {
            g.tiles.clear();
            for(int i=0;i<keys.length;i++) if((mask&(1<<i))!=0)g.tiles.add(keys[i]);
            g.studioStyle=ProfileStudioStyle.pack(2,4,3,false);
            g.check(grid,false); g.check(grid,true); g.check(grid,false);
        }
    }
}
""")
    subprocess.run(["javac", "-d", str(tmp_path), str(SRC / "ProfileStudioStyle.java"),
                    str(tmp_path / "GridCheck.java")], check=True, timeout=30)
    subprocess.run(["java", "-Xmx128m", "-cp", str(tmp_path), "GridCheck"], check=True, timeout=30)


def test_same_grid_binder_used_by_live_profile_and_studio():
    root = SRC.parents[2]
    profile = (root / "org/telegram/ui/ProfileActivity.java").read_text()
    preview = (SRC / "ProfileStudioPreview.java").read_text()
    assert "expressiveProfile.bindTiles((LinearLayout) holder.itemView)" in profile
    assert "renderer.bindTiles(tiles)" in preview
    binder = java_block((SRC / "ExpressiveProfile.java").read_text(), "public void bindTiles(LinearLayout grid)")
    assert "ProfileStudioStyle.list(studioStyle)" in binder
    assert "fontScale" not in binder
