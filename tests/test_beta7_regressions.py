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
def test_history_opens_authored_summary_and_keeps_distinct_build_archive(tmp_path, archive):
    source = (JAVA / 'app/exteraless/updater/ChangelogHelper.java').read_text()
    methods = '\n'.join(java_block(source, k) for k in ['private static final class Section', 'private static List<Section> parse(', 'private static int compare(', 'private static int[] numbers(', 'private static String normalize(', 'static int buildHistory(', 'private static void appendArchive('])
    entries=(JAVA/'app/exteraless/updater/ChangelogEntries.java').read_text()
    code='''
import java.util.*;
import java.nio.file.*;
import app.exteraless.updater.ReleaseChangelog;
import app.exteraless.updater.ChangelogEntries;
public class HistoryOrder {
 METHODS
 public static void main(String[] args){
  String current="1.9.3"; List<String> versions=new ArrayList<>(),bodies=new ArrayList<>();
  String notes="## 1.9.3-beta.3\\n- Three\\n## 1.9.2\\n- Old\\n## 1.9.3-beta.6\\n- Six\\n## 1.9.3\\n**Features**\\n- Authored summary\\n## 1.9.4\\n- Future";
  String raw="## 1.9.3 v5\\n- Future revision\\n## 1.9.3 v4\\n**Build changes**\\n- Technical placeholder\\n## 1.9.3 v3\\n- Three\\n## 1.9.3 v2\\n- Two\\n## 1.9.3 v1\\n- One";
  int start=buildHistory(notes, ARCHIVE, current,4,versions,bodies);
  if(start!=0||!versions.get(start).equals("1.9.3")||!bodies.get(start).contains("Authored summary"))throw new AssertionError(versions.toString()+bodies);
  if(versions.contains("1.9.3 v3")||versions.contains("1.9.3 v5")||versions.contains("1.9.4"))throw new AssertionError(versions.toString());
  if(!versions.containsAll(List.of("1.9.2","1.9.3-beta.3","1.9.3-beta.6")))throw new AssertionError(versions.toString());
  if(HAS_ARCHIVE && !versions.containsAll(List.of("1.9.3 v4","1.9.3 v2","1.9.3 v1")))throw new AssertionError(versions.toString());
  if(bodies.get(0).contains("Technical placeholder"))throw new AssertionError("Technical revisions replaced authored notes");
  versions.clear();bodies.clear();
  buildHistory("## 1.9.3-beta.2\\n**Added**\\n- One\\n- Two\\n## 1.9.3-beta.1\\n**Added**\\n- One\\n- Three", "", current,4,versions,bodies);
  if(!bodies.get(0).equals("**Added**\\n- One\\n- Two\\n- Three"))throw new AssertionError(bodies.get(0));
  for(String language:List.of("ru","en")){
    versions.clear();bodies.clear();
    String currentNotes;
    try{currentNotes=Files.readString(Path.of("TMessagesProj/src/main/assets/changelog/"+language+".md"));}catch(Exception e){throw new AssertionError(e);}
    buildHistory(currentNotes,"## 1.9.5 v42\\n**Build changes**\\n- Placeholder", "1.9.5",42,versions,bodies);
    if(!versions.get(0).equals("1.9.5") || !versions.containsAll(List.of("1.9.4", "1.9.5-beta.1", "1.9.5-beta.2")) || bodies.get(0).contains("Placeholder")
        || !bodies.get(0).contains("13.4.6") || !bodies.get(0).contains("WebSocket")
        || bodies.get(0).split("\\n- ").length < 50) throw new AssertionError("Current overview not cumulative: "+language);
  }

 }
}'''.replace('METHODS',methods).replace('ARCHIVE', 'raw' if archive else '""',1).replace('HAS_ARCHIVE',str(archive).lower())
    # The helper is deliberately package-private; expose the actual parser only in this test compilation.
    exposed=tmp_path/'ChangelogEntries.java'
    exposed.write_text(entries.replace('final class ChangelogEntries', 'public final class ChangelogEntries').replace('static String cumulative(', 'public static String cumulative('))
    run(tmp_path, 'HistoryOrder', code, [JAVA / 'app/exteraless/updater/ReleaseChangelog.java', exposed])
