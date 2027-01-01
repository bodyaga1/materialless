"""Count actual DialogCell counter-color operations and verify ARGB parity."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"


@pytest.fixture
def counter_probe(tmp_path):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    style = (JAVA / "app/exteraless/appearance/ChatCardStyle.java").read_text(encoding="utf-8")
    cell = (JAVA / "org/telegram/ui/Cells/DialogCell.java").read_text(encoding="utf-8")
    methods = "\n".join(java_block(style, signature) for signature in (
        "public static int cardColor(Theme.ResourcesProvider resourcesProvider)",
        "public static int cardColor(Theme.ResourcesProvider resourcesProvider, int preset)",
        "public static int counterFill(",
        "public static int counterText(",
    ))
    for signature in ("private static int cardColorFromResolvedColors(", "public static long counterColors(boolean muted, Theme.ResourcesProvider resourcesProvider)",
                      "public static long counterColors(boolean muted, Theme.ResourcesProvider resourcesProvider, int preset)"):
        if signature in style:
            methods += "\n" + java_block(style, signature)
    drawn = java_block(cell, "if (isCardStyle() && !drawBubble)").replace("app.exteraless.appearance.", "")
    harness = r'''
import java.util.*;
public class MutedCounterProbe {
    static class ColorUtils {
        static int blends;
        static int blendARGB(int a,int b,float f){
            blends++;
            float inverse=1f-f;
            int result=0;
            for(int i=0;i<32;i+=8){
                result|=(int)(((a>>>i)&255)*inverse+((b>>>i)&255)*f)<<i;
            }
            return result;
        }
    }
    static class Paint {
        static final int ANTI_ALIAS_FLAG=1;
        static int allocations;
        int color,writes;
        Paint(int flags){allocations++;}
        void setColor(int value){color=value;writes++;}
    }
    static class Theme {
        static final int key_windowBackgroundWhite=0,key_windowBackgroundWhiteBlackText=1,
            key_chats_unreadCounter=2,key_chats_unreadCounterText=3;
        static final Paint dialogs_countTextPaint2=new Paint(Paint.ANTI_ALIAS_FLAG);
        static int reads;
        static class ResourcesProvider {final int[] colors;ResourcesProvider(int... c){colors=c;}}
        static int getColor(int key,ResourcesProvider provider){reads++;return provider.colors[key];}
    }
    static class ChatCardStyle {
        static final int BACKDROP_THEME=0,BACKDROP_NEUTRAL=1,BACKDROP_TONAL=2,BACKDROP_CONTRAST=3;
        static int preset,presetReads;
        static int getBackdropPreset(){presetReads++;return preset;}
        // METHODS
    }
    static class DialogCell {
        boolean card=true,drawBubble,drawCounterMuted,restoreCountTextPaint;
        int currentDialogFolderId;
        final Theme.ResourcesProvider resourcesProvider;
        static class Draft {int backdrop(){return 0;}}
        Draft cardStylePreview;
        Paint cardCounterPaint,paint;
        DialogCell(Theme.ResourcesProvider provider){resourcesProvider=provider;}
        boolean isCardStyle(){return card;}
        void drawCounterColors(){
            restoreCountTextPaint=false;
            // DRAWN
        }
    }
    static void same(int expected,int actual,String name){
        if(expected!=actual)throw new AssertionError(name+": expected "+Integer.toHexString(expected)+", got "+Integer.toHexString(actual));
    }
    static void check(boolean yes,String reason){if(!yes)throw new AssertionError(reason);}
    // Independent color oracle with fixed coefficients, no provider calls.
    static int referenceBlend(int a,int b,float ratio){
        float inverse=1f-ratio;
        return ((int)(((a>>>24)&255)*inverse+((b>>>24)&255)*ratio)<<24)
            |((int)(((a>>>16)&255)*inverse+((b>>>16)&255)*ratio)<<16)
            |((int)(((a>>>8)&255)*inverse+((b>>>8)&255)*ratio)<<8)
            |(int)((a&255)*inverse+(b&255)*ratio);
    }
    static void verify(DialogCell cell){
        int[] c=cell.resourcesProvider.colors;
        boolean muted=cell.drawCounterMuted||cell.currentDialogFolderId!=0;
        float separation=ChatCardStyle.preset==3?.17f:ChatCardStyle.preset==0?.07f:.11f;
        int base=referenceBlend(c[0],c[1],separation);
        int fill=muted?referenceBlend(base,c[1],.16f):c[2];
        int text=muted?referenceBlend(base,c[1],.8f):c[3];
        cell.drawCounterColors();
        same(fill,cell.cardCounterPaint.color,"fill");
        same(text,Theme.dialogs_countTextPaint2.color,"ink");
        same(fill,ChatCardStyle.counterFill(muted,cell.resourcesProvider),"legacy fill");
        same(text,ChatCardStyle.counterText(muted,cell.resourcesProvider),"legacy ink");
        check(cell.paint==cell.cardCounterPaint&&cell.restoreCountTextPaint,"Paint ownership/restore changed");
    }
    static void reset(){
        Theme.reads=ColorUtils.blends=ChatCardStyle.presetReads=0;
    }
    static void budget(){
        Theme.ResourcesProvider p=new Theme.ResourcesProvider(0xff171619,0xffeeeeee,0xff5578c0,0xff000000);
        DialogCell[] cells=new DialogCell[8];
        for(int i=0;i<8;i++){cells[i]=new DialogCell(p);cells[i].drawCounterMuted=true;cells[i].drawCounterColors();}
        int allocations=Paint.allocations;
        reset();
        for(int frame=0;frame<1000;frame++)for(DialogCell row:cells)row.drawCounterColors();
        check(Theme.reads==16000&&ColorUtils.blends==24000&&ChatCardStyle.presetReads==8000,
            "8000 muted draw blocks: "+Theme.reads+" theme reads, "+ColorUtils.blends+" blends, "+
            ChatCardStyle.presetReads+" preset reads; expected 16000/24000/8000");
        check(Paint.allocations==allocations,"Paint reallocated during drawing");
        System.out.printf("8000 muted counter draws: %d role reads, %d blends, %d preset reads%n",
            Theme.reads,ColorUtils.blends,ChatCardStyle.presetReads);
        for(DialogCell row:cells)row.drawCounterMuted=false;
        reset();
        for(DialogCell row:cells)row.drawCounterColors();
        check(Theme.reads==16&&ColorUtils.blends==0&&ChatCardStyle.presetReads==0,"Unmuted query budget changed");
    }
    static void parity(){
        Theme.ResourcesProvider[] views={
            new Theme.ResourcesProvider(0xfffdfbff,0xff171619,0xff5578c0,0xffffffff),
            new Theme.ResourcesProvider(0xff131316,0xffeeeeee,0xffbd9aef,0xff000000),
        };
        DialogCell[] cells={new DialogCell(views[0]),new DialogCell(views[1])};
        Random random=new Random(321);
        int cases=0;
        for(int preset=0;preset<4;preset++){
            ChatCardStyle.preset=preset;
            for(int n=0;n<128;n++){
                // Theme colors can animate in place or come from another provider.
                // Include arbitrary translucent ARGB, not only opaque presets.
                int[] c=views[n&1].colors;
                c[random.nextInt(c.length)]=random.nextInt();
                for(DialogCell row:cells)for(boolean muted:new boolean[]{false,true})for(int folder:new int[]{0,1}){
                    row.drawCounterMuted=muted;row.currentDialogFolderId=folder;verify(row);cases++;
                }
            }
        }
        // Non-card and bubble counters must retain their native path.
        DialogCell row=cells[0];row.card=false;reset();row.drawCounterColors();
        check(!row.restoreCountTextPaint&&Theme.reads==0&&ColorUtils.blends==0,"Classic counter touched");
        row.card=true;row.drawBubble=true;row.drawCounterColors();
        check(!row.restoreCountTextPaint&&Theme.reads==0&&ColorUtils.blends==0,"Bubble counter touched");
        System.out.println("ARGB parity cases="+cases);
    }
    public static void main(String[] args){if(args[0].equals("budget"))budget();else parity();}
}
'''
    probe = tmp_path / "MutedCounterProbe.java"
    probe.write_text(harness.replace("// METHODS", methods).replace("// DRAWN", drawn), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", str(probe)], check=True)
    return tmp_path


@pytest.mark.parametrize("scenario", ["budget", "parity"])
def test_muted_counter_palette_budget_and_exact_colors(counter_probe, scenario):
    subprocess.run(["java", "-cp", str(counter_probe), "MutedCounterProbe", scenario], check=True)
