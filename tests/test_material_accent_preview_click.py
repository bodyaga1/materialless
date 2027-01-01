"""Exercise the real draft-preview logic and click scheduling on a JDK; no Android/color rendering."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

MAIN = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main'


@pytest.mark.skipif(not shutil.which('javac') or not shutil.which('java'), reason='JDK required')
def test_expand_uses_current_draft_not_debounced_palette(tmp_path):
    src = (MAIN / 'java/app/exteraless/settings/MaterialAccentActivity.java').read_text(encoding='utf-8')
    click = java_block(src, 'expand.setOnClickListener(v ->') + ');'
    watcher = java_block(src, 'public void onTextChanged(CharSequence s,')
    watcher = watcher.replace('public void onTextChanged(CharSequence s,', 'void textChanged(int index, CharSequence s,', 1)
    methods = '\n'.join(java_block(src, sig) for sig in (
        'private void selectPreset(int index)', 'static String normalizeSeed(String text)',
        'private String draftSeeds()', 'private void refreshPreview()'))
    fixture = r'''
import java.util.*;

public class AccentPreviewClickProbe {
    static final String A="#112233 #445566", B="#AABBCC #445566", C="#FF0000 #445566";
    static class View {
        static final int GONE=8,VISIBLE=0;
        int visibility=VISIBLE; boolean enabled=true; float alpha=1f;
        void setEnabled(boolean v){enabled=v;} boolean isEnabled(){return enabled;}
        void setAlpha(float v){alpha=v;} void setVisibility(int v){visibility=v;}
    }
    static class TextView extends View {
        String text="";
        void setText(String s){text=s;}
        CharSequence getText(){return text;}
    }
    class EditText extends TextView {
        final int index;
        EditText(int index){this.index=index;}
        @Override void setText(String s){super.setText(s);textChanged(index,s,0,0,s.length());}
        void setError(Object unused){}
    }
    static class ImageView extends View {
        interface Listener{void onClick(View v);}
        Listener listener;
        void setOnClickListener(Listener l){listener=l;}
        void click(){if(enabled)listener.onClick(this);}
    }
    static class SparseIntArray {
        final String seeds;
        SparseIntArray(String seeds){this.seeds=seeds;}
        @Override public SparseIntArray clone(){return new SparseIntArray(seeds);}
    }
    static class MaterialAccentPreview {
        final SparseIntArray colors;
        MaterialAccentPreview(Object context,int account,SparseIntArray colors){this.colors=colors;}
    }
    static class FrameLayout {
        static class LayoutParams{LayoutParams(int w,int h){}}
        MaterialAccentPreview child; int renders;
        Object getContext(){return null;}
        void removeAllViews(){child=null;}
        void addView(MaterialAccentPreview child,LayoutParams params){this.child=child;renders++;}
    }
    static class ExpandedPreview {
        final SparseIntArray colors;
        ExpandedPreview(int account,SparseIntArray colors){this.colors=colors;}
    }
    static class Theme {
        static String fail; static int calls;
        static SparseIntArray getMonetPreviewColors(String seeds){calls++;return seeds.equals(fail)?null:new SparseIntArray(seeds);}
    }
    static class MonetHelper {static String getCustomAccents(){return A;}}
    static class AndroidUtilities {
        static long now,due; static Runnable pending;
        static void reset(){now=due=0;pending=null;}
        static void cancelRunOnUIThread(Runnable r){if(pending==r)pending=null;}
        static void runOnUIThread(Runnable r,long delay){pending=r;due=now+delay;}
        static void tick(long ms){now+=ms;if(pending!=null&&now>=due){Runnable task=pending;pending=null;task.run();}}
    }
    static class Prefs {
        final Map<String,String> values=new HashMap<>(); int selected;
        Prefs edit(){return this;}
        Prefs putInt(String key,int value){selected=value;return this;}
        void apply(){}
        String getString(String key,String def){return values.getOrDefault(key,def);}
    }
    final EditText[] fields={new EditText(0),new EditText(1),new EditText(2)};
    final Prefs presets=new Prefs();
    final FrameLayout previewHolder=new FrameLayout();
    final TextView previewStatus=new TextView(); final ImageView expand=new ImageView();
    SparseIntArray previewColors; String previewSeeds; boolean selecting;
    int preset,currentAccount,presetUpdates,swatches;
    final Runnable updatePreview=this::refreshPreview;
    final List<ExpandedPreview> opened=new ArrayList<>();
    void presentFragment(ExpandedPreview preview){opened.add(preview);}
    void updateSwatch(int i){swatches++;}
    void updatePresetButtons(){presetUpdates++;}
    String tr(String ru,String en){return en;}
    AccentPreviewClickProbe(){
        Theme.calls=0;Theme.fail=null;AndroidUtilities.reset();
        presets.values.put("preset_0",A);presets.values.put("preset_1",B);presets.values.put("preset_2","");
        // CLICK
        selectPreset(0);
    }
    // WATCHER
    // METHODS
    static final List<String> failures=new ArrayList<>();
    static void expect(boolean v,String m){if(!v)failures.add(m);}
    static void baseline(AccentPreviewClickProbe p){expect(p.previewSeeds.equals(A)&&p.expand.enabled&&Theme.calls==1&&p.previewHolder.renders==1,"initial valid A");}
    public static void main(String[] args){
        var p=new AccentPreviewClickProbe();baseline(p);
        p.fields[0].setText("#AABBCC");
        expect(Theme.calls==1&&p.previewSeeds.equals(A)&&AndroidUtilities.pending!=null,"continuous edit remains debounced");
        AndroidUtilities.tick(139);
        expect(Theme.calls==1,"no render before debounce");
        p.expand.click();
        expect(p.opened.size()==1&&p.opened.get(0).colors.seeds.equals(B),"click must open B, not stale A");
        expect(p.previewSeeds.equals(B)&&Theme.calls==2&&p.previewHolder.renders==2&&AndroidUtilities.pending==null,"click flushes once and cancels pending render");
        AndroidUtilities.tick(1000);
        expect(Theme.calls==2&&p.previewHolder.renders==2,"cancelled debounce must not render again");
        p.expand.click();
        expect(p.opened.size()==2&&Theme.calls==2&&p.previewHolder.renders==2,"same draft reuses cached preview");
        expect(p.opened.get(1).colors!=p.previewColors,"expanded palette is independent clone");

        p=new AccentPreviewClickProbe();baseline(p);
        p.fields[0].setText("#12");p.expand.click();
        expect(p.opened.isEmpty()&&!p.expand.enabled&&p.expand.alpha==.45f&&p.previewStatus.visibility==View.VISIBLE,"incomplete edit cannot open old palette");
        expect(p.previewColors.seeds.equals(A)&&Theme.calls==1,"invalid draft may retain miniature without regenerating");
        p.fields[0].setText("#AABBCC");AndroidUtilities.tick(140);p.expand.click();
        expect(p.opened.size()==1&&p.opened.get(0).colors.seeds.equals(B)&&p.expand.enabled&&p.expand.alpha==1f,"valid debounce recovers after invalid");

        p=new AccentPreviewClickProbe();baseline(p);
        Theme.fail=B;p.fields[0].setText("#AABBCC");AndroidUtilities.tick(140);
        expect(Theme.calls==2&&p.previewSeeds.equals(A)&&!p.expand.enabled&&p.expand.alpha==.45f&&p.previewStatus.visibility==View.VISIBLE,"failed generation disables stale A even after debounce");
        p.expand.click();expect(p.opened.isEmpty()&&Theme.calls==2,"failed disabled action cannot open/retry");
        Theme.fail=null;p.fields[0].setText("#112233");AndroidUtilities.tick(140);
        expect(p.expand.enabled&&p.expand.alpha==1f&&Theme.calls==2&&p.previewSeeds.equals(A),"returning to cached A restores valid action, no rerender");
        p.fields[0].setText("#AABBCC");AndroidUtilities.tick(140);p.expand.click();
        expect(p.opened.size()==1&&p.opened.get(0).colors.seeds.equals(B)&&Theme.calls==3,"recovered B opens only after successful render");

        p=new AccentPreviewClickProbe();Theme.fail=B;p.fields[0].setText("#AABBCC");p.expand.click();
        expect(p.opened.isEmpty()&&!p.expand.enabled&&Theme.calls==2&&AndroidUtilities.pending==null,"click-time failed generation cannot open old A");

        p=new AccentPreviewClickProbe();baseline(p);
        p.fields[0].setText("#AABBCC");AndroidUtilities.tick(100);p.fields[0].setText("#FF0000");AndroidUtilities.tick(139);
        expect(Theme.calls==1,"continuous edit postpones preview until quiet interval");
        AndroidUtilities.tick(1);
        expect(Theme.calls==2&&p.previewSeeds.equals(C)&&AndroidUtilities.pending==null,"only last edit renders");
        p.expand.click();expect(Theme.calls==2&&p.opened.get(0).colors.seeds.equals(C),"post-debounce click adds no render");
        p.fields[0].setText("#AABBCC");p.selectPreset(0);
        expect(AndroidUtilities.pending==null&&p.previewSeeds.equals(A)&&Theme.calls==3,"preset selection cancels and refreshes");
        p.selectPreset(2);p.expand.click();
        expect(p.previewSeeds.isEmpty()&&Theme.calls==4&&p.previewStatus.visibility==View.GONE&&p.opened.get(1).colors.seeds.isEmpty(),"blank preset remains wallpaper preview");
        if(!failures.isEmpty())throw new AssertionError(String.join("\n",failures));
    }
}
'''
    fixture = fixture.replace('// CLICK', click).replace('// WATCHER', watcher).replace('// METHODS', methods)
    path = tmp_path / 'AccentPreviewClickProbe.java'
    path.write_text(fixture, encoding='utf-8')
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', str(tmp_path), str(path)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'AccentPreviewClickProbe'], check=True)
