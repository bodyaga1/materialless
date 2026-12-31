"""Offline JVM tests for the ported transport and actual native routing branches."""
import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
PROXY = JAVA / "app/exteraless/proxy"


@pytest.mark.skipif(not shutil.which("javac") or not shutil.which("java"), reason="JDK needed")
def test_ws_proxy_requires_opt_in_and_never_replaces_regular_proxy(tmp_path):
    def source(package, name, body):
        path = tmp_path / Path(*package.split(".")) / (name + ".java")
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(f"package {package};\n" + body)
        return path

    for name in ("FragmentedTlsConnection", "WsProxyTransport", "WsProxyAutoController",
                 "WsProxyConfig", "ProxyDisableCondition"):
        target = tmp_path / "app/exteraless/proxy" / (name + ".java")
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy(PROXY / (name + ".java"), target)
    source("android.content", "SharedPreferences", """
import java.util.*;
public class SharedPreferences {
    private final Map<String,Object> values=new HashMap<>();
    public String getString(String k,String d){return (String)values.getOrDefault(k,d);}
    public int getInt(String k,int d){return (int)values.getOrDefault(k,d);}
    public boolean getBoolean(String k,boolean d){return (boolean)values.getOrDefault(k,d);}
    public Editor edit(){return new Editor();}
    public class Editor {
        public Editor putString(String k,String v){values.put(k,v);return this;}
        public Editor putBoolean(String k,boolean v){values.put(k,v);return this;}
        public void apply(){}
    }
}
""")
    source("android.content", "Context", """
import java.util.*;
import android.net.ConnectivityManager;
public class Context {
    public static final int MODE_PRIVATE=0;
    public static final String CONNECTIVITY_SERVICE="network";
    final Map<String,SharedPreferences> stores=new HashMap<>();
    public SharedPreferences getSharedPreferences(String k,int m){return stores.computeIfAbsent(k,x->new SharedPreferences());}
    public Object getSystemService(String key){return new ConnectivityManager();}
}
""")
    source("android.net", "ConnectivityManager", """
public class ConnectivityManager {
    public static int transport=NetworkCapabilities.TRANSPORT_WIFI;
    public Network getActiveNetwork(){return new Network();}
    public NetworkCapabilities getNetworkCapabilities(Network n){return new NetworkCapabilities();}
}
""")
    source("android.net", "Network", "public class Network {}")
    source("android.net", "NetworkCapabilities", """
public class NetworkCapabilities {
    public static final int TRANSPORT_VPN=1,TRANSPORT_CELLULAR=2,TRANSPORT_WIFI=3;
    public boolean hasTransport(int t){return t==ConnectivityManager.transport;}
}
""")
    source("android.os", "SystemClock", "public class SystemClock {public static long elapsedRealtime(){return 100000L;}}")
    source("android.text", "TextUtils", """
public class TextUtils {
    public static boolean isEmpty(CharSequence c){return c==null||c.length()==0;}
    public static boolean equals(CharSequence a,CharSequence b){return java.util.Objects.equals(a,b);}
}
""")
    source("android.util", "Base64", """
public class Base64 {
    public static final int NO_WRAP=2;
    public static String encodeToString(byte[] b,int flags){return java.util.Base64.getEncoder().encodeToString(b);}
}
""")
    source("app.exteraless", "OpenExteraConfig", """
import app.exteraless.proxy.ProxyDisableCondition;
public class OpenExteraConfig {
    public static int mask;
    public static boolean hasProxyDisableConditions(){return mask!=0;}
    public static boolean isProxyDisabledOn(ProxyDisableCondition c){return (c.flag&mask)!=0;}
}
""")
    source("app.exteraless.plugins", "PluginSinkGate", """
public class PluginSinkGate {
    public static boolean plugin;
    public static boolean refuseFromPlugin(String action, boolean allowTrusted){return plugin;}
}
""")
    source("org.telegram.messenger", "ApplicationLoader", """
public class ApplicationLoader {
    public static android.content.Context applicationContext = new android.content.Context();
    public static boolean online=true;
    public static boolean isNetworkOnline(){return online;}
}
""")
    source("org.telegram.messenger", "AndroidUtilities", """
import java.util.*;
public class AndroidUtilities {
    public static List<Runnable> delayed=new ArrayList<>();
    public static void runOnUIThread(Runnable r){r.run();}
    public static void runOnUIThread(Runnable r,long timeout){delayed.add(r);}
    public static void cancelRunOnUIThread(Runnable r){delayed.remove(r);}
    public static void runNext(){delayed.remove(0).run();}
}
""")
    source("org.telegram.messenger", "FileLog", "public class FileLog {public static void e(String s){}}")
    source("org.telegram.messenger", "UserConfig", """
public class UserConfig {
    public static int selectedAccount=0;
    public static final int MAX_ACCOUNT_COUNT=2;
    public boolean isClientActivated(){return false;}
}
""")
    source("org.telegram.messenger", "AccountInstance", """
public class AccountInstance {
    public static AccountInstance getInstance(int a){return new AccountInstance();}
    public UserConfig getUserConfig(){return new UserConfig();}
    public MessagesController getMessagesController(){return new MessagesController();}
}
""")
    source("org.telegram.messenger", "MessagesController", """
public class MessagesController {public void checkPromoInfo(boolean force){}}
""")
    source("org.telegram.messenger", "NotificationCenter", """
import java.util.*;
public class NotificationCenter {
    public interface NotificationCenterDelegate {void didReceivedNotification(int id,int account,Object...args);}
    public static final int didUpdateConnectionState=1,proxySettingsChanged=2;
    private static final NotificationCenter GLOBAL=new NotificationCenter(),ACCOUNT=new NotificationCenter();
    public static NotificationCenter getInstance(int i){return ACCOUNT;}
    public static NotificationCenter getGlobalInstance(){return GLOBAL;}
    final List<NotificationCenterDelegate> observers=new ArrayList<>();
    public void addObserver(NotificationCenterDelegate d,int event){observers.add(d);}
    public void fire(int event){for(var d:new ArrayList<>(observers))d.didReceivedNotification(event,0);}
}
""")
    source("org.telegram.ui.Components", "ForegroundDetector", """
public class ForegroundDetector {
    public interface Listener {void onBecameForeground();void onBecameBackground();}
    public static ForegroundDetector getInstance(){return null;}
    public boolean isBackground(){return false;}
    public void addListener(Listener l){}
}
""")
    source("org.telegram.utils.proxy", "ProxySettings", """
import android.content.SharedPreferences;
public class ProxySettings {
    public enum Type {SOCKS5,MTPROTO,WEB}
    final Type type;final String address,secret;
    public ProxySettings(Type t,String a,String s){type=t;address=a;secret=s;}
    public static ProxySettings fromSharedPreferences(SharedPreferences p){
        return new ProxySettings(Type.MTPROTO,p.getString("proxy_ip",""),"");
    }
    public boolean isValid(){return !address.isEmpty();}
    public Type getType(){return type;}public String getAddress(){return address;}
    public String getSecret(){return secret;}public int getPort(){return 1080;}
    public String getUser(){return "user";}public String getPassword(){return "pass";}
}
""")
    source("org.telegram.utils.proxy", "WebProxyTransport", """
public class WebProxyTransport {
    public static boolean started;
    public static int start(String server,String secret){started=true;return 12345;}
    public static void stop(){started=false;}
}
""")
    connection = (JAVA / "org/telegram/tgnet/ConnectionsManager.java").read_text()
    methods = "\n".join(java_block(connection, signature) for signature in (
        "public static synchronized void refreshWsProxySettings()",
        "public static synchronized void setProxySettings(boolean enabled, ProxySettings settings)"))
    source("org.telegram.tgnet", "ConnectionsManager", """
import app.exteraless.proxy.*;
import org.telegram.messenger.*;
import org.telegram.utils.proxy.*;
public class ConnectionsManager {
    public static final int ConnectionStateConnecting=1,ConnectionStateConnectingToProxy=2,
        ConnectionStateConnected=3,ConnectionStateUpdating=4;
    public static int state=ConnectionStateConnected,applied;
    public static String address,secret,user,password;
    public static int port;
    public static ConnectionsManager getInstance(int a){return new ConnectionsManager();}
    public int getConnectionState(){return state;}
    static void native_setProxySettings(int a,String ad,int p,String u,String pw,String s){
        applied++; address=ad;port=p;user=u;password=pw;secret=s;
    }
""" + methods + "}")
    source("app.exteraless.proxy", "WsProxyContract", """
import java.net.*;
import java.util.*;
import app.exteraless.OpenExteraConfig;
import app.exteraless.plugins.PluginSinkGate;
import org.telegram.messenger.*;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.utils.proxy.*;
import static app.exteraless.proxy.WsProxyConfig.Mode.*;

public class WsProxyContract {
    public static void main(String[] args) throws Exception {
        WsProxyAutoController.init();
        assert WsProxyConfig.getMode()==OFF;
        assert !WsProxyTransport.shouldUse() && WsProxyTransport.startEndpoint()==null;
        assert !WsProxyConfig.setCustomRelay("ws://example.invalid");
        assert !WsProxyConfig.setCustomRelay("https://a@b.example");
        assert !WsProxyConfig.setCustomRelay("relay.example/abc\\nHeader");
        assert !WsProxyConfig.setMode(CUSTOM);
        assert WsProxyConfig.setCustomRelay("wss://RELAY.example:443/apiws?token=sample");
        assert WsProxyConfig.getCustomRelay().equals("relay.example/apiws?token=sample");
        assert !WsProxyTransport.shouldUse() && !WsProxyTransport.isRunning();
        PluginSinkGate.plugin=true;
        assert !WsProxyConfig.setMode(CUSTOM) && WsProxyConfig.getCustomRelay().isEmpty();
        PluginSinkGate.plugin=false;
        assert WsProxyConfig.setMode(CUSTOM) && WsProxyTransport.isRunning();
        int relayPort=ConnectionsManager.port;
        assert relayPort>0 && ConnectionsManager.address.equals("127.0.0.1");
        assert ConnectionsManager.secret.matches("[a-f0-9]{32}") && ConnectionsManager.user.isEmpty();
        assert !WsProxyConfig.setCustomRelay("");
        // No MTProto init is sent: this socket never contacts the custom relay.
        try(Socket local=new Socket("127.0.0.1",relayPort)){
            local.setSoTimeout(3000);
            assert WsProxyConfig.setMode(OFF);
            assert local.getInputStream().read()==-1;
        }
        assert !WsProxyTransport.isRunning() && ConnectionsManager.address.isEmpty();
        assert WsProxyConfig.setMode(ALWAYS);
        assert WsProxyTransport.isRunning();
        // Existing user network-disable rules also gate the new feature.
        OpenExteraConfig.mask=ProxyDisableCondition.WIFI.flag;
        WsProxyAutoController.onNetworkStateChanged();
        assert !WsProxyTransport.isRunning() && ConnectionsManager.address.isEmpty();
        OpenExteraConfig.mask=0;
        WsProxyAutoController.onNetworkStateChanged();
        assert WsProxyTransport.isRunning();
        var prefs=ApplicationLoader.applicationContext.getSharedPreferences("mainconfig",0);
        prefs.edit().putString("proxy_ip","ordinary.example").putBoolean("proxy_enabled",true).apply();
        for(var type:ProxySettings.Type.values()){
            ConnectionsManager.setProxySettings(true,new ProxySettings(type,"ordinary.example","regular-secret"));
            assert !WsProxyTransport.isRunning();
            assert ConnectionsManager.secret.equals("regular-secret");
            if(type==ProxySettings.Type.WEB){assert ConnectionsManager.port==12345 && WebProxyTransport.started;}
            else{assert ConnectionsManager.address.equals("ordinary.example") && !WebProxyTransport.started;}
            int previous=ConnectionsManager.applied;
            ConnectionsManager.refreshWsProxySettings();
            assert ConnectionsManager.applied==previous;
        }
        prefs.edit().putBoolean("proxy_enabled",false).apply();
        assert WsProxyConfig.setMode(AUTO);
        assert !WsProxyTransport.isRunning();
        ConnectionsManager.state=ConnectionsManager.ConnectionStateConnecting;
        NotificationCenter.getInstance(0).fire(NotificationCenter.didUpdateConnectionState);
        assert !WsProxyTransport.isRunning() && !AndroidUtilities.delayed.isEmpty();
        AndroidUtilities.runNext();
        assert WsProxyAutoController.isAutoEngaged() && WsProxyTransport.isRunning();
        assert WsProxyConfig.setMode(OFF);
        assert !WsProxyTransport.isRunning() && !WsProxyAutoController.isAutoEngaged();
        assert AndroidUtilities.delayed.isEmpty();
    }
}
""")
    files = [str(p) for p in tmp_path.rglob("*.java")]
    subprocess.run(["javac", "-d", str(tmp_path), *files], check=True, timeout=30)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "app.exteraless.proxy.WsProxyContract"],
                   check=True, timeout=30)


