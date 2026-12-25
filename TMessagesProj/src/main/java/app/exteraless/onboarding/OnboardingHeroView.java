package app.exteraless.onboarding;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;

import app.exteraless.appearance.FloatingDockIcons;
import app.exteraless.settingslist.ExpressiveStyle;

/** Decorative, scalable artwork for Materialless's first-run journey. Controls and copy live in the host. */
public final class OnboardingHeroView extends View {
    public static final int WELCOME = 0, APPEARANCE = 1, PLUGINS = 2, READY = 3;
    private static final float WIDTH = 352f, HEIGHT = 232f;
    private final Theme.ResourcesProvider provider;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Path clipping = new Path();
    private final Drawable brandMark;
    // The real dock glyphs, parsed once; Canvas coordinates are design units.
    private final Path chats = FloatingDockIcons.buildPath(FloatingDockIcons.ICON_CHATS);
    private final Path contacts = FloatingDockIcons.buildPath(FloatingDockIcons.ICON_CONTACTS);
    private final Path settings = FloatingDockIcons.buildPath(FloatingDockIcons.ICON_SETTINGS);
    private final Path profile = FloatingDockIcons.buildPath(FloatingDockIcons.ICON_PROFILE);
    private ExpressiveStyle style;
    private LinearGradient backdrop;
    private static final int[] PHONE_HUES = {0, 40, -42, 105};
    private final int[] phoneColors = new int[PHONE_HUES.length], phoneInk = new int[PHONE_HUES.length], swatches = new int[3];
    private int scene = WELCOME, previewAccent;
    private boolean expressive = true, dock = true, cards = true;

    public OnboardingHeroView(Context context, Theme.ResourcesProvider provider) {
        super(context);
        this.provider = provider;
        // Use the shipped flower/plane artwork with its original alpha and cream ink.
        // Android shares the underlying resource bitmap; no decoding or tinting in onDraw.
        brandMark = context.getDrawable(R.drawable.logo_flower_transparent).mutate();
        brandMark.setFilterBitmap(true);
        clipping.addRoundRect(0, 0, WIDTH, HEIGHT, 30, 30, Path.Direction.CW);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setFocusable(false);
        refreshTheme();
    }

    public void refreshTheme() {
        style = new ExpressiveStyle(provider);
        rebuildBackdrop();
        invalidate();
    }

    private void rebuildBackdrop() {
        int a = accent();
        for (int i = 0; i < PHONE_HUES.length; i++) {
            phoneColors[i] = style.pastel(PHONE_HUES[i]);
            phoneInk[i] = ExpressiveStyle.ink(phoneColors[i]);
        }
        swatches[0] = a;
        swatches[1] = style.pastel(55);
        swatches[2] = style.pastel(-58);
        backdrop = new LinearGradient(0, 0, WIDTH, HEIGHT,
                wash(a, style.dark ? .24f : .20f), style.surface, Shader.TileMode.CLAMP);
    }

    public void setScene(int value) {
        int next = Math.max(WELCOME, Math.min(READY, value));
        if (scene == next) return;
        scene = next;
        invalidate();
    }

    /** Local preview only; never writes the user's appearance preferences. A zero accent means theme color. */
    public void setPreview(int accent, boolean expressive, boolean dock, boolean cards) {
        if (previewAccent == accent && this.expressive == expressive && this.dock == dock && this.cards == cards) return;
        boolean accentChanged = previewAccent != accent;
        previewAccent = accent;
        this.expressive = expressive;
        this.dock = dock;
        this.cards = cards;
        if (accentChanged) rebuildBackdrop();
        invalidate();
    }

    @Override protected void onDetachedFromWindow() {
        animate().cancel();
        setAlpha(1f);
        setTranslationY(0f);
        super.onDetachedFromWindow();
    }

