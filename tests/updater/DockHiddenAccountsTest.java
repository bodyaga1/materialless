import java.util.*;

public class DockHiddenAccountsTest {
    static class Host {int getCurrentAccount(){return 0;}}
    static class Entry {String id,icon;CharSequence label;boolean selected;int account;Runnable action;}
    static class TLRPC {static class User {}}
    static class UserConfig {
        static int MAX_ACCOUNT_COUNT=3;
        long loginTime;int account;
        static UserConfig getInstance(int account){UserConfig config=new UserConfig();config.account=account;config.loginTime=account;return config;}
        boolean isClientActivated(){return true;}
        TLRPC.User getCurrentUser(){return new TLRPC.User();}
    }
    static class UserObject {static String getUserName(TLRPC.User user){return "Account";}}
    static class FloatingDockConfig {static String tr(String ru,String en){return en;}}
    static class LaunchActivity {static final LaunchActivity instance=new LaunchActivity();int switched=-1;void switchToAccount(int account,boolean animated){switched=account;}}
    final Host host=new Host();
    boolean attached=true;
    void dismissPopup(){}
    // PRODUCTION_ACCOUNTS
    public static void main(String[] args){
        DockHiddenAccountsTest dock=new DockHiddenAccountsTest();
        List<Entry> entries=dock.accountEntries();
        List<String> ids=new ArrayList<>();for(Entry entry:entries)ids.add(entry.id);
        if(!ids.equals(Arrays.asList("account_0","account_2")))throw new AssertionError("Dock exposed a hidden account: "+ids);
        if (entries.get(0).account != 0 || entries.get(1).account != 2 || !entries.get(0).selected || entries.get(1).selected) {
            throw new AssertionError("Account row lost its source index or selection");
        }
        tw.nekomimi.nekogram.helpers.PasscodeHelper.hiddenAccount=2;
        entries.get(1).action.run();
        if(LaunchActivity.instance.switched!=-1)throw new AssertionError("An old menu switched to a newly hidden account");
        tw.nekomimi.nekogram.helpers.PasscodeHelper.hiddenAccount=-1;
        entries.get(1).action.run();
        if(LaunchActivity.instance.switched!=2)throw new AssertionError("Visible account selection stopped working");
        System.out.println("Dock hidden account visibility: all checks passed");
    }
}
