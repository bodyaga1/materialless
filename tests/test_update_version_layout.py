"""Updater version display uses the production row construction, without an Android SDK."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
UPDATER = ROOT / "TMessagesProj/src/main/java/app/exteraless/settings/MateriallessUpdateActivity.java"


def test_full_client_version_can_wrap_without_truncating_numeric_rows(tmp_path):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    source = UPDATER.read_text(encoding="utf-8")
    initializers = source[source.index("        infoRows[0] = new Row("):source.index("        for (int i = 0; i < infoRows.length;", source.index("        infoRows[0] = new Row("))]
    fixture = r"""
public class VersionRowProbe {
    final Row[] infoRows = new Row[3];
    // PRODUCTION_ROW
    void build(Context context) {
        // PRODUCTION_INITIALIZERS
    }
    static int dp(float value) { return (int)value; }
    static String tr(String ru, String en) { return ru; }
    static class Context {}
    static class View {
        static final int GONE=8;
        ViewGroup parent;
        ViewGroup.LayoutParams params;
        void setVisibility(int value) {}
    }
    static class ViewGroup extends View {
        static class LayoutParams {
            static final int MATCH_PARENT=-1, WRAP_CONTENT=-2;
            final int width, height;
            LayoutParams(int width, int height) {this.width=width;this.height=height;}
        }
    }
    static class LinearLayout extends ViewGroup {
        static final int HORIZONTAL=0, VERTICAL=1;
        LinearLayout(Context context) {}
        void setOrientation(int direction) {}
        void setGravity(int gravity) {}
        void setPadding(int l,int t,int r,int b) {}
        void addView(View child, LayoutParams params) {child.parent=this;child.params=params;}
    }
    static class Gravity {
        static final int CENTER_VERTICAL=1, CENTER=2, START=3;
    }
    static class TextUtils { enum TruncateAt { END } }
    static class TextView extends View {
        int maxWidth=Integer.MAX_VALUE, maxLines=Integer.MAX_VALUE, gravity;
        TextUtils.TruncateAt ellipsize;
        String value;
        void setMaxWidth(int width) {maxWidth=width;}
        void setMaxLines(int lines) {maxLines=lines;}
        void setEllipsize(TextUtils.TruncateAt mode) {ellipsize=mode;}
        void setText(String content) {value=content;}
        void setGravity(int gravity) {this.gravity=gravity;}
        void setPadding(int l,int t,int r,int b) {}
    }
    static TextView text(Context context,float sp,boolean bold,int lines) {
        TextView view=new TextView();view.setMaxLines(lines);view.setEllipsize(TextUtils.TruncateAt.END);return view;
    }
    static ViewGroup.LayoutParams ll(int w,int h,float weight,int l,int t,int r,int b) {
        return new ViewGroup.LayoutParams(w,h);
    }
    static class MaterialMotion { static void pressCard(View host,boolean duplicate) {} }
    static class R { static class drawable { static final int msg_info=1; } }
    static class Badge {
        final View view=new View();
        Badge(Context context) {}
        void setIcon(int icon) {}
    }
    public static void main(String[] args) {
        VersionRowProbe screen=new VersionRowProbe();
        screen.build(new Context());
        Row version=screen.infoRows[0];
        version.value.setText("1.9.5-beta.1-closed.1-998f838");
        if(version.value.parent!=version.title.parent||version.value.maxWidth!=Integer.MAX_VALUE
                ||version.value.maxLines!=Integer.MAX_VALUE||version.value.ellipsize!=null
                ||version.value.params.width!=ViewGroup.LayoutParams.WRAP_CONTENT) {
            throw new AssertionError("Full installed version is confined to the single-line numeric pill");
        }
        for(int i=1;i<screen.infoRows.length;i++){
            Row row=screen.infoRows[i];
            if(row.value.parent!=row.view||row.value.maxWidth!=104||row.value.maxLines!=1
                    ||row.value.ellipsize!=TextUtils.TruncateAt.END) {
                throw new AssertionError("Compact API and build code rows changed unnecessarily");
            }
        }
    }
}
"""
    probe = tmp_path / "VersionRowProbe.java"
    probe.write_text(fixture.replace("// PRODUCTION_ROW", java_block(source, "private final class Row"))
                     .replace("// PRODUCTION_INITIALIZERS", initializers), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "VersionRowProbe"], check=True)
