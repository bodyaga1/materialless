"""Profile collection preview lays out the selected, owned seals without running the mesh renderer."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
CARD = (JAVA / "app/exteraless/badges/ProfileSealCollectionCard.java").read_text()


def test_profile_preview_entry_keeps_full_collection_and_card_action():
    profile = (JAVA / "org/telegram/ui/ProfileActivity.java").read_text()
    assert "new app.exteraless.badges.ProfileSealCollectionCard" in profile
    assert "BadgesRepository.INSTANCE.collectionOf(userId)," in profile
    assert "presentFragment(new app.exteraless.badges.SealCollectionActivity(userId))" in profile
    bind = java_block(CARD, "public void bind(")
    assert "seals.removeAllViews()" in bind and "for (SupporterBadge badge : visible)" in bind
    assert "SupporterSealView.thumbnail(getContext(), badge.kind, resourcesProvider)" in bind
    assert "image.setContentDescription" in bind
    assert "card.setOnClickListener(v -> open.run())" in bind
    assert "MaterialMotion.pressCard(card, false)" in CARD
    assert "new SupporterSealView" not in CARD
    assert "seals = new SealPreview(context)" in CARD
    assert "repo.showcaseOf(owner)" in bind
    assert "MAX_COLUMNS = 4" in CARD
    assert 'collection.size() + " / "' in bind
    # The classic profile constructs and binds the card just like Expressive.
    selector = java_block(profile, "public int getItemViewType(int position)")
    assert selector.index("if (position == sealCollectionRow && position >= 0)") < selector.index("if (expressiveProfile != null")
    assert "new app.exteraless.badges.ProfileSealCollectionCard(mContext, resourcesProvider, expressiveProfile != null)" in profile
    assert "material ? colors.hero : Theme.getColor(Theme.key_windowBackgroundWhite, provider)" in CARD
    rows = java_block(profile, "public void updateRowsIds()")
    assignment = rows.index("sealCollectionRow = rowCount++")
    assert "expressiveProfile" not in rows[rows.index("if (user != null && !user.scam && !user.fake && !user.verified"):assignment]


def test_preview_grid_measures_all_thumbnails_and_reflows(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    grid = java_block(CARD, "private static final class SealPreview extends ViewGroup")
    probe = tmp_path / "GridProbe.java"
    probe.write_text('''
import java.util.ArrayList;
import java.util.TreeMap;
class GridProbe {
    static final int MAX_COLUMNS=4;
    static double density=1;
    static int dp(int d){return (int)Math.ceil(d*density);}
    static class Context {}
    static class LocaleController {static boolean isRTL;}
    static class MeasureSpec {
        static int UNSPECIFIED=0,EXACTLY=1,AT_MOST=2;
        static int makeMeasureSpec(int size,int mode){return size*4+mode;}
        static int getMode(int spec){return spec%4;}
        static int getSize(int spec){return spec/4;}
    }
    static class View {
        static int LAYOUT_DIRECTION_RTL=1;
        int left,top,right,bottom,measuredWidth,measuredHeight,direction;
        int padLeft,padTop,padRight,padBottom;
        int getPaddingLeft(){return padLeft;}
        int getPaddingTop(){return padTop;}
        int getPaddingRight(){return padRight;}
        int getPaddingBottom(){return padBottom;}
        int getLayoutDirection(){return direction;}
        int getMeasuredWidth(){return measuredWidth;}
        int getMeasuredHeight(){return measuredHeight;}
        void measure(int w,int h){onMeasure(w,h);}
        protected void onMeasure(int w,int h){setMeasuredDimension(MeasureSpec.getSize(w),MeasureSpec.getSize(h));}
        void setMeasuredDimension(int w,int h){measuredWidth=w;measuredHeight=h;}
        int resolveSize(int d,int s){return MeasureSpec.getMode(s)==MeasureSpec.EXACTLY?MeasureSpec.getSize(s):
            MeasureSpec.getMode(s)==MeasureSpec.AT_MOST?Math.min(d,MeasureSpec.getSize(s)):d;}
        void layout(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;onLayout(true,l,t,r,b);}
        protected void onLayout(boolean changed,int l,int t,int r,int b){}
    }
    static class ViewGroup extends View {
        ViewGroup(Context c){}
        final ArrayList<View> children=new ArrayList<>();
        int getChildCount(){return children.size();}
        View getChildAt(int i){return children.get(i);}
    }
    '''+grid+'''
    static void check(boolean b){if(!b)throw new AssertionError();}
    static TreeMap<Integer,Integer> layout(SealPreview grid,int width,int count,boolean rtl) {
        grid.children.clear();
        for(int i=0;i<count;i++)grid.children.add(new View());
        LocaleController.isRTL=rtl;
        grid.measure(MeasureSpec.makeMeasureSpec(width,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
        grid.layout(0,0,width,grid.getMeasuredHeight());
        TreeMap<Integer,Integer> rowCounts=new TreeMap<>();
        View prior=null;
        for(View child:grid.children){
            check(child.measuredWidth==child.measuredHeight && child.measuredWidth>0);
            check(child.left>=grid.padLeft && child.top>=grid.padTop);
            check(child.right<=width-grid.padRight && child.bottom<=grid.getMeasuredHeight()-grid.padBottom);
            check(child.right-child.left==child.measuredWidth && child.bottom-child.top==child.measuredHeight);
            if(prior!=null && child.top==prior.top){
                check(rtl?child.right+grid.gap<=prior.left:child.left>=prior.right+grid.gap);
            }else if(prior!=null){check(child.top>=prior.bottom+grid.gap);}
            rowCounts.merge(child.top,1,Integer::sum);prior=child;
        }
        check(rowCounts.values().stream().mapToInt(Integer::intValue).sum()==count);
        if(count>0){
            int min=rowCounts.values().stream().mapToInt(Integer::intValue).min().getAsInt();
            int max=rowCounts.values().stream().mapToInt(Integer::intValue).max().getAsInt();
            check(max-min<=1 && max<=4 && rowCounts.size()<=2);
        }
        return rowCounts;
    }
    public static void main(String[] args){
        SealPreview grid=new SealPreview(new Context());
        for(double scale:new double[]{1,1.25,2,3.5}){
            density=scale;
            check(new ArrayList<>(layout(grid,dp(296),7,false).values()).equals(java.util.List.of(4,3)));
            check(new ArrayList<>(layout(grid,dp(180),7,true).values()).equals(java.util.List.of(4,3)));
            check(new ArrayList<>(layout(grid,dp(600),7,false).values()).equals(java.util.List.of(4,3)));
            check(new ArrayList<>(layout(grid,dp(600),8,false).values()).equals(java.util.List.of(4,4)));
            for(int w:new int[]{32,100,150,180,240,296,320,500,700}){
                for(int count=0;count<=8;count++)for(boolean rtl:new boolean[]{false,true}){
                    grid.padLeft=dp(3);grid.padRight=dp(3);grid.padTop=grid.padBottom=dp(2);
                    layout(grid,dp(w),count,rtl);
                }
            }
            grid.padLeft=grid.padRight=grid.padTop=grid.padBottom=0;
        }
    }
}
''')
    subprocess.run([javac, str(probe)], check=True, timeout=30)
    subprocess.run([java, "-cp", str(tmp_path), "GridProbe"], check=True, timeout=30)


def test_pending_proof_preserves_collection_entry_without_claiming_count(tmp_path):
    profile = (JAVA / 'org/telegram/ui/ProfileActivity.java').read_text()
    screen = (JAVA / 'app/exteraless/badges/SealCollectionActivity.java').read_text()
    bind = java_block(CARD, 'public void bind(')
    status = java_block(CARD, 'private void updateStatus()')
    assert 'transferOwnershipReady()' in status and 'Проверяем коллекцию…' in status
    assert 'peer != null && (!transferReady || !own() && !showcaseReady)' in screen and 'Проверяем коллекцию…' in screen
    method = java_block(profile, 'private boolean shouldShowSealCollection(').replace('app.exteraless.badges.BadgesRepository', 'BadgesRepository')
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        pytest.skip('JDK required')
    probe = tmp_path / 'CollectionCheck.java'
    probe.write_text('''
import java.util.List;
public class CollectionCheck {
    static class BadgesRepository {
        static final BadgesRepository INSTANCE = new BadgesRepository();
        boolean ready = true, owned, showcaseReady, empty, hidden;
        List<Integer> collectionOf(long id) { return owned ? List.of(1) : List.of(); }
        boolean transferOwnershipReady() { return ready; }
        boolean showcaseReady() { return showcaseReady; }
        boolean showcaseHidden(long id) { return hidden; }
        List<Integer> showcaseOf(long id) { return empty || hidden ? List.of() : collectionOf(id); }
    }
    static class UserConfig { long getClientUserId() { return 100; } }
    UserConfig getUserConfig() { return new UserConfig(); }
    long userId = 1, lastKnownSealCollectionOwner;
    ''' + method + '''
    static void expect(boolean b) { if (!b) throw new AssertionError(); }
    public static void main(String[] args) {
        CollectionCheck p = new CollectionCheck(); BadgesRepository data = BadgesRepository.INSTANCE;
        expect(!p.shouldShowSealCollection());
        data.owned = true; expect(!p.shouldShowSealCollection()); // no frame showing a previously hidden showcase before refresh
        data.showcaseReady = true; expect(p.shouldShowSealCollection());
        data.owned = false; data.ready = false; expect(p.shouldShowSealCollection());
        p.userId = 2; expect(!p.shouldShowSealCollection()); // no rows for an unrelated peer
        p.userId = 1; expect(p.shouldShowSealCollection());
        data.ready = true; expect(!p.shouldShowSealCollection()); // verified transfer/revocation
        data.ready = false; expect(!p.shouldShowSealCollection()); // cannot resurrect a lost collection
        data.ready = true; data.owned = true; data.showcaseReady = true; data.empty = true;
        expect(!p.shouldShowSealCollection()); // empty selection hidden for visitors
        p.userId = 100; expect(p.shouldShowSealCollection()); // owner can configure an empty selection
        data.empty = false; data.hidden = true;
        expect(!p.shouldShowSealCollection()); // explicit hide removes own card too
        p.userId = 1; expect(!p.shouldShowSealCollection());
        data.hidden = false; expect(p.shouldShowSealCollection()); // restore shows existing selection
    }
}
''')
    subprocess.run([javac, str(probe)], check=True, timeout=30)
    subprocess.run([java, '-cp', str(tmp_path), 'CollectionCheck'], check=True, timeout=30)


def test_profile_card_spacing_and_settings_routes():
    profile = (JAVA / "org/telegram/ui/ProfileActivity.java").read_text()
    settings = (JAVA / "org/telegram/ui/SettingsActivity.java").read_text()
    expressive = (JAVA / "app/exteraless/settingslist/ExpressiveProfile.java").read_text()
    settings_expressive = (JAVA / "app/exteraless/settingslist/ExpressiveSettings.java").read_text()
    music = (JAVA / "app/exteraless/components/ProfileMusicCard.java").read_text()
    assert "private static final int CARD_TOP_GAP = 12;" in expressive
    assert "public static final int CARD_GAP_DP = CARD_TOP_GAP;" in expressive
    tiles = java_block(expressive, "public void bindTiles(LinearLayout grid)")
    # A grid with no actions contributes one gap, not zero or two.
    assert "dp(tiles.isEmpty() ? 0 : CARD_GAP_DP), dp(14), dp(CARD_GAP_DP)" in tiles
    assert "i == 0 ? 0 : CARD_GAP_DP" in tiles and "lp.setMarginStart(dp(CARD_GAP_DP))" in tiles
    assert "setPadding(side, 0, side, dp(ExpressiveProfile.CARD_GAP_DP))" in CARD
    assert "setPadding(side, 0, side, 0)" in music
    assert "new ShadowSectionCell(mContext, expressiveProfile != null ? ExpressiveProfile.CARD_GAP_DP : 12, resourcesProvider)" in profile
    assert "cell.setFixedSize(expressiveProfile != null ? ExpressiveProfile.CARD_GAP_DP : 14)" in profile
    # The settings header and collection entry remain, but the thumbnail showcase
    # lives exclusively in ProfileActivity in both modes.
    fill = java_block(settings, "private void fillItems(ArrayList<UItem> items, UniversalAdapter adapter)")
    assert "expressive.addTo(items);" in fill
    assert "asCustomShadow(topView, 200 - 12)" in fill
    assert "ProfileSealCollectionCard" not in settings
    expressive_fill = java_block(settings_expressive, "public void addTo(ArrayList<UItem> items)")
    assert expressive_fill.index("asCustomShadow(profileBlock") < expressive_fill.index("asCustomShadow(bannerBlock")
    assert "asCustomShadow(collection" not in expressive_fill
    menu = (JAVA / "app/exteraless/settings/MateriallessSettingsActivity.java").read_text()
    assert "new app.exteraless.badges.SealCollectionActivity(getUserConfig().getClientUserId())" in menu
    resume = java_block(profile, "public void onResume()")
    assert "if (refreshSeals) updateListAnimated(false);" in resume
    diff = java_block(profile, "public boolean areContentsTheSame(int oldItemPosition, int newItemPosition)")
    assert "if (newItemPosition == sealCollectionRow) return false;" in diff
    classic_name = java_block(settings, "private void bindClassicNameSeals(TLRPC.User user)")
    assert "profileCollectionOf(owner)" in classic_name and "collectionOf(owner)" not in classic_name
    assert "titleView.setRightDrawable2(" in classic_name
    assert "currentAccount == account && getUserConfig().getClientUserId() == owner" in classic_name
    assert "SupporterSheet.showOwned(this, ids[index])" in classic_name


def test_showcase_editor_stages_until_explicit_save_and_preserves_backup_seed():
    screen = (JAVA / "app/exteraless/badges/SealCollectionActivity.java").read_text()
    backup = (JAVA / "tw/nekomimi/nekogram/helpers/SettingsBackupPolicy.java").read_text()
    chooser = java_block(screen, "private void editShowcase()")
    bind = java_block(CARD, "public void bind(")
    assert 'showcase.setOnClickListener(v -> editShowcase())' in screen
    assert 'Objects.equals(shownShowcase, showcaseChoice)' in screen
    assert '"compact_seal_showcase"' in backup[backup.index("CLOUD_FEATURE_BOOL"):backup.index("CLOUD_FEATURE_INT")]
    assert '"compact_seal_showcase"' in backup[backup.index("Set<String> FEATURES"):backup.index("Set<String> MAIN_BOOL")]
    assert 'choice != null ? choice.rows() : BuiltInFeatures.compactSealShowcase() ? 1 : 2' in chooser
    assert 'selection.size() <= i * SealShowcases.COLUMNS' in chooser
    assert 'Collections.swap(activeSelection, activeSelection.indexOf(badge), target)' in chooser
    assert 'new ArrayList<>(activeSelection)' in chooser
    assert 'SealShowcases.orbitSelectedOwned(owned, choice)' in chooser
    assert 'explicitOrbit[0] ? List.copyOf(orbitSelection) : null' in chooser
    assert 'SealShowcases.selectedOwned(owned, choice)' in chooser
    assert 'hidden[0] = !hidden[0]' in chooser
    assert 'orbit[0] = !orbit[0]' in chooser
    assert chooser.index('if (!save[0]) return') < chooser.index('SealShowcases.select(account, owner, rows[0], selected, hidden[0], orbit[0]')
    assert chooser.index('currentAccount != account || !own()') < chooser.index('SealShowcases.select(account')
    assert 'repo.showcaseOf(owner)' in bind
    render = java_block(screen, "private void render(boolean force)")
    assert 'own() ? BadgesRepository.INSTANCE.collectionOf(owner) : BadgesRepository.INSTANCE.showcaseOf(owner)' in render
    assert 'BadgesRepository.INSTANCE.showcaseOf(owner)' in render
    assert 'SupporterBadge main = peer == null || !own() ? null' in render


def test_ordered_showcase_only_displays_current_owned_captions(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    source = (JAVA / "app/exteraless/badges/SealShowcases.java").read_text()
    visible = java_block(source, "static List<SupporterBadge> visible(") + java_block(source, "static List<SupporterBadge> selectedOwned(") + java_block(source, "static List<SupporterBadge> orbitSelectedOwned(")
    repo = (JAVA / "app/exteraless/badges/BadgesRepository.java").read_text()
    orbit = java_block(repo, "public synchronized List<SupporterBadge> orbitSealsOf(")
    probe = tmp_path / "ShowcaseChoice.java"
    probe.write_text("""
