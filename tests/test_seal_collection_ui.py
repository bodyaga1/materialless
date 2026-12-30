"""Collection entry points keep issued seals separate from the public preference."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"

def test_profile_collection_row_and_click():
    profile = (JAVA / "org/telegram/ui/ProfileActivity.java").read_text()
    rows = java_block(profile, "public void updateRowsIds()")
    assert "sealCollectionRow = -1;" in rows
    assert "shouldShowSealCollection()" in rows
    helper = java_block(profile, "private boolean shouldShowSealCollection()")
    assert "collectionOf(userId).isEmpty()" in helper
    assert "transferOwnershipReady()" in helper and "lastKnownSealCollectionOwner == userId" in helper
    assert "lastKnownSealCollectionOwner = 0" in helper
    assert "sealCollectionRow = rowCount++" in rows
    assert "new app.exteraless.badges.ProfileSealCollectionCard" in profile
    assert "new app.exteraless.badges.SealCollectionActivity(userId)" in profile
    assert "if (newItemPosition == sealCollectionRow) return false;" in profile
    assert "put(++pointer, sealCollectionRow, sparseIntArray);" in profile

def test_main_seal_choice_and_previews():
    root = JAVA / "app/exteraless/badges"
    screen = (root / "SealCollectionActivity.java").read_text()
    preference = (root / "SealPreferences.java").read_text()
    controller = (JAVA / "com/exteragram/messenger/badges/BadgesController.java").read_text()
    settings = (JAVA / "app/exteraless/settings/MateriallessSettingsActivity.java").read_text()
    assert "Badge" in screen and "collectionOf(owner)" in screen
    assert "if (own())" in screen and "toggleProfile(badge)" in screen
    assert "selected.size() >= BadgesRepository.MAX_PROFILE_SEALS" in screen
    assert "В профиле уже четыре печати" in screen and "Four seals in your profile" in screen
    assert 'tr("В профиле: ", "In profile: ")' in screen
    assert "array.length() > BadgesRepository.MAX_PROFILE_SEALS" in preference
    assert "selected.size() > BadgesRepository.MAX_PROFILE_SEALS" in preference
    assert "seal.setOnClickListener(v -> open.run())" in screen
    assert "seal.setContinuousShowcase(true)" in screen
    assert "SharedLocalPremium.linkForGifts" in screen
    assert "getClientUserId() != owner" in preference
    assert "collectibleOf(owner, badge.kind.displayId)" in preference
    assert "displayBadgesOf(id)" in controller
    assert "profileBadgesOf(user.id)" in controller
    assert "selectProfile(currentAccount, owner, selected" in screen
    assert "SealCollectionActivity(getUserConfig().getClientUserId())" in settings


def test_collection_uses_the_same_edge_to_edge_glass_host_as_stats():
    screen = (JAVA / "app/exteraless/badges/SealCollectionActivity.java").read_text()
    stats = (JAVA / "app/exteraless/settings/MateriallessStatsActivity.java").read_text()
    view = java_block(screen, "public View createView(Context context)")
    assert 'public boolean isSupportEdgeToEdge() { return true; }' in screen
    for part in ('FrameLayout root = new FrameLayout(context)', 'SectionsScrollView scroll = new SectionsScrollView(',
                 'scroll.setDrawBackground(false)', 'root.addView(scroll, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)',
                 'applyStandaloneSettingsHeader(scroll)'):
        assert part in view and part in stats
    assert 'fragmentView = root' in view and 'fragmentView = scroll' not in view
    assert 'actionBar.setTitle(tr("Коллекция", "Collection"))' in view
    assert 'content.setPadding(dp(16), dp(8), dp(16), dp(16))' in view


def test_collection_tiles_keep_actions_immediately_after_date():
    screen = (JAVA / "app/exteraless/badges/SealCollectionActivity.java").read_text()
    render = java_block(screen, "private void render(boolean force)")
    tile = java_block(screen, "private LinearLayout makeTile(")
    assert 'new SealGridRow(context)' in render
    assert 'new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1)' in render
    assert 'if (!main) name.setMinLines(2)' in tile
    assert 'new LinearLayout.LayoutParams(0, 0, 1f)' not in tile
    assert tile.index('tile.addView(date,') < tile.index('TextView details = button')
    assert 'tile.addView(details, ExpressiveStyle.row(-1, -2, 0, 10))' in tile
    assert "✓" not in tile
    assert 'profile.setSelected(inProfile)' in tile and 'toggleProfile(badge)' in tile
    assert 'tr("В профиле", "In profile")' in tile
    assert 'inProfile ? tr("Убрать из профиля"' in tile
    assert 'if (!main) profile.setOnClickListener(v -> toggleProfile(badge))' in tile


def test_unpaired_received_seal_preserves_half_width_without_stretching():
    screen = (JAVA / "app/exteraless/badges/SealCollectionActivity.java").read_text()
    render = java_block(screen, "private void render(boolean force)")
    lone = java_block(render, "if (row != null && row.getChildCount() == 1)")
    assert "new LinearLayout.LayoutParams(0, 0, 1)" in lone
    assert "spacer.setMarginStart(dp(8))" in lone
    assert "row.addView(new View(context), spacer)" in lone
    assert "tileParams.height" not in lone
    assert render.index("addNewYearGift(context, campaignState)") < render.index("addHero(context, main)")


def test_grid_row_measures_natural_height_even_when_scroll_remeasures(tmp_path):
    java = shutil.which("java")
    javac = shutil.which("javac")
    if not java or not javac:
        pytest.skip("JDK required")
    source = (JAVA / "app/exteraless/badges/SealCollectionActivity.java").read_text()
    row = java_block(source, "private static final class SealGridRow")
    probe = tmp_path / "GridRowProbe.java"
    probe.write_text("""
