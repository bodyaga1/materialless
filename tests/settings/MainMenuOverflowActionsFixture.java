import java.util.*;
import java.util.function.*;

/** Production configured overflow renderer, actual menu resolver, archive/wallet availability
 * and bot filtering. ItemOptions and destination/provider data are synthetic; no Android,
 * Telegram users, plugin engine, network or real actions are accessed. */
public class MainMenuOverflowActionsFixture {
    static final int SETTINGS=MainMenuItem.SETTINGS.getId(), SAVED=MainMenuItem.SAVED.getId(), PROFILE=MainMenuItem.PROFILE.getId(),
        ARCH=MainMenuItem.ARCHIVE.getId(), WALLET=MainMenuItem.WALLET.getId(), BOTS=MainMenuItem.BOTS.getId(), PLUGINS=MainMenuItem.PLUGINS.getId(),
        GHOST=MainMenuItem.GHOST_MODE.getId(), DIV=MainMenuItem.DIVIDER.getId();
    static final String GAP="|";static final List<String> events=new ArrayList<>();
    static final int ACCOUNT=1;
    static void require(boolean value,String label){if(!value)throw new AssertionError(label);}
    static void equal(Object actual,Object expected,String label){if(!Objects.equals(actual,expected))throw new AssertionError(label+": actual="+actual+" expected="+expected);}
    static void setup(Integer... layout){
        events.clear();MainMenuLayout.layout=Arrays.asList(layout);MenuInjector.reset();MessagesController.reset();MediaDataController.reset();LaunchActivity.instance=null;
    }
    static MainMenuHelper.MenuContext ctx(){return MainMenuHelper.createMenuContext(ACCOUNT,new BaseFragment(new LaunchActivity()));}
    static ItemOptions render(MainMenuHelper.MenuContext ctx){ItemOptions io=new ItemOptions();MainMenuHelper.addConfiguredItemOptions(io,ctx);return io;}
    static ItemOptions render(MainMenuHelper.MenuContext ctx,IntPredicate skip){ItemOptions io=new ItemOptions();MainMenuHelper.addConfiguredItemOptions(io,ctx,skip);return io;}
    static void rows(ItemOptions io,String... expected){equal(io.labels(),Arrays.asList(expected),"actual top-level row/gap sequence");}
    static void noActions(){require(events.isEmpty(),"constructing menu must not execute a destination, plugin, bot click or long-click: "+events);}
    static void trailingWallet(){setup(SETTINGS,DIV,WALLET);ItemOptions io=render(ctx());rows(io,"Settings");equal(MessagesController.getInstance(ACCOUNT).config.walletAvailable.reads,1,"availability resolved once");noActions();}
    static void unavailableBetween(){
        setup(SETTINGS,DIV,WALLET,DIV,BOTS,DIV,ARCH,DIV,SAVED);ItemOptions io=render(ctx());rows(io,"Settings",GAP,"SavedMessages");
        equal(MessagesController.getInstance(ACCOUNT).dialogsQueries,1,"archive resolved once");equal(MediaDataController.getInstance(ACCOUNT).queries,1,"empty bot group resolved once");equal(MessagesController.getInstance(ACCOUNT).config.walletAvailable.reads,1,"wallet resolved once");noActions();
    }
    static void omittedTail(){setup(SETTINGS,DIV,ARCH,DIV,BOTS,DIV,WALLET,DIV,999999,null,DIV);ItemOptions io=render(ctx());rows(io,"Settings");noActions();}
    static void leadingRepeated(){setup(DIV,DIV,WALLET,DIV,999999,null,DIV,SETTINGS,DIV,DIV,SAVED,DIV,DIV);rows(render(ctx()),"Settings",GAP,"SavedMessages");noActions();}
    static void allEmpty(){setup(DIV,WALLET,DIV,BOTS,DIV,ARCH,DIV,999999,null,DIV);rows(render(ctx()));noActions();}
    static void skipped(){
        setup(DIV,ARCH,DIV,SETTINGS,DIV,PLUGINS,DIV,BOTS,DIV,WALLET,DIV,SAVED,DIV,PROFILE,DIV);
        Set<Integer> excluded=Set.of(ARCH,PLUGINS,BOTS,WALLET,SAVED);List<Integer> asked=new ArrayList<>();
        ItemOptions io=render(ctx(),id->{asked.add(id);return excluded.contains(id);});rows(io,"Settings",GAP,"MyProfile");
        equal(asked,List.of(ARCH,SETTINGS,PLUGINS,BOTS,WALLET,SAVED,PROFILE),"skip evaluated once for each non-divider row");
        equal(MessagesController.getInstance(ACCOUNT).dialogsQueries,0,"skipped archive never resolved");equal(MediaDataController.getInstance(ACCOUNT).queries,0,"skipped bot never resolved");equal(MenuInjector.queries,0,"skipped plugin group never fetched");equal(MessagesController.getInstance(ACCOUNT).config.walletAvailable.reads,0,"skipped wallet never resolved");noActions();
    }
    static TLRPC.TL_attachMenuBot bot(long id,String title,boolean show){TLRPC.TL_attachMenuBot bot=new TLRPC.TL_attachMenuBot();bot.bot_id=id;bot.short_name=title;bot.show_in_side_menu=show;return bot;}
    static void bots(TLRPC.TL_attachMenuBot... bots){TLRPC.TL_attachMenuBots data=new TLRPC.TL_attachMenuBots();data.bots=new ArrayList<>(Arrays.asList(bots));MediaDataController.getInstance(ACCOUNT).data=data;}
    static void botGroup(boolean leading){
        if(leading)setup(DIV,BOTS,DIV,DIV,SETTINGS,DIV);else setup(SETTINGS,DIV,DIV,BOTS,DIV,DIV,SAVED,DIV);
        bots(bot(101,"Bot A",true),bot(202,"Hidden bot",false),bot(303,"Bot B",true));ItemOptions io=render(ctx());
        if(leading)rows(io,"Bot A","Bot B",GAP,"Settings");else rows(io,"Settings",GAP,"Bot A","Bot B",GAP,"SavedMessages");
        equal(MediaDataController.getInstance(ACCOUNT).queries,1,"real side-menu bot provider filtered once");equal(io.botRows,2,"real renderer uses addBot for both rendered bots");noActions();
        ActionBarMenuSubItem a=io.row("Bot A"),b=io.row("Bot B");equal(a.bot.bot_id,101L,"original bot object handed to ItemOptions");equal(b.bot.bot_id,303L,"second actual bot object handed to ItemOptions");
        a.click();require(events.contains("bot-click:1:101"),"bot click action forwarded unchanged");require(b.longClick(),"bot long click consumed");require(events.contains("bot-delete:1:303"),"bot removal long action forwarded unchanged");
    }
    static void botUnavailable(String kind){
        setup(SETTINGS,DIV,BOTS,DIV,SAVED);MainMenuHelper.MenuContext c=ctx();
        if(kind.equals("filtered"))bots(bot(1,"Hidden",false));
        else if(kind.equals("null-list"))MediaDataController.getInstance(ACCOUNT).data=new TLRPC.TL_attachMenuBots();
        else if(kind.equals("no-launch")){bots(bot(1,"Visible",true));c=MainMenuHelper.createMenuContext(ACCOUNT,new BaseFragment(new Activity()));}
        else if(kind.equals("empty-list"))bots();
        else if(!kind.equals("null-data"))throw new AssertionError(kind);
        rows(render(c),"Settings",GAP,"SavedMessages");equal(MediaDataController.getInstance(ACCOUNT).queries,1,"failed bot group queried only once");noActions();
    }
    static void noFragment(){setup(SETTINGS,DIV,PLUGINS,DIV,BOTS,DIV,WALLET,DIV);MainMenuHelper.MenuContext c=MainMenuHelper.createMenuContext(ACCOUNT,null);rows(render(c));equal(MenuInjector.queries,0,"null resolver doesn't fetch plugin menu");noActions();}
    static void pluginRows(){MenuInjector.items=List.of(new MainMenuHelper.MenuItemInfo(700,"Plugin A",()->events.add("plugin:A"),null),new MainMenuHelper.MenuItemInfo(701,"Plugin B",()->events.add("plugin:B"),null));}
    static void pluginFallback(boolean publicPath){
        setup(SETTINGS,DIV,PLUGINS,DIV,SAVED);MainMenuHelper.MenuContext c=ctx();ItemOptions io;
        if(publicPath){io=new ItemOptions();io.add(800,"Existing",()->events.add("existing"));require(MainMenuHelper.addPluginsMenuItem(io,c),"public plugin fallback compatibility returns true");rows(io,"Existing","OpenExteraPlugins");}
        else {io=render(c);rows(io,"Settings",GAP,"OpenExteraPlugins",GAP,"SavedMessages");}
        equal(MenuInjector.queries,1,"plugin group provider invoked exactly once");equal(io.children.size(),0,"empty plugin group keeps direct plugins row; no submenu allocated");
        ActionBarMenuSubItem row=io.row("OpenExteraPlugins");equal(row.rightIcon,0,"direct fallback row no swipe arrow");require(row.longListener==null,"direct fallback has no special long click");noActions();
        row.click();require(events.contains("present:PluginsActivity"),"direct plugin row still opens plugins management");
    }
    static ItemOptions pluginSubmenu(boolean publicPath){
        setup(SETTINGS,DIV,PLUGINS,DIV,SAVED);pluginRows();ItemOptions io;MainMenuHelper.MenuContext c=ctx();
        if(publicPath){io=new ItemOptions();io.add(800,"Existing",()->{});require(MainMenuHelper.addPluginsMenuItem(io,c),"public plugin submenu returns true");rows(io,"Existing","OpenExteraPlugins");}
        else {io=render(c);rows(io,"Settings",GAP,"OpenExteraPlugins",GAP,"SavedMessages");}
        equal(MenuInjector.queries,1,"plugin list resolved exactly once");equal(io.children.size(),1,"one real swipeback submenu");
        ItemOptions child=io.children.get(0);rows(child,"Back",GAP,"Plugin A","Plugin B");
        ActionBarMenuSubItem parent=io.row("OpenExteraPlugins");equal(parent.rightIcon,R.drawable.msg_arrowright,"plugin root arrow preserved");require(parent.longListener!=null,"plugin root long action preserved");noActions();return io;
    }
    static void pluginClick(boolean publicPath){
        ItemOptions io=pluginSubmenu(publicPath);ItemOptions child=io.children.get(0);io.row("OpenExteraPlugins").click();equal(io.opened,child,"root click opens exact built submenu");require(!io.dismissed,"opening swipeback suppresses automatic dismiss");
        require(!events.contains("present:PluginsActivity"),"tap opens submenu instead of plugin management");child.row("Back").click();require(io.opened==null,"Back action closes submenu");
        io.row("OpenExteraPlugins").click();events.clear();child.row("Plugin B").click();require(io.dismissed,"plugin child selection dismisses parent before action");
        equal(events.subList(0,2),List.of("dismiss:root","plugin:B"),"submenu action order preserved");require(!events.contains("plugin:A"),"only selected plugin action runs");
    }
    static void pluginLong(boolean publicPath){
        ItemOptions io=pluginSubmenu(publicPath);events.clear();require(io.row("OpenExteraPlugins").longClick(),"long-press handled");
        equal(events,List.of("dismiss:root","present:PluginsActivity"),"long-click closes menu then opens plugin management");require(io.opened==null,"long-click does not open swipeback");
    }
    static void archiveAndWallet(boolean customArchive){
        setup(SETTINGS,DIV,ARCH,DIV,WALLET,DIV);MessagesController.getInstance(ACCOUNT).archived=List.of(new TLRPC.Dialog());MessagesController.getInstance(ACCOUNT).config.walletAvailable.value=true;
        // Account 0 deliberately opposite: actual resolver uses originating context account.
        MainMenuHelper.MenuContext c=customArchive?MainMenuHelper.createMenuContext(ACCOUNT,new BaseFragment(new LaunchActivity()),()->events.add("archive:custom")):ctx();ItemOptions io=render(c);
        rows(io,"Settings",GAP,"ArchivedChats",GAP,"WalletTitle");equal(MessagesController.getInstance(ACCOUNT).dialogsQueries,1,"archive presence check once on requested account");equal(MessagesController.getInstance(0).dialogsQueries,0,"no cross-account archive query");equal(MessagesController.getInstance(ACCOUNT).config.walletAvailable.reads,1,"wallet resolved on requested account");noActions();
        io.row("ArchivedChats").click();require(events.contains(customArchive?"archive:custom":"present:DialogsActivity:folder=1"),"archive destination preserved");
        io.row("WalletTitle").click();require(events.contains("present:WalletActivity"),"wallet destination preserved");
    }
    static void providerFailure(){setup(SETTINGS,DIV,ARCH,DIV,WALLET,DIV,SAVED);MessagesController.getInstance(ACCOUNT).archiveFailure=true;MessagesController.getInstance(ACCOUNT).config.walletAvailable.fail=true;rows(render(ctx()),"Settings",GAP,"SavedMessages");noActions();}
    static void ordinaryLong(){
        setup(SETTINGS,DIV,GHOST,DIV,WALLET);ItemOptions io=render(ctx());rows(io,"Settings",GAP,"Ghost");ActionBarMenuSubItem row=io.row("Ghost");noActions();
        require(row.longClick(),"ordinary resolver long click consumed");equal(events,List.of("dismiss:root","present:GhostModeActivity"),"bindLongClick dismisses correct actual row and executes original long callback");
        require(io.row("Settings").longListener==null,"gap/long binding never attaches to preceding row");events.clear();row.click();require(events.contains("ghost-toggle:1"),"ordinary click action retained");
    }
    static void publicInvalidPlugin(){setup();ItemOptions io=new ItemOptions();require(!MainMenuHelper.addPluginsMenuItem(io,MainMenuHelper.createMenuContext(ACCOUNT,null)),"public invalid plugin context returns false");rows(io);equal(MenuInjector.queries,0,"invalid resolve doesn't fetch plugins");noActions();}
    static void nullTarget(boolean missingContext){
        setup(SETTINGS,DIV,ARCH,DIV,BOTS,DIV,PLUGINS,DIV,WALLET);MainMenuHelper.MenuContext c=ctx();ItemOptions io=missingContext?new ItemOptions():null;
        if(io!=null)io.context=null;MainMenuHelper.addConfiguredItemOptions(io,c);require(!MainMenuHelper.addPluginsMenuItem(io,c),"unavailable ItemOptions has no renderable plugin row");
        if(io!=null)rows(io);equal(MenuInjector.queries,0,"null target never fetches plugin rows");equal(MediaDataController.getInstance(ACCOUNT).queries,0,"null target never fetches bots");equal(MessagesController.getInstance(ACCOUNT).dialogsQueries,0,"null target never resolves archive");equal(MessagesController.getInstance(ACCOUNT).config.walletAvailable.reads,0,"null target never resolves wallet");noActions();
    }
    static void existingRows(){setup(DIV,WALLET,DIV,SETTINGS,DIV);ItemOptions io=new ItemOptions();io.add(800,"Existing",()->{});MainMenuHelper.addConfiguredItemOptions(io,ctx());rows(io,"Existing","Settings");noActions();}
    public static void main(String[] args){String s=args[0];switch(s){
        case "trailing-wallet":trailingWallet();break;case "between-unavailable":unavailableBetween();break;case "omitted-tail":omittedTail();break;case "leading-repeated":leadingRepeated();break;case "all-empty":allEmpty();break;case "skips":skipped();break;
        case "bots":botGroup(false);break;case "bots-leading":botGroup(true);break;case "no-fragment":noFragment();break;
        case "plugin-fallback":pluginFallback(false);break;case "plugin-public-fallback":pluginFallback(true);break;case "plugin-click":pluginClick(false);break;case "plugin-public-click":pluginClick(true);break;case "plugin-long":pluginLong(false);break;case "plugin-public-long":pluginLong(true);break;case "plugin-invalid":publicInvalidPlugin();break;
        case "null-target":nullTarget(false);break;case "null-context":nullTarget(true);break;case "archive-custom":archiveAndWallet(true);break;case "archive-default":archiveAndWallet(false);break;case "provider-failure":providerFailure();break;case "ordinary-long":ordinaryLong();break;case "existing":existingRows();break;
        default:if(s.startsWith("bot-unavailable-"))botUnavailable(s.substring(16));else throw new AssertionError(s);
    }}
}
class MainMenuHelper {
    //PRODUCTION_METHODS
    static void presentChannelCreate(BaseFragment fragment){MainMenuOverflowActionsFixture.events.add("channel-create");}
    static void openBrowserHomepage(BaseFragment fragment){MainMenuOverflowActionsFixture.events.add("browser");}
    static void openQrScanner(BaseFragment fragment){MainMenuOverflowActionsFixture.events.add("qr");}
    static CharSequence ghostModeTitle(){return "Ghost";}
    static void toggleGhostMode(BaseFragment fragment,int account){MainMenuOverflowActionsFixture.events.add("ghost-toggle:"+account);}
    static void showRecentChats(BaseFragment fragment,int account){MainMenuOverflowActionsFixture.events.add("recent:"+account);}
    static void killApplication(BaseFragment fragment){throw new AssertionError("never execute real kill action in synthetic fixture");}
    static Runnable createAttachMenuBotClickAction(MenuContext ctx,TLRPC.TL_attachMenuBot bot,LaunchActivity activity){return ()->MainMenuOverflowActionsFixture.events.add("bot-click:"+ctx.currentAccount()+":"+bot.bot_id);}
}
class ItemOptions {
    final String name;final ArrayList<Object> visible=new ArrayList<>();final ArrayList<ItemOptions> children=new ArrayList<>();
    ItemOptions opened;boolean dismissed,dontDismiss;int botRows;Activity context=new Activity();Activity getContext(){return context;}
    ItemOptions(){this("root");}ItemOptions(String name){this.name=name;}
    ItemOptions add(int icon,CharSequence text,Runnable action){if(context==null)return this;visible.add(new ActionBarMenuSubItem(this,icon,text,action,null));return this;}
    ItemOptions addBot(TLRPC.TL_attachMenuBot bot,Runnable click,Runnable longClick){if(context==null)return this;botRows++;ActionBarMenuSubItem row=new ActionBarMenuSubItem(this,0,bot.short_name,click,bot);row.longListener=v->{if(longClick!=null)longClick.run();dismiss();return true;};visible.add(row);return this;}
    ItemOptions addGap(){if(context==null)throw new AssertionError("gap cannot render without context");visible.add(MainMenuOverflowActionsFixture.GAP);return this;}ItemOptions addGapIf(boolean condition){return condition?addGap():this;}
    ActionBarMenuSubItem getLast(){if(visible.isEmpty())return null;Object last=visible.get(visible.size()-1);return last instanceof ActionBarMenuSubItem row?row:null;}
    ItemOptions makeSwipeback(){ItemOptions child=new ItemOptions("child");children.add(child);return child;}
    void openSwipeback(ItemOptions options){dontDismiss=true;opened=options;MainMenuOverflowActionsFixture.events.add("open-swipeback");}
    void closeSwipeback(){dontDismiss=true;opened=null;MainMenuOverflowActionsFixture.events.add("close-swipeback");}
    void dismiss(){if(dontDismiss){dontDismiss=false;return;}dismissed=true;MainMenuOverflowActionsFixture.events.add("dismiss:"+name);}
    List<String> labels(){List<String> labels=new ArrayList<>();for(Object o:visible)labels.add(o instanceof ActionBarMenuSubItem row?row.text.toString():o.toString());return labels;}
    ActionBarMenuSubItem row(String text){for(Object o:visible)if(o instanceof ActionBarMenuSubItem row&&text.contentEquals(row.text))return row;throw new AssertionError("missing visible row "+text);}
}
class ActionBarMenuSubItem {
    interface LongListener {boolean run(Object v);}
    final ItemOptions owner;final int icon;final CharSequence text;final Runnable action;final TLRPC.TL_attachMenuBot bot;int rightIcon;LongListener longListener;
    ActionBarMenuSubItem(ItemOptions owner,int icon,CharSequence text,Runnable action,TLRPC.TL_attachMenuBot bot){this.owner=owner;this.icon=icon;this.text=text;this.action=action;this.bot=bot;}
    void setRightIcon(int icon){rightIcon=icon;}void setOnLongClickListener(LongListener listener){longListener=listener;}
    void click(){if(action!=null)action.run();owner.dismiss();}boolean longClick(){return longListener!=null&&longListener.run(this);}
}
class MainMenuLayout{static List<Integer> layout=List.of();static List<Integer> getLayout(){return layout;}}
class MenuInjector{static List<MainMenuHelper.MenuItemInfo> items=List.of();static int queries;static void reset(){items=List.of();queries=0;}static List<MainMenuHelper.MenuItemInfo> mainMenuItems(int account,BaseFragment fragment){queries++;return items;}}
class Activity{}
class LaunchActivity extends Activity{static LaunchActivity instance;}
class AndroidUtilities{static Activity findActivity(Activity a){return a;}}
class BaseFragment {
    final Activity activity;BaseFragment(Activity activity){this.activity=activity;}Activity getContext(){return activity;}Activity getParentActivity(){return activity;}
    void presentFragment(Object destination){String label="present:"+destination.getClass().getSimpleName();if(destination instanceof DialogsActivity dlg)label+=":folder="+dlg.args.values.get("folderId");MainMenuOverflowActionsFixture.events.add(label);}
}
class Bundle {final Map<String,Object> values=new HashMap<>();void putLong(String k,long v){values.put(k,v);}void putInt(String k,int v){values.put(k,v);}void putBoolean(String k,boolean v){values.put(k,v);}}
class ProfileActivity{ProfileActivity(Bundle b){}}
class DialogsActivity{final Bundle args;DialogsActivity(Bundle b){args=b;}}
class GroupCreateActivity{GroupCreateActivity(Bundle b){}}
class ContactsActivity{ContactsActivity(Bundle b){}}
class CallLogActivity{}
class ChatActivity{ChatActivity(Bundle b){}}
class FeedActivity{static void presentFeed(BaseFragment f){MainMenuOverflowActionsFixture.events.add("feed");}}
class SettingsActivity{}
class PluginsActivity{}
class GhostModeActivity{}
class WalletActivity{}
class MateriallessSettingsActivity{}
class UserConfig{static UserConfig getInstance(int a){return new UserConfig();}long getClientUserId(){return 123;}}
class TLRPC {static class Dialog{}static class TL_attachMenuBot{boolean show_in_side_menu;long bot_id;String short_name;}static class TL_attachMenuBots{List<TL_attachMenuBot> bots;}}
class MessagesController{
    static final MessagesController[] accounts={new MessagesController(),new MessagesController()};static void reset(){for(int i=0;i<accounts.length;i++)accounts[i]=new MessagesController();}static MessagesController getInstance(int a){return accounts[a];}
    static class Flag {boolean value,fail;int reads;boolean get(){reads++;if(fail)throw new IllegalStateException("synthetic wallet check");return value;}}
    static class Config {final Flag walletAvailable=new Flag();}final Config config=new Config();int dialogsQueries;boolean archiveFailure;List<TLRPC.Dialog> archived=List.of();
    List<TLRPC.Dialog> getDialogs(int folder){dialogsQueries++;if(archiveFailure)throw new IllegalStateException("synthetic archive check");if(folder!=1)throw new AssertionError("archive folder ID");return archived;}
}
class MediaDataController{static final MediaDataController[] accounts={new MediaDataController(),new MediaDataController()};static void reset(){for(int i=0;i<accounts.length;i++)accounts[i]=new MediaDataController();}static MediaDataController getInstance(int a){return accounts[a];}int queries;TLRPC.TL_attachMenuBots data;TLRPC.TL_attachMenuBots getAttachMenuBots(){queries++;return data;}}
class BotWebViewSheet{static void deleteBot(int account,long id,Object other){MainMenuOverflowActionsFixture.events.add("bot-delete:"+account+":"+id);}}
class LocaleController{static String getString(int resource){for(java.lang.reflect.Field field:R.string.class.getDeclaredFields()){try{if(field.getInt(null)==resource)return field.getName();}catch(ReflectiveOperationException e){throw new AssertionError(e);}}throw new AssertionError("missing string "+resource);}}
class R{static class string { //STRINGS
}static class drawable { //DRAWABLES
}}
//PRODUCTION_ITEM