import java.util.*;
class ShowcaseChoice {
    static final int COLUMNS=4;
    record SupporterBadge(int number) {}
    record Choice(int rows,List<SupporterBadge> captions,boolean hidden,boolean orbit,List<SupporterBadge> orbitCaptions) {
        Choice(int rows,List<SupporterBadge> captions,boolean hidden,boolean orbit){this(rows,captions,hidden,orbit,null);}
    }
    """+visible+"""
    static class SealShowcases {
        static boolean ready = true;
        static Choice current;
        static boolean ready(){return ready;}
        static Choice choice(long id){return current;}
        static List<SupporterBadge> orbitSelectedOwned(List<SupporterBadge> owned,Choice choice){return ShowcaseChoice.orbitSelectedOwned(owned,choice);}
    }
    List<SupporterBadge> ownerSeals;
    List<SupporterBadge> collectionOf(long id){return ownerSeals;}
    """+orbit.replace("SealShowcases.Choice", "Choice")+"""
    static void check(boolean yes){if(!yes)throw new AssertionError();}
    public static void main(String[] args) {
        ArrayList<SupporterBadge> owned=new ArrayList<>();
        for(int i=1;i<=10;i++)owned.add(new SupporterBadge(i));
        check(visible(owned,null).equals(owned.subList(0,8)));
        check(visible(owned,new Choice(1,List.of(),false,false)).isEmpty());
        List<SupporterBadge> staged=List.of(owned.get(9),owned.get(0),owned.get(2),owned.get(7));
        check(visible(owned,new Choice(1,staged,false,false)).equals(staged));
        check(visible(owned,new Choice(1,List.of(new SupporterBadge(10)),false,false)).get(0)==owned.get(9));
        List<SupporterBadge> reordered=List.of(owned.get(7),owned.get(9),owned.get(2),owned.get(0));
        check(visible(owned,new Choice(1,reordered,false,false)).equals(reordered));
        Choice hidden = new Choice(1,reordered,true,false);
        check(visible(owned,hidden).isEmpty());
        check(selectedOwned(owned,hidden).equals(reordered));
        List<SupporterBadge> reduced=new ArrayList<>(owned);
        reduced.remove(owned.get(9));
        check(visible(reduced,new Choice(1,reordered,false,false)).equals(List.of(owned.get(7),owned.get(2),owned.get(0))));
        check(visible(owned,new Choice(1,List.of(owned.get(9),owned.get(9),new SupporterBadge(100),owned.get(1)),false,false)).equals(List.of(owned.get(9),owned.get(1))));
        check(visible(owned,new Choice(1,owned,false,false)).size()==4);
        check(visible(owned,new Choice(2,owned,false,false)).size()==8);
        ShowcaseChoice repo = new ShowcaseChoice();
        repo.ownerSeals=owned;
        check(repo.orbitSealsOf(1).isEmpty());
        SealShowcases.current = new Choice(1,reordered,true,false);
        check(repo.orbitSealsOf(1).isEmpty());
        SealShowcases.current = new Choice(1,reordered,true,true);
        check(repo.orbitSealsOf(1).equals(reordered));
        SealShowcases.current = new Choice(2,owned,true,true);
        check(repo.orbitSealsOf(1).equals(owned.subList(0,8)));
        SealShowcases.current = new Choice(1,reordered,true,true);
        repo.ownerSeals=reduced;
        check(repo.orbitSealsOf(1).equals(List.of(owned.get(7),owned.get(2),owned.get(0))));
        SealShowcases.current = new Choice(1,List.of(owned.get(0)),true,true,List.of(owned.get(7),owned.get(9)));
        check(repo.orbitSealsOf(1).equals(List.of(owned.get(7)))); // revoked seal filtered
        SealShowcases.current = new Choice(1,owned,true,true,List.of());
        check(repo.orbitSealsOf(1).isEmpty()); // explicit empty
        SealShowcases.current = new Choice(1,owned,true,true,owned);
        check(repo.orbitSealsOf(1).equals(reduced.subList(0,8))); // no four-item limit from one row
        SealShowcases.ready=false;
        check(repo.orbitSealsOf(1).isEmpty());
    }
}
""")
    subprocess.run([javac, str(probe)], check=True, timeout=30)
    subprocess.run([java, "-cp", str(tmp_path), "ShowcaseChoice"], check=True, timeout=30)


def test_preview_effects_reuse_native_particles_without_mesh_or_touch_capture():
    view = (JAVA / "app/exteraless/badges/SupporterSealView.java").read_text()
    factory = java_block(view, "static SupporterSealView thumbnail(")
    assert "resourcesProvider, true, true" in factory
    ctor = java_block(view, "private SupporterSealView(Context")
    for guard in ("thumbnailOnly ? SupporterSealDrawable.thumbnail(context, kind)",
                  "thumbnailOnly ? null : new float[RINGS][N * 3]",
                  "thumbnailOnly ? null : SupporterSealDrawable.backside(context, kind)",
                  "!thumbnailOnly && kind == SupporterBadge.Kind.CLAUDE_ORANGE",
                  "thumbnailOnly || bitmap == null",
                  "setClickable(!thumbnailOnly)", "setFocusable(!thumbnailOnly)",
                  "thumbnailOnly ? 0 : miniature"):
        assert guard in ctor
    draw = java_block(view, "protected void onDraw(Canvas canvas)")
    assert draw.index("updateAmbient()") < draw.index("drawSnowflakes(canvas, extent)")
    assert draw.index("else drawParticles(canvas)") < draw.index("if (thumbnailOnly)")
    thumb_branch = java_block(draw, "if (thumbnailOnly)")
    assert "drawThumbnail(canvas, extent)" in thumb_branch and "return;" in thumb_branch
    assert draw.index("if (thumbnailOnly)") < draw.index("if (claudeFrames != null)")
    assert "canvas.drawBitmap(bitmap, null, thumbnailBounds, paint)" in java_block(view, "private void drawThumbnail(")
    particles = java_block(view, "private void drawParticles(")
    for symbol in ("GUITAR_YUI", "GUITAR_MIO", "noteGlyph", "CLAUDE_ORANGE", "SUPPORTER_SILVER",
                   "SUPPORTER_GOLD", "SUPPORTER_DIAMOND", "drawSupporterParticle"):
        assert symbol in particles
    assert "!thumbnailOnly" in java_block(view, "private boolean canAutoRotate()")
    assert "if (thumbnailOnly) return false;" in java_block(view, "public boolean onTouchEvent(")
    assert "MaterialMotion.enabled()" in java_block(view, "private boolean ambientVisible()")
    assert "getLocalVisibleRect(visibleRect)" in java_block(view, "private boolean ambientVisible()")
    assert "(kind != SupporterBadge.Kind.ORBIT || thumbnailOnly) && !particlesEnabled" in java_block(view, "private void updateAmbient()")
    assert "removeOnPreDrawListener(ambientWakeup)" in java_block(view, "protected void onDetachedFromWindow()")


def test_partial_status_only_counts_current_verified_visible_seals():
    status = java_block(CARD, "private void updateStatus()")
    assert "!repo.transferOwnershipReady() && repo.showcaseReady()" in status
    assert "SealShowcases.state() != SealShowcases.State.FAILED" in status
    assert "boundThumbnails.equals(repo.showcaseOf(boundOwner))" in status
    assert "boundThumbnails.size()" in status
    assert "Проверка передач недоступна" in status
    assert "Проверяем передачи…" in status
