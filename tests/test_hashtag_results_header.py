"""The @channel hashtag screen owns its header and its result count region."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
CHAT = (ROOT / 'org/telegram/ui/ChatActivity.java').read_text()
HASHTAG = (ROOT / 'org/telegram/ui/Components/HashtagActivity.java').read_text()


def test_exact_screen_entry_and_native_actions():
    assert 'presentFragment(new HashtagActivity(searchingQuery, resourceProvider))' in CHAT
    assert 'presentFragment(new HashtagActivity(str, resourceProvider))' in CHAT
    view = java_block(HASHTAG, 'public View createView(')
    assert 'simpleActionBar.setBackButtonDrawable(new BackDrawable(false))' in view
    assert 'glass.applyMaterialHeader(simpleActionBar, getResourceProvider())' in view
    assert 'simpleActionBar.setFitTitlePlateToButtons(true)' in view
    assert 'simpleActionBar.setTitle(query)' in view
    assert 'finishFragment()' in view
    assert 'args.putInt("chatMode", ChatActivity.MODE_SEARCH)' in view
    assert 'args.putString("searchHashtag", query)' in view
    assert 'args.putInt("searchType", ChatActivity.SEARCH_CHANNEL_POSTS)' in view
    container = java_block(CHAT, 'private void createSearchContainer(')
    assert 'chatMode == MODE_SEARCH && !isFeedSearch()' in container
    assert 'searchCountText.adaptWidth = false' in container
    assert 'searchCountText.setGravity(Gravity.CENTER_HORIZONTAL)' in container
    assert 'searchContainer.setClipChildren(true)' in container
    assert 'toggleMesagesSearchListView()' in container
    assert 'mirrorResults ? Gravity.LEFT : Gravity.RIGHT' in container
    assert 'setText(LocaleController.formatPluralString("SearchMessagesResultCount"' in CHAT


def test_real_measurement_preserves_centered_nonoverlapping_regions(tmp_path):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    source = ''.join(java_block(CHAT, marker) for marker in ('private int searchActionWidth(', 'private int searchButtonRight(', 'protected void measureChildWithMargins(View child, int parentWidthMeasureSpec, int widthUsed, int parentHeightMeasureSpec, int heightUsed) {\n                if (centeredResults'))
    source = source.replace('super.measureChildWithMargins(', 'measure(').replace('AndroidUtilities.dp(', 'dp(')
    probe = tmp_path / 'HashtagCountProbe.java'
    probe.write_text('''class HashtagCountProbe {
        static float density=1;
        static int dp(float d){return (int)Math.ceil(d*density);}
        static final int GONE=8;
        static class MeasureSpec {static int getSize(int spec){return spec;}}
        static class MarginLayoutParams {int leftMargin,rightMargin,width;}
        static class Paint {float measured; float measureText(String x){return measured;}}
        static class View {
            MarginLayoutParams params=new MarginLayoutParams();Paint paint=new Paint();
            MarginLayoutParams getLayoutParams(){return params;}
            Paint getPaint(){return paint;}
            int getVisibility(){return 0;}
        }
        View searchCountText=new View(),searchExpandList=new View();
        View searchFilterButton=null,searchCalendarButton=null,searchUserButton=null;
        boolean hashtagResults=true,centeredResults=true,mirrorResults=false;
        String listLabel="List",chatLabel="In chat";
        int getPaddingLeft(){return 0;}int getPaddingRight(){return 0;}
        void measure(View child,int a,int b,int c,int d){}
    ''' + source + '''
        static void check(boolean b){if(!b)throw new AssertionError();}
        public static void main(String[] args){
            for(float d:new float[]{1,1.25f,1.5f,2,2.625f,3.5f}){
                density=d;
                for(int w:new int[]{160,240,320,400,600}){
                    int width=dp(w);
                    for(int text:new int[]{16,48,105,300}){
                        HashtagCountProbe p=new HashtagCountProbe();
                        p.searchExpandList.paint.measured=dp(text);
                        int action=p.searchActionWidth(width);
                        check(action>=Math.min(dp(48),width/2));check(action<=width/2);
                        for(boolean rtl:new boolean[]{false,true}){
                            p.mirrorResults=rtl;
                            p.measureChildWithMargins(p.searchCountText,width,0,dp(46),0);
                            p.measureChildWithMargins(p.searchExpandList,width,0,dp(46),0);
                            MarginLayoutParams r=p.searchCountText.params;
                            check(p.searchExpandList.params.width==action);
                            check(r.width+r.leftMargin+r.rightMargin==width);
                            check(r.width==width-action-2*dp(4));
                            float start=rtl?action:0, end=rtl?width:width-action;
                            check(Math.abs(r.leftMargin+r.width/2f-(start+end)/2f)<1f);
                            check(r.leftMargin>=start+dp(4));
                            check(r.leftMargin+r.width<=end-dp(4));
                        }
                    }
                }
            }
        }
    }''')
    subprocess.run(['javac', str(probe)],check=True)
    subprocess.run(['java','-cp',str(tmp_path),'HashtagCountProbe'],check=True)
