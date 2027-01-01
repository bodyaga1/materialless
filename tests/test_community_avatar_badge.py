"""Linked community rows retain their native avatar action and present a single muted status."""
from pathlib import Path
import subprocess
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
CELL = (ROOT / 'org/telegram/ui/Cells/DialogCell.java').read_text()
BADGE = (ROOT / 'org/telegram/ui/community/CommunityArrowDrawable.java').read_text()


def test_native_mute_is_restored_and_community_keeps_avatar_action():
    gate = java_block(CELL, 'private boolean hasLinkedCommunityBadge()')
    assert '!insideCommunityList' in gate and 'linked_community_id != 0' in gate
    assert 'final boolean reserveMuteSlot = (dialogMuted || isHiddenInCommunity || drawUnmute || dialogMutedProgress > 0) && !drawVerified && (drawScam == 0 || drawScam == DRAW_SCAM_SPAM);' in CELL
    assert 'if (reserveMuteSlot)' in CELL
    assert 'if (dialogsType != 2 && (drawMuted || dialogMutedProgress > 0) && !drawVerified && (drawScam == 0 || drawScam == DRAW_SCAM_SPAM))' in CELL
    assert 'Theme.dialogs_muteDrawable.draw(canvas);' in CELL
    assert 'useCommunityMuteBadge' not in CELL
    assert 'if (hasLinkedCommunityBadge() && isCardStyle())' in CELL
    assert 'if (hasLinkedCommunityBadge() && !isCardStyle())' in CELL
    assert 'dialogMuted' not in java_block(CELL, 'private void drawExpressiveCommunityBadge(')
    assert 'getString(R.string.AccDescrNotificationsMuted)' in CELL
    assert 'parentFragment.showDialog(new CommunitySheet' in CELL


def test_badge_uses_pack_aware_theme_colors_and_distinct_soft_square():
    draw = java_block(BADGE, 'public void drawDialogBadge(')
    refresh = java_block(BADGE, 'private void refreshIcons(')
    legacy = java_block(BADGE, 'public void draw(@NonNull Canvas canvas)')
    assert 'ExpressiveSettings.sectionIconShape(badgeShape, 0, 0, dpf2(10), 1)' in draw
    assert 'ExpressiveSettings.cookie' not in draw and 'canvas.drawRoundRect' not in draw
    shape = java_block((ROOT / 'app/exteraless/settingslist/ExpressiveSettings.java').read_text(), 'public static void sectionIconShape(')
    assert 'shape == 1' in shape and '.42f * r' in shape
    assert 'Theme.key_chats_unreadCounter' in draw
    assert 'ChatCardStyle.pinnedBadgeInk(fill, provider)' in draw
    assert 'ColorUtils.setAlphaComponent(surface, alpha)' in draw and 'ColorUtils.setAlphaComponent(fill, alpha)' in draw
    assert 'IconsResources' in refresh and 'R.drawable.settings_arrow' in refresh
    assert 'R.drawable.list_mute' not in BADGE and 'muteDrawable' not in BADGE
    assert 'getCacheGeneration()' in refresh and 'BaseIconPacks.getSelected()' in refresh
    assert 'lastColorSet = false' in refresh
    assert 'tintArrow(ink)' in draw and 'tintArrow(iconColor)' in legacy
    assert legacy.index('canvas.save()') < legacy.index('canvas.translate(') < legacy.index('canvas.restore()')
    assert 'arrowDrawable.setAlpha(alpha);' in BADGE


def test_avatar_badge_placement_exercises_production_draw_entry_point(tmp_path):
    draw = java_block(CELL, 'private void drawExpressiveCommunityBadge(')
    source = '''class CommunityBadgeProbe {
        static class Canvas {}
        static class AndroidUtilities { static float lerp(float a,float b,float t){return a+(b-a)*t;} }
        static class RectF {
            float left=0, right=52, top=0, bottom=52;
            float width(){return right-left;}
        }
        static class LocaleController { static boolean isRTL; }
        static class Chat { int flags2; }
        static class Progress {float p; float get(){return p;} float getProgress(){return p;} }
        static class CommunityArrowDrawable {
            void drawDialogBadge(Canvas c,float x,float y,int color,Object provider){
                X=x; Y=y; COLOR=color;
            }
        }
        static float X,Y; static int COLOR;
        Chat chat = new Chat(); Progress premiumBlockedT = new Progress(), checkBox = new Progress();
        boolean showTtl, pinned; float ttlProgress, onlineProgress, chatCallProgress, rightFragmentOpenedProgress;
        CommunityArrowDrawable communityArrowDrawable; int cardRenderedColor=0xff203040; Object resourcesProvider;
        int dp(float value){return Math.round(value);}
        boolean hasCardPin(){return pinned;}
        DRAW
        static void check(boolean cond){if(!cond) throw new AssertionError();}
        public static void main(String[] args){
            for(boolean rtl:new boolean[]{false,true}) for(boolean status:new boolean[]{false,true})
              for(boolean star:new boolean[]{false,true}) for(boolean lock:new boolean[]{false,true})
              for(boolean rail:new boolean[]{false,true}) for(boolean pinned:new boolean[]{false,true})
              for(boolean checked:new boolean[]{false,true}){
                CommunityBadgeProbe p = new CommunityBadgeProbe(); LocaleController.isRTL=rtl;
                p.chat.flags2 = star ? 2048 : 0; p.premiumBlockedT.p = lock ? 1 : 0;
                p.showTtl=status; p.rightFragmentOpenedProgress=rail?1:0; p.pinned=pinned;
                p.checkBox.p=checked?1:0;
                for (int step=0;step<=20;step++) {
                  p.rightFragmentOpenedProgress=rail?step/20f:0;
                  p.drawExpressiveCommunityBadge(new Canvas(),new RectF(),rail);
                  boolean forced=star||lock||(!rtl&&status);
                  float t=forced?1:p.rightFragmentOpenedProgress;
                  boolean opposite=rtl&&pinned&&(status||checked);
                  check(Math.abs(X-(46-40*(opposite?t:0)))<.001f);
                  check(Math.abs(Y-(44-36*t))<.001f);
                }
                check(COLOR==p.cardRenderedColor);
                // Single square badge leaves room for the opposite pin and row boundaries.
                float half=10*.92f;
                check(X-half>=-4 && X+half<=56);
                if(pinned && !rtl) check(X-half>20);
              }
        }
    }'''.replace('DRAW', draw)
    file = tmp_path / 'CommunityBadgeProbe.java'
    file.write_text(source)
    subprocess.run(['javac', str(file)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'CommunityBadgeProbe'], check=True)
