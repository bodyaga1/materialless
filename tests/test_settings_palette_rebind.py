"""Recycled expressive preferences must not regenerate an unchanged theme palette."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

SOURCE = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/settingslist/ExpressivePreference.java"


@pytest.mark.skipif(not shutil.which("java"), reason="Java source launcher required")
def test_repeated_settings_rebind_only_recalculates_changed_theme_colors(tmp_path):
    source = SOURCE.read_text()
    update = java_block(source, "public void updateColors()")
    methods = update
    fields = ""
    if "private ExpressiveStyle settingsPalette()" in source:
        methods += "\n" + java_block(source, "private ExpressiveStyle settingsPalette()")
        fields = "\n".join(line for line in source.splitlines() if
                           "private ExpressiveStyle palette;" in line or "private int paletteBackground, paletteAccent;" in line)
    probe = tmp_path / "PreferencePaletteProbe.java"
    probe.write_text("""
class PreferencePaletteProbe {
    static class Theme {
        static final int key_windowBackgroundGray=0, key_featuredStickers_addButton=1;
        static class ResourcesProvider {int background=0xff121212, accent=0xffc88834;}
        static int getColor(int key,ResourcesProvider p){return key==0?p.background:p.accent;}
    }
    static class ExpressiveStyle {
        static int builds;
        final boolean dark;
        final int text,accent,bg;
        ExpressiveStyle(Theme.ResourcesProvider p){this(p.background,p.accent);}
        ExpressiveStyle(int bg,int accent){builds++;this.bg=bg;this.accent=accent;dark=bg==0xff121212;text=bg^0x00ffffff;}
        int settingsAccent(int style){return accent^style;}
        int settingsCardSurface(int accent){return accent^bg;}
        int secondaryOn(int fill){return fill^text;}
        static int shape(int fill,int t,int b){return fill;}
        static int settingsPress(int t,int b,boolean dark){return dark?1:2;}
        static int settingsPreferenceBadge(int accent,boolean emphasized){return accent^(emphasized?1:0);}
        static int readableInk(int preferred,int fill){return preferred;}
        static int ink(int accent){return accent^0x00ffffff;}
    }
    static class View {
        int background,foreground,color,text;
        void setBackground(int b){background=b;}
        void setForeground(int f){foreground=f;}
        void setColorFilter(int c){color=c;}
        void setTextColor(int c){text=c;}
    }
    final Theme.ResourcesProvider provider=new Theme.ResourcesProvider();
    final View body=new View(),title=new View(),detail=new View(),badge=new View(),arrow=new View();
    int top=26,bottom=6,style;
    boolean emphasized;
    FIELDS
    METHODS
    void verify() {
        int accent=provider.accent^style;
        int fill=accent^provider.background;
        int text=provider.background^0x00ffffff;
        if(body.background!=fill || title.text!=text || detail.text!=(fill^text) ||
                badge.background!=(accent^(emphasized?1:0)) || badge.color!=(accent^0x00ffffff) || arrow.color!=detail.text)
            throw new AssertionError("stale setting palette");
    }
    public static void main(String[] args) {
        PreferencePaletteProbe p=new PreferencePaletteProbe();
        for(int i=0;i<2000;i++){
            p.style=i%12;p.emphasized=i%4==0;p.top=i%2==0?6:26;p.bottom=i%3==0?6:26;
            p.updateColors();p.verify();
        }
        System.out.println("2000 repeated holder binds: "+ExpressiveStyle.builds+" palette constructions");
        if(ExpressiveStyle.builds!=1)throw new AssertionError("palette rebuilt for unchanged colors");
        p.provider.background=0xfff0f0f0;
        p.updateColors();p.verify();
        if(ExpressiveStyle.builds!=2)throw new AssertionError("background change ignored");
        p.provider.accent=0xff123456;
        p.updateColors();p.verify();
        if(ExpressiveStyle.builds!=3)throw new AssertionError("accent change ignored");
        p.updateColors();p.verify();
        if(ExpressiveStyle.builds!=3)throw new AssertionError("changed palette not reused");
    }
}
""".replace("FIELDS", fields).replace("METHODS", methods))
    subprocess.run(["java", str(probe)], check=True, timeout=30)
