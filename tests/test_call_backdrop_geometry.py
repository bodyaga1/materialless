"""Broadcast screen and collapsing group call share one continuous bounded surface."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
CALL = (ROOT / "GroupCallActivity.java").read_text()
STYLE = (ROOT / "Components/voip/MaterialCallStyle.java").read_text()


def test_actual_source_choosers_have_one_rotating_backdrop():
    for name in ("PrivateVideoPreviewDialog", "PrivateVideoPreviewDialogNew"):
        src = (ROOT / "Components/voip" / (name + ".java")).read_text()
        assert src.count("MaterialCallStyle.backdrop(") == 1
        assert "MaterialCallStyle.broadcastPreview(context," in src
        assert "imageView.setBackgroundColor(material.surface() | 0xff000000)" in src
        pages = java_block(src, "public Object instantiateItem(" if name == "PrivateVideoPreviewDialog" else "private void createPages(")
        assert "MaterialCallStyle.backdrop(" not in pages
        assert "MotionBackgroundDrawable" in pages
        assert "R.drawable.screencast_big" in pages
        assert "R.string.VoipVideoPrivateScreenSharing" in pages
        assert "mediaProjectionManager.createScreenCaptureIntent()" in src
    host = java_block(STYLE,"static android.widget.FrameLayout broadcastPreview(")
    assert "setOutlineProvider" in host and "setClipToOutline(true)" in host
    assert "setBackground" not in host
    backdrop = java_block(STYLE,"public static View backdrop(")
    assert "canvas.drawRect(0, 0, getWidth(), getHeight(), background)" in backdrop
    assert backdrop.count("flowers.drawBackground(")==1
    flower = java_block(STYLE,"public void drawBackground(")
    assert flower.count("draw(canvas, cookie,")==1


def test_native_group_swipe_draws_rounded_top_without_moving_controls_or_hanging_up():
    draw = java_block(CALL,"public void draw(Canvas canvas)",after="containerView = sizeNotifierFrameLayout")
    assert "usesOpaqueGroupBackdrop() && getTranslationY() > 0f" in draw
    assert "previewDialog == null" in draw and "progressToFullscreenMode == 0f" in draw
    assert "getPaddingTop()" in draw and "getPaddingLeft()" in draw
    assert "groupSheetCompactTop(progress, buttonTop, edge)" in draw
    assert "collapsingGroupClip.addRoundRect(" in draw
    assert "float right = getWidth() - left" in draw
    assert "backgroundPaddingLeft" in draw
    assert "getPaddingLeft() - left" in draw
    assert "collapsingGroupBounds.set(left, top, right, getHeight())" in draw
    assert "groupSheetCornerRadius(getTranslationY(), top, right - left, getHeight())" in draw
    assert "canvas.clipPath(collapsingGroupClip)" in draw
    assert "canvas.restoreToCount(save)" in draw
    assert "super.draw(canvas)" in draw
    translation = java_block(CALL,"public void setTranslationY(float translationY)",after="containerView = sizeNotifierFrameLayout")
    assert "if (changed && usesOpaqueGroupBackdrop()) invalidate();" in translation
    assert "setPadding(" not in draw and "requestLayout()" not in draw
    # Previous Beta19 bounded draw remains in actual onDraw, even when clipped.
    surface = java_block(CALL,"protected void onDraw(Canvas canvas)",after="containerView = sizeNotifierFrameLayout")
    assert "canvas.drawRect(0, 0, getMeasuredWidth(), getMeasuredHeight(), opaqueGroupBackgroundPaint)" in surface
    assert "canvas.drawColor(" not in surface


def test_compact_sheet_top_continuous_across_density_header_preset_and_partial_return(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    methods = "\n".join(java_block(STYLE, name) for name in (
        "public static float groupSheetCollapseProgress(",
        "public static float groupSheetCompactTop(",
        "public static float groupSheetCornerRadius(",
    ))
    src = tmp_path / "CallCollapseProbe.java"
    src.write_text("""
class CallCollapseProbe {
    static double density;
    static int dp(int d){return (int)Math.ceil(d*density);}
""" + methods + """
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        for(double d : new double[]{.75,1,1.1,1.25,2,2.625,4}) {
            density=d;
            for(int status : new int[]{0,dp(22),dp(32),dp(48)})
            for(int edge : new int[]{dp(21)/2,dp(16),dp(4)})
            for(int padding : new int[]{0,dp(8)}) {
                float buttonTop=status+(dp(56)-dp(46))/2f, side=edge+padding;
                float lastTop=0;
                for(int y=0;y<=dp(80);y++) {
                    float progress=groupSheetCollapseProgress(y,status);
                    float top=groupSheetCompactTop(progress,buttonTop,side);
                    check(top>=lastTop && top<=Math.max(0,buttonTop-side));
                    check(top-lastTop<=Math.max(0,buttonTop-side)/Math.max(dp(16),status)+.001f);
                    if(y==0)check(top==0);
                    if(y>=Math.max(dp(16),status))check(Math.abs((buttonTop-top)-Math.min(buttonTop,side))<.001f);
                    // Reversing a swipe evaluates the identical function at every offset.
                    check(top==groupSheetCompactTop(groupSheetCollapseProgress(y,status),buttonTop,side));
                    for(float width : new float[]{dp(120),dp(360),dp(700)}) {
                        float radius=groupSheetCornerRadius(y,top,width,dp(560));
                        check(radius>=0 && radius<=dp(28));
                        check(radius<=y+top && radius<=width/2 && radius<=dp(560)-top);
                        if(y>=dp(28)) check(radius==dp(28));
                        if(y==0)check(radius==0);
                    }
                    lastTop=top;
                }
            }
        }
    }
}
""")
    subprocess.run([javac,"-d",str(tmp_path),str(src)],check=True)
    subprocess.run([java,"-cp",str(tmp_path),"CallCollapseProbe"],check=True)
