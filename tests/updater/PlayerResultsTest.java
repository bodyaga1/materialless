import java.util.*;
import java.util.regex.*;

public class PlayerResultsTest {
    static class TextUtils {
        static boolean equals(String a,String b){return Objects.equals(a,b);}
        static boolean isEmpty(String s){return s==null||s.isEmpty();}
    }
    // LYRICS
    static class MessageObject {
        float audioProgress;
        boolean protectedMedia;
        double getDuration(){return 120;}
    }
    static class AudioInfo {String text; String getLyrics(){return text;}}
    static class MediaController {
        static final MediaController mc=new MediaController();
        static MediaController getInstance(){return mc;}
        final AudioInfo audio=new AudioInfo();
        AudioInfo getAudioInfo(){return audio;}
    }
    static class PlayerArt {
        static boolean isPlaying(MessageObject mo){return true;}
        static boolean permitsExternalMetadata(MessageObject mo){return mo != null && !mo.protectedMedia;}
    }
    static class PlayerStyle {static boolean themeColors(){return false;}}
    static class PlayerColors {static int fromSeed(int seed,boolean dark){return seed;}}
    static class AppearanceConfig {
        static AppearanceConfig lrclibAllowed=new AppearanceConfig();
        boolean Bool(){return true;}
    }
    static class OnlineLyrics {
        static class Query {boolean valid(){return true;}}
        static final int ERROR=2;
        interface Result {void reply(Lyrics lyrics,int status);}
        static final List<Result> disk=new ArrayList<>(), network=new ArrayList<>();
        static boolean knownMissing(Query q){return false;}
        static Lyrics cached(Query q){return null;}
        static void loadCached(Query q,Result cb){disk.add(cb);}
        static void fetch(Query q,Result cb){network.add(cb);}
    }
    static class View {
        static final int VISIBLE=0;
        void setVisibility(int v){}
        void setText(String s){}
        void setActive(boolean v,boolean a){}
        void setRadius(int r,boolean a){}
        void invalidate(){}
        void refresh(){}
        void cancelFocus(){}
        List<Runnable> posts=new ArrayList<>();
        void post(Runnable task){posts.add(task);}
        void removeCallbacks(Runnable task){posts.remove(task);}
    }
    static class LyricsView {
        static final int STATE_LOADING=1, STATE_OFFER=2, STATE_NOT_FOUND=3, STATE_ERROR=4;
        int state;
        void showState(int value){state=value;}
        void setPosition(long ms){}
        void stopFollowing(){}
    }
    boolean dismissed;
    boolean isDismissed(){return dismissed;}
    boolean detached,lyricsMode,dark,editing,closing,previewMode,skipMorph;
    int colorsApplied,lyricsRequest;
    float editorTarget;
    final MessageObject current=new MessageObject();
    String currentKey="a",lyricsKey;
    Lyrics fileLyrics, shown;
    final LyricsView lyricsView=new LyricsView();
    final View root=new View(),editorPanel=new View(),styleEditor=new View(),coverScrim=new View(),sourceView=new View(),lyricsButton=new View();
    int lyricsRadius(boolean active){return 12;}
    void animateColors(int seed,boolean animated){colorsApplied++;}
    void updateBackdrop(){}
    void buildEditor(){}
    void measureEditor(){}
    void animateEditor(float target){editorTarget=target;}
    void dismiss(){detached=true;}
    void showLyrics(Lyrics value){shown=value;}
    OnlineLyrics.Query query(MessageObject mo){return new OnlineLyrics.Query();}
    void setLyricsMode(boolean value,boolean animated){
        // MODE
    }
    // METHODS

    public static void main(String[] args){
        List<String> failures=new ArrayList<>();
        Lyrics old=Lyrics.parse("[00:01]old",Lyrics.SOURCE_ONLINE);
        Lyrics fresh=Lyrics.parse("[00:01]fresh",Lyrics.SOURCE_ONLINE);
        PlayerResultsTest closed=new PlayerResultsTest();
        closed.setLyricsMode(true,false);
        closed.detached=true;
        OnlineLyrics.disk.remove(0).reply(null,1);
        if(!OnlineLyrics.network.isEmpty())failures.add("network after detach");
        OnlineLyrics.network.clear();
        closed.onSeed(closed.current,88);
        if(closed.colorsApplied!=0)failures.add("color after detach");
        closed.openEditor();
        if(closed.editing)failures.add("reopened detached editor");
        PlayerResultsTest dismissing=new PlayerResultsTest();
        dismissing.setLyricsMode(true,false);
        dismissing.dismissed=true;
        OnlineLyrics.disk.remove(0).reply(null,1);
        if(!OnlineLyrics.network.isEmpty())failures.add("network after dismissal before detach");
        OnlineLyrics.network.clear();
        PlayerResultsTest sheet=new PlayerResultsTest();
        sheet.setLyricsMode(true,false);
        OnlineLyrics.disk.remove(0).reply(null,1);
        OnlineLyrics.Result late=OnlineLyrics.network.remove(0);
        sheet.setLyricsMode(false,false);
        late.reply(old,0);
        if(sheet.shown!=null)failures.add("hidden panel changed");
        sheet.setLyricsMode(true,false);
        if(OnlineLyrics.disk.size()!=1)failures.add("reopen stuck");
        else OnlineLyrics.disk.remove(0).reply(fresh,0);
        if(sheet.shown!=fresh)failures.add("reopen missed latest text");
        sheet.lyricsKey=null;sheet.loadLyrics();
        OnlineLyrics.Result prior=OnlineLyrics.disk.remove(0);
        sheet.currentKey="b";sheet.loadLyrics();
        OnlineLyrics.disk.remove(0).reply(old,0);
        sheet.currentKey="a";sheet.loadLyrics();
        OnlineLyrics.disk.remove(0).reply(fresh,0);
        prior.reply(old,0);
        if(sheet.shown!=fresh)failures.add("A-B-A stale cache");
        sheet.fetchLyrics();
        MediaController.mc.audio.text="[00:01]embedded";
        sheet.lyricsKey=null;sheet.loadLyrics();
        OnlineLyrics.network.remove(0).reply(old,0);
        if(sheet.shown.source!=Lyrics.SOURCE_FILE)failures.add("late result overwrote embedded timing");
        // Privacy policy can deny metadata even when the online-lyrics opt-in is on.
        MediaController.mc.audio.text=null;
        PlayerResultsTest protectedSheet=new PlayerResultsTest();
        protectedSheet.current.protectedMedia=true;
        protectedSheet.setLyricsMode(true,false);
        protectedSheet.fetchLyrics();
        if(!OnlineLyrics.disk.isEmpty() || !OnlineLyrics.network.isEmpty())
            failures.add("protected track accessed external lyrics");
        MediaController.mc.audio.text="[00:01]on device";
        protectedSheet.lyricsKey=null;protectedSheet.loadLyrics();
        if(protectedSheet.shown==null || protectedSheet.shown.source!=Lyrics.SOURCE_FILE)
            failures.add("protected track lost embedded lyrics");
        sheet.openEditor();sheet.closeEditor();
        for(Runnable task:List.copyOf(sheet.root.posts))task.run();
        if(sheet.editorTarget!=0)failures.add("closed editor jumped open");
        if(!failures.isEmpty())throw new AssertionError(failures);
    }
}
