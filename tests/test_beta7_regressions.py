"""Run the production paths behind album actions, notification reads and history tabs."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java'


def run(tmp_path, name, code, sources=()):
    if not shutil.which('javac'):
        pytest.skip('JDK required')
    path = tmp_path / (name + '.java')
    path.write_text(code)
    subprocess.run(['javac', '-d', str(tmp_path), *map(str, sources), str(path)], check=True)
    subprocess.run(['java', '-ea', '-cp', str(tmp_path), name], check=True)


def test_read_notifications_rebuild_while_banners_suppress_new_alerts(tmp_path):
    source = (JAVA / 'org/telegram/messenger/NotificationsController.java').read_text()
    start = source.index('    private void showOrUpdateNotification(boolean notifyAboutLast)')
    prefix = source[start:source.index('        try {', start)]
    code = '''
import java.util.ArrayList;
public class ReadNotifications {
 static class InAppNotifications { static boolean suppress; static boolean shouldSuppressSystemNotification(){return suppress;} }
 static class UserConfig { static int selectedAccount; boolean active=true; boolean isClientActivated(){return active;} }
 static class PasscodeHelper { static boolean isAccountHidden(int a){return false;} }
 static class SharedConfig { static boolean showNotificationsForAllAccounts=true; }
 final UserConfig user = new UserConfig(); int currentAccount, dismissed, rebuilt;
 final ArrayList<Integer> pushMessages=new ArrayList<>(),storyPushMessages=new ArrayList<>();
 UserConfig getUserConfig(){return user;} void dismissNotification(){dismissed++;}
 METHOD
   rebuilt++;
 }
 public static void main(String[] args){
  ReadNotifications t=new ReadNotifications(); InAppNotifications.suppress=true;
  t.showOrUpdateNotification(false);
  if(t.dismissed!=1)throw new AssertionError("Read last chat must dismiss summary and children in foreground");
  t.pushMessages.add(42); t.showOrUpdateNotification(false);
  if(t.rebuilt!=1)throw new AssertionError("Other unread chats must be silently rebuilt after a read");
  t.showOrUpdateNotification(true);
  if(t.rebuilt!=1)throw new AssertionError("Foreground banners must still suppress new system alerts");
  InAppNotifications.suppress=false;t.showOrUpdateNotification(true);
  if(t.rebuilt!=2)throw new AssertionError("Background notifications unchanged");
 }
}'''.replace('METHOD', prefix.replace('app.exteraless.features.', ''))
    run(tmp_path, 'ReadNotifications', code)


def test_album_download_uses_real_selection_and_preserves_restrictions(tmp_path):
    source = (JAVA / 'org/telegram/ui/ChatActivity.java').read_text()
    methods = '\n'.join(java_block(source, key) for key in ['private boolean canSaveSelectedMessage(', 'private boolean canSaveSelectedFiles()'])
    code = '''
import java.util.ArrayList;
public class AlbumSelection {
 static class Owner {boolean noforwards;}
 static class MessageObject {
  Owner messageOwner=new Owner(); int kind; boolean blurred,preview,once,deleted;
  MessageObject(int k){kind=k;}
  boolean needDrawBluredPreview(){return blurred;} boolean hasExtendedMediaPreview(){return preview;}
  boolean isRoundOnce(){return once;} boolean isVoiceOnce(){return once;} boolean isAyuDeleted(){return deleted;}
  boolean isMusic(){return kind==1;}boolean isDocument(){return kind==2;}boolean isPhoto(){return kind==3;}boolean isVideo(){return kind==4;}
 }
 static class Selection extends ArrayList<MessageObject>{MessageObject valueAt(int i){return get(i);}}
 Selection[] selectedMessagesIds={new Selection(),new Selection()}; Object currentEncryptedChat; boolean noforwards;
 boolean isPeerNoForwards(){return noforwards;}
 METHOD
 static void expect(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] args){
  AlbumSelection t=new AlbumSelection();expect(!t.canSaveSelectedFiles(),"Empty selection");
  MessageObject photo=new MessageObject(3),video=new MessageObject(4);t.selectedMessagesIds[0].add(photo);t.selectedMessagesIds[0].add(video);
  expect(t.canSaveSelectedFiles(),"Photo/video album with stale counters and no downloaded files");
  t.noforwards=true;expect(!t.canSaveSelectedFiles(),"Protected peer");t.noforwards=false;
  photo.messageOwner.noforwards=true;expect(!t.canSaveSelectedFiles(),"Protected album item");photo.messageOwner.noforwards=false;
  photo.blurred=true;expect(!t.canSaveSelectedFiles(),"Ephemeral preview");photo.blurred=false;
  photo.once=true;expect(!t.canSaveSelectedFiles(),"View once");photo.once=false;
  t.currentEncryptedChat=new Object();expect(!t.canSaveSelectedFiles(),"Secret chat");t.currentEncryptedChat=null;
  t.selectedMessagesIds[1].add(new MessageObject(0));expect(!t.canSaveSelectedFiles(),"Text mixed with media");
  t.selectedMessagesIds[1].clear();t.selectedMessagesIds[0].clear();t.selectedMessagesIds[1].add(new MessageObject(2));
  expect(t.canSaveSelectedFiles(),"Migrated chat documents");
 }
}'''.replace('METHOD', methods)
    run(tmp_path, 'AlbumSelection', code)


@pytest.mark.parametrize("archive", [True, False])
def test_history_has_one_ordered_source_revision_series(tmp_path, archive):
    source = (JAVA / 'app/exteraless/updater/ChangelogHelper.java').read_text()
    start = source.index('        List<ReleaseChangelog.Revision> revisions =', source.index('private static boolean showHistory('))
    end = source.index('        String title =', start)
    methods = '\n'.join(java_block(source, k) for k in ['private static final class Section', 'private static List<Section> parse(', 'private static int compare(', 'private static int[] numbers(', 'private static String normalize('])
    code = '''
import java.util.*;
import app.exteraless.updater.ReleaseChangelog;
public class HistoryOrder {
 static class BuildConfig {static int BUILD_SUB_VERSION=4;}
 static String read(String key){
  if(key.startsWith("revisions"))return "## 1.9.3 v4\\n- Four\\n## 1.9.3 v3\\n- Three\\n## 1.9.3 v2\\n- Two\\n## 1.9.3 v1\\n- One\\n";
  return "## 1.9.3-beta.3\\n- Initial\\n## 1.9.2\\n- Old\\n## 1.9.3-beta.6\\n- Latest\\n## 1.9.3-beta.5\\n- Previous\\n";
 }
 METHODS
 public static void main(String[] args){
  String current="1.9.3",lang="ru";List<String> versions=new ArrayList<>(),bodies=new ArrayList<>();
  CATALOG
  if(!versions.equals(List.of("1.9.3 v4","1.9.3 v3","1.9.3 v2","1.9.3 v1","1.9.2")))throw new AssertionError(versions.toString());
  if(start!=0)throw new AssertionError("Open latest revision");
 }
}'''.replace('METHODS',methods).replace('CATALOG', source[start:end])
    if not archive:
        code = code.replace('if(key.startsWith("revisions"))return ', 'if(key.startsWith("revisions"))return ""; /*')
        code = code.replace('  return "## 1.9.3-beta.3', '  */ return "## 1.9.3-beta.3')
        code = code.replace('List.of("1.9.3 v4","1.9.3 v3","1.9.3 v2","1.9.3 v1","1.9.2")',
                            'List.of("1.9.3-beta.6","1.9.3-beta.5","1.9.3-beta.3","1.9.2")')
    run(tmp_path, 'HistoryOrder', code, [JAVA / 'app/exteraless/updater/ReleaseChangelog.java'])
