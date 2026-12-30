"""The forwarding footer restyle must preserve the native copy action and selection rules."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram/ui/Components/ShareAlert.java'


def test_material_copy_link_layout_uses_active_icon_theme_and_safe_insets():
    s = JAVA.read_text()
    build = java_block(s, 'public ShareAlert(final Context context, ChatActivity fragment, ArrayList<MessageObject> messages, final String text, final String text2, boolean channel, final String copyLink, final String copyLink2, boolean fullScreen, boolean forCall, boolean includeStory, Integer video_timestamp, Theme.ResourcesProvider theme)')
    button = java_block(s, 'private TextView createMaterialCopyLinkButton(')
    assert 'materialShareLink = !forCall && (channel || linkToCopy[0] != null)' in build
    assert 'BuiltInFeatures.redesignsEnabled()' in build
    assert 'fullWidth = true;' in build and 'backgroundPaddingLeft = backgroundPaddingTop = 0;' in build
    assert 'ExpressiveStyle.shape(backgroundColor | 0xff000000, 25, 0)' in build
    assert 'ShareAlert.super.getLeftInset()' in build and 'ShareAlert.super.getRightInset()' in build
    assert 'Math.max(systemInsets.bottom, commentTextView.getEmojiPadding())' in build
    assert 'materialShareLink ? 0 : super.getLeftInset()' in s and 'materialShareLink ? 0 : super.getRightInset()' in s
    assert 'materialShareLink ? createMaterialCopyLinkButton(context) : new TextView(context)' in build
    assert 'button.setText(LocaleController.getString(R.string.CopyLink))' in button
    assert 'toUpperCase' not in button and 'IconsResources' in button and 'getDrawable(R.drawable.msg_link)' in button
    assert 'ExpressiveStyle.ink(palette.primary)' in button and 'ExpressiveStyle.button(palette.primary, 40, 0)' in button
    assert 'setCompoundDrawablesRelative(icon, null, null, null)' in button
    assert 'materialFooter.addView(pickerTextView, new LinearLayout.LayoutParams(0, LayoutHelper.MATCH_PARENT, 1f))' in build
    assert 'materialFooter.addView(sharesCountLayout, statsParams)' in build
    assert 'sharesCountLayout.setBackground(app.exteraless.settingslist.ExpressiveStyle.button(palette.surface, 40, 0))' in build
    assert 'statsInk = app.exteraless.settingslist.ExpressiveStyle.ink(palette.surface)' in build
    assert 'imageView.setColorFilter(statsInk, PorterDuff.Mode.SRC_IN)' in build
    assert 'textView.setTextColor(statsInk)' in build
    assert 'fragment2.presentFragment(new MessageStatisticActivity(messageObject))' in build
    assert 'pickerBottomLayout.setVisibility(GONE)' in build
    assert 'bottomMargin += dp(timestampFooterOffsetDp())' in s
    assert 'copyLink(context);' in build and 'PhotoViewer.getInstance().closePhoto(true, false)' in build
    selection = java_block(s, 'private boolean showCommentTextView(')
    assert 'pickerBottom.setVisibility(View.INVISIBLE)' in selection and 'pickerBottom.setVisibility(View.VISIBLE)' in selection
    assert 'writeButtonContainer.setVisibility(View.VISIBLE)' in selection


@pytest.mark.skipif(not shutil.which('javac'), reason='JDK required')
def test_actual_copy_click_selected_and_loading_routes(tmp_path):
    s = JAVA.read_text()
    click = java_block(s, 'pickerTextView.setOnClickListener(v -> {')
    click = 'void tap() ' + click[click.index('{'):]
    path = tmp_path / 'ShareAlert.java'
    path.write_text('''import java.util.ArrayList;
class ShareAlert {
    static class R {static class string {static int Loading=1;}}
    static class LocaleController {static String getString(int n){return "Loading";}}
    static class Toast {static int count;static int LENGTH_SHORT;static Toast makeText(Object context,String msg,int length){return new Toast();}void show(){count++;}}
    Object getContext(){return this;}
    final ArrayList<Integer> selectedDialogs=new ArrayList<>();
    boolean isChannel,loadingLink,copyLinkOnEnd;
    final String[] linkToCopy=new String[2];
    int dismisses,copies;
    void dismiss(){dismisses++;}void copyLink(Object context){copies++;}
    ''' + click + '''
    static void expect(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        ShareAlert a=new ShareAlert();a.tap();expect(a.dismisses==0&&a.copies==0);
        a=new ShareAlert();a.linkToCopy[0]="https://t.me/example/s/1";a.tap();expect(a.dismisses==1&&a.copies==1&&!a.copyLinkOnEnd);
        a=new ShareAlert();a.isChannel=true;a.loadingLink=true;a.tap();expect(a.dismisses==1&&a.copies==0&&a.copyLinkOnEnd&&Toast.count==1);
        a=new ShareAlert();a.isChannel=true;a.loadingLink=false;a.tap();expect(a.dismisses==1&&a.copies==1&&!a.copyLinkOnEnd);
        a=new ShareAlert();a.linkToCopy[0]="link";a.selectedDialogs.add(1);a.tap();expect(a.dismisses==0&&a.copies==0);
    }
}''')
    subprocess.run(['javac', '-d', str(tmp_path), str(path)], check=True, timeout=30)
    subprocess.run(['java', '-cp', str(tmp_path), 'ShareAlert'], check=True, timeout=30)
