"""Count actual repeated palette work; verify cached values against uncached color math."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

SOURCE = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/appearance/ChatCardStyle.java"


@pytest.mark.skipif(not shutil.which("java"), reason="Java source launcher required")
def test_pinned_draw_palette_reuses_exact_color_inputs(tmp_path):
    source = SOURCE.read_text()
    methods = "\n".join(java_block(source, method) for method in (
        "public static int cardColor(Theme.ResourcesProvider resourcesProvider)",
        "public static int cardColor(Theme.ResourcesProvider resourcesProvider, int preset)",
        "private static int cardColorFromResolvedColors(",
        "public static int pinnedCardColor(Theme.ResourcesProvider provider)",
        "public static int pinnedCardColor(Theme.ResourcesProvider provider, int preset)",
        "public static int pinnedSelectionColor(",
        "private static int contrastSafeTone(",
        "private static boolean preservesContrast(",
    ))
    constants = "\n".join(line for line in source.splitlines() if
                          "private static final float[] PINNED_" in line
                          or "public static final int BACKDROP_" in line
                          or "private static final ThreadLocal<ToneCache>" in line)
    if "private static final class ToneCache" in source:
        methods += "\n" + java_block(source, "private static final class ToneCache")
    probe = tmp_path / "PinnedCacheProbe.java"
    probe.write_text("""
import java.util.Random;
class PinnedCacheProbe {
    static int preset;
    static int getBackdropPreset() { return preset; }
    static class ColorUtils {
        static long contrasts, blends;
        static int setAlphaComponent(int c,int a){return (c&0xffffff)|(a<<24);}
        static int blendARGB(int a,int b,float f){
            blends++;
            int result=0;
            for(int i=0;i<32;i+=8) result|=(int)(((a>>>i)&255)*(1-f)+((b>>>i)&255)*f)<<i;
            return result;
        }
        static double linear(int c) {
            double s=c/255.0;
            return s<=.04045?s/12.92:Math.pow((s+.055)/1.055,2.4);
        }
        static double lum(int c) {
            return .2126*linear((c>>16)&255)+.7152*linear((c>>8)&255)+.0722*linear(c&255);
        }
        static double calculateContrast(int f,int b){
            contrasts++;
            if((b>>>24)!=255) throw new AssertionError("background must be opaque");
            if((f>>>24)!=255)f=setAlphaComponent(blendARGB(b,f,(f>>>24)/255f),255);
            double a=lum(f),z=lum(b);
            return (Math.max(a,z)+.05)/(Math.min(a,z)+.05);
        }
    }
    static class Theme {
        static int key_windowBackgroundWhite=0,key_windowBackgroundWhiteBlackText=1,key_chats_unreadCounter=2,
        key_chats_name=3,key_chats_message=4,key_chats_date=5,key_chats_nameMessage_threeLines=6,
        key_chats_actionMessage=7,key_telegram_color_text=8,key_chats_secretName=9;
        static class ResourcesProvider {int[] colors; ResourcesProvider(int... c){colors=c;}}
        static int getColor(int i,ResourcesProvider p){return p.colors[i];}
    }
    CONSTANTS
    METHODS
    static int referenceTone(int base,int target,Theme.ResourcesProvider p,float[] strengths) {
        for(float amount:strengths) {
            int tone=ColorUtils.blendARGB(base,target,amount);
            boolean valid=true;
            for(int i=3;i<=9;i++)
                if(!preservesContrast(p.colors[i],base,tone)){valid=false;break;}
            if(valid)return tone;
        }
        return base;
    }
    static int referencePinned(Theme.ResourcesProvider p){
        int base=cardColor(p),accent=p.colors[2];
        int tone=referenceTone(base,accent,p,PINNED_TONE_STRENGTHS);
        if(tone!=base)return tone;
        return referenceTone(base,ColorUtils.blendARGB(p.colors[0],accent,.08f),p,PINNED_FALLBACK_STRENGTHS);
    }
    static int referenceSelected(int base,Theme.ResourcesProvider p) {
        return referenceTone(base,p.colors[1],p,PINNED_SELECTION_STRENGTHS);
    }
    static void same(int actual,int expected) {
        if(actual!=expected)throw new AssertionError(String.format("cached %08x vs reference %08x",actual,expected));
    }
    static void verify(Theme.ResourcesProvider p) {
        int base=referencePinned(p);
        same(pinnedCardColor(p),base);
        same(pinnedSelectionColor(base,p),referenceSelected(base,p));
    }
    public static void main(String[] args) {
        Theme.ResourcesProvider light=new Theme.ResourcesProvider(0xfffdfbff,0xff171619,0xff5578c0,
                0xff171619,0xff4b4b55,0xff666575,0xff4b4b55,0xff23467d,0xff23467d,0xff4b4b55);
        Theme.ResourcesProvider dark=new Theme.ResourcesProvider(0xff131316,0xffeeeeee,0xffbd9aef,
                0xffeeeeee,0xffc7c7ce,0xffa4a4b3,0xffc7c7ce,0xffd0dbff,0xffd0dbff,0xffc7c7ce);
        // Keep the same two providers active, as during an outgoing/incoming fragment transition.
        Theme.ResourcesProvider[] views={light,dark};
        int[] pinned={referencePinned(light),referencePinned(dark)};
        int[] selected={referenceSelected(pinned[0],light),referenceSelected(pinned[1],dark)};
        ColorUtils.contrasts=ColorUtils.blends=0;
        for(int frame=0;frame<1000;frame++) for(int row=0;row<8;row++){
            int index=row&1;
            same(pinnedCardColor(views[index]),pinned[index]);
            same(pinnedSelectionColor(pinned[index],views[index]),selected[index]);
        }
        long contrastCount=ColorUtils.contrasts, blendCount=ColorUtils.blends;
        System.out.printf("16000 palette lookups: %d contrast checks, %d blends%n",contrastCount,blendCount);
        if(contrastCount>300)throw new AssertionError("steady draws repeat expensive contrast math: "+contrastCount);
        // Every input can change independently while provider identity remains identical.
        // Include strong red/green/blue and translucent theme text colors.
        int[] original=light.colors.clone();
        for(int k=0;k<original.length;k++) {
            for(int color:new int[]{0xff111111,0xffeeeeee,0xff88aacc,0xffcc5555,0x99002a12}) {
                light.colors[k]=color;
                verify(light);
                verify(dark);
            }
            light.colors[k]=original[k];
        }
        Random random=new Random(1234);
        for(int n=0;n<128;n++) {
            preset=n%4;
            int k=n%light.colors.length;
            light.colors[k]=0xff000000|random.nextInt(0x1000000);
            verify(light);
            verify(dark);
        }
        // Revisit old keys after the bounded cache has had to evict entries.
        light.colors=original.clone();
        preset=0;
        verify(light);
        verify(dark);
    }
}
""".replace("CONSTANTS", constants).replace("METHODS", methods))
    subprocess.run(["java", str(probe)], check=True, timeout=30)
