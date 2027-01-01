import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.function.BooleanSupplier;
import app.exteraless.backup.EtgBackup;
import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.config.ConfigItem;
import xyz.nextalone.nagram.NaConfig;

/** Real mapping table, Gson, ETG reader, local restore gate and preview dialog adapter.
 * Only Android views/provider transport and preference setters are synthetic. */
public class EtgRemapUiFixture extends LocalRestoreWorkerFixture {
    static final BaseFragment fragment = new BaseFragment(source);
    static final String INNER="doubleTapAction", OUTER="doubleTapActionOutOwner";
    static final ConfigItem inner=NaConfig.INSTANCE.getDoubleTapAction(), outer=NaConfig.INSTANCE.getDoubleTapActionOut();
    static String document(String fields){return "{\"exteraconfig\":{"+fields+"}}";}
    static String key(String name,int value){return "\""+name+"\":"+value;}
    static String unsupported(String name,int index){return document(key(name,index));}
    static void initialize(){
        ConfigItem.markOwner();
        inner.setConfigInt(5);outer.setConfigInt(6);NekoConfig.tabsTitleType.setConfigInt(1);
        ConfigItem.resetWrites();
    }
    static void noWrites(String stage){
        require(ConfigItem.totalWrites()==0 && inner.Int()==5 && outer.Int()==6 && NekoConfig.tabsTitleType.Int()==1,
                stage+": no config mutations");LocalRestoreWorkerFixture.noWrites(stage);
    }
    static void selectUri(String payload){
        SettingsBackupPickerOrigin<BaseFragment> ticket=new SettingsBackupPickerOrigin<>(fragment);
        BooleanSupplier current=()->ticket.currentFragment()!=null;
        EtgBackupUi.confirmImportAsync(ticket,new Uri("synthetic.extera",payload),current);drain();
        require(FakeWorker.pending.size()==1,"actual URI ETG validation was queued");
    }
    static void read(){
        require(FakeWorker.pending.size()==1,"one pure worker job");
        FakeWorker.runFirst();noWrites("worker before main receipt");drain();
    }
    static void emptyOutcome(){
        require(AlertUtil.confirm==null && AlertUtil.confirmShows==0,"unsupported-only ETG must not display confirmation");
        require(BulletinFactory.errors==1 && BulletinFactory.success==0,
                "unsupported-only preview reports existing empty/no-known-keys result, never success");
        require(("str-"+R.string.OEGeneralImportEtgEmpty).equals(BulletinFactory.lastError),"no supported settings uses exact empty-result message");
        noWrites("unsupported-only preview");checkNoRestart();
    }
    static void consent(int known){
        require(AlertUtil.confirm!=null&&("fmt-"+R.string.OEGeneralImportEtgConfirm+":["+known+"]").equals(AlertUtil.confirmText),
                "confirmation count must equal representable settings only: expected "+known+", got "+AlertUtil.confirmText);
        noWrites("before explicit consent");Runnable yes=AlertUtil.confirm;AlertUtil.confirm=null;yes.run();drain();
        require(BulletinFactory.success==1&&("fmt-"+R.string.OEGeneralImportEtgDone+":["+known+"]").equals(BulletinFactory.lastSuccess),
                "actual applied count must equal represented settings only: "+BulletinFactory.lastSuccess);
        require(lastMessage(R.string.RestartAppToTakeEffect),"successful represented settings keep restart offer");
    }
    static void assertMixed(String unsupportedKey){
        boolean innerUnsupported=INNER.equals(unsupportedKey);
        require(ConfigItem.totalWrites()==2,"exactly two representable writes; unsupported remap untouched");
        require(inner.getWrites()==(innerUnsupported?0:1)&&outer.getWrites()==(innerUnsupported?1:0),"unsupported mapping never writes, supported opposite mapping writes once");
        require(inner.Int()==(innerUnsupported?5:3)&&outer.Int()==(innerUnsupported?3:6),"both mappings preserve actual representable mapped values");
        require(NekoConfig.tabsTitleType.getWrites()==1&&NekoConfig.tabsTitleType.Int()==0,"normal remap writes expected local value");
    }
    static String mixed(String unsupportedKey,int index){
        String supported=INNER.equals(unsupportedKey)?key(OUTER,9):key(INNER,8);
        return document(key(unsupportedKey,index)+","+supported+","+key("tabIcons",1));
    }
    static void asyncUnsupported(String key,int index){
        initialize();selectUri(unsupported(key,index));require(ContentResolver.opens==0,"provider not opened on main");read();
        require(ContentResolver.opens==1&&ContentResolver.closes==1,"worker reads original URI and closes source exactly once");emptyOutcome();
        // A no-compatible preview must release the gate, so a supported retry can apply normally.
        selectUri(document(key("tabIcons",1)));read();consent(1);require(ConfigItem.totalWrites()==1&&NekoConfig.tabsTitleType.Int()==0,"fresh supported retry writes only its setting");
    }
    static void asyncMixed(String key,int index){
        initialize();selectUri(mixed(key,index));read();consent(2);assertMixed(key);
    }
    static void legacy(String name,int index,boolean mixed,File dir,boolean async) throws Exception {
        initialize();File f=new File(dir,"synthetic.extera");
        Files.writeString(f.toPath(),mixed?mixed(name,index):unsupported(name,index),StandardCharsets.UTF_8);
        try{
            if(async){EtgBackupUi.confirmImportAsync(fragment,f);drain();read();}
            else {
                boolean claimed=EtgBackupUi.confirmImport(fragment,f);drain();
                require(claimed,"legacy File route accepted asynchronous inspection, not proof of support");
                read();
            }
            if(mixed){consent(2);assertMixed(name);}else emptyOutcome();
        }finally{Files.deleteIfExists(f.toPath());}
    }
    static void decoded(String name, int index, boolean mixed) {
        initialize();
        com.google.gson.JsonObject document = com.google.gson.JsonParser.parseString(
                mixed ? mixed(name, index) : unsupported(name, index)).getAsJsonObject();
        boolean accepted = EtgBackupUi.confirmImport(fragment, document);
        require(accepted == mixed, "predecoded preview rejects documents without settings before consent");
        document.remove("exteraconfig");
        drain();
        if (mixed) { read(); consent(2); assertMixed(name); }
        else { require(FakeWorker.pending.isEmpty(),"unsupported decoded input scheduled an apply"); emptyOutcome(); }
    }
    static void bothUnsupported(){
        initialize();selectUri(document(key(INNER,3)+","+key(OUTER,4)));read();emptyOutcome();
    }
    static void sameValue(){
        initialize();selectUri(document(key(INNER,5)));read();consent(1);
        require(inner.getWrites()==1&&inner.Int()==5&&ConfigItem.totalWrites()==1,"supported same-value mapping remains a legitimate setting receipt");
    }
    public static void main(String[] args) throws Exception {
        String[] parts=args[0].split("-");String kind=parts[0];
        if(kind.equals("both")){bothUnsupported();return;}if(kind.equals("same")){sameValue();return;}
        String name=parts[1].equals("inner")?INNER:OUTER;int index=Integer.parseInt(parts[2]);
        switch(kind){
            case "unsupported":asyncUnsupported(name,index);break;
            case "mixed":asyncMixed(name,index);break;
            case "legacy":legacy(name,index,false,new File(args[1]),false);break;
            case "legacymixed":legacy(name,index,true,new File(args[1]),false);break;
            case "json":decoded(name,index,false);break;
            case "jsonmixed":decoded(name,index,true);break;
            case "file":legacy(name,index,false,new File(args[1]),true);break;
            case "filemixed":legacy(name,index,true,new File(args[1]),true);break;
            default:throw new AssertionError(kind);
        }
    }
}