    @Override protected void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        refreshTheme();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        refreshTheme();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int w = resolveSize(AndroidUtilities.dp((int) WIDTH), widthSpec);
        int maxHeightDp = (int) HEIGHT;
        if (scene == WELCOME) {
            int windowHeight = getResources().getConfiguration().screenHeightDp;
            if (windowHeight > 0 && windowHeight < 480) maxHeightDp = 132;
            else if (windowHeight > 0 && windowHeight < 600) maxHeightDp = 176;
        }
        int h = resolveSize(Math.min(AndroidUtilities.dp(maxHeightDp), Math.round(w * HEIGHT / WIDTH)), heightSpec);
        setMeasuredDimension(w, h);
    }

    private int accent() { return previewAccent == 0 ? style.primary : previewAccent | 0xff000000; }
    private int tint(int color, float weight) { return ExpressiveStyle.mix(style.surface, color, weight) | 0xff000000; }
    private int wash(int color, float weight) { return ExpressiveStyle.mix(style.canvas, color, weight) | 0xff000000; }
    private int quiet() { return ExpressiveStyle.mix(style.surface, style.secondary, .28f) | 0xff000000; }

    private void solid(int color) { p.setShader(null); p.setStyle(Paint.Style.FILL); p.setColor(color); }
    private void round(Canvas c, float l, float t, float r, float b, float radius, int color) {
        solid(color); c.drawRoundRect(l, t, r, b, radius, radius, p);
    }
    private void strokeRound(Canvas c, float l, float t, float r, float b, float radius, float width, int color) {
        solid(color); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(width);
        c.drawRoundRect(l, t, r, b, radius, radius, p); p.setStyle(Paint.Style.FILL);
    }
    private void circle(Canvas c, float x, float y, float radius, int color) {
        solid(color); c.drawCircle(x, y, radius, p);
    }
    private void line(Canvas c, float x1, float y1, float x2, float y2, float width, int color) {
        solid(color); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(width);
        c.drawLine(x1, y1, x2, y2, p);
    }
    private void check(Canvas c, float x, float y, float scale, int color) {
        line(c, x - 8 * scale, y, x - 2 * scale, y + 6 * scale, 2.8f * scale, color);
        line(c, x - 2 * scale, y + 6 * scale, x + 10 * scale, y - 8 * scale, 2.8f * scale, color);
    }
    private void sparkle(Canvas c, float x, float y, float r, int color) {
        path.reset(); path.moveTo(x, y-r); path.quadTo(x+r*.16f, y-r*.16f, x+r, y);
        path.quadTo(x+r*.16f,y+r*.16f,x,y+r); path.quadTo(x-r*.16f,y+r*.16f,x-r,y);
        path.quadTo(x-r*.16f,y-r*.16f,x,y-r); path.close();
        solid(color); c.drawPath(path,p);
    }
    private void panel(Canvas c, float l, float t, float r, float b, float radius, int color) {
        round(c,l+2,t+4,r+2,b+4,radius,style.dark ? 0x38000000 : 0x19000000);
        round(c,l,t,r,b,radius,color);
    }
    private void rail(Canvas c, float x, float y, float w, float h, int color) {
        round(c,x,y,x+w,y+h,h/2,color);
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (getWidth() <= 0 || getHeight() <= 0) return;
        float scale = Math.min(getWidth()/WIDTH,getHeight()/HEIGHT);
        int save = c.save();
        c.translate((getWidth()-WIDTH*scale)/2f,(getHeight()-HEIGHT*scale)/2f);
        c.scale(scale,scale);
        int a = accent();
        c.clipPath(clipping);
        solid(style.hero);
        p.setShader(backdrop);
        c.drawRect(0, 0, WIDTH, HEIGHT, p);
        p.setShader(null);
        // A restrained tonal field lets the flower, messages and dock read as
        // one composition rather than generic scattered confetti.
        circle(c, 15, 11, 86, wash(a, style.dark ? .30f : .14f));
        circle(c, 347, 222, 103, tint(a, style.dark ? .18f : .16f));
        switch (scene) {
            case APPEARANCE: drawAppearance(c,a); break;
            case PLUGINS: drawPlugins(c,a); break;
            case READY: drawReady(c,a); break;
            default: drawWelcome(c,a); break;
        }
        c.restoreToCount(save);
    }

    /** Compact chat-list concept with a configurable surface and floating/flat tab bar. */
    private void phone(Canvas c, float x, float y, int a, boolean expressive, boolean dock, boolean cards) {
        panel(c,x,y,x+147,y+198,24,style.canvas);
        strokeRound(c,x,y,x+147,y+198,24,1,style.outline);
        rail(c,x+16,y+15,55,7,style.text);
        round(c,x+110,y+8,x+131,y+29,10,tint(a,.26f));
        circle(c,x+119,y+17,3.8f,a);
        line(c,x+122,y+20,x+125,y+23,2,a);
        for (int i=0;i<4;i++) {
            float yy=y+37+i*29;
            int color = i==0?tint(a,.22f):style.surface;
            if (cards) round(c,x+8,yy,x+139,yy+26,expressive?(i==0?11:7):5,color);
            else if (i<3) line(c,x+36,yy+27,x+134,yy+27,.7f,style.outline);
            circle(c,x+23,yy+13,9,phoneColors[i]);
            circle(c,x+23,yy+10,2.7f,phoneInk[i]);
            round(c,x+19,yy+14,x+27,yy+19,3,phoneInk[i]);
            rail(c,x+38,yy+7,44-i*4,4,style.text);
            rail(c,x+38,yy+15,63-i*8,3,quiet());
            if (i==0) circle(c,x+126,yy+13,5.3f,a);
        }
        float l=x+(dock?14:7), r=x+(dock?133:140);
        int bg=dock?style.surface:tint(a,.08f);
        if(dock) panel(c,l,y+160,r,y+189,14,bg);
        else round(c,l,y+160,r,y+190,5,bg);
        round(c,l+5,y+165,l+32,y+184,dock?9:4,tint(a,.38f));
        for(int i=0;i<3;i++) {
            float cx=l+18+i*(r-l-36)/2f;
            int color=i==0?ExpressiveStyle.ink(tint(a,.38f)):style.secondary;
            if(i==0){round(c,cx-5,y+170,cx+5,y+177,3,color);line(c,cx-2,y+177,cx-4,y+179,1.3f,color);}
            else if(i==1){rail(c,cx-5,y+170,10,2,color);rail(c,cx-5,y+174,10,2,color);rail(c,cx-5,y+178,7,2,color);}
            else {circle(c,cx,y+172,3,color);round(c,cx-5,y+176,cx+5,y+181,3,color);}
        }
    }

    private int brandTile(int accent) {
        // Preserve the actual cream logo against a deep, theme-inflected backdrop
        // in either light or dark mode.
        return ExpressiveStyle.mix(0xff17171b, accent, .10f) | 0xff000000;
    }

    private void flower(Canvas c, int left, int top, int size) {
        brandMark.setBounds(left, top, left + size, top + size);
        brandMark.draw(c);
    }

    private void dockGlyph(Canvas c, Path glyph, float x, float y, float size, int color) {
        int save = c.save();
        c.translate(x - size / 2f, y - size / 2f);
        c.scale(size / 24f, size / 24f);
        solid(color);
        c.drawPath(glyph, p);
        c.restoreToCount(save);
    }

    /** The Materialless motif: blossom + conversation + the real floating-dock silhouette. */
    private void signatureDock(Canvas c, int a) {
        panel(c, 32, 164, 320, 216, 26, style.canvas);
        strokeRound(c, 32, 164, 320, 216, 26, 1, style.outline);
        round(c, 42, 172, 129, 208, 18, a);
        dockGlyph(c, chats, 85.5f, 190, 22, ExpressiveStyle.ink(a));
        dockGlyph(c, contacts, 163, 190, 22, style.secondary);
        dockGlyph(c, settings, 222, 190, 22, style.secondary);
        dockGlyph(c, profile, 281, 190, 22, style.secondary);
    }

    private void bubble(Canvas c, float l, float t, float r, float b, boolean outgoing, int color) {
        round(c, l, t, r, b, 13, color);
        path.reset();
        if (outgoing) {
            path.moveTo(r - 15, b - 3);
            path.quadTo(r - 6, b + 5, r + 2, b + 1);
            path.quadTo(r - 2, b - 4, r - 2, b - 16);
        } else {
            path.moveTo(l + 15, b - 3);
            path.quadTo(l + 6, b + 5, l - 2, b + 1);
            path.quadTo(l + 2, b - 4, l + 2, b - 16);
        }
        path.close();
        solid(color);
        c.drawPath(path, p);
    }

    private void drawWelcome(Canvas c, int a) {
        // Compose a single brand-led vignette with the actual logo and native dock
        // glyphs. It is an illustration of customization, not a live settings preview.
        panel(c, 21, 20, 153, 157, 31, brandTile(a));
        flower(c, 36, 36, 102);

        panel(c, 162, 20, 331, 157, 26, style.canvas);
        strokeRound(c, 162, 20, 331, 157, 26, 1, style.outline);
        circle(c, 182, 39, 8, tint(a, .34f));
        rail(c, 196, 34, 51, 5, style.text);
        rail(c, 196, 43, 33, 3, style.secondary);
        circle(c, 312, 39, 3, a);

        bubble(c, 177, 57, 283, 88, false, style.surface);
        rail(c, 188, 66, 75, 4, style.text);
        rail(c, 188, 75, 48, 3, style.secondary);

        int sent = tint(a, .42f);
        bubble(c, 213, 100, 317, 132, true, sent);
        int ink = ExpressiveStyle.ink(sent);
        rail(c, 225, 109, 72, 4, ink);
        rail(c, 225, 119, 41, 3, ink);
        check(c, 303, 121, .43f, ink);

        signatureDock(c, a);
    }
    private void drawAppearance(Canvas c,int a) {
        phone(c,38,17,a,expressive,dock,cards);
        panel(c,199,31,316,132,22,style.canvas);
        rail(c,213,44,55,6,style.text);
        for(int i=0;i<3;i++){
            float x=220+i*38;
            circle(c,x,78,13,swatches[i]);
            if(i==0)check(c,x,78,.75f,ExpressiveStyle.ink(a));
        }
        rail(c,211,106,91,5,quiet());
        rail(c,211,106,48,5,a); circle(c,259,108.5f,8,a);
        panel(c,205,149,315,195,17,tint(a,.29f));
        rail(c,218,162,28,5,style.text);rail(c,218,173,39,4,style.secondary);
        round(c,276,162,301,182,10,a);circle(c,292,172,7,ExpressiveStyle.ink(a));
    }
    private void pluginGlyph(Canvas c,float x,float y,float s,int color,int background) {
        round(c,x-s*.37f,y-s*.29f,x+s*.37f,y+s*.29f,s*.12f,color);
        round(c,x-s*.27f,y-s*.48f,x-s*.11f,y-s*.15f,s*.05f,color);
        round(c,x+s*.11f,y-s*.48f,x+s*.27f,y-s*.15f,s*.05f,color);
        line(c,x,y+s*.23f,x,y+s*.43f,s*.13f,color);
        circle(c,x,y,s*.12f,background);
    }
    private void pluginRow(Canvas c,float x,float y,int color,boolean selected) {
        round(c,x,y,x+99,y+29,10,style.surface);
        round(c,x+5,y+4,x+26,y+25,7,color);
        pluginGlyph(c,x+15.5f,y+14.5f,11,ExpressiveStyle.ink(color),color);
        rail(c,x+32,y+8,39,4,style.text);rail(c,x+32,y+17,28,3,quiet());
        if(selected){circle(c,x+87,y+14.5f,7,accent());check(c,x+87,y+14.5f,.5f,ExpressiveStyle.ink(accent()));}
        else strokeRound(c,x+81,y+9,x+92,y+20,3,1,style.outline);
    }
    private void drawPlugins(Canvas c, int a) {
        // Selected documents lead to the Materialless flower, not to an enabled
        // plugin state. Mirror the transfer direction, never the logo itself.
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int from = rtl ? 211 : 20, to = rtl ? 20 : 211;
        panel(c, from, 36, from + 121, 196, 24, style.canvas);
        rail(c, from + 13, 51, 57, 6, style.text);
        for (int i = 0; i < 3; i++) {
            pluginRow(c, from + 11, 68 + i * 36, tint(a, .16f + .12f * i), true);
        }
        panel(c, to, 36, to + 121, 196, 24, brandTile(a));
        flower(c, to + 26, 54, 69);
        // Off-position switch is purely decorative; the native copy explains
        // disabled import behavior before the actual file chooser.
        round(c, to + 34, 145, to + 87, 172, 14, style.surface);
        circle(c, to + 47, 158.5f, 9, style.secondary);

        circle(c, 176, 116, 22, a);
        int ink = ExpressiveStyle.ink(a);
        float sign = rtl ? -1 : 1;
        line(c, 166, 116, 186, 116, 2.8f, ink);
        line(c, 176 + sign * 4, 110, 176 + sign * 10, 116, 2.8f, ink);
        line(c, 176 + sign * 4, 122, 176 + sign * 10, 116, 2.8f, ink);
    }

    private void drawReady(Canvas c, int a) {
        // Return to the brand itself, not a fictional successful-import checkmark
        // or a dock setting that the user may have chosen to leave disabled.
        circle(c, 176, 116, 99, tint(a, .20f));
        circle(c, 176, 116, 83, wash(a, .12f));
        panel(c, 108, 48, 244, 184, 37, brandTile(a));
        flower(c, 124, 64, 104);
    }
}
