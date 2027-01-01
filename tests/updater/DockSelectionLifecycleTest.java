import java.util.*;

public class DockSelectionLifecycleTest {
    static class AndroidUtilities {
        static final List<Runnable> queue=new ArrayList<>();
        static void runOnUIThread(Runnable task,long delay){queue.add(task);}
    }
    static class Log {static void w(String tag,String message,Throwable error){throw new AssertionError(error);}}
    static final String TAG="dock";
    static final int NONE=Integer.MIN_VALUE;
    final List<Integer> slots=new ArrayList<>(Arrays.asList(0,1));
    boolean attached=true,selPending;
    int gen,selected,target=1;
    String navigationSelection(){return "target";}
    int stockSelTarget(String key){return target;}
    float stockSearchTarget(String key){return Float.NaN;}
    void refreshSelection(boolean force,int index,boolean repaint){selected=index;}
    void setSearchVisible(boolean show,boolean force){}
    // PRODUCTION_SELECTION
    public static void main(String[] args){
        DockSelectionLifecycleTest dock=new DockSelectionLifecycleTest();
        dock.checkSelectionAsync();
        dock.gen++; // Settings or window width rebuilds the dock before the callback.
        AndroidUtilities.queue.remove(0).run();
        dock.checkSelectionAsync();
        if(AndroidUtilities.queue.isEmpty())throw new AssertionError("Rebuilt dock stopped scheduling navigation selection updates");
        AndroidUtilities.queue.remove(0).run();
        if(dock.selected!=1||dock.selPending)throw new AssertionError("Rebuilt dock lost navigation selection");
        System.out.println("Dock selection lifecycle: all checks passed");
    }
}
