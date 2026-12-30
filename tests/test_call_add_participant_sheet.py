"""Regression for the real conference add-person picker seen in the recording."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
PICKER = (ROOT / "Components/Premium/boosts/UserSelectorBottomSheet.java").read_text()
HEADER = (ROOT / "Components/Premium/boosts/cells/selector/SelectorHeaderCell.java").read_text()
CELL = (ROOT / "Components/Premium/boosts/cells/selector/SelectorUserCell.java").read_text()

def test_actual_conference_picker_pins_m3_controls_and_preserves_invitation_entry():
    call = (ROOT / "GroupCallActivity.java").read_text()
    assert "new UserSelectorBottomSheet(context, currentAccount, 0, null, UserSelectorBottomSheet.TYPE_CALL, true, resourcesProvider)" in call
    assert ".setOnShareCallLinkListener(this::openShareConferenceLink)" in call
    assert ".exceptUsers(call != null ? call.sortedParticipants.stream()" in call
    assert "TL_phone.inviteConferenceCallParticipant req" in call
    assert "req.video = video" in call
    assert "USER_PRIVACY_RESTRICTED" in call
    assert "type == TYPE_CALL && resourcesProvider instanceof MaterialCallStyle.CallResources themed" in PICKER
    assert "return callColors == null;" in java_block(PICKER, "protected boolean useFloatingActionBar(")
    assert "if (useFloatingActionBar())" in (ROOT / "Components/BottomSheetWithRecyclerListView.java").read_text()
    assert "setCallExpanded" not in PICKER
    assert "dp(46) + 2 * app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin()" in java_block(HEADER, "public int callHeaderHeightPx(")
    assert "ExpressiveStyle.shape(callColors.surface() | 0xff000000, 28, 0)" in PICKER
    configure = java_block(HEADER, "public void configureCallHeader(")
    for marker in ("ic_ab_back", "ChatHeaderUiHelper.getEdgeMargin()", "ChatHeaderUiHelper.getLeftGap()", "dp(46)", "setSingleLine(true)", "palette.surface() | 0xff000000"):
        assert marker in configure
    assert "outerSearch.setBackgroundColor(callColors.surface() | 0xff000000)" in PICKER
    assert "invite.setBackgroundColor(callColors.surface() | 0xff000000)" in PICKER
    assert "inputParams.setMarginStart(dp(32))" in PICKER
    assert "searchIcon.setImageResource(R.drawable.msg_search)" in PICKER
    assert "setCompoundDrawablesWithIntrinsicBounds" not in PICKER
    assert "onShareCallLinkListener != null && !isSearching()" in java_block(PICKER, "private void updateCallInviteVisibility(")
    assert "onShareCallLinkListener != null && type == TYPE_CALL && callColors == null" in PICKER
    for signature in ("private void onSearch(", "private void clearSearchAfterSelect(", "public UserSelectorBottomSheet setOnShareCallLinkListener("):
        assert "updateCallInviteVisibility()" in java_block(PICKER, signature)
    assert "lp.leftMargin = dp(LocaleController.isRTL ? end : 68)" in CELL
    assert "lp.rightMargin = dp(LocaleController.isRTL ? 68 : end)" in CELL
    assert "button.animate().cancel()" in java_block(CELL, "private void applyCallButtonsVisibility(")
    assert "matchesAccountSession(callSession)" in java_block(PICKER, "private void sendCallSelection(")
    rows = java_block(PICKER, "public void updateItems(")
    assert rows.count("type == TYPE_CALL && !canInviteCallUser(") == 3
    assert "type == TYPE_CALL && !canInviteCallUser(user.id)" in java_block(PICKER, "private int addSection(")
    assert "generation != searchGeneration" in java_block(PICKER, "private void search(")
    assert "searchPending = false" in java_block(PICKER, "private void search(")
    assert "cancelSearch()" in java_block(PICKER, "public void dismissInternal(")
    assert "scheduleCallPaddingUpdate()" in java_block(PICKER, "private void updateList(")


def test_pinned_header_geometry_across_recorded_expand_collapse_and_search(tmp_path):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    method = java_block(PICKER, "protected void onPreDraw(Canvas canvas, int top, float progressToFullView)")
    height = java_block(HEADER,"public int callHeaderHeightPx(").replace("app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin()", "edge")
    src = tmp_path / "CallPickerGeometry.java"
    src.write_text("""
