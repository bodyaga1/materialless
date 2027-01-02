"""Album-colored music rows connect to every visible adjacent chat plate."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
STACK = ROOT / 'org/telegram/ui/Components/ChatActivityTopPanelLayout.java'


def test_real_music_player_joins_chat_panel_and_keeps_playback_handlers():
    stack = STACK.read_text()
    context = (ROOT / 'org/telegram/ui/Components/FragmentContextView.java').read_text()
    player = (ROOT / 'app/exteraless/player/PlayerBarView.java').read_text()
    dispatch = java_block(stack, 'protected void dispatchDraw(')
    assert dispatch.index('prepareJoinedMusicRows()') < dispatch.index('drawSharedBackground(canvas)')
    assert 'if (isJoinedMusicRow(view)) continue;' in dispatch
    assert 'setJoinedMusicPlate(drawingJoinedMusic)' in dispatch
    assert 'drawingJoinedMusic = false;' in dispatch
    assert 'joinedMusicRows.clear();' in dispatch
    assert 'materialChatSpacing' in java_block(stack, 'private boolean musicStyle()')
    assert 'hasMaterialMusicBar()' in java_block(stack, 'private boolean musicStyle()')
    assert '|| isJoinedMusicRow(entry.item.view)' in java_block(stack, 'private void drawSharedBackground(')
    assert 'isJoinedMusicRow(child)' in java_block(stack, 'protected boolean drawChild(')
    assert 'isJoinedMusicRow(panel)' in java_block(stack, 'public boolean isDrawingJoinedPin(')
    joined = java_block(stack, 'private void drawJoinedMusicPlate(')
    assert 'getJoinedMusicPlateColor()' in joined
    assert 'canvas.clipPath(joinedVoiceClip)' in joined
    assert 'drawingJoinedTranslation = isJoinedMusicRow(translationPanel);' in joined
    assert 'joinedAudioStyle() && isViewVisible(pinnedMessagePanel)' in java_block(stack, 'protected void onMeasure(')
    assert 'musicStyle() || pinnedMessagePanel != null' in java_block(stack, 'protected void setChildVisibilityFactor(')
    assert 'md3Bar.setJoinedTopPanel(joined && hasMaterialMusicBar())' in context
    assert 'md3Bar.setPlateInvalidator(this::invalidateAudioTopPanel)' in context
    assert '((ChatActivityTopPanelLayout) getParent().getParent()).invalidate()' in context
    assert 'setBackground(' not in java_block(player, 'private void updatePlate(')
    assert 'setBackground(joined ? null : barBg)' in java_block(player, 'public void setJoinedTopPanel(')
    assert 'setClipToOutline(!joined)' in player
    assert 'playPreviousMessage()' in player and 'playNextMessage()' in player
    assert 'mc.pauseMessage(mo)' in player and 'mc.playMessage(mo)' in player
    assert 'closeButton.setOnClickListener(v -> { if (hasCurrentMusic()) onClose.run(); })' in player
    guard = java_block(player, 'private boolean hasCurrentMusic(')
    assert 'getVisibility() == VISIBLE' in guard
    assert 'actual == current' in guard and 'actual.isMusic()' in guard


@pytest.mark.skipif(not shutil.which('javac') or not shutil.which('java'), reason='JDK required')
def test_joined_music_group_geometry_and_band_weights(tmp_path):
    source = STACK.read_text()
    methods = '\n'.join(java_block(source, marker) for marker in (
        'private void prepareJoinedMusicRows(', 'private boolean adjacentMusicRows(',
        'private boolean isJoinedMusicRow(', 'private float musicBandWeight(',
        'private float panelTop(', 'private float panelBottom('))
    methods = methods.replace('app.exteraless.appearance.ChatHeaderUiHelper', 'ChatHeaderUiHelper')
    probe = tmp_path / 'JoinedMusicProbe.java'
    probe.write_text('''
import java.util.*;
import app.exteraless.appearance.JoinedVoicePanelGeometry;
class JoinedMusicProbe {
    static float density=1f;
    static float dp(float d){return d*density;}
    static class ChatHeaderUiHelper{
        static float getTopPanelPillInset(){return dp(1);}
        static float getTopPanelPillGap(){return dp(4);}
    }
    static class View{
        final float height;
        View(float h){height=dp(h);}
        float getMeasuredHeight(){return height;}
    }
    static class RectF {
        float left,top,right,bottom;
        void set(float l,float t,float r,float b){left=l;top=t;right=r;bottom=b;}
        float width(){return right-left;}
        float height(){return bottom-top;}
    }
    static class Holder{View view;Holder(View v){view=v;}}
    static class ListAnimator{static class Entry<T>{
        Holder item;RectF rect=new RectF();float alpha=1;
        Entry(View v,float top){item=new Holder(v);rect.top=dp(top);}
        float getVisibility(){return alpha;}
        RectF getRectF(){return rect;}
    }}
    List<ListAnimator.Entry<Holder>> entries=new ArrayList<>();
    final ArrayList<ListAnimator.Entry<Holder>> joinedMusicRows=new ArrayList<>();
    RectF joinedVoiceRect=new RectF();
    View music=new View(52), pin=new View(48), translation=new View(48), alerts=new View(40), photo=new View(36);
    boolean drawingJoinedMusic, style=true; float joinedMusicNeighborVisibility,animatedHeight;
    boolean musicStyle(){return style;}
    View voicePanel(){return music;}
    int getEntriesCount(){return entries.size();}
    ListAnimator.Entry<Holder> getEntry(int i){return entries.get(i);}
    float getMeasuredWidth(){return dp(360);}
    float getPaddingTop(){return dp(7);}
    float getPaddingLeft(){return dp(12);}
    float getPaddingRight(){return dp(12);}
    JoinedMusicProbe getMetadata(){return this;}
    float getTotalHeight(){return animatedHeight;}
    ListAnimator.Entry<Holder> row(View v,float top){var r=new ListAnimator.Entry<Holder>(v,top);entries.add(r);return r;}
    void height(float h){animatedHeight=dp(h);}
''' + methods + '''
    static void yes(boolean v){if(!v)throw new AssertionError();}
    void same(float a,float b){if(Math.abs(a-b)>0.01f)throw new AssertionError(a+" != "+b);}
    void bounds(float t,float b){same(joinedVoiceRect.top,dp(t));same(joinedVoiceRect.bottom,dp(b));}
    public static void main(String[] args) {
        for(float d:new float[]{1f,1.25f,2.625f,3.5f}){
            density=d;
            var p=new JoinedMusicProbe();
            p.row(p.music,0);p.height(52);p.prepareJoinedMusicRows();yes(!p.drawingJoinedMusic);
            // Without a pin, translation still joins the colored player.
            var tr=p.row(p.translation,56);p.height(104);p.prepareJoinedMusicRows();
            yes(p.drawingJoinedMusic&&p.isJoinedMusicRow(p.translation));p.bounds(8,110);
            p.same(p.musicBandWeight(0),dp(54));p.same(p.musicBandWeight(1),dp(50));
            // The dark lower band shrinks continuously into the standalone color.
            float prev=Float.MAX_VALUE;
            for(int i=100;i>0;i--){
                tr.alpha=i/100f;p.height(52+52*tr.alpha);p.prepareJoinedMusicRows();
                yes(p.drawingJoinedMusic);
                float band=p.musicBandWeight(1)/(p.musicBandWeight(0)+p.musicBandWeight(1));
                yes(band<=prev);prev=band;
                p.same(p.joinedMusicNeighborVisibility,tr.alpha);
                p.same(p.joinedVoiceRect.bottom,p.getPaddingTop()+p.animatedHeight-dp(tr.alpha));
            }
            tr.alpha=0;p.height(52);p.prepareJoinedMusicRows();yes(!p.drawingJoinedMusic);
            // Pin, player, alert, photo and translation — stable order with
            // shuffled animator entries and varied row heights.
            p.entries.clear();p.row(p.translation,192);p.row(p.music,52);p.row(p.pin,0);
            p.row(p.alerts,108);p.row(p.photo,152);p.height(240);
            p.prepareJoinedMusicRows();yes(p.joinedMusicRows.size()==5);
            yes(p.joinedMusicRows.get(0).item.view==p.pin&&p.joinedMusicRows.get(4).item.view==p.translation);
            p.bounds(8,246);
            float total=0;for(int i=0;i<5;i++) total+=p.musicBandWeight(i);p.same(total,dp(240));
            // Never bridge actual vacant space to a disconnected row.
            p.entries.get(0).rect.top=dp(250);p.height(298);p.prepareJoinedMusicRows();
            yes(p.joinedMusicRows.size()==4&&!p.isJoinedMusicRow(p.translation));
            p.style=false;p.prepareJoinedMusicRows();yes(!p.drawingJoinedMusic&&p.joinedMusicRows.isEmpty());
        }
    }
}''')
    subprocess.run(['javac', '-d', str(tmp_path),
                    str(ROOT / 'app/exteraless/appearance/JoinedVoicePanelGeometry.java'), str(probe)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'JoinedMusicProbe'], check=True)
