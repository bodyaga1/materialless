"""Render actual Bloom geometry on a lightweight JVM Canvas recorder.

This is a geometry/lifecycle check and a representative palette preview, not
an Android hardware-rendered screenshot. Uses the bundled flower asset.
"""
import os
import shutil
import subprocess
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main"
HERO = MAIN / "java/app/exteraless/onboarding/OnboardingHeroView.java"
ASSET = MAIN / "res/drawable-nodpi/logo_flower_transparent.png"

STUBS = {
    "android/content/res/Configuration.java": """
package android.content.res;
public class Configuration { public int screenHeightDp = 800; }
""",
    "android/content/res/Resources.java": """
package android.content.res;
public class Resources {
    public final Configuration config = new Configuration();
    public Configuration getConfiguration() { return config; }
}
""",
    "android/content/Context.java": """
package android.content;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
public class Context {
    public final Resources resources = new Resources();
    public Resources getResources() { return resources; }
    public Drawable getDrawable(int id) { return new Drawable(); }
}
""",
    "android/graphics/Shader.java": """
package android.graphics;
public class Shader { public enum TileMode { CLAMP } }
""",
    "android/graphics/LinearGradient.java": """
package android.graphics;
public class LinearGradient extends Shader {
    float x0, y0, x1, y1; int c0, c1;
    public LinearGradient(float x0, float y0, float x1, float y1, int c0, int c1, TileMode mode) {
        this.x0=x0; this.y0=y0; this.x1=x1; this.y1=y1; this.c0=c0; this.c1=c1;
    }
}
""",
    "android/graphics/Paint.java": """
package android.graphics;
public class Paint {
    public static final int ANTI_ALIAS_FLAG = 1;
    public enum Style { FILL, STROKE }
    public enum Cap { ROUND }
    int color; float width = 1; Style style = Style.FILL; Shader shader;
    public Paint(int flags) {}
    public void setColor(int value) { color = value; }
    public void setShader(Shader value) { shader = value; }
    public void setStyle(Style value) { style = value; }
    public void setStrokeCap(Cap value) {}
    public void setStrokeWidth(float value) { width = value; }
}
""",
    "android/graphics/Path.java": """
package android.graphics;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
public class Path {
    public enum Direction { CW }
    final Path2D.Float value = new Path2D.Float();
    public void reset() { value.reset(); }
    public void moveTo(float x,float y) { value.moveTo(x,y); }
    public void lineTo(float x,float y) { value.lineTo(x,y); }
    public void quadTo(float x,float y,float a,float b) { value.quadTo(x,y,a,b); }
    public void close() { value.closePath(); }
    public void addRoundRect(float l,float t,float r,float b,float rx,float ry,Direction d) {
        value.append(new RoundRectangle2D.Float(l,t,r-l,b-t,2*rx,2*ry), false);
    }
}
""",
    "android/graphics/Canvas.java": """
package android.graphics;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import javax.imageio.ImageIO;
import java.io.File;
public class Canvas {
    public static BufferedImage logo;
    final BufferedImage image;
    Graphics2D g;
    private final ArrayDeque<Graphics2D> states = new ArrayDeque<>();
    public int logos;
    public boolean upright = true;
    public Rectangle2D logoBounds;
    public Canvas(int w, int h) {
        image = new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    }
    public int save() { states.push(g); g=(Graphics2D)g.create(); return states.size(); }
    public void restoreToCount(int count) {
        while(states.size()>=count) { g.dispose(); g=states.pop(); }
    }
    public void translate(float x,float y) { g.translate(x,y); }
    public void scale(float x,float y) { g.scale(x,y); }
    public void clipPath(Path p) { g.clip(p.value); }
    private void configure(Paint p) {
        if(p.shader instanceof LinearGradient l) {
            g.setPaint(new GradientPaint(l.x0,l.y0,new Color(l.c0,true),
                    l.x1,l.y1,new Color(l.c1,true)));
        } else g.setPaint(new Color(p.color,true));
        g.setStroke(new BasicStroke(p.width,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
    }
    private void shape(Shape s,Paint p) {
        configure(p);
        if(p.style==Paint.Style.STROKE) g.draw(s); else g.fill(s);
    }
    public void drawRect(float l,float t,float r,float b,Paint p) {
        shape(new Rectangle2D.Float(l,t,r-l,b-t),p);
    }
    public void drawRoundRect(float l,float t,float r,float b,float rx,float ry,Paint p) {
        shape(new RoundRectangle2D.Float(l,t,r-l,b-t,2*rx,2*ry),p);
    }
    public void drawCircle(float x,float y,float radius,Paint p) {
        shape(new Ellipse2D.Float(x-radius,y-radius,2*radius,2*radius),p);
    }
    public void drawPath(Path p,Paint paint) { shape(p.value,paint); }
    public void drawLine(float a,float b,float c,float d,Paint p) {
        configure(p); g.draw(new Line2D.Float(a,b,c,d));
    }
    public void drawLogo(int l,int t,int r,int b) {
        logos++;
        AffineTransform transform = g.getTransform();
        upright &= transform.getScaleX() > 0 && transform.getScaleY() > 0;
        logoBounds = transform.createTransformedShape(new Rectangle2D.Float(l,t,r-l,b-t)).getBounds2D();
        g.drawImage(logo,l,t,r-l,b-t,null);
    }
    public int pixel(int x,int y) { return image.getRGB(x,y); }
    public void saveFile(File file) throws Exception { ImageIO.write(image,"PNG",file); }
}
""",
    "android/graphics/drawable/Drawable.java": """
package android.graphics.drawable;
import android.graphics.Canvas;
public class Drawable {
    int l,t,r,b;
    public Drawable mutate() { return this; }
    public void setFilterBitmap(boolean v) {}
    public void setBounds(int l,int t,int r,int b) { this.l=l; this.t=t; this.r=r; this.b=b; }
    public void draw(Canvas c) { c.drawLogo(l,t,r,b); }
}
""",
    "android/view/View.java": """
package android.view;
import android.content.Context;
import android.content.res.Resources;
import android.content.res.Configuration;
import android.graphics.Canvas;
public class View {
    public static final int IMPORTANT_FOR_ACCESSIBILITY_NO=2;
    public static final int LAYOUT_DIRECTION_RTL=1,LAYOUT_DIRECTION_LTR=0;
    private final Context context;
    private int width,height,direction;
    public boolean focusable=true;
    public int importance,invalidations,layoutRequests;
    public View(Context c) { context=c; }
    public Resources getResources() { return context.getResources(); }
    public void setImportantForAccessibility(int v) { importance=v; }
    public void setFocusable(boolean v) { focusable=v; }
    public void invalidate() { invalidations++; }
    public void requestLayout() { layoutRequests++; }
    public void setAlpha(float v) {}
    public void setTranslationY(float v) {}
    public static class Motion { public void cancel() {} }
    public Motion animate() { return new Motion(); }
    public int getLayoutDirection() { return direction; }
    public void setLayoutDirection(int v) { direction=v; onRtlPropertiesChanged(v); }
    public void onRtlPropertiesChanged(int v) {}
    protected void onDetachedFromWindow() {}
    protected void onAttachedToWindow() {}
    protected void onConfigurationChanged(Configuration c) {}
    public static class MeasureSpec {
        public static final int EXACTLY=1<<30,AT_MOST=2<<30,UNSPECIFIED=0;
        public static int makeMeasureSpec(int size,int mode) { return size|mode; }
        public static int getMode(int spec) { return spec & (3<<30); }
        public static int getSize(int spec) { return spec & ~(3<<30); }
    }
    public static int resolveSize(int value,int spec) {
        return switch(MeasureSpec.getMode(spec)) {
            case MeasureSpec.EXACTLY -> MeasureSpec.getSize(spec);
            case MeasureSpec.AT_MOST -> Math.min(value,MeasureSpec.getSize(spec));
            default -> value;
        };
    }
    protected void onMeasure(int w,int h) {}
    public void measure(int w,int h) { onMeasure(w,h); }
    protected void setMeasuredDimension(int w,int h) { width=w; height=h; }
    public int getMeasuredWidth() { return width; }
    public int getMeasuredHeight() { return height; }
    public int getWidth() { return width; }
    public int getHeight() { return height; }
    protected void onDraw(Canvas c) {}
}
""",
    "org/telegram/messenger/AndroidUtilities.java": """
package org.telegram.messenger;
public class AndroidUtilities { public static int dp(int value) { return value; } }
""",
    "org/telegram/messenger/R.java": """
package org.telegram.messenger;
public class R { public static class drawable { public static final int logo_flower_transparent = 1; } }
""",
    "org/telegram/ui/ActionBar/Theme.java": """
package org.telegram.ui.ActionBar;
public class Theme {
    public static class ResourcesProvider { public boolean dark; public int seed = 0xff9a486a; }
}
""",
    "app/exteraless/settingslist/ExpressiveStyle.java": """
package app.exteraless.settingslist;
import org.telegram.ui.ActionBar.Theme;
public class ExpressiveStyle {
    public final boolean dark;
    public final int canvas,surface,hero;
    public ExpressiveStyle(Theme.ResourcesProvider provider) {
        dark=provider.dark;
        canvas=dark?0xff160f13:0xfffff8fa;
        surface=dark?0xff261c22:0xfffaebf0;
        hero=dark?0xff45313e:0xfff0ccdc;
    }
    public static int mix(int a,int b,float f) {
        int out=0;
        for(int shift=0;shift<=24;shift+=8) {
            int value=(int)(((a>>>shift)&255)*(1-f)+((b>>>shift)&255)*f+.5f);
            out|=value<<shift;
        }
        return out;
    }
}
""",
    "app/exteraless/player/PlayerColors.java": """
package app.exteraless.player;
import org.telegram.ui.ActionBar.Theme;
import app.exteraless.settingslist.ExpressiveStyle;
public class PlayerColors {
    public final int primary,primaryContainer,onPrimaryContainer,secondaryContainer,onSecondaryContainer,
            surface,surfaceHigh,onSurface,onSurfaceVariant,outlineVariant;
    PlayerColors(int seed,boolean dark) {
        primary=ExpressiveStyle.mix(dark?0xffffb9d1:0xff81435f,seed,.20f);
        primaryContainer=ExpressiveStyle.mix(dark?0xff5b2943:0xffffd8e6,seed,.11f);
        onPrimaryContainer=dark?0xffffd8e6:0xff350e23;
        secondaryContainer=ExpressiveStyle.mix(dark?0xff503b47:0xfff8dcea,seed,.08f);
        onSecondaryContainer=dark?0xfff9ddea:0xff302029;
        surface=dark?0xff1a1317:0xfffff7fa;
        surfaceHigh=dark?0xff3d2c37:0xfffceef3;
        onSurface=dark?0xfff6e8ed:0xff291c23;
        onSurfaceVariant=dark?0xffe0c3d0:0xff5b4550;
        outlineVariant=dark?0xff69535f:0xffccb3bf;
    }
    public static PlayerColors fromTheme(Theme.ResourcesProvider provider) {
        return new PlayerColors(provider.seed,provider.dark);
    }
    public static PlayerColors fromSeed(int seed,boolean dark) { return new PlayerColors(seed,dark); }
}
""",
}


