import java.util.*;

/** Actual editor render/reorder methods and real layout storage. UItem, adapter and
 * availability are deterministic synthetic UI seams (no Android or user records). */
public class DrawerReorderFixture {
    static final int DIV=MainMenuItem.DIVIDER.getId(), WALLET=MainMenuItem.WALLET.getId(), ARCH=MainMenuItem.ARCHIVE.getId(),
        SAVED=MainMenuItem.SAVED.getId(), SETTINGS=MainMenuItem.SETTINGS.getId(), CONTACTS=MainMenuItem.CONTACTS.getId(), PROFILE=MainMenuItem.PROFILE.getId(),
        CHANNEL=MainMenuItem.NEW_CHANNEL.getId(), BOTS=MainMenuItem.BOTS.getId();
    static final ConfigItem STORE=AppearanceConfig.mainMenuLayout;
    static void require(boolean value,String label){if(!value)throw new AssertionError(label);}
    static void equal(Object actual,Object expected,String label){if(!Objects.equals(actual,expected))throw new AssertionError(label+": actual="+actual+" expected="+expected);}
    static List<Integer> ids(Integer... values){return Arrays.asList(values);}
    static List<Integer> rowIds(List<UItem> rows){List<Integer> ids=new ArrayList<>();for(UItem row:rows)ids.add(row.id);return ids;}
    static void initial(List<Integer> visible,List<Integer> hidden,boolean unavailable,boolean navHidden){
        UserConfig.reset();NotificationCenter.INSTANCE.notices=0;AndroidUtilities.queue.clear();
        MainTabsLayout.hidden=navHidden;MainMenuHelper.unavailable.clear();if(unavailable)MainMenuHelper.unavailable.add(WALLET);
        STORE.value="";STORE.writes=0;MainMenuLayout.save(visible,hidden);STORE.writes=0;
    }
    static void rawDefault(boolean unavailable){UserConfig.reset();NotificationCenter.INSTANCE.notices=0;AndroidUtilities.queue.clear();MainTabsLayout.hidden=false;MainMenuHelper.unavailable.clear();if(unavailable)MainMenuHelper.unavailable.add(WALLET);STORE.value="";STORE.writes=0;}
    static void assertNoWrites(String old,String label){equal(STORE.value,old,label+": exact stored bytes unchanged");equal(STORE.writes,0,label+": no config writes");}
    static void assertVisible(List<Integer> expected,String label){equal(MainMenuLayout.getLayout(),expected,label+": full visible sequence including latent slots");}
    static void assertHidden(List<Integer> expected,String label){equal(MainMenuLayout.getHiddenItems(),expected,label+": full hidden sequence including latent slots");}
    static List<Integer> permuteAvailable(List<Integer> full,List<Integer> rendered,List<Integer> reordered){
        // Independent expected merge by rendered positional slots; repeated divider rows
        // are always rendered, ordinary omitted IDs retain their absolute index.
        List<Integer> output=new ArrayList<>(full);Set<Integer> visibleIds=new HashSet<>(rendered);int cursor=0;
        for(int i=0;i<full.size();i++)if(full.get(i)==DIV||visibleIds.contains(full.get(i)))output.set(i,reordered.get(cursor++));
        equal(cursor,reordered.size(),"all rendered rows consumed by expected position model");return output;
    }
    static UItem find(List<UItem> rows,int id){for(UItem row:rows)if(row.id==id)return row;throw new AssertionError("missing row id "+id);}
    static ArrayList<UItem> order(List<UItem> rows,int... ids){ArrayList<UItem> result=new ArrayList<>();for(int id:ids)result.add(find(rows,id));return result;}
    static ArrayList<UItem> swapped(List<UItem> original,int a,int b){ArrayList<UItem> result=new ArrayList<>(original);Collections.swap(result,a,b);return result;}
    static void visibleWallet(){
        initial(ids(ARCH,WALLET,SAVED,SETTINGS),ids(PROFILE,CONTACTS),true,false);List<Integer> oldHidden=MainMenuLayout.getHiddenItems();
        Editor editor=new Editor();editor.render();List<UItem> rows=editor.rows(0);equal(rowIds(rows),ids(ARCH,SAVED,SETTINGS),"Wallet unavailable omitted from actual visible section");
        editor.reorder(0,order(rows,SETTINGS,SAVED,ARCH));
        assertVisible(ids(SETTINGS,WALLET,SAVED,ARCH),"drag rendered rows preserves latent visible Wallet at exact slot");assertHidden(oldHidden,"unrelated drag never reclassifies visible Wallet");equal(STORE.writes,1,"one real reorder commits once");
    }
    static void hiddenWallet(){
        initial(ids(ARCH,SAVED),ids(PROFILE,WALLET,CONTACTS,SETTINGS),true,false);List<Integer> oldVisible=MainMenuLayout.getLayout(),oldHidden=MainMenuLayout.getHiddenItems();
        Editor editor=new Editor();editor.render();List<UItem> rows=editor.rows(1);require(!rowIds(rows).contains(WALLET),"temporarily unavailable Wallet omitted from actual hidden section");
        ArrayList<UItem> changed=swapped(rows,0,1);List<Integer> want=permuteAvailable(oldHidden,rowIds(rows),rowIds(changed));
        editor.reorder(1,changed);assertHidden(want,"hidden drag preserves latent Wallet in position");assertVisible(oldVisible,"hidden drag never changes visible order");equal(STORE.writes,1,"one hidden reorder commit");
    }
    static void noOp(boolean unavailable){
        rawDefault(unavailable);Editor editor=new Editor();editor.render();String before=STORE.value;
        editor.reorder(0,new ArrayList<>(editor.rows(0)));assertNoWrites(before,"no-op visible default drag");require(!MainMenuLayout.isCustomized(),"no-op must not materialize default sentinel or switch overflow path");
        editor.reorder(1,new ArrayList<>(editor.rows(1)));assertNoWrites(before,"no-op hidden default drag");equal(NotificationCenter.INSTANCE.notices,0,"logical no-op no global reload notification");
    }
    static void staleExternal(String kind){
        initial(kind.equals("nav")?ids(ARCH,WALLET,SAVED):ids(ARCH,WALLET,SAVED,SETTINGS),ids(PROFILE,CONTACTS),true,false);Editor editor=new Editor();if(kind.equals("selected-relog"))UserConfig.selectedAccount=1;editor.render();List<UItem> rows=editor.rows(0);editor.begin();
        if(kind.equals("visible"))MainMenuLayout.save(ids(SAVED,ARCH,WALLET,SETTINGS),MainMenuLayout.getHiddenItems());
        else if(kind.equals("hidden")){List<Integer> hidden=new ArrayList<>(MainMenuLayout.getHiddenItems());Collections.reverse(hidden);MainMenuLayout.save(MainMenuLayout.getLayout(),hidden);}
        else if(kind.equals("reset"))MainMenuLayout.reset();
        else if(kind.equals("nav"))MainTabsLayout.hidden=true;
        else if(kind.equals("raw"))STORE.value=STORE.value.replaceFirst(";",",999999;");
        else if(kind.equals("selected"))UserConfig.selectedAccount=1;
        else if(kind.equals("fragment-account"))editor.account=1;
        else if(kind.equals("relog"))UserConfig.relogin(0);
        else if(kind.equals("selected-relog")){ /* selected slot differs already at render */ UserConfig.relogin(UserConfig.selectedAccount); }
        STORE.writes=0;String external=STORE.value;List<Integer> externalV=MainMenuLayout.getLayout(),externalH=MainMenuLayout.getHiddenItems();
        editor.callback(0,swapped(rows,0,rows.size()-1));editor.finish();assertNoWrites(external,"stale external "+kind+" rejects callback");assertVisible(externalV,"external visible retained");assertHidden(externalH,"external hidden retained");
    }
    static void invalidCallback(String kind){
        initial(ids(ARCH,WALLET,DIV,SAVED,DIV,SETTINGS),ids(PROFILE,CONTACTS),true,false);Editor editor=new Editor();editor.render();ArrayList<UItem> callback=new ArrayList<>(editor.rows(0));
        int section=0;String old=STORE.value;List<Integer> oldDividers=new ArrayList<>(editor.stableDividerIds);
        switch(kind){
            case "missing":callback.remove(0);break;
            case "duplicate":callback.set(0,callback.get(1));break;
            case "foreign":callback.set(0,new UItem(CHANNEL));break;
            case "foreign-same-id":callback.set(0,new UItem(callback.get(0).id));break;
            case "mutated-id":callback.get(0).id=CHANNEL;break;
            case "latent":callback.set(0,new UItem(WALLET));break;
            case "fake-divider":callback.set(0,new UItem(-9999));break;
            case "wrong-section":section=2;break;
            case "negative-section":section=-1;break;
            case "other-section":section=1;break;
            case "extra":callback.add(callback.get(0));break;
            case "null-row":callback.set(0,null);break;
            case "null-list":callback=null;break;
            default:throw new AssertionError(kind);
        }
        editor.begin(0);int updates=editor.listView.adapter.updates;
        editor.callback(section,callback);equal(editor.listView.adapter.updates,updates,"invalid callback does not synchronously re-enter adapter while dragging");
        editor.finish();assertNoWrites(old,"invalid callback "+kind);equal(editor.stableDividerIds,oldDividers,"invalid callback cannot rewrite divider identities");
        equal(editor.listView.adapter.updates,updates+1,"invalid callback refreshes exact editor once after drag ends");equal(NotificationCenter.INSTANCE.notices,0,"invalid receipt no global reload notification");
    }
    static void dividers(){
        initial(ids(ARCH,WALLET,DIV,SAVED,DIV,SETTINGS),ids(PROFILE,CONTACTS),true,false);Editor editor=new Editor();editor.render();List<UItem> rows=editor.rows(0);
        List<Integer> oldDividers=new ArrayList<>(editor.stableDividerIds);equal(oldDividers.size(),2,"two distinct stable IDs for repeated rendered dividers");require(!oldDividers.get(0).equals(oldDividers.get(1)),"divider row identity unique");
        int a=oldDividers.get(0),b=oldDividers.get(1);equal(rowIds(rows),ids(ARCH,a,SAVED,b,SETTINGS),"rendered order retains two synthetic divider identities");
        editor.reorder(0,order(rows,SETTINGS,b,SAVED,a,ARCH));
        assertVisible(ids(SETTINGS,WALLET,DIV,SAVED,DIV,ARCH),"reorder including repeated dividers preserves omitted Wallet slot");equal(editor.stableDividerIds,ids(b,a),"stable divider identities follow reordered divider positions");
        editor.render();equal(rowIds(editor.rows(0)),ids(SETTINGS,b,SAVED,a,ARCH),"next render preserves moved divider identity and latent slot");
        STORE.writes=0;editor.reorder(0,order(editor.rows(0),ARCH,a,SAVED,b,SETTINGS));assertVisible(ids(ARCH,WALLET,DIV,SAVED,DIV,SETTINGS),"second legitimate drag works after refresh");equal(editor.stableDividerIds,ids(a,b),"repeated divider identities survive second move");equal(STORE.writes,1,"second legitimate drag commits once");
    }
    static void repeatedDragNoRebuild(){
        initial(ids(ARCH,WALLET,SAVED,SETTINGS),ids(PROFILE,CONTACTS),true,false);Editor editor=new Editor();editor.render();List<UItem> rows=editor.rows(0);
        editor.reorder(0,order(rows,SETTINGS,SAVED,ARCH));assertVisible(ids(SETTINGS,WALLET,SAVED,ARCH),"first drag works");
        // Adapter normally keeps those same objects in the new order. A second
        // valid drag can arrive before any render callback.
        editor.reorder(0,order(editor.rows(0),SAVED,ARCH,SETTINGS));assertVisible(ids(SAVED,WALLET,ARCH,SETTINGS),"second drag based on retained actual row objects works");equal(STORE.writes,2,"each distinct legitimate drag commits once");
    }
    static void activeDragRerender(boolean useNewRows){
        initial(ids(ARCH,WALLET,SAVED,SETTINGS),ids(PROFILE,CONTACTS),true,false);Editor editor=new Editor();editor.render();List<UItem> oldRows=editor.rows(0);editor.begin();
        editor.render();List<UItem> newRows=editor.rows(0);require(oldRows.get(0)!=newRows.get(0)&&oldRows.get(0).equals(newRows.get(0)),"same row IDs but actual new render creates new objects");
        String old=STORE.value;List<UItem> delivered=useNewRows?newRows:oldRows;
        editor.callback(0,swapped(delivered,0,2));editor.finish();assertNoWrites(old,"rebuild during active drag invalidates both old/new callback projection");
        editor.render();editor.reorder(0,swapped(editor.rows(0),0,2));assertVisible(ids(SETTINGS,WALLET,SAVED,ARCH),"next drag from fresh render succeeds");equal(STORE.writes,1,"only fresh drag writes");
    }
    static void callbackWithoutStart(boolean afterEnd){
        initial(ids(ARCH,WALLET,SAVED,SETTINGS),ids(PROFILE,CONTACTS),true,false);Editor editor=new Editor();editor.render();List<UItem> rows=editor.rows(0);
        if(afterEnd){editor.begin();editor.finish();}String old=STORE.value;editor.callback(0,swapped(rows,0,2));AndroidUtilities.drain();assertNoWrites(old,"callback without active drag must never save");
    }
    static void duplicateCallback(){
        initial(ids(ARCH,WALLET,SAVED,SETTINGS),ids(PROFILE,CONTACTS),true,false);Editor editor=new Editor();editor.render();List<UItem> rows=editor.rows(0);editor.begin();
        editor.callback(0,swapped(rows,0,2));assertVisible(ids(SETTINGS,WALLET,SAVED,ARCH),"first receipt accepted");equal(STORE.writes,1,"initial drag one write");
        String applied=STORE.value;STORE.writes=0;editor.callback(0,order(editor.rows(0),ARCH,SETTINGS,SAVED));editor.finish();assertNoWrites(applied,"duplicate callback within same drag cannot admit second permutation");
    }
    static void adjacentDividers(){
        initial(ids(ARCH,WALLET,DIV,DIV,SAVED,SETTINGS),ids(PROFILE,CONTACTS),true,false);Editor editor=new Editor();editor.render();List<UItem> rows=editor.rows(0);List<Integer> dividerIds=new ArrayList<>(editor.stableDividerIds);
        int a=dividerIds.get(0),b=dividerIds.get(1);String old=STORE.value;editor.reorder(0,order(rows,ARCH,b,a,SAVED,SETTINGS));
        assertNoWrites(old,"swap adjacent identical logical dividers must not rewrite preference");equal(editor.stableDividerIds,ids(b,a),"adjacent stable divider identity follows rendered movement even decoded no-op");
        editor.render();equal(rowIds(editor.rows(0)),ids(ARCH,b,a,SAVED,SETTINGS),"adjacent divider identity persists in editor render");
    }
    static void availableDuringDrag(){
        initial(ids(ARCH,WALLET,SAVED,SETTINGS),ids(PROFILE,CONTACTS),true,false);Editor editor=new Editor();editor.render();List<UItem> rows=editor.rows(0);editor.begin();
        MainMenuHelper.unavailable.remove(WALLET);editor.callback(0,order(rows,SETTINGS,SAVED,ARCH));editor.finish();assertVisible(ids(SETTINGS,WALLET,SAVED,ARCH),"availability transition alone does not lose reserved latent slot during captured drag");
        editor.render();equal(rowIds(editor.rows(0)),ids(SETTINGS,WALLET,SAVED,ARCH),"Wallet returns to exact preserved visible slot when described again");
    }
    static void emptyRenderedVisible(){
        initial(ids(WALLET),ids(PROFILE,CONTACTS,SETTINGS),true,false);Editor editor=new Editor();editor.render();equal(editor.rows(0).size(),0,"visible section may render zero available rows");
        List<Integer> before=MainMenuLayout.getHiddenItems();List<UItem> rendered=editor.rows(1);ArrayList<UItem> changed=swapped(rendered,0,1);
        editor.reorder(1,changed);assertVisible(ids(WALLET),"hidden drag while no visible rows preserves latent visible item");assertHidden(permuteAvailable(before,rowIds(rendered),rowIds(changed)),"hidden reorder still uses actual section id after empty visible render");
    }
    static void storageFailure(){
        initial(ids(ARCH,WALLET,SAVED,SETTINGS),ids(PROFILE,CONTACTS),true,false);Editor editor=new Editor();editor.render();String before=STORE.value;
        STORE.reject=true;try{editor.reorder(0,swapped(editor.rows(0),0,2));}finally{STORE.reject=false;}
        assertNoWrites(before,"synthetic setter rejection leaves config unchanged");equal(NotificationCenter.INSTANCE.notices,0,"failed storage no false reload notification");
        editor.reorder(0,swapped(editor.rows(0),0,2));assertVisible(ids(SETTINGS,WALLET,SAVED,ARCH),"refresh after failure restores usable editor");equal(STORE.writes,1,"new drag after failure commits once");
    }
    static void destroyedOnRefresh(){
        initial(ids(ARCH,WALLET,SAVED,SETTINGS),ids(PROFILE,CONTACTS),true,false);Editor editor=new Editor();editor.render();String before=STORE.value;
        editor.begin();ArrayList<UItem> invalid=new ArrayList<>(editor.rows(0));invalid.remove(0);editor.callback(0,invalid);editor.finishNoDrain();
        int updates=editor.listView.adapter.updates;editor.isFinished=true;AndroidUtilities.drain();assertNoWrites(before,"stale invalid UI after close no config writes");equal(editor.listView.adapter.updates,updates,"posted correction cannot refill finished editor");
    }
    static void staleDividerTrim(){
        initial(ids(ARCH,DIV,WALLET,DIV,SAVED),ids(PROFILE,CONTACTS),true,false);Editor editor=new Editor();editor.render();List<Integer> oldIds=new ArrayList<>(editor.stableDividerIds);equal(oldIds.size(),2,"initial stable dividers");
        MainMenuLayout.save(ids(ARCH,DIV,SAVED,WALLET),MainMenuLayout.getHiddenItems());editor.render();equal(editor.stableDividerIds,ids(oldIds.get(0)),"external removal trims stale trailing divider token");
        MainMenuLayout.save(ids(ARCH,DIV,DIV,SAVED,WALLET),MainMenuLayout.getHiddenItems());editor.render();require(editor.stableDividerIds.size()==2&&!editor.stableDividerIds.get(1).equals(oldIds.get(1)),"new divider after external removal receives fresh distinct token");
    }
    static void lifecycle(String reason){
        initial(ids(ARCH,WALLET,SAVED,SETTINGS),ids(PROFILE,CONTACTS),true,false);Editor editor=new Editor();editor.render();List<UItem> rows=editor.rows(0);editor.begin();
        if(reason.equals("paused"))editor.paused=true;else if(reason.equals("hidden"))editor.lastFragment=false;else if(reason.equals("finished"))editor.isFinished=true;
        else if(reason.equals("null-activity"))editor.activity=null;else if(reason.equals("finishing-activity"))editor.activity.finishing=true;else if(reason.equals("destroyed-activity"))editor.activity.destroyed=true;
        String before=STORE.value;editor.callback(0,swapped(rows,0,2));editor.finish();assertNoWrites(before,"stale lifecycle "+reason+" receipt rejected");equal(NotificationCenter.INSTANCE.notices,0,"stale lifecycle no reload notification");
    }
    static void oldRecyclerCannotConsumeNew(){
        initial(ids(ARCH,WALLET,SAVED,SETTINGS),ids(PROFILE,CONTACTS),true,false);Editor editor=new Editor();editor.render();UniversalRecyclerView oldOwner=editor.listView;List<UItem> oldRows=editor.rows(0);editor.begin();
        editor.recreate();editor.render();UniversalRecyclerView currentOwner=editor.listView;List<UItem> currentRows=editor.rows(0);require(oldOwner!=currentOwner,"new host recycler created");editor.begin();
        // Actual old callback/start/end wrappers all carry old owner identity.
        oldOwner.onReorderEnd(new RecyclerView.ViewHolder(-1));oldOwner.onReorderStart(new RecyclerView.ViewHolder(oldOwner.adapter.firstPosition(0)));
        oldOwner.adapter.render();require(oldOwner.adapter.items.isEmpty(),"superseded recycler's queued fill lambda is ignored");
        oldOwner.deliver(0,swapped(oldRows,0,2));String before=STORE.value;assertNoWrites(before,"old recycler cannot consume new owner drag or mutate config");
        editor.callback(0,swapped(currentRows,0,2));editor.finish();assertVisible(ids(SETTINGS,WALLET,SAVED,ARCH),"new recycler's captured drag unaffected by old listener/hook delivery");equal(STORE.writes,1,"new owner only writes once");
    }
    static void refreshDefersDuringNewDrag(){
        initial(ids(ARCH,WALLET,SAVED,SETTINGS),ids(PROFILE,CONTACTS),true,false);Editor editor=new Editor();editor.render();editor.begin();ArrayList<UItem> bad=new ArrayList<>(editor.rows(0));bad.remove(0);editor.callback(0,bad);editor.finishNoDrain();
        int updates=editor.listView.adapter.updates;String before=STORE.value;require(!AndroidUtilities.queue.isEmpty(),"failed drag schedules correction");
        editor.begin();AndroidUtilities.drain();equal(editor.listView.adapter.updates,updates,"queued rejection correction waits while new drag active");
        editor.callback(0,swapped(editor.rows(0),0,2));assertNoWrites(before,"new drag before pending correction cannot use invalidated snapshot");editor.finish();
        equal(editor.listView.adapter.updates,updates+1,"one correction after new drag ends");editor.reorder(0,swapped(editor.rows(0),0,2));assertVisible(ids(SETTINGS,WALLET,SAVED,ARCH),"fresh drag once correction establishes new snapshot");equal(STORE.writes,1,"only fresh drag writes");
    }
    static void replacedBeforeRefresh(){
        initial(ids(ARCH,WALLET,SAVED,SETTINGS),ids(PROFILE,CONTACTS),true,false);Editor editor=new Editor();editor.render();UniversalRecyclerView oldOwner=editor.listView;editor.begin();ArrayList<UItem> bad=new ArrayList<>(editor.rows(0));bad.remove(0);editor.callback(0,bad);editor.finishNoDrain();
        int oldUpdates=oldOwner.adapter.updates;editor.recreate();editor.render();int newUpdates=editor.listView.adapter.updates;AndroidUtilities.drain();equal(oldOwner.adapter.updates,oldUpdates,"queued old refresh cannot touch replaced recycler");equal(editor.listView.adapter.updates,newUpdates,"old refresh cannot refill new owner");
        editor.reorder(0,swapped(editor.rows(0),0,2));assertVisible(ids(SETTINGS,WALLET,SAVED,ARCH),"fresh replacement valid drag");equal(STORE.writes,1,"replacement alone commits");
    }
    public static void main(String[] args){String s=args[0];switch(s){
        case "visible-wallet":visibleWallet();break;case "hidden-wallet":hiddenWallet();break;
        case "no-op":noOp(false);break;case "no-op-wallet":noOp(true);break;
        case "dividers":dividers();break;case "repeat-drag":repeatedDragNoRebuild();break;
        case "rerender-new":activeDragRerender(true);break;case "rerender-old":activeDragRerender(false);break;
        case "without-start":callbackWithoutStart(false);break;case "after-end":callbackWithoutStart(true);break;case "duplicate-receipt":duplicateCallback();break;
        case "adjacent-dividers":adjacentDividers();break;case "available-mid-drag":availableDuringDrag();break;case "empty-rendered-visible":emptyRenderedVisible();break;
        case "storage-failure":storageFailure();break;case "destroyed-refresh":destroyedOnRefresh();break;case "stale-divider-trim":staleDividerTrim();break;
        case "old-recycler":oldRecyclerCannotConsumeNew();break;case "refresh-during-drag":refreshDefersDuringNewDrag();break;case "replaced-refresh":replacedBeforeRefresh();break;
        default:if(s.startsWith("lifecycle-"))lifecycle(s.substring(10));else if(s.startsWith("invalid-"))invalidCallback(s.substring(8));else if(s.startsWith("stale-"))staleExternal(s.substring(6));else throw new AssertionError(s);
    }}
}
class Editor {
    //PRODUCTION_FIELDS
    UniversalRecyclerView listView;
    int account;boolean isFinished,paused,lastFragment=true;int resetRefreshes;Activity activity=new Activity();
    int getCurrentAccount(){return account;}boolean isPaused(){return paused;}boolean isLastFragment(){return lastFragment;}Activity getParentActivity(){return activity;}
    Editor(){recreate();}
    void recreate(){
        //PRODUCTION_RECREATE_INIT
        listView=new UniversalRecyclerView(this, //PRODUCTION_FILL_CALLBACK
        ){
            //PRODUCTION_DRAG_HOOKS
        };
        //PRODUCTION_LISTENER
    }
    void render(){listView.adapter.render();}
    List<UItem> rows(int section){return listView.adapter.rows(section);}
    void begin(){begin(0);}
    void begin(int section){listView.reordering=true;listView.onReorderStart(new RecyclerView.ViewHolder(listView.adapter.firstPosition(section)));}
    void finish(){finishNoDrain();AndroidUtilities.drain();}
    void finishNoDrain(){listView.onReorderEnd(new RecyclerView.ViewHolder(-1));listView.reordering=false;}
    void callback(int section,ArrayList<UItem> rows){
        listView.deliver(section,rows);
    }
    void reorder(int section,ArrayList<UItem> rows){begin(section);callback(section,rows);finish();}
    void fill(ArrayList<UItem> items,UniversalAdapter adapter){fillItems(items,adapter);}
    void updateResetButtonVisibility(boolean b){resetRefreshes++;}
    NotificationCenter getNotificationCenter(){return NotificationCenter.INSTANCE;}
    void update(){listView.adapter.update(true);}
    static String getString(int resource){return "str-"+resource;}
    //PRODUCTION_EDITOR
}
class UItem {
    int id;Object object,object2;boolean enabled=true; UItem(int id){this.id=id;}
    @Override public boolean equals(Object other){return other instanceof UItem row && row.id==id;}
    @Override public int hashCode(){return id;}
    static UItem asHeader(String title){return new UItem(-10100);}
    static UItem asButton(int id,int icon,CharSequence title){return new UItem(id);}
    static UItem asButton(int id,String title,String value){return new UItem(id);}
    static UItem asCheck(int id,String title){return new UItem(id);}
    static UItem asShadow(String text){return new UItem(-10101);}
    static UItem asCustom(int id,Object v){return new UItem(id);}
    UItem accent(){return this;}UItem setChecked(boolean value){return this;}
}
class RecyclerView {static class ViewHolder {final int position;ViewHolder(int p){position=p;}int getAdapterPosition(){return position;}}}
class Activity {boolean finishing,destroyed;boolean isFinishing(){return finishing;}boolean isDestroyed(){return destroyed;}}
class UniversalRecyclerView {final UniversalAdapter adapter;boolean reordering;java.util.function.BiConsumer<Integer,ArrayList<UItem>> listener;UniversalRecyclerView(Editor owner,java.util.function.BiConsumer<ArrayList<UItem>,UniversalAdapter> filler){adapter=new UniversalAdapter(owner,filler);}boolean isReordering(){return reordering;}protected void onReorderStart(RecyclerView.ViewHolder holder){}protected void onReorderEnd(RecyclerView.ViewHolder holder){}
    void listenReorder(java.util.function.BiConsumer<Integer,ArrayList<UItem>> callback){listener=callback;}
    void deliver(int section,ArrayList<UItem> rows){adapter.acceptRows(section,rows);listener.accept(section,rows);}
}
class AndroidUtilities {static final ArrayDeque<Runnable> queue=new ArrayDeque<>();static void runOnUIThread(Runnable task){queue.add(task);}static void drain(){while(!queue.isEmpty())queue.remove().run();}}
class UserConfig {static final int MAX_ACCOUNT_COUNT=3;static int selectedAccount;static final UserConfig[] accounts={new UserConfig(),new UserConfig(),new UserConfig()};static class AccountSession{}AccountSession session=new AccountSession();AccountSession getAccountSession(){return session;}static UserConfig getInstance(int id){return accounts[id];}static void relogin(int id){accounts[id].session=new AccountSession();}static void reset(){selectedAccount=0;for(int i=0;i<MAX_ACCOUNT_COUNT;i++)relogin(i);}}
class UniversalAdapter {
    final Editor owner;final java.util.function.BiConsumer<ArrayList<UItem>,UniversalAdapter> filler;final ArrayList<UItem> items=new ArrayList<>();final ArrayList<int[]> sections=new ArrayList<>();int current=-1,updates;
    UniversalAdapter(Editor owner,java.util.function.BiConsumer<ArrayList<UItem>,UniversalAdapter> filler){this.owner=owner;this.filler=filler;}
    void render(){items.clear();sections.clear();current=-1;filler.accept(items,this);}
    void update(boolean b){updates++;render();}
    void whiteSectionStart(){}void whiteSectionEnd(){}
    int reorderSectionStart(){sections.add(new int[]{items.size(),-1});return current=sections.size()-1;}
    int firstPosition(int section){return section<0||section>=sections.size()?-1:sections.get(section)[0];}
    int getReorderSectionId(int position){for(int i=0;i<sections.size();i++){int[] range=sections.get(i);if(position>=range[0]&&position<range[1])return i;}return -1;}
    void reorderSectionEnd(){sections.get(current)[1]=items.size();}
    List<UItem> rows(int section){int[] range=sections.get(section);return new ArrayList<>(items.subList(range[0],range[1]));}
    // Real adapter moves the same row objects before its callback. Invalid
    // synthetic callback contents are delivered but do not alter row count/ranges.
    void acceptRows(int section,ArrayList<UItem> rows){if(section<0||section>=sections.size()||rows==null)return;int[] range=sections.get(section);if(rows.size()!=range[1]-range[0])return;for(int i=0;i<rows.size();i++)items.set(range[0]+i,rows.get(i));}
}
class MainMenuHelper {static final Set<Integer> unavailable=new HashSet<>();record MenuItemInfo(int iconRes,CharSequence text){}
    static MenuItemInfo describeItem(int id){return unavailable.contains(id)||MainMenuItem.getById(id)==null?null:new MenuItemInfo(1,"item "+id);}}
