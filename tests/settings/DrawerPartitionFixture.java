import java.util.*;
import java.util.stream.Collectors;
import app.exteraless.drawer.MainMenuItem;
import app.exteraless.drawer.MainMenuLayout;
import app.exteraless.appearance.AppearanceConfig;
import tw.nekomimi.nekogram.config.ConfigItem;
import org.telegram.ui.MainTabsLayout;

/** Actual drawer layout registry and storage coordinator, and its direct imported pair API.
 * Uses only synthetic config storage. No Android UI, user data or network. */
public class DrawerPartitionFixture {
    static final int DIV=MainMenuItem.DIVIDER.getId(), ARCH=MainMenuItem.ARCHIVE.getId(), SETTINGS=MainMenuItem.SETTINGS.getId(),
        CHANNEL=MainMenuItem.NEW_CHANNEL.getId(), SAVED=MainMenuItem.SAVED.getId(), BOTS=MainMenuItem.BOTS.getId(),
        PROFILE=MainMenuItem.PROFILE.getId(), CONTACTS=MainMenuItem.CONTACTS.getId();
    static final List<Integer> ALL=MainMenuLayout.getAllItemIds();
    static final ConfigItem STORE=AppearanceConfig.mainMenuLayout;
    static void require(boolean value,String label){if(!value)throw new AssertionError(label);}
    static void equal(Object actual,Object expected,String label){if(!Objects.equals(actual,expected))throw new AssertionError(label+": actual="+actual+" expected="+expected);}
    static void bottom(boolean hidden){MainTabsLayout.hidden=hidden;}
    static List<Integer> ids(Integer... values){return Arrays.asList(values);}
    static String join(List<Integer> values){return values.stream().map(String::valueOf).collect(Collectors.joining(","));}
    static String raw(List<Integer> visible,List<Integer> hidden){return join(visible)+";"+join(hidden);}
    static void putRaw(String text,boolean bottomHidden){bottom(bottomHidden);STORE.setConfigString(text);ConfigItem.resetWrites();}
    static void assertPartition(String stage){
        List<Integer> visible=MainMenuLayout.getLayout(), hidden=MainMenuLayout.getHiddenItems();
        Set<Integer> union=new HashSet<>();
        for(Integer id:visible){require(id!=null,stage+": no null visible");if(id==DIV)continue;require(ALL.contains(id)&&union.add(id),stage+": visible ordinary known/unique "+id);}
        for(Integer id:hidden)require(id!=null&&ALL.contains(id)&&union.add(id),stage+": visible/hidden disjoint and hidden known/unique "+id);
        equal(union,new HashSet<>(ALL),stage+": every known ordinary item is in exactly one list");
        if(MainTabsLayout.hidden){
            require(visible.contains(SETTINGS)&&!hidden.contains(SETTINGS),stage+": Settings always reachable exactly once with hidden bottom bar");
        }
    }
    record Partition(List<Integer> visible,List<Integer> hidden){}
    /** Independent first-occurrence model: visible authority over conflicts, dividers visible only,
     * then the missing registry IDs in registry order. */
    static Partition normalize(List<Integer> inputVisible,List<Integer> inputHidden,boolean navHidden){
        List<Integer> v=new ArrayList<>(), h=new ArrayList<>();Set<Integer> used=new HashSet<>();
        for(Integer id:inputVisible){if(id==null)continue;if(id==DIV){v.add(id);continue;}if(ALL.contains(id)&&used.add(id))v.add(id);}
        for(Integer id:inputHidden){if(id!=null&&ALL.contains(id)&&used.add(id))h.add(id);}
        for(Integer id:ALL)if(used.add(id))h.add(id);
        if(navHidden&&!v.contains(SETTINGS)){h.remove(Integer.valueOf(SETTINGS));v.add(SETTINGS);}
        return new Partition(v,h);
    }
    static void assertMatches(Partition expected,String stage){
        equal(MainMenuLayout.getLayout(),expected.visible(),stage+": visible order and repeated divider positions");
        equal(MainMenuLayout.getHiddenItems(),expected.hidden(),stage+": hidden order and missing registry IDs");assertPartition(stage);
    }
    static void parseOverlap(boolean navHidden){
        List<Integer> v=ids(ARCH,ARCH,DIV,DIV,22222,SETTINGS),h=ids(ARCH,SETTINGS,DIV,CHANNEL,CHANNEL,22222);
        String text=join(v)+",not-a-number, ;"+join(h)+",bad";putRaw(text,navHidden);
        assertMatches(normalize(v,h,navHidden),"legacy dirty stored text");equal(STORE.String(),text,"read-only repair must not change serialized storage");equal(STORE.getWrites(),0,"parse has no preference writes");require(MainMenuLayout.isCustomized(),"nonempty legacy string remains customized");
        try{MainMenuLayout.getLayout().add(ARCH);throw new AssertionError("getter list must be immutable");}catch(UnsupportedOperationException expected){}
        List<Integer> copy=MainMenuLayout.getLayoutMutable();copy.clear();require(!MainMenuLayout.getLayout().isEmpty(),"mutable editor copy independent of stored layout");
    }
    static void saveDirty(boolean navHidden){
        putRaw("",navHidden);List<Integer> v=new ArrayList<>(ids(ARCH,ARCH,DIV,null,DIV,22222)),h=new ArrayList<>(ids(SETTINGS,null,CHANNEL,CHANNEL,ARCH,DIV,22222));
        List<Integer> originalV=new ArrayList<>(v),originalH=new ArrayList<>(h);Partition expected=normalize(v,h,navHidden);
        MainMenuLayout.save(v,h);assertMatches(expected,"dirty direct save");equal(STORE.String(),raw(expected.visible(),expected.hidden()),"one canonical serialized complete partition");
        equal(v,originalV,"save must not mutate visible caller list");equal(h,originalH,"save must not mutate hidden caller list");equal(STORE.getWrites(),1,"one save writes one config key");
        MainMenuLayout.save(MainMenuLayout.getLayout(),MainMenuLayout.getHiddenItems());equal(STORE.String(),raw(expected.visible(),expected.hidden()),"canonical save idempotent bytes");
    }
    static void defaults(){
        for(boolean navHidden:new boolean[]{false,true}){
            putRaw("",navHidden);require(!MainMenuLayout.isCustomized(),"default sentinel stays unset");
            List<Integer> v=MainMenuLayout.getDefaultLayout();assertMatches(normalize(v,List.of(),navHidden),"default partition");
            require(v.contains(SETTINGS)==navHidden&&v.contains(PROFILE)==navHidden&&v.contains(CONTACTS)==navHidden,"default bottom-tab compatibility");
            equal(STORE.getWrites(),0,"default read does not customize");
            MainMenuLayout.save(List.of(),List.of());require(MainMenuLayout.isCustomized(),"intentional empty visible layout is customization");
            Partition expect=normalize(List.of(),List.of(),navHidden);assertMatches(expect,"explicit empty customization");
            require(!STORE.String().isEmpty(),"explicit empty customization does not collapse to default sentinel");
            MainMenuLayout.reset();equal(STORE.String(),"","reset preserves default sentinel");require(!MainMenuLayout.isCustomized(),"reset removes customization");
        }
    }
    static void bottomToggle(){
        putRaw(raw(ids(ARCH),ids(SETTINGS,CHANNEL)),false);String old=STORE.String();
        require(!MainMenuLayout.getLayout().contains(SETTINGS)&&MainMenuLayout.getHiddenItems().contains(SETTINGS),"Settings can be hidden when bottom tab visible");
        bottom(true);assertMatches(normalize(ids(ARCH),ids(SETTINGS,CHANNEL),true),"bottom bar becomes hidden");equal(STORE.String(),old,"dynamic safety repair is read-only");
        bottom(false);assertMatches(normalize(ids(ARCH),ids(SETTINGS,CHANNEL),false),"bottom bar restored, unpersisted forced Settings released");
    }
    static void randomized(){
        Random rng=new Random(0x15CAFE);List<Integer> choices=new ArrayList<>(ALL);choices.addAll(ids(DIV,DIV,999999,null));
        for(int i=0;i<350;i++){
            int nv=rng.nextInt(40),nh=rng.nextInt(40);List<Integer> v=new ArrayList<>(),h=new ArrayList<>();for(int j=0;j<nv;j++)v.add(choices.get(rng.nextInt(choices.size())));for(int j=0;j<nh;j++)h.add(choices.get(rng.nextInt(choices.size())));
            boolean nav=rng.nextBoolean();putRaw("",nav);Partition expected=normalize(v,h,nav);MainMenuLayout.save(v,h);
            assertMatches(expected,"deterministic partition "+i);equal(STORE.String(),raw(expected.visible(),expected.hidden()),"canonical serialized sample "+i);equal(STORE.getWrites(),1,"single sample write "+i);
            // Legacy dirty serialized text can include null/unknown tokens. Reading
            // the same inputs must give identical canonical partition without writes.
            putRaw(raw(v,h),nav);assertMatches(expected,"legacy randomized partition "+i);equal(STORE.getWrites(),0,"randomized legacy read no writes "+i);
        }
    }
    static void pairImported(boolean navHidden){
        putRaw(raw(ids(ARCH,SAVED,DIV,SETTINGS),ids(CHANNEL,BOTS)),navHidden);
        List<Integer> v=new ArrayList<>(ids(CHANNEL,DIV,DIV,ARCH,999999)),h=new ArrayList<>(ids(ARCH,SETTINGS,CHANNEL,999999,SAVED));
        List<Integer> oldV=new ArrayList<>(v),oldH=new ArrayList<>(h);
        MainMenuLayout.saveImported(v,h);
        assertMatches(normalize(v,h,navHidden),"both explicit halves: visible authority over conflicts");
        equal(STORE.getWrites(),1,"pair explicit writes once");equal(v,oldV,"pair import does not mutate visible source");equal(h,oldH,"pair import does not mutate hidden source");
    }
    static void visibleImported(boolean navHidden,boolean empty,boolean defaults){
        if(defaults)putRaw("",navHidden);else putRaw(raw(ids(ARCH,SAVED,DIV,SETTINGS),ids(CHANNEL,BOTS)),navHidden);
        List<Integer> oldHidden=MainMenuLayout.getHiddenItems();List<Integer> v=empty?List.of():ids(CHANNEL,DIV,DIV,ARCH,999999);
        MainMenuLayout.saveImported(v,null);
        assertMatches(normalize(v,oldHidden,navHidden),"visible-only import preserves prior hidden ordering except moved visible and fills missing");
        equal(STORE.getWrites(),1,"visible-only explicit write once");require(MainMenuLayout.isCustomized(),"explicit visible list, even empty, is customized");
    }
    static void hiddenImported(boolean navHidden,boolean empty,boolean defaults){
        if(defaults)putRaw("",navHidden);else putRaw(raw(ids(ARCH,SAVED,DIV,SETTINGS),ids(CHANNEL,BOTS)),navHidden);
        List<Integer> oldV=MainMenuLayout.getLayout();List<Integer> h=empty?List.of():ids(ARCH,SETTINGS,CHANNEL,DIV,999999);
        List<Integer> v=new ArrayList<>(oldV);v.removeIf(id->id!=DIV&&h.contains(id));
        MainMenuLayout.saveImported(null,h);
        assertMatches(normalize(v,h,navHidden),"hidden-only import removes explicitly hidden known visible IDs while preserving all other visible order/dividers");
        equal(STORE.getWrites(),1,"hidden-only explicit write once");require(MainMenuLayout.isCustomized(),"explicit hidden list, even empty, is customized");
    }
    static void absentImported(){
        putRaw("",false);MainMenuLayout.saveImported(null,null);equal(STORE.String(),"","both absent preserve default sentinel");equal(STORE.getWrites(),0,"both absent no write");
        String old=raw(ids(ARCH,ARCH),ids(ARCH,SETTINGS));putRaw(old,true);MainMenuLayout.saveImported(null,null);
        equal(STORE.String(),old,"both absent preserve original dirty stored bytes");equal(STORE.getWrites(),0,"both absent no repair write");assertPartition("both absent legacy layout remains read-only normalized");
    }
    static void rawText(){
        putRaw(" +14, 14, -1, -1,2147483648,foo,  ;  14,8,-1, 3 ,3, ;111",false);
        assertMatches(normalize(ids(ARCH,ARCH,DIV,DIV),ids(ARCH,SETTINGS,CHANNEL,CHANNEL),false),"legacy text token tolerance and ignored extra separator");equal(STORE.getWrites(),0,"raw malformed text read-only");
        putRaw(null,false);require(!MainMenuLayout.isCustomized(),"null storage is reset/default sentinel");assertMatches(normalize(MainMenuLayout.getDefaultLayout(),List.of(),false),"null sentinel default");
        MainTabsLayout.fail=true;try{bottom(true);require(!MainMenuLayout.getDefaultLayout().contains(SETTINGS),"existing nav-query failure fallback is visible bottom bar");}
        finally{MainTabsLayout.fail=false;}
    }
    public static void main(String[] args){
        ConfigItem.markOwner();String s=args[0];
        switch(s){
            case "parse-overlap":parseOverlap(false);break;case "parse-nav":parseOverlap(true);break;
            case "save-dirty":saveDirty(false);break;case "save-nav":saveDirty(true);break;case "default":defaults();break;case "toggle":bottomToggle();break;
            case "raw-text":rawText();break;case "random":randomized();break;
            case "pair":pairImported(false);break;case "pair-nav":pairImported(true);break;
            case "visible":visibleImported(false,false,false);break;case "visible-empty":visibleImported(false,true,false);break;
            case "visible-empty-nav":visibleImported(true,true,false);break;case "visible-default":visibleImported(false,false,true);break;
            case "hidden":hiddenImported(false,false,false);break;case "hidden-nav":hiddenImported(true,false,false);break;
            case "hidden-empty":hiddenImported(false,true,false);break;case "hidden-default":hiddenImported(false,false,true);break;
            case "absent":absentImported();break;
            default:throw new AssertionError(s);
        }
    }
}