def test_ws_proxy_uses_system_tls_and_no_remote_relay_config():
    tls = (PROXY / "FragmentedTlsConnection.java").read_text()
    transport = (PROXY / "WsProxyTransport.java").read_text()
    assert "SSLContext.getDefault().createSSLEngine(sniHost, port)" in tls
    assert 'setEndpointIdentificationAlgorithm("HTTPS")' in tls
    assert "RemoteUtils" not in transport
    assert 'new ServerSocket(0, MAX_CLIENTS, InetAddress.getByName("127.0.0.1"))' in transport
    assert 'lastIoError.getMessage()' not in transport
    assert 'FileLog.e(e)' not in transport


@pytest.mark.skipif(not all(shutil.which(x) for x in ("java", "javac", "keytool")), reason="JDK needed")
def test_tls_transport_rejects_untrusted_or_wrong_hostname(tmp_path):
    """Use only a loopback TLS test server and ephemeral test keys."""
    store = tmp_path / "test.p12"
    subprocess.run(["keytool", "-genkeypair", "-alias", "local", "-keyalg", "RSA", "-keysize", "2048",
                    "-dname", "CN=localhost", "-ext", "SAN=DNS:localhost", "-validity", "1",
                    "-storetype", "PKCS12", "-keystore", str(store), "-storepass", "test-only-pass",
                    "-keypass", "test-only-pass", "-noprompt"], check=True, timeout=30,
                   stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    fixture = tmp_path / "LocalTls.java"
    fixture.write_text("""
import app.exteraless.proxy.FragmentedTlsConnection;
import java.io.*;
import java.net.*;
import java.security.*;
import javax.net.ssl.*;
public class LocalTls {
    static boolean attempt(SSLContext serverContext,String host,boolean expected) throws Exception {
        InetAddress loop = InetAddress.getLoopbackAddress();
        try(SSLServerSocket server=(SSLServerSocket)serverContext.getServerSocketFactory().createServerSocket(0,8,loop)) {
            server.setSoTimeout(3500);
            Thread peer=new Thread(()->{
                try(SSLSocket socket=(SSLSocket)server.accept()){
                    socket.setSoTimeout(3500);
                    socket.startHandshake();
                    socket.getOutputStream().write(42);
                    socket.getOutputStream().flush();
                }catch(IOException ignored){}
            });
            peer.setDaemon(true); peer.start();
            boolean ok=false;
            try(FragmentedTlsConnection client=FragmentedTlsConnection.connect(loop,server.getLocalPort(),host,2000,3000,
                    FragmentedTlsConnection.FragmentStrategy.NONE)){
                client.setSoTimeout(2000);
                byte[] result=new byte[1];
                ok=client.read(result,0,1)==1 && result[0]==42;
            }catch(IOException rejected){
                if(expected)throw rejected;
            }finally{peer.join(4500);}
            return ok;
        }
    }
    public static void main(String[] args) throws Exception {
        char[] pass="test-only-pass".toCharArray();
        KeyStore keys=KeyStore.getInstance("PKCS12");
        try(InputStream input=new FileInputStream(args[0])){keys.load(input,pass);}
        KeyManagerFactory km=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        km.init(keys,pass);
        SSLContext server=SSLContext.getInstance("TLS");server.init(km.getKeyManagers(),null,null);
        // Default system trust must reject the ephemeral self-signed certificate.
        assert !attempt(server,"localhost",false);
        TrustManagerFactory tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tm.init(keys);
        SSLContext trusted=SSLContext.getInstance("TLS");trusted.init(null,tm.getTrustManagers(),null);
        SSLContext.setDefault(trusted); // test VM only
        assert attempt(server,"localhost",true);
        assert !attempt(server,"other.invalid",false);
    }
}
""")
    subprocess.run(["javac", "-d", str(tmp_path), str(PROXY / "FragmentedTlsConnection.java"),
                    str(fixture)], check=True, timeout=30)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "LocalTls", str(store)],
                   check=True, timeout=30)


