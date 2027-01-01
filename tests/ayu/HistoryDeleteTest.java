import java.io.*;
import java.nio.file.*;
import java.util.*;

public class HistoryDeleteTest {
    static class TextUtils {static boolean isEmpty(String text){return text==null||text.isEmpty();}}
    static class FileLog {static void e(Exception error){throw new AssertionError(error);}static void e(String error){throw new AssertionError(error);}static void e(String msg,Exception error){throw new AssertionError(msg,error);}}
    static class AyuData {static AyuData getDatabase(){return new AyuData();}void runInTransaction(Runnable task){task.run();}static DeletedDialogDao getDeletedDialogDao(){return new DeletedDialogDao();}}
    static class DeletedDialogDao {void delete(long user,long dialog){}}
    static class Queue {void postRunnable(Runnable task){task.run();}}
    static class AndroidUtilities {static void runOnUIThread(Runnable task){task.run();}}
    static final Queue ayuIoQueue=new Queue();
    static final int EXISTING_IDS_CHUNK_SIZE=500;
    static final Map<String,Boolean> deletedIdCache=new HashMap<>();
    static String deletedIdKey(long user,long dialog,int id){return user+":"+dialog+":"+id;}
    static void invalidateDeletedIdCache(){deletedIdCache.clear();}
    static class AyuMessageBase {long userId,dialogId,fakeId;int messageId;String mediaPath,hqThumbPath;}
    static class EditedMessage extends AyuMessageBase {}
    static class DeletedMessageFull {AyuMessageBase message=new AyuMessageBase();}
    static final File attachmentsPath=new File(System.getProperty("java.io.tmpdir"),"ayu-history-"+UUID.randomUUID());
    static class DeletedDao {
        final List<DeletedMessageFull> rows=new ArrayList<>();
        List<DeletedMessageFull> getMessagesByDialog(long dialog){List<DeletedMessageFull> result=new ArrayList<>();for(DeletedMessageFull row:rows)if(row.message.dialogId==dialog)result.add(row);return result;}
        List<DeletedMessageFull> getMessagesByDialog(long user,long dialog){List<DeletedMessageFull> result=getMessagesByDialog(dialog);result.removeIf(row->row.message.userId!=user);return result;}
        List<DeletedMessageFull> getMessagesByIds(long user,long dialog,List<Integer> ids){List<DeletedMessageFull> result=getMessagesByDialog(user,dialog);result.removeIf(row->!ids.contains(row.message.messageId));return result;}
        void delete(long dialog){rows.removeIf(row->row.message.dialogId==dialog);}
        void delete(long user,long dialog){rows.removeIf(row->row.message.userId==user&&row.message.dialogId==dialog);}
        void delete(long user,long dialog,int id){rows.removeIf(row->row.message.userId==user&&row.message.dialogId==dialog&&row.message.messageId==id);}
        void deleteReactions(List<Long> ids){}
        void deleteReactionsByMessageIds(long user,long dialog,List<Integer> ids){}
        void deleteReactionsByDialog(long user,long dialog){}
        int countFileReferences(String path){int n=0;for(DeletedMessageFull row:rows)if(path.equals(row.message.mediaPath)||path.equals(row.message.hqThumbPath))n++;return n;}
        void deleteMessages(long user,long dialog,List<Integer> ids){rows.removeIf(row->row.message.userId==user&&row.message.dialogId==dialog&&ids.contains(row.message.messageId));}
    }
    static class EditedDao {
        final List<EditedMessage> rows=new ArrayList<>();
        List<EditedMessage> getRevisionsByDialog(long user,long dialog){List<EditedMessage> result=new ArrayList<>();for(EditedMessage row:rows)if(row.userId==user&&row.dialogId==dialog)result.add(row);return result;}
        List<EditedMessage> getRevisionsByMessageIds(long user,long dialog,List<Integer> ids){List<EditedMessage> result=getRevisionsByDialog(user,dialog);result.removeIf(row->!ids.contains(row.messageId));return result;}
        int countFileReferences(String path){int n=0;for(EditedMessage row:rows)if(path.equals(row.mediaPath)||path.equals(row.hqThumbPath))n++;return n;}
        List<EditedMessage> getAllRevisions(long user,long dialog,long id){List<EditedMessage> result=getRevisionsByDialog(user,dialog);result.removeIf(row->row.messageId!=id);return result;}
        void delete(long dialog){rows.removeIf(row->row.dialogId==dialog);}
        void delete(long user,long dialog){rows.removeIf(row->row.userId==user&&row.dialogId==dialog);}
        void deleteByDialogIdAndMessageIds(long dialog,List<Integer> ids){rows.removeIf(row->row.dialogId==dialog&&ids.contains(row.messageId));}
        void deleteByDialogIdAndMessageIds(long user,long dialog,List<Integer> ids){rows.removeIf(row->row.userId==user&&row.dialogId==dialog&&ids.contains(row.messageId));}
        EditedMessage getRevisionByFakeId(long fake){for(EditedMessage row:rows)if(row.fakeId==fake)return row;return null;}
        String getMediaPathByFakeId(long fake){EditedMessage row=getRevisionByFakeId(fake);return row==null?null:row.mediaPath;}
        int deleteByFakeId(long fake){return rows.removeIf(row->row.fakeId==fake)?1:0;}
        boolean isMediaReferenced(String path){
            for(EditedMessage row:rows)if(path.equals(row.mediaPath)||path.equals(row.hqThumbPath))return true;
            for(DeletedMessageFull row:active.deletedMessageDao.rows)if(path.equals(row.message.mediaPath)||path.equals(row.message.hqThumbPath))return true;
            return false;
        }
    }
    final DeletedDao deletedMessageDao=new DeletedDao();final EditedDao editedMessageDao=new EditedDao();
    static HistoryDeleteTest active;
    DeletedMessageFull getMessage(long user,long dialog,int id){for(DeletedMessageFull row:deletedMessageDao.rows)if(row.message.userId==user&&row.message.dialogId==dialog&&row.message.messageId==id)return row;return null;}
    // PRODUCTION_DELETE
    static File file(String name)throws IOException {File file=new File(attachmentsPath,name);Files.writeString(file.toPath(),name);return file;}
    void deleted(long user,long dialog,int id,File file){DeletedMessageFull row=new DeletedMessageFull();row.message.userId=user;row.message.dialogId=dialog;row.message.messageId=id;row.message.mediaPath=file.getAbsolutePath();deletedMessageDao.rows.add(row);}
    void edited(long user,long dialog,int id,File file){EditedMessage row=new EditedMessage();row.userId=user;row.dialogId=dialog;row.messageId=id;row.fakeId=editedMessageDao.rows.size()+1;row.mediaPath=file.getAbsolutePath();editedMessageDao.rows.add(row);}
    void clear(long user,long dialog,long merged,Runnable callback)throws Exception {
        for(java.lang.reflect.Method method:getClass().getDeclaredMethods())if(method.getName().equals("deleteCurrent")){
            if(method.getParameterCount()==4)method.invoke(this,user,dialog,merged,callback);else method.invoke(this,dialog,merged,callback);
            return;
        }
        throw new AssertionError("Missing clear operation");
    }
    public static void main(String[] args)throws Exception {
        attachmentsPath.mkdir();
        try {
            HistoryDeleteTest controller=active=new HistoryDeleteTest();
            File selected=file("selected"),revision=file("revision"),other=file("other");
            controller.deleted(1,-77,123,selected);controller.edited(1,-77,123,revision);controller.edited(2,-77,123,other);
            File thumb=file("thumbnail");controller.editedMessageDao.rows.get(0).hqThumbPath=thumb.getAbsolutePath();
            controller.deleteMessages(1,-77,Arrays.asList(123));
            if(selected.exists()||revision.exists()||thumb.exists())throw new AssertionError("Bulk deletion lost file paths before cleaning attachments");
            if(controller.editedMessageDao.rows.size()!=1||!other.exists())throw new AssertionError("Bulk deletion changed another account");
            controller=active=new HistoryDeleteTest();
            File current=file("current"),merged=file("merged"),edited=file("edited-only"),shared=file("shared");
            controller.deleted(1,-77,1,current);controller.deleted(2,-77,1,other);controller.deleted(1,-88,2,merged);
            controller.edited(1,-77,3,edited);controller.edited(1,-77,4,shared);controller.edited(2,-77,4,shared);
            boolean[] called={false};controller.clear(1,-77,-88,()->called[0]=true);
            if(!called[0]||current.exists()||merged.exists()||edited.exists())throw new AssertionError("Dialog clear left its media or missed its callback");
            if(controller.deletedMessageDao.rows.size()!=1||controller.editedMessageDao.rows.size()!=1||!other.exists()||!shared.exists())throw new AssertionError("Dialog clear removed another account or shared media");
            File cache=Files.createTempFile("ayu-external-", ".tmp").toFile();
            try {controller.deleted(1,-77,8,cache);controller.delete(1,-77,8);if(!cache.exists())throw new AssertionError("History deletion removed a file outside saved attachments");}finally{Files.deleteIfExists(cache.toPath());}
            controller=active=new HistoryDeleteTest();controller.edited(1,-77,1,shared);controller.edited(1,-77,1,shared);
            controller.deleteRevision(1);if(!shared.exists())throw new AssertionError("Deleting one revision removed another revision's attachment");
            controller.deleteRevision(2);if(shared.exists())throw new AssertionError("Last revision left its unused attachment");
        } finally {
            for(File file:Objects.requireNonNull(attachmentsPath.listFiles()))Files.deleteIfExists(file.toPath());
            Files.delete(attachmentsPath.toPath());
        }
        System.out.println("Ayu history deletion ownership and media: all checks passed");
    }
}
