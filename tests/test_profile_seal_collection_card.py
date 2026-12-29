"""Profile collection preview lays out every issued seal without running the mesh renderer."""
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
    assert "seals.removeAllViews()" in bind and "for (SupporterBadge badge : collection.subList(0, Math.min(collection.size(), limit)))" in bind
    assert "SupporterSealDrawable.artwork(getContext(), badge.kind)" in bind
    assert "ImageView.ScaleType.FIT_CENTER" in bind and "image.setContentDescription" in bind
    assert "card.setOnClickListener(v -> open.run())" in bind
    assert "MaterialMotion.pressCard(card, false)" in CARD
    assert "SupporterSealView" not in CARD
    assert "seals = new SealPreview(context)" in CARD
    assert "MAX_COLUMNS * (BuiltInFeatures.compactSealShowcase() ? 1 : 2)" in bind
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
    assert 'transferOwnershipReady()' in bind and 'Проверяем коллекцию…' in bind
    assert 'peer != null && !transferReady' in screen and 'Проверяем коллекцию…' in screen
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
        boolean ready = true, owned;
        List<Integer> collectionOf(long id) { return owned ? List.of(1) : List.of(); }
        boolean transferOwnershipReady() { return ready; }
    }
    long userId = 1, lastKnownSealCollectionOwner;
    ''' + method + '''
    static void expect(boolean b) { if (!b) throw new AssertionError(); }
    public static void main(String[] args) {
        CollectionCheck p = new CollectionCheck(); BadgesRepository data = BadgesRepository.INSTANCE;
        expect(!p.shouldShowSealCollection());
        data.owned = true; expect(p.shouldShowSealCollection());
        data.owned = false; data.ready = false; expect(p.shouldShowSealCollection());
        p.userId = 2; expect(!p.shouldShowSealCollection()); // no rows for an unrelated peer
        p.userId = 1; expect(p.shouldShowSealCollection());
        data.ready = true; expect(!p.shouldShowSealCollection()); // verified transfer/revocation
        data.ready = false; expect(!p.shouldShowSealCollection()); // cannot resurrect a lost collection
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


def test_showcase_choice_executes_real_callbacks_and_preview_limit(tmp_path):
    screen = (JAVA / "app/exteraless/badges/SealCollectionActivity.java").read_text()
    features = (JAVA / "app/exteraless/features/BuiltInFeatures.java").read_text()
    backup = (JAVA / "tw/nekomimi/nekogram/helpers/SettingsBackupPolicy.java").read_text()
    chooser = java_block(screen, "private void chooseShowcaseRows()")
    getter = java_block(features, "public static boolean compactSealShowcase()")
    bind = java_block(CARD, "public void bind(")
    assert 'showcase.setOnClickListener(v -> chooseShowcaseRows())' in screen
    assert '&& shownCompactShowcase == BuiltInFeatures.compactSealShowcase()' in screen
    assert '"compact_seal_showcase"' in backup[backup.index("CLOUD_FEATURE_BOOL"):backup.index("CLOUD_FEATURE_INT")]
    assert '"compact_seal_showcase"' in backup[backup.index("Set<String> FEATURES"):backup.index("Set<String> MAIN_BOOL")]
    assert "collection.size()" in bind and "limit" in bind
    limit = bind[bind.index("final int limit"):bind.index("for (SupporterBadge")]
    assert 'Math.min(collection.size(), limit)' in bind
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    probe = tmp_path / "ShowcaseChoice.java"
    probe.write_text('''
import java.util.function.IntConsumer;
class ShowcaseChoice {
    static final int MAX_COLUMNS=4;
    static String tr(String ru,String en){return ru;}
    static class ApplicationLoader {static Object applicationContext=new Object();}
    static class BuiltInFeatures {
        static final String COMPACT_SEAL_SHOWCASE="compact_seal_showcase";
        static Object setting=null; static int writes; static boolean material;
        static boolean expressiveSettings(){return material;}
        static boolean bool(String key,boolean def){return setting==null?def:(Boolean)setting;}
        static void setBool(String key,boolean v){setting=v;writes++;}
    ''' + getter + '''
    }
    static class ExpressiveChoiceSheet {
        static Object create(Object a,Object b,String title,String[] names,int selected,IntConsumer action){
            check(BuiltInFeatures.material); return new Choice(names,selected,action);
        }
    }
    interface NativeClick {void click(Object d,int value);}
    static class AlertsCreator {
        static Object createSingleChoiceDialog(Object a,String[] names,String title,int selected,NativeClick click){
            check(!BuiltInFeatures.material);return new Choice(names,selected,i->click.click(null,i));
        }
    }
    record Choice(String[] names,int selected,IntConsumer callback){}
    Choice shown;
    int currentAccount=1,renders;
    boolean isFinished,own=true;
    boolean own(){return own;}
    Object getParentActivity(){return new Object();}
    Object getResourceProvider(){return new Object();}
    void showDialog(Object dialog){shown=(Choice)dialog;}
    void render(boolean force){renders++;}
    '''+chooser+'''
    int previewCount(int owned){'''+limit+''' return Math.min(owned,limit);}
    static void check(boolean yes){if(!yes)throw new AssertionError();}
    public static void main(String[] args){
        ShowcaseChoice p=new ShowcaseChoice();
        for(boolean m:new boolean[]{false,true}){
            BuiltInFeatures.material=m; BuiltInFeatures.setting=null;
            p.chooseShowcaseRows(); check(p.shown.selected()==1); check(p.shown.names().length==2);
            check(p.previewCount(7)==7 && p.previewCount(9)==8);
            int writes=BuiltInFeatures.writes, renders=p.renders;
            // cancel: chooser opened, no preference written.
            check(BuiltInFeatures.writes==writes);
            p.shown.callback().accept(0);
            check(BuiltInFeatures.writes==writes+1 && p.renders==renders+1);
            check(p.previewCount(3)==3 && p.previewCount(7)==4);
            p.chooseShowcaseRows(); check(p.shown.selected()==0);
            p.currentAccount++; p.shown.callback().accept(1); check(p.previewCount(7)==4);
            p.chooseShowcaseRows(); p.own=false; p.shown.callback().accept(1); check(p.previewCount(7)==4);
            p.own=true; p.chooseShowcaseRows(); p.isFinished=true; p.shown.callback().accept(1); check(p.previewCount(7)==4);
            p.isFinished=false; p.chooseShowcaseRows(); p.shown.callback().accept(1);
            check(p.previewCount(7)==7 && p.previewCount(0)==0);
        }
        BuiltInFeatures.setting="malformed";check(p.previewCount(9)==8);
    }
}
''')
    subprocess.run([javac, str(probe)], check=True, timeout=30)
    subprocess.run([java, "-cp", str(tmp_path), "ShowcaseChoice"], check=True, timeout=30)