import java.util.*;
class GridRowProbe {
    static final class Context {}
    static class MeasureSpec {
        static final int UNSPECIFIED=0, EXACTLY=1, AT_MOST=2;
        static int makeMeasureSpec(int size,int mode){return size*4+mode;}
        static int getMode(int spec){return spec%4;}
        static int getSize(int spec){return spec/4;}
    }
    static class View {
        static final int VISIBLE=0,GONE=8;
        static class LayoutParams {int height=-2;}
        int width,height,naturalHeight,visibility=VISIBLE;
        final LayoutParams lp=new LayoutParams();
        View(int naturalHeight){this.naturalHeight=naturalHeight;}
        int getVisibility(){return visibility;}
        LayoutParams getLayoutParams(){return lp;}
        int getMeasuredWidth(){return width;}
        int getMeasuredHeight(){return height;}
        void measure(int widthSpec,int heightSpec){
            width=MeasureSpec.getSize(widthSpec);
            height=MeasureSpec.getMode(heightSpec)==MeasureSpec.EXACTLY?MeasureSpec.getSize(heightSpec):naturalHeight;
        }
    }
    static class LinearLayout extends View {
        static final int HORIZONTAL=0;
        final ArrayList<View> children=new ArrayList<>();
        boolean baseline=true;
        int measuredMode;
        LinearLayout(Context c){super(0);}
        void setOrientation(int o){if(o!=HORIZONTAL)throw new AssertionError();}
        void setBaselineAligned(boolean b){baseline=b;}
        int getChildCount(){return children.size();}
        View getChildAt(int i){return children.get(i);}
        protected void onMeasure(int ws,int hs){
            measuredMode=MeasureSpec.getMode(hs);
            width=MeasureSpec.getSize(ws);height=0;
            // Horizontal weighted children are assigned their column width by
            // the platform. This stub models natural child measurement only;
            // the subclass being exercised is the actual production code.
            for(View v:children)if(v.visibility!=GONE){
                v.measure(MeasureSpec.makeMeasureSpec((width-8)/2,MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
                height=Math.max(height,v.height);
            }
            if(measuredMode==MeasureSpec.EXACTLY)height=MeasureSpec.getSize(hs);
        }
    }
""" + row + """
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        // empty, one with placeholder, pairs of unequal titles, huge fonts,
        // narrow and wide layouts, both measurement passes of fillViewport.
        for(int w:new int[]{240,320,400,768})for(int count=0;count<=2;count++)
        for(int natural:new int[]{180,310,495})for(int mode=0;mode<=2;mode++){
            SealGridRow row=new SealGridRow(new Context());
            if(count>0)row.children.add(new View(natural));
            if(count==1){View spacer=new View(0);spacer.lp.height=0;row.children.add(spacer);}
            if(count==2)row.children.add(new View(natural+73));
            row.onMeasure(MeasureSpec.makeMeasureSpec(w,1),MeasureSpec.makeMeasureSpec(900,mode));
            check(!row.baseline&&row.measuredMode==MeasureSpec.UNSPECIFIED);
            int expected=count==0?0:count==1?natural:natural+73;
            check(row.height==expected);
            if(count>0)check(row.children.get(0).height==expected);
            if(count==1)check(row.children.get(1).height==0);
            if(count==2)check(row.children.get(1).height==expected);
            row.onMeasure(MeasureSpec.makeMeasureSpec(w,1),MeasureSpec.makeMeasureSpec(2000,1));
            check(row.height==expected);
        }
    }
}
""", encoding="utf-8")
    subprocess.run([javac, "-d", str(tmp_path), str(probe)], check=True)
    subprocess.run([java, "-ea", "-cp", str(tmp_path), "GridRowProbe"], check=True)


def test_refresh_has_a_fixed_single_status_row_and_accessible_retry():
    screen = (JAVA / "app/exteraless/badges/SealCollectionActivity.java").read_text()
    render = java_block(screen, "private void render(boolean force)")
    row = java_block(screen, "private void addRefreshRow(")
    update = java_block(screen, "private void updateRefreshUi()")
    assert render.count("addRefreshRow(context)") == 1
    assert "refreshStatus.setMinLines(statusLines)" in row
    assert "refreshStatus.setMaxLines(statusLines)" in row
    assert "new LinearLayout.LayoutParams(dp(48), dp(48))" in row
    assert "action.setMarginStart(dp(8))" in row
    assert "refreshButton.setOnClickListener(v -> refreshCollection())" in row
    assert "refreshStatus.setVisibility" not in update
    assert "refreshStatus.setContentDescription(status)" in update
    assert "refreshButton.setEnabled(!refreshing)" in update
    assert "SealShowcases.State.FAILED" in update and "last confirmed data" in update
    assert "Ownership not verified" in update and "Checking ownership" in update
    assert "removeAllViews" not in update and "render(" not in update


def test_new_year_gift_claim_uses_verified_session_and_reveal():
    root = JAVA / "app/exteraless/badges"
    screen = (root / "SealCollectionActivity.java").read_text()
    claims = (root / "NewYearClaims.java").read_text()
    sheet = (root / "SupporterSheet.java").read_text()
    view = (root / "SupporterSealView.java").read_text()
    render = java_block(screen, "private void render(boolean force)")
    tile = java_block(screen, "private void addNewYearGift(")
    claim = java_block(screen, "private void claimNewYear()")
    session = java_block(screen, "private void withSession(boolean claiming")
    assert "own() && peer != null && NewYearClaims.configured()" in render
    assert "noneMatch(badge -> badge.kind == SupporterBadge.Kind.TREE)" in render
    assert "case UPCOMING" in tile and "case OPEN" in tile and "case CLOSED" in tile
    assert "owner ID will be visible in materialless" in tile
    assert "withSession(true, this::claimNewYear)" in tile
    assert "SharedLocalPremium.linkForGifts" in session
    assert "NewYearClaims.claim(currentAccount, owner" in claim and "data != null && badge != null" in claim
    assert "SupporterSheet.showClaimed(this, peer(), badge)" in claim
    assert "UserConfig.getInstance(account).getClientUserId() != owner" in claims
    assert "NewYearGrant.verify(row, NewYearGrant.ISSUER_PUBLIC_KEY)" in claims
    assert "grant.owner != owner" in claims
    assert "collectibleOf(user.id, badge.kind.displayId)" in sheet
    assert "if (claimed) seal.setCelebration();" in sheet
    assert "if (celebration) drawCelebration(canvas, extent)" in view
    assert "LiteMode.isEnabled(LiteMode.FLAG_PARTICLES)" in java_block(view, "private void drawCelebration(")


def test_seal_transfer_consent_and_stale_ownership():
    root = JAVA / "app/exteraless/badges"
    ui = (root / "SealTransferUi.java").read_text()
    screen = (root / "SealCollectionActivity.java").read_text()
    proof = (root / "SealTransferProof.java").read_text()
    repository = (root / "BadgesRepository.java").read_text()
    preferences = (root / "SealPreferences.java").read_text()
    assert "kind == SupporterBadge.Kind.ORBIT || kind != null && kind.isGuitar()" in proof
    assert "materialless-seal-transfer-v1" in proof and "BadgesCrypto.verify(pin" in proof
    assert "SealTransferProof.configured() && SealTransferProof.transferable(kind)" in repository
    assert "if (proof == null) return null;" in repository
    assert "SealTransferLedger.current(officialCatalogueFingerprint, officialCatalogueRevision)" in repository
    assert "compatibilityNotice()" in ui and "Older versions can show the previous owner" in ui
    assert "Номер" in screen or "номер" in screen
    assert "The seal remains yours until" in ui and "sender loses ownership" in ui
    assert 'addCenteredChoice(tr("Принять", "Accept")' in ui
    assert "SealTransferLedger.verify(data.optJSONObject" in ui
    assert "SharedLocalPremium.linkForGifts" in ui
    assert "transferReadyForChoice()" in screen and 'result.done(null, "ownership_pending")' in preferences


def test_fourth_profile_seal_is_not_a_legacy_catalogue_or_chat_slot():
    root = JAVA / "app/exteraless/badges"
    repo = (root / "BadgesRepository.java").read_text()
    drawable = (root / "MultiBadgeDrawable.java").read_text()
    profile = (JAVA / "org/telegram/ui/ProfileActivity.java").read_text()
    premium = (JAVA / "app/exteraless/premium/SharedLocalPremium.java").read_text()
    assert "MAX_BADGES = 3" in repo and "MAX_PROFILE_SEALS = 4" in repo
    selection = java_block(repo, "public synchronized List<SupporterBadge> profileCollectionOf")
    assert "selected == null ? MAX_BADGES : MAX_PROFILE_SEALS" in selection
    assert "owned.contains(badge)" in selection and "result.size() == limit" in selection
    assert "SealPreferences.preferred(id)" in selection and "result.add(0, main)" in selection
    assert "SealShowcases" not in selection and "orbitSealsOf" not in selection
    assert "visibleBadges(result, MAX_BADGES)" in java_block(repo, "public synchronized List<BadgeDTO> displayBadgesOf")
    assert "profile ? PROFILE_MAX : MAX" in drawable
    assert "this(parent, sizePx, cacheType, false)" in drawable
    assert "CACHE_TYPE_KEYBOARD, true)" in java_block(profile, "private Drawable getBadgeDrawable")
    assert '"&profile_limit=4"' in premium