@pytest.mark.skipif(not shutil.which("java"), reason="JDK needed")
def test_java_ws_preference_gate_matches_only_private_store(tmp_path):
    source = (JAVA / "app/exteraless/plugins/PluginSinkGate.java").read_text()
    methods = "\n".join(java_block(source, name) for name in (
        "private static boolean isWsProxyStoreName(", "private static boolean wsProxyStorePath(",
        "private static String canonicalPath("))
    methods = methods.replace("org.telegram.messenger.ApplicationLoader", "ApplicationLoader")
    assert 'if (wsProxyStore) {' in java_block(source, "private static int hookGrantStore()")
    assert 'if (wsProxyStorePath(one, artifactMutation))' in java_block(source, "private static void checkPath(")
    fixture = tmp_path / "StoreGate.java"
    fixture.write_text("""
import java.io.*;
class StoreGate {
    static class Context {
        File dir;
        File getFilesDir(){return dir;}
    }
    static class ApplicationLoader {static Context applicationContext=new Context();}
    static String pathText(Object target){return target==null?null:target.toString();}
    // METHODS
    public static void main(String[] args) throws Exception {
        File root=new File(args[0]);
        File files=new File(root,"files");files.mkdirs();
        ApplicationLoader.applicationContext.dir=files;
        File prefs=new File(root,"shared_prefs");prefs.mkdirs();
        File store=new File(prefs,"materialless_ws_proxy.xml");
        assert isWsProxyStoreName("materialless_ws_proxy");
        assert isWsProxyStoreName(store);
        assert wsProxyStorePath(store,false);
        assert wsProxyStorePath(new File(prefs,"materialless_ws_proxy.xml.bak"),false);
        assert wsProxyStorePath(prefs,true) && !wsProxyStorePath(prefs,false);
        assert !wsProxyStorePath(new File(prefs,"unrelated.xml"),false);
        assert !wsProxyStorePath(new File(files,"materialless_ws_proxy.xml"),false);
    }
}
""".replace("// METHODS", methods))
    subprocess.run(["java", "-ea", str(fixture), str(tmp_path / "app-data")], check=True, timeout=30)


def test_ws_proxy_ui_only_applies_custom_on_explicit_save():
    ui = (JAVA / "org/telegram/ui/ProxyListActivity.java").read_text()
    edit = java_block(ui, "private void editWsRelay()")
    save = java_block(edit, "Runnable save = () ->")
    validate = java_block(edit, "Runnable validate = () ->")
    assert "setCustomRelay(value)" in save and "setMode(app.exteraless.proxy.WsProxyConfig.Mode.CUSTOM)" in save
    assert "setCustomRelay" not in validate and "setMode" not in validate
    assert edit.count(".setCustomRelay(") == 1 and edit.count(".setMode(") == 1
    assert "IME_FLAG_NO_PERSONALIZED_LEARNING" in edit
