"""Comment search has one smooth geometry clock, stable title width and no duplicate text."""
import subprocess
from pathlib import Path
from java_source import java_block

ROOT = Path("TMessagesProj/src/main/java/org/telegram/ui")
BAR = (ROOT / "ActionBar/ActionBar.java").read_text()
MENU = (ROOT / "ActionBar/ActionBarMenu.java").read_text()
ITEM = (ROOT / "ActionBar/ActionBarMenuItem.java").read_text()
CHAT = (ROOT / "ChatActivity.java").read_text()
AVATAR = (ROOT / "Components/ChatAvatarContainer.java").read_text()


def test_comment_search_geometry_and_crossfade(tmp_path):
    methods = "\n".join(java_block(BAR, signature) for signature in (
        "public static float commentTitleAlpha(",
        "public float getCommentSearchContentAlpha(",
        "private int searchPlateRight(",
    ))
    java = """
class CommentsSearchMotion {
    float searchFactor;
    int titleEndInset=-1;
    boolean active;
    boolean isSearchActive(){return active;}
    METHODS
    void assertTrue(boolean value, String label) {
        if (!value) throw new AssertionError(label);
    }
    void verify() {
        int resting=390, expanded=566;
        assertTrue(searchPlateRight(resting, expanded)==resting, "rest");
        active=true;
        int previous=resting;
        for(int i=0;i<=100;i++){
            searchFactor=i/100f;
            int edge=searchPlateRight(expanded,expanded);
            float title=commentTitleAlpha(searchFactor), search=getCommentSearchContentAlpha();
            assertTrue(edge>=previous && edge<=expanded,"discontinuous right edge");
            assertTrue(title*search==0f,"title and search hint overlap");
            previous=edge;
        }
        assertTrue(previous==expanded && getCommentSearchContentAlpha()==1f,"open endpoint");
        for(int i=100;i>=0;i--){
            searchFactor=i/100f;
            int edge=searchPlateRight(resting,expanded);
            assertTrue(edge<=previous && edge>=resting,"close bounced");
            assertTrue(commentTitleAlpha(searchFactor)*getCommentSearchContentAlpha()==0f,"closing text overlap");
            previous=edge;
        }
        assertTrue(previous==resting && commentTitleAlpha(0)==1f,"closed endpoint");
        searchFactor=.37f;
        int mid=searchPlateRight(expanded,expanded);
        assertTrue(mid>resting && mid<expanded,"rapid reversal loses resting width");
        assertTrue(searchPlateRight(resting,expanded)==mid,"same frame changed width");
        searchFactor=.5f;
        assertTrue(commentTitleAlpha(.5f)==0f && getCommentSearchContentAlpha()==0f,"crossfade split");
    }
    public static void main(String[] args){new CommentsSearchMotion().verify();}
}
""".replace("METHODS",methods)
    file=tmp_path/"CommentsSearchMotion.java"
    file.write_text(java)
    subprocess.run(["javac",str(file)],check=True)
    subprocess.run(["java","-cp",str(tmp_path),"CommentsSearchMotion"],check=True)


def test_comments_title_layout_and_search_field_are_scoped():
    assert "setCommentSearchTransition(isComments)" in CHAT
    assert "animatorSearchFieldVisibility.setInterpolator(actionBar.useCommentSearchTransition()" in CHAT
    assert "lastWidth = widthSize;" in CHAT
    assert "lastWidth = widthMeasureSpec;" not in CHAT
    visibility=java_block(CHAT,"private void checkUi_avatarContainerVisibility()")
    assert "ActionBar.commentTitleAlpha(searchProgress)" in visibility
    assert "commentMotion && factor1 > 0 ? View.INVISIBLE" in visibility
    assert "commentMotion ? factor1 : factor" in visibility
    measure=java_block(BAR,"protected void measureChildWithMargins(")
    assert "commentSearchTitleMargin = lp.rightMargin" in measure
    assert "rightMargin = commentSearchTitleMargin" in measure
    avatar_measure=java_block(AVATAR,"protected void onMeasure(")
    assert "searchLayout || commentSearchLayoutActive" in avatar_measure
    assert avatar_measure.index("clearWidthCopies()") < avatar_measure.index("fadeOutToLessWidth(lastWidth)")
    update=java_block(BAR,"public void setSearchFactor(")
    assert "setCommentSearchContentAlpha(getCommentSearchContentAlpha())" in update
    toggle=java_block(ITEM,"public boolean toggleSearch(boolean openKeyboard)")
    assert "if (commentMotion) searchContainer.setAlpha(parentMenu.parentActionBar.getCommentSearchContentAlpha())" in toggle
    assert toggle.count("if (!commentMotion) searchContainerAnimator.playTogether")==2
    assert "if (!commentMotion && searchContainer.getVisibility() != VISIBLE)" in toggle
    draw=java_block(MENU,"protected boolean drawChild(")
    assert "isCommentSearchClipping()" in draw and "getCommentSearchClipRight()" in draw
    animator=java_block(BAR,"void configureSearchAnimation(")
    assert "useCommentSearchTransition() ? CubicBezierInterpolator.EASE_BOTH" in animator
