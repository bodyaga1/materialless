"""ShareAlert's header surface starts one actual pill inset above the pill."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram/ui'
SHARE = (ROOT / 'Components/ShareAlert.java').read_text()
STORY = (ROOT / 'Stories/PeerStoriesView.java').read_text()


def test_story_entry_uses_actual_surface_and_preserves_input_layout():
    entry = java_block(STORY, 'private void shareStory(')
    assert 'new ShareAlert(' in entry
    assert entry.index('shareAlert.setStoryToShare(currentStory.storyItem)') < entry.index('delegate.showDialog(shareAlert)')
    assert 'scrollOffsetY - backgroundPaddingTop - getSheetHeaderOverhang() + topOffset' in SHARE
    assert 'shadowDrawable.setBounds(0, top, getMeasuredWidth(), height)' in SHARE
    assert 'newSheetBackgroundTop = top + backgroundPaddingTop + currentPanTranslationY' in SHARE
    assert 'sheetBackgroundTop - frameLayout.getY()' in SHARE
    assert 'frameLayout.addView(searchView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 40, Gravity.BOTTOM | Gravity.LEFT, 11, 7, 11, 11))' in SHARE
    assert 'frameLayout.setTranslationY(scrollOffsetY + currentPanTranslationY)' in SHARE
    assert 'searchView.setCloseButtonOnClickListener(' in SHARE
    assert 'searchView.editText.setOnEditorActionListener(' in SHARE


def test_story_surface_gap_exact_at_multiple_densities_and_offsets(tmp_path):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    method = java_block(SHARE, 'private int getSheetHeaderOverhang(')
    probe = tmp_path / 'StoryShareGapProbe.java'
    probe.write_text('''class StoryShareGapProbe {
        static float density=1;
        static int dp(float d){return (int)Math.ceil(d*density);}
        boolean materialShareLink=true;
        Object storyItem=new Object(), switchView;
        static class View {
            int left, top, height, paddingLeft, paddingTop;
            int getLeft(){return left;}int getTop(){return top;}
            int getHeight(){return height;}int getPaddingLeft(){return paddingLeft;}
            int getPaddingTop(){return paddingTop;}
        }
        View searchView=new View();
    ''' + method + '''
        static void check(boolean b){if(!b)throw new AssertionError();}
        public static void main(String[] args){
            for(float d:new float[]{.75f,1,1.25f,1.5f,2,2.625f,3,3.5f,4}){
                density=d;StoryShareGapProbe p=new StoryShareGapProbe();
                // The actual FrameLayout gravity and dimensions used by ShareAlert.
                p.searchView.left=dp(11);p.searchView.height=dp(40);
                p.searchView.top=dp(58)-p.searchView.height-dp(11);
                for(int padding:new int[]{0,dp(3),dp(4)}){
                    p.searchView.paddingLeft=padding;p.searchView.paddingTop=padding;
                    int overhang=p.getSheetHeaderOverhang();
                    for(int offset:new int[]{0,30,123,500})for(int pan:new int[]{-140,0,90}){
                        // Both header and surface receive the same scroll + pan + offset.
                        int headerTop=offset+pan, sheetTop=headerTop-overhang;
                        int pillTop=headerTop+p.searchView.top+p.searchView.paddingTop;
                        check(pillTop-sheetTop==p.searchView.left+p.searchView.paddingLeft);
                    }
                }
                p.materialShareLink=false;check(p.getSheetHeaderOverhang()==dp(13));
                p.materialShareLink=true;p.storyItem=null;
                check(p.getSheetHeaderOverhang()==Math.max(0,p.searchView.left+p.searchView.paddingLeft-p.searchView.top-p.searchView.paddingTop));
                p.storyItem=new Object();p.switchView=new Object();check(p.getSheetHeaderOverhang()==dp(13));
                p.switchView=null;p.searchView.height=0;check(p.getSheetHeaderOverhang()==dp(13));
                p.searchView=null;check(p.getSheetHeaderOverhang()==dp(13));
            }
        }
    }''')
    subprocess.run(['javac', str(probe)],check=True)
    subprocess.run(['java','-cp',str(tmp_path),'StoryShareGapProbe'],check=True)
