"""Exercise the picker callback lifecycle without Android storage or Telegram requests."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'


@pytest.fixture(scope='module')
def compiled(tmp_path_factory):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    source=(JAVA/'app/exteraless/chats/AttachMediaPicker.java').read_text(encoding='utf-8')
    dedicated='public static boolean dispatchActivityResult(' in source
    # Include the complete production request lifecycle, including any nested origin class.
    methods=source[source.index('public final class AttachMediaPicker {')+len('public final class AttachMediaPicker {'):
                   source.index('    private static MediaController.PhotoEntry buildEntry(')]
    methods=methods.replace('private AttachMediaPicker()', 'private AttachPickerProbe()')
    methods+='\n'+java_block(source,'private static void presentEntries(')
    # The fake builder returns owned, temporary cache copies. Its ID semantics follow
    # the real constructor methods, whose UI-thread allocation is separately asserted.
    worker_allocates='lastImageId--' in java_block(source,'private static MediaController.PhotoEntry buildPhotoEntry(')
    stub='''
import java.io.File;
import java.util.*;
import java.lang.ref.WeakReference;
class Context {static int MODE_PRIVATE=0;}
class SharedPreferences {
    static Map<String,Integer> persisted=new HashMap<>();
    int getInt(String key,int fallback){return persisted.getOrDefault(key,fallback);}
    Editor edit(){return new Editor();}
    static class Editor {Editor putInt(String k,int v){persisted.put(k,v);return this;}boolean commit(){return true;}}
}
class Activity extends Context {
    static int RESULT_OK=-1,RESULT_CANCELED=0;
    boolean destroyed,finishing;
    Activity getApplicationContext(){return this;}
    SharedPreferences getSharedPreferences(String name,int mode){return new SharedPreferences();}
    boolean isFinishing(){return finishing;}boolean isDestroyed(){return destroyed;}
}
class LaunchActivity extends Activity {}
class BubbleActivity extends Activity {}
class View {static int VISIBLE=0;int visibility=VISIBLE;int getVisibility(){return visibility;}}
class INavigationLayout {View view=new View();View getView(){return view;}}
class SharedConfig {static boolean appLocked,isWaitingForPasscodeEnter;}

class Build {static class VERSION {static int SDK_INT=33;}}
class FileLoader {static long DEFAULT_MAX_FILE_SIZE=1L;}
class MediaStore {
    static String EXTRA_SIZE_LIMIT="size",ACTION_PICK_IMAGES="picker",EXTRA_PICK_IMAGES_MAX="max";
    static int getPickImagesMaxLimit(){return 100;}
}
class Uri {String value;Uri(String v){value=v;}}
class ClipData {
    static class Item {Uri uri;Uri getUri(){return uri;}}
    ArrayList<Item> items=new ArrayList<>();int getItemCount(){return items.size();}Item getItemAt(int i){return items.get(i);}
}
class Intent {
    static String ACTION_GET_CONTENT="get",ACTION_PICK="pick",EXTRA_ALLOW_MULTIPLE="multiple",EXTRA_INITIAL_INTENTS="initial";
    Uri uri;ClipData clip;Intent[] initial;boolean multiple;
    Intent(String action){}void setType(String mime){}
    void putExtra(String key,long val){}void putExtra(String key,boolean val){if(key.equals(EXTRA_ALLOW_MULTIPLE))multiple=val;}
    void putExtra(String key,Intent[] val){initial=val;}
    Uri getData(){return uri;} ClipData getClipData(){return clip;}
    static Intent createChooser(Intent i,Object title){return i;}
}
class UserConfig {
    static class AccountSession {final long userId;AccountSession(long uid){userId=uid;}}
    long owner=42;AccountSession session=new AccountSession(owner);
    long getClientUserId(){return owner;} AccountSession getAccountSession(){return session;}
    boolean matchesAccountSession(AccountSession expected){return expected==session&&owner==expected.userId&&owner>0;}
}
class BaseFragment {void startActivityForResult(Intent i,int code){}}
class ChatActivity extends BaseFragment {
    boolean isFinished,removing,top=true;
    Activity activity=new LaunchActivity(); INavigationLayout nav=new INavigationLayout(); int account=0; long dialog=-123,topic=5;
    UserConfig user=new UserConfig(); ChatAttachAlert chatAttachAlert; Intent launched;int launchedCode;
    ChatActivity(){chatAttachAlert=new ChatAttachAlert(this);}
    Activity getParentActivity(){return activity;} INavigationLayout getParentLayout(){return nav;} boolean isRemovingFromStack(){return removing;}
    boolean isLastFragment(){return top;} int getCurrentAccount(){return account;}
    UserConfig getUserConfig(){return user;}long getDialogId(){return dialog;} long getTopicId(){return topic;}
    void startActivityForResult(Intent i,int code){launched=i;launchedCode=code;}
    void createChatAttachView(){if(chatAttachAlert==null)chatAttachAlert=new ChatAttachAlert(this);}
}
class ChatAttachAlertRichLayout {}
class ChatAttachAlert {
    BaseFragment baseFragment;Object currentAttachLayout=new Object();int maxSelectedPhotos=-1;boolean dismissed;
    ChatAttachAlertPhotoLayout layout=new ChatAttachAlertPhotoLayout();
    ChatAttachAlert(ChatActivity f){baseFragment=f;}
    Object getCurrentAttachLayout(){return currentAttachLayout;}
    void dismiss(boolean b){dismissed=true;}ChatAttachAlertPhotoLayout getPhotoLayout(){return layout;}
}
class ChatAttachAlertPhotoLayout {
    static boolean mediaFromExternalCamera;static int lastImageId=-1,openIndex,opened;
    static ArrayList<MediaController.PhotoEntry> cameraPhotos=new ArrayList<>();
    static HashMap<Integer,MediaController.PhotoEntry> selectedPhotos=new HashMap<>();
    static ArrayList<Integer> selectedPhotosOrder=new ArrayList<>();
    void openPhotoViewer(MediaController.PhotoEntry entry,boolean same,boolean external){
        opened++; cameraPhotos.add(entry);selectedPhotos.put(entry.imageId,entry);selectedPhotosOrder.add(entry.imageId);
    }
}
class MediaController {
    static class PhotoEntry {String path,thumbPath;boolean canDeleteAfter=true;int imageId;
        PhotoEntry(String p,int i){path=p;imageId=i;}}
}
class FileLog {static void e(Throwable t){throw new AssertionError(t);}}
class Utilities {static class Queue {ArrayList<Runnable> tasks=new ArrayList<>();void postRunnable(Runnable task){tasks.add(task);}}
    static Queue globalQueue=new Queue();}
class AndroidUtilities {static ArrayList<Runnable> ui=new ArrayList<>();static void runOnUIThread(Runnable task){ui.add(task);}}
class LocaleController {static String getString(int resource){return "error";}}
class R {static class string {static int UnsupportedAttachment=1;}}
class BulletinFactory {static BulletinFactory of(ChatActivity f){return new BulletinFactory();}BulletinFactory createErrorBulletin(String t){return this;}void show(){}}
public class AttachPickerProbe {
    static ArrayList<MediaController.PhotoEntry> built=new ArrayList<>();
    static MediaController.PhotoEntry buildEntry(Uri uri)throws Exception{
        File f=File.createTempFile("picker-test",".tmp");f.deleteOnExit();
        MediaController.PhotoEntry entry=new MediaController.PhotoEntry(f.getAbsolutePath(),''' + ('ChatAttachAlertPhotoLayout.lastImageId--' if worker_allocates else '0')+''');built.add(entry);return entry;
    }
'''
    probe='''
    static void check(boolean yes,String message){if(!yes)throw new AssertionError(message);}
    static Intent data(){Intent i=new Intent("result");i.uri=new Uri("external");return i;}
    static Intent multiData(){Intent i=new Intent("result");i.clip=new ClipData();
        for(int x=0;x<3;x++){ClipData.Item item=new ClipData.Item();item.uri=new Uri("item"+x);i.clip.items.add(item);}return i;}
    static void complete(){while(!Utilities.globalQueue.tasks.isEmpty())Utilities.globalQueue.tasks.remove(0).run();
        while(!AndroidUtilities.ui.isEmpty())AndroidUtilities.ui.remove(0).run();}
    static boolean result(ChatActivity chat,int code,int result,Intent data){
        '''+ ('return dispatchActivityResult(chat.activity,code,result,data);' if dedicated else 'return result==Activity.RESULT_OK && handlePickerResult(chat,data);')+'''
    }
    static void destroyed(Activity activity){
        '''+('onActivityDestroyed(activity);' if dedicated else '')+'''
        activity.destroyed=true;
    }
    static int launch(ChatActivity chat){check(launchPicker(chat.chatAttachAlert),"ordinary chooser did not open");return chat.launchedCode;}
    public static void main(String[] args){
        ChatActivity chat=new ChatActivity();
        if(args[0].equals("rich")){
            chat.chatAttachAlert.currentAttachLayout=new ChatAttachAlertRichLayout();
            check(!launchPicker(chat.chatAttachAlert),"rich editor invoked generic media chooser");
            check(!result(chat,1,Activity.RESULT_OK,data()),"generic picker stole rich editor result");
            check(Utilities.globalQueue.tasks.isEmpty()&&chat.launched==null,"unexpected generic work in rich editor");
            return;
        }
        if(args[0].equals("bubble")){chat.activity=new BubbleActivity();chat.account=2;}
        if(args[0].equals("wrap")) SharedPreferences.persisted.put("next_request",32699);
        int code=launch(chat);
        switch(args[0]){
        case "bubble":
            check(result(chat,code,Activity.RESULT_OK,data()),"bubble result not consumed");complete();
            check(ChatAttachAlertPhotoLayout.opened==1,"bubble account lost its own selection");return;
        case "multi":
            chat.chatAttachAlert.maxSelectedPhotos=2;
            check(result(chat,code,Activity.RESULT_OK,multiData()),"clip result unhandled");complete();
            check(ChatAttachAlertPhotoLayout.opened==1&&ChatAttachAlertPhotoLayout.selectedPhotosOrder.equals(Arrays.asList(-1,-2)),"multi-selection count/order changed");
            check(new File(built.get(0).path).exists()&&new File(built.get(1).path).exists()&&!new File(built.get(2).path).exists(),"presented/truncated cache ownership wrong");return;
        case "wrap":
            check(code==32699,"persisted next request not used");
            check(launch(chat)==32000,"reserved request range failed to wrap");
            check(SharedPreferences.persisted.get("next_request")==32001,"next request was not durably advanced");return;
        case "unrelated":
            for(int other:new int[]{0,1,2,21,28,105,520,521,18177,27101,28000,30999,31003})
                check(!result(chat,other,Activity.RESULT_OK,data()),"unrelated picker request consumed: "+other);
            check(code!=1,"shared code reused");return;
        case "pre-dialog":
            chat.dialog=-456;
            check(result(chat,code,Activity.RESULT_OK,data()),"reserved result fell through");
            check(Utilities.globalQueue.tasks.isEmpty(),"media copied for a different dialog before result");return;
        case "pre-session":
            chat.user.session=new UserConfig.AccountSession(chat.user.owner);
            check(result(chat,code,Activity.RESULT_OK,data()),"reserved result fell through");
            check(Utilities.globalQueue.tasks.isEmpty(),"same UID reauthorization accepted old picker result");return;
        case "other-host": {
            ChatActivity stranger=new ChatActivity();
            check(result(stranger,code,Activity.RESULT_OK,data()),"reserved request fell through into unrelated host");
            check(Utilities.globalQueue.tasks.isEmpty(),"unrelated host stole picker");
            check(result(chat,code,Activity.RESULT_OK,data()),"correct host cannot consume its own request");
            complete();check(ChatAttachAlertPhotoLayout.opened==1,"correct target did not receive own result");return;}
        case "cancel":
            check(result(chat,code,Activity.RESULT_CANCELED,null),"canceled code not consumed");
            check(result(chat,code,Activity.RESULT_OK,data()),"late replay fell through");
            check(Utilities.globalQueue.tasks.isEmpty(),"canceled result replay accepted");return;
        case "pre-newer": {
            int fresh=launch(chat);check(code!=fresh,"reused request code");
            check(result(chat,code,Activity.RESULT_OK,data()),"old result fell through");
            check(Utilities.globalQueue.tasks.isEmpty(),"old launch accepted after newer launch");
            check(result(chat,fresh,Activity.RESULT_OK,data()),"new result unavailable");complete();
            check(ChatAttachAlertPhotoLayout.opened==1,"new result missing");return;}
        default:break;
        }
        check(result(chat,code,Activity.RESULT_OK,data()),"normal picker result not handled");
        Utilities.globalQueue.tasks.remove(0).run();
        switch(args[0]){
        case "owner":chat.user.owner=73;break;
        case "account":chat.account=2;break;
        case "session":chat.user.session=new UserConfig.AccountSession(chat.user.owner);break;
        case "topic":chat.topic=7;break;
        case "dialog":chat.dialog=-456;break;
        case "activity":chat.activity=new LaunchActivity();break;
        case "closed":chat.isFinished=true;break;
        case "covered":chat.top=false;break;
        case "pane":chat.nav=new INavigationLayout();break;
        case "locked":SharedConfig.appLocked=true;break;
        case "destroyed":destroyed(chat.activity);break;
        case "newer":{int fresh=launch(chat);check(result(chat,fresh,Activity.RESULT_OK,data()),"second selection not handled");break;}
        case "success":break;
        default:throw new AssertionError();
        }
        if(args[0].equals("success")){
            check(ChatAttachAlertPhotoLayout.lastImageId==-1,"background worker mutated global camera selection ID");
            complete();
            check(ChatAttachAlertPhotoLayout.opened==1&&ChatAttachAlertPhotoLayout.selectedPhotos.size()==1,"active selection lost");
            check(ChatAttachAlertPhotoLayout.selectedPhotosOrder.get(0)==-1,"active selection did not receive UI id");
            check(new File(built.get(0).path).exists(),"presented copy removed too early");
        }else if(args[0].equals("newer")){
            complete();
            check(ChatAttachAlertPhotoLayout.opened==1,"old request reopened viewer before newer result");
            check(ChatAttachAlertPhotoLayout.selectedPhotos.size()==1,"stale result contaminated new selection");
            check(!new File(built.get(0).path).exists()&&new File(built.get(1).path).exists(),"discarded copy leaked or current copy removed");
        }else{
            complete();
            check(ChatAttachAlertPhotoLayout.opened==0&&ChatAttachAlertPhotoLayout.selectedPhotos.isEmpty(),"stale picker result mutated current selection");
            check(!new File(built.get(0).path).exists(),"abandoned picker copy leaked");
        }
    }
}
'''
    output=tmp_path_factory.mktemp('attach-picker')
    path=output/'AttachPickerProbe.java';path.write_text(stub+methods+probe,encoding='utf-8')
    subprocess.run(['javac','-encoding','UTF-8','-d',str(output),str(path)],check=True)
    return output


@pytest.mark.parametrize('scenario',['rich','owner','account','topic','dialog','activity','closed','covered','newer','success', 'session','pane','locked','destroyed','unrelated','pre-dialog','pre-session','other-host','cancel','pre-newer','bubble','multi','wrap'])
def test_picker_result_lifecycle(compiled,scenario):
    subprocess.run(['java','-cp',str(compiled),'AttachPickerProbe',scenario],check=True)


def test_dedicated_result_routes_before_top_fragment_dispatch():
    chat=(JAVA/'org/telegram/ui/ChatActivity.java').read_text(encoding='utf-8')
    result=java_block(chat,'public void onActivityResultFragment(')
    assert 'AttachMediaPicker.handlePickerResult(this, data)' not in result
    assert '.onExternalMediaPicked(data)' in result and 'requestCode == 1' in result
    for name in ('LaunchActivity.java','BubbleActivity.java'):
        host=(JAVA/'org/telegram/ui'/name).read_text(encoding='utf-8')
        result=java_block(host,'protected void onActivityResult(')
        assert result.index('AttachMediaPicker.dispatchActivityResult')<result.index('fragment.onActivityResultFragment(')
        assert 'AttachMediaPicker.onActivityDestroyed' in java_block(host,'protected void onDestroy()')
    source=(JAVA/'app/exteraless/chats/AttachMediaPicker.java').read_text(encoding='utf-8')
    for sig in ('private static MediaController.PhotoEntry buildPhotoEntry(', 'private static MediaController.PhotoEntry buildVideoEntry('):
        assert 'lastImageId--' not in java_block(source,sig)
    assert 'lastImageId--' in java_block(source,'private static void presentEntries(')
