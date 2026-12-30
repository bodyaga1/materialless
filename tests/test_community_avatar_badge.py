"""Linked community rows retain their native avatar action and present a single muted status."""
from pathlib import Path
import subprocess
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
CELL = (ROOT / 'org/telegram/ui/Cells/DialogCell.java').read_text()
BADGE = (ROOT / 'org/telegram/ui/community/CommunityArrowDrawable.java').read_text()


def test_community_gate_is_shared_by_title_measurement_and_avatar_rendering():
    gate = java_block(CELL, 'private boolean useCommunityMuteBadge()')
    assert 'isCardStyle() && hasLinkedCommunityBadge()' in gate
    assert '!drawUnmute && !isHiddenInCommunity' in gate
    assert '!isTopic' in gate and 'dialogsType != 2' in gate
    assert 'final boolean reserveMuteSlot = !useCommunityMuteBadge()' in CELL
    assert 'if (reserveMuteSlot)' in CELL
    assert '(useCommunityMuteBadge() ? 32 : 0)' in java_block(CELL, 'private long calcStateHash()')
    assert 'if (useCommunityMuteBadge()) {\n                dialogMutedProgress = drawMuted ? 1f : 0f;' in CELL
    assert 'if (hasLinkedCommunityBadge() && isCardStyle())' in CELL
    assert 'if (hasLinkedCommunityBadge() && !isCardStyle())' in CELL
    assert 'useCommunityMuteBadge() && dialogMuted' in CELL
    # Accessibility and existing actions remain independent of where mute is painted.
    assert 'getString(R.string.AccDescrNotificationsMuted)' in CELL
    assert 'parentFragment.showDialog(new CommunitySheet' in CELL


def test_badge_uses_pack_aware_theme_colors_and_scoped_tint_alpha():
    draw = java_block(BADGE, 'public void drawDialogBadge(')
    refresh = java_block(BADGE, 'private void refreshIcons(')
    legacy = java_block(BADGE, 'public void draw(@NonNull Canvas canvas)')
    assert 'ExpressiveSettings.cookie' in draw and 'canvas.drawRoundRect' in draw
    assert 'Theme.key_chats_unreadCounterMuted' in draw and 'Theme.key_chats_unreadCounter' in draw
    assert 'ChatCardStyle.pinnedBadgeInk(fill, provider)' in draw
    assert 'ColorUtils.setAlphaComponent(surface, alpha)' in draw and 'ColorUtils.setAlphaComponent(fill, alpha)' in draw
    assert 'IconsResources' in refresh and 'R.drawable.settings_arrow' in refresh and 'R.drawable.list_mute' in refresh
    assert 'getCacheGeneration()' in refresh and 'BaseIconPacks.getSelected()' in refresh
    assert 'lastColorSet = false' in refresh and 'badgeInkSet = false' in refresh
    assert 'tintArrow(ink)' in draw and 'tintArrow(iconColor)' in legacy
    assert legacy.index('canvas.save()') < legacy.index('canvas.translate(') < legacy.index('canvas.restore()')
    assert 'if (muteDrawable != null) muteDrawable.setAlpha(alpha);' in BADGE


def test_avatar_badge_placement_exercises_production_draw_entry_point(tmp_path):
    draw = java_block(CELL, 'private void drawExpressiveCommunityBadge(')
    source = '''class CommunityBadgeProbe {
        static class Canvas {}
        static class RectF {
            float left=0, right=52, top=0, bottom=52;
            float width(){return right-left;}
        }
        static class LocaleController { static boolean isRTL; }
        static class Chat { int flags2; }
        static class Progress {float p; float get(){return p;} float getProgress(){return p;} }
        static class CommunityArrowDrawable {
            void drawDialogBadge(Canvas c,float x,float y,boolean onLeft,boolean muted,int color,Object provider){
                X=x; Y=y; LEFT=onLeft; MUTED=muted; COLOR=color;
            }
        }
        static float X,Y; static boolean LEFT,MUTED; static int COLOR;
        Chat chat = new Chat(); Progress premiumBlockedT = new Progress(), checkBox = new Progress();
        boolean showTtl, pinned, moved, dialogMuted; float ttlProgress, onlineProgress, chatCallProgress, rightFragmentOpenedProgress;
        CommunityArrowDrawable communityArrowDrawable; int cardRenderedColor=0xff203040; Object resourcesProvider;
        int dp(float value){return Math.round(value);}
        boolean hasCardPin(){return pinned;} boolean useCommunityMuteBadge(){return moved;}
        DRAW
        static void check(boolean cond){if(!cond) throw new AssertionError();}
        public static void main(String[] args){
            for(boolean rtl:new boolean[]{false,true}) for(boolean status:new boolean[]{false,true})
              for(boolean star:new boolean[]{false,true}) for(boolean lock:new boolean[]{false,true})
              for(boolean rail:new boolean[]{false,true}) for(boolean pinned:new boolean[]{false,true})
              for(boolean checked:new boolean[]{false,true}) for(boolean muted:new boolean[]{false,true}){
                CommunityBadgeProbe p = new CommunityBadgeProbe(); LocaleController.isRTL=rtl;
                p.chat.flags2 = star ? 2048 : 0; p.premiumBlockedT.p = lock ? 1 : 0;
                p.showTtl=status; p.rightFragmentOpenedProgress=rail?1:0; p.pinned=pinned;
                p.checkBox.p=checked?1:0; p.dialogMuted=muted;p.moved=true;
                p.drawExpressiveCommunityBadge(new Canvas(),new RectF(),rail);
                boolean upper=star||lock||(!rtl&&status)||rail;
                boolean left=upper&&rtl&&pinned&&(status||checked);
                check(X==(left?6:46)); check(Y==(upper?8:44)); check(MUTED==muted); check(LEFT==left);
                check(COLOR==p.cardRenderedColor);
                // The expanded pill sits toward the middle and leaves the opposite pin unoccluded.
                float center=X+(muted?(left?6:-6):0); float half=muted?15.5f:9.5f;
                check(center-half>=-4 && center+half<=56);
                if(pinned && !rtl) check(center-half>20);
              }
        }
    }'''.replace('DRAW', draw)
    file = tmp_path / 'CommunityBadgeProbe.java'
    file.write_text(source)
    subprocess.run(['javac', str(file)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'CommunityBadgeProbe'], check=True)