class CallPickerGeometry {
 static double density;
 static int edge;
 static int dp(int d){return (int)Math.ceil(d*density);}
 static class AndroidUtilities {static int statusBarHeight;}
 static class Canvas {}
 static class View {
  static int VISIBLE=0,GONE=8; int h,vis=VISIBLE; float y;
  View(int h){this.h=h;} int getMeasuredHeight(){return h;} int getVisibility(){return vis;}
  void setTranslationY(float y){this.y=y;} float getTranslationY(){return y;}
 }
 Object callColors=new Object();
 View headerView,searchHost,callInviteHost,recyclerListView,searchField,sectionCell;
 """ + method + height + """
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args) {
  for(double d : new double[]{.75,1,1.25,2,2.625,4}) {
   density=d;AndroidUtilities.statusBarHeight=dp(24);
   CallPickerGeometry p=new CallPickerGeometry();
   p.searchHost=new View(dp(54));p.callInviteHost=new View(dp(56));
   for (int e : new int[]{dp(21)/2,dp(16),dp(4)}) {
   edge=e;
   int headerHeight=p.callHeaderHeightPx();p.headerView=new View(headerHeight);
   check((headerHeight-dp(46))/2==edge);
   p.searchField=new View(dp(48));p.sectionCell=new View(dp(1));p.recyclerListView=new View(1000);
   for (int chipHeight : new int[]{54,88,120}) {
    p.searchHost.h=dp(chipHeight);
    for(boolean search : new boolean[]{false,true}) {
     p.callInviteHost.vis=search?View.GONE:View.VISIBLE;
     int reserve=headerHeight+dp(chipHeight)+(search?0:dp(56))+dp(2);
     for(int topDp : new int[]{420,300,180,60,24,16,0,-16,0,24,60,180,300,420}) {
      int top=dp(topDp);
      p.onPreDraw(new Canvas(),top,topDp<=24?1f:0f);
      float y=Math.max(top,AndroidUtilities.statusBarHeight);
      check(p.headerView.y==y);
      check(p.searchHost.y==y+headerHeight);
      check(p.callInviteHost.y==y+headerHeight+dp(chipHeight));
      check(p.recyclerListView.y==reserve);
      check(p.headerView.h==headerHeight);
     }
    }
   }
   }
  }
 }
}
""")
    subprocess.run(["javac", "-d", str(tmp_path), str(src)], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "CallPickerGeometry"], check=True)


def test_call_selection_dispatch_guards_actual_methods(tmp_path):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    methods = "\n".join(java_block(PICKER, marker) for marker in ("private boolean canInviteCallUser(", "private void sendCallSelection(", "private void selectDirectCall("))
    src = tmp_path / "CallSelection.java"
    src.write_text("""
import java.util.*;
class CallSelection {
 static int invokes, rejected; static boolean video;
 static Set<Long> sent;
 int currentAccount=0,limit=3; long userId=0; boolean dismissed;
 Set<Long> excludeUserIds=new HashSet<>(); HashSet<Long> selectedIds=new HashSet<>();
 UserConfig.AccountSession callSession=UserConfig.getInstance(0).session;
 static class Utilities {interface Callback2<A,B> {void run(A a,B b);}}
 Utilities.Callback2<Boolean,HashSet<Long>> onUsersSelectedListener=(v,ids)->{invokes++;video=v;sent=ids;};
 static class UserConfig {
  static UserConfig singleton=new UserConfig(); static class AccountSession {}
  AccountSession session=new AccountSession();
  static UserConfig getInstance(int a){return singleton;}
  long getClientUserId(){return 1;}
  boolean matchesAccountSession(AccountSession expected){return expected==session;}
 }
 static class TLRPC {static class User {boolean bot,deleted;}}
 static class MessagesController {
  static MessagesController getInstance(int a){return new MessagesController();}
  TLRPC.User getUser(long id){TLRPC.User u=new TLRPC.User();u.bot=id==8;u.deleted=id==9;return u;}
 }
 static class UserObject {static boolean isService(long id){return id==7;}static boolean isDeleted(TLRPC.User u){return u.deleted;}}
 static class SearchField {Object getEditText(){return null;}}
 SearchField searchField=new SearchField();
 static class AndroidUtilities {static void hideKeyboard(Object o){}}
 boolean isDismissed(){return dismissed;}void dismiss(){dismissed=true;}
 int getLimit(){return limit;}void showMaximumUsersToast(){rejected++;}
 """ + methods + """
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  CallSelection p=new CallSelection();p.excludeUserIds.add(2L);
  for(long id:new long[]{-1,0,1,2,7,8,9})p.selectDirectCall(id,true);
  check(invokes==0&&!p.dismissed);
  p.selectDirectCall(3,true);check(invokes==1&&video&&sent.equals(Set.of(3L))&&p.dismissed);
  p.selectDirectCall(4,false);check(invokes==1);
  p=new CallSelection();p.limit=0;p.selectDirectCall(3,false);check(invokes==1&&rejected==1);
  p=new CallSelection();p.excludeUserIds.add(2L);p.selectedIds.addAll(Set.of(2L,3L,4L));p.sendCallSelection(false);
  check(invokes==2&&!video&&sent.equals(Set.of(3L,4L)));
  p.selectedIds.clear();check(sent.equals(Set.of(3L,4L)));
  p=new CallSelection();UserConfig.singleton.session=new UserConfig.AccountSession();p.selectDirectCall(5,true);check(invokes==2);
 }
}
""")
    subprocess.run(["javac", "-d", str(tmp_path), str(src)], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "CallSelection"], check=True)