@pytest.mark.skipif(not shutil.which("javac") or not shutil.which("java"), reason="JDK required")
def test_bloom_draws_fits_mirrors_and_reacts_to_theme(tmp_path):
    for name, content in STUBS.items():
        path = tmp_path / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding="utf-8")
    harness = tmp_path / "BloomRenderTest.java"
    harness.write_text("""
package app.exteraless.onboarding;
import android.content.Context;
import android.graphics.Canvas;
import android.view.View;
import org.telegram.ui.ActionBar.Theme;
import javax.imageio.ImageIO;
import java.io.File;
import java.awt.geom.Rectangle2D;

public class BloomRenderTest {
    static void expect(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
    static Canvas render(OnboardingHeroView hero, String name, File output, int width, int expectedHeight,
                         boolean expectLogo) throws Exception {
        hero.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
        expect(hero.getMeasuredWidth()==width && hero.getMeasuredHeight()==expectedHeight,
                "unexpected layout for "+name+": "+hero.getMeasuredWidth()+"x"+hero.getMeasuredHeight());
        Canvas canvas=new Canvas(hero.getMeasuredWidth(),hero.getMeasuredHeight());
        int before=hero.invalidations;
        hero.onDraw(canvas);
        expect(hero.invalidations==before, "draw caused another draw");
        expect(canvas.logos==(expectLogo?1:0) && canvas.upright, "wrong logo or mirrored artwork");
        if(expectLogo) {
            Rectangle2D b=canvas.logoBounds;
            expect(b.getMinX()>=0 && b.getMaxX()<=width && b.getMinY()>=0 && b.getMaxY()<=expectedHeight,
                   "logo clipped in "+name);
        }
        canvas.saveFile(new File(output,name+".png"));
        return canvas;
    }
    public static void main(String[] args) throws Exception {
        Canvas.logo=ImageIO.read(new File(args[0]));
        File output=new File(args[1]); output.mkdirs();
        Context context=new Context();
        Theme.ResourcesProvider provider=new Theme.ResourcesProvider();
        OnboardingHeroView hero=new OnboardingHeroView(context,provider);
        expect(hero.importance==View.IMPORTANT_FOR_ACCESSIBILITY_NO && !hero.focusable,
                "art must not become an accessibility control");
        Canvas light=render(hero,"welcome-light",output,352,196,true);
        expect(light.logoBounds.getWidth()>=100, "brand is not a strong focal point");

        provider.dark=true; hero.refreshTheme();
        Canvas dark=render(hero,"welcome-dark",output,352,196,true);
        expect(light.pixel(16,28)!=dark.pixel(16,28), "theme refresh kept wrong palette");
        hero.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        Canvas rtl=render(hero,"welcome-rtl",output,352,196,true);
        expect(Math.abs(rtl.logoBounds.getMinX()+dark.logoBounds.getMaxX()-352)<.1,
                "RTL layout didn't mirror the upright logo position");
        hero.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

        context.resources.config.screenHeightDp=430;
        render(hero,"welcome-short-dark",output,320,132,true);
        context.resources.config.screenHeightDp=800;

        hero.setScene(OnboardingHeroView.PLUGINS);
        expect(hero.layoutRequests>0,"scene aspect change did not request layout");
        render(hero,"migration-dark",output,352,128,true);
        provider.dark=false; hero.refreshTheme();
        render(hero,"migration-light",output,352,128,true);
        hero.setScene(OnboardingHeroView.READY);
        render(hero,"ready-light",output,352,144,true);

        hero.setScene(OnboardingHeroView.APPEARANCE);
        Canvas ordinary=render(hero,"appearance-default",output,352,176,false);
        hero.setPreview(0xff9a486a,true,true,true);
        Canvas chosen=render(hero,"appearance-dock",output,352,176,false);
        expect(ordinary.pixel(128,146)!=chosen.pixel(128,146),"explicit dock preview did not change");
        hero.onDetachedFromWindow();
    }
}
""", encoding="utf-8")
    sources = [str(tmp_path / name) for name in STUBS] + [str(HERO), str(harness)]
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path), *sources], check=True, timeout=30)
    output = Path(os.environ.get("BLOOM_PREVIEW_DIR", str(tmp_path / "preview")))
    subprocess.run(["java", "-Djava.awt.headless=true", "-cp", str(tmp_path),
                    "app.exteraless.onboarding.BloomRenderTest", str(ASSET), str(output)],
                   check=True, timeout=30)
