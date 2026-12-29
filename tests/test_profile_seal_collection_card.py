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
    assert "seals.removeAllViews()" in bind and "for (SupporterBadge badge : collection)" in bind
    assert "SupporterSealDrawable.artwork(getContext(), badge.kind)" in bind
    assert "ImageView.ScaleType.FIT_CENTER" in bind and "image.setContentDescription" in bind
    assert "card.setOnClickListener(v -> open.run())" in bind
    assert "MaterialMotion.pressCard(card, false)" in CARD
    assert "SupporterSealView" not in CARD
    assert "seals = new SealPreview(context)" in CARD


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
                check(rtl?child.right+dp(8)<=prior.left:child.left>=prior.right+dp(8));
            }else if(prior!=null){check(child.top>=prior.bottom+dp(8));}
            rowCounts.merge(child.top,1,Integer::sum);prior=child;
        }
        check(rowCounts.values().stream().mapToInt(Integer::intValue).sum()==count);
        if(count>0){
            int min=rowCounts.values().stream().mapToInt(Integer::intValue).min().getAsInt();
            int max=rowCounts.values().stream().mapToInt(Integer::intValue).max().getAsInt();
            check(max-min<=1);
        }
        return rowCounts;
    }
    public static void main(String[] args){
        SealPreview grid=new SealPreview(new Context());
        for(double scale:new double[]{1,1.25,2,3.5}){
            density=scale;
            check(new ArrayList<>(layout(grid,dp(296),7,false).values()).equals(java.util.List.of(4,3)));
            check(new ArrayList<>(layout(grid,dp(180),7,true).values()).equals(java.util.List.of(3,2,2)));
            check(new ArrayList<>(layout(grid,dp(600),7,false).values()).equals(java.util.List.of(7)));
            for(int w:new int[]{32,100,150,180,240,296,320,500,700}){
                for(int count=0;count<=7;count++)for(boolean rtl:new boolean[]{false,true}){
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