class NotificationCenter {static final NotificationCenter INSTANCE=new NotificationCenter();static final int mainUserInfoChanged=1;int notices;void postNotificationName(int code,Object... data){notices++;}}
class AppearanceConfig {static final ConfigItem mainMenuLayout=new ConfigItem();static void ensureLoaded(){}static boolean navigationDrawer(){return false;}static boolean immersiveDrawerAnimation(){return false;}}
class ConfigItem {String value="";int writes;boolean reject;Runnable onWrite;String String(){return value;}void setConfigString(String v){if(reject)throw new IllegalStateException("synthetic save rejected");value=v;writes++;if(onWrite!=null)onWrite.run();}int Int(){return 0;}boolean Bool(){return false;}}
class MainTabsLayout {static boolean hidden;static boolean isBottomNavigationHidden(){return hidden;}static int getBottomNavigationMode(){return hidden?1:0;}}
class NekoConfig {static final ConfigItem tabletMode=new ConfigItem();}
class NaConfig {static final NaConfig INSTANCE=new NaConfig();ConfigItem getAlwaysShowDownloadIcon(){return new ConfigItem();}ConfigItem getBackAnimationStyle(){return new ConfigItem();}ConfigItem getMainTabsHideTitles(){return new ConfigItem();}ConfigItem getMainTabsHideContacts(){return new ConfigItem();}ConfigItem getMainTabsHideCallsSettings(){return new ConfigItem();}ConfigItem getMainTabsHideProfile(){return new ConfigItem();}}
class android {static class os{static class Build{static class VERSION{static int SDK_INT=33;}}}}
class R {static class string { //RESOURCES
}static class drawable {static final int msg_add=1,msg_block=2;}}
//PRODUCTION_LAYOUT
//PRODUCTION_ITEM
//PRODUCTION_REORDER
