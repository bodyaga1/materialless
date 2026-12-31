"""Strict Elyx-generation HMAC policy; exercise production editor and valid/initial seal."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/app/exteraless/plugins"

@unittest.skipUnless(shutil.which("java"), "JDK required")
class ElyxGenerationSigning(unittest.TestCase):
    def test_strict_generation_never_accepts_or_publishes_unsigned_pointer(self):
        source = (JAVA / "SignedGrantPreferences.java").read_text()
        methods = "\n".join(java_block(source, name) for name in (
            "private void seal(", "private boolean isGrant(", "private static String payload(",
            "private static boolean requiresStrictSignature(", "private String strictString(", "private static boolean isApprovalDigest(",
            "String getStrictGeneration(", "String getStrictAppApproval(",
            "String getStrictReplacementNonce(", "private boolean valid(",
            "private void report(", "private void forgetVerified(", "private boolean keystoreDown(",
            "private Object degraded(", "private Object checked(", "private final class SignedEditor"))
        harness = r"""
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Predicate;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
class SigningFixture { public static void main(String[] args) { new SignedGrantPreferences().run(); } }
class PluginsConstants { static final String KEY_PLUGIN_ELYX_GENERATION_PREFIX="generation_",
    KEY_PLUGIN_APP_APPROVAL_PREFIX="approval_", KEY_PLUGIN_REPLACEMENT_NONCE_PREFIX="nonce_",
    KEY_UNSAFE_MODE="unsafe", KEY_PLUGIN_LEVEL_PREFIX="level_", KEY_PLUGIN_PERMS_PREFIX="perms_"; }
class PluginTrustLevel {static final int GATED=1;}
class PluginPermissions {static final String HOOKS="hooks", NATIVE="native";}
class FileLog {static void e(String s){} static void d(String s){}}
interface Editor {
    Editor putString(String k,String v); Editor putStringSet(String k,Set<String> v);
    Editor putInt(String k,int v); Editor putLong(String k,long v); Editor putFloat(String k,float v);
    Editor putBoolean(String k,boolean v); Editor remove(String k); Editor clear(); boolean commit(); void apply();
}
class Store {
    final Map<String,Object> values=new HashMap<>();
    int allReads,stringReads;
    Map<String,Object> getAll(){allReads++;return new HashMap<>(values);}
    boolean contains(String k){return values.containsKey(k);}
    // Android getString throws ClassCastException for a stored non-string.
    String getString(String k,String d){stringReads++;Object v=values.get(k);return v==null?d:(String)v;}
    Editor edit(){return new Editor(){
      final Map<String,Object> pending=new HashMap<>(); boolean wipe;
      Editor put(String k,Object v){pending.put(k,v);return this;}
      public Editor putString(String k,String v){return put(k,v);} public Editor putStringSet(String k,Set<String> v){return put(k,v);}
      public Editor putInt(String k,int v){return put(k,v);} public Editor putLong(String k,long v){return put(k,v);}
      public Editor putFloat(String k,float v){return put(k,v);} public Editor putBoolean(String k,boolean v){return put(k,v);}
      public Editor remove(String k){return put(k,null);} public Editor clear(){wipe=true;return this;}
      public boolean commit(){if(wipe)values.clear(); pending.forEach((k,v)->{if(v==null)values.remove(k);else values.put(k,v);});return true;}
      public void apply(){commit();}
    };}
}
class SignedGrantPreferences {
    static final String SIG_PREFIX="sig:", KEY_SEALED="sealed";
    // CACHE_LIMIT
    final Store delegate=new Store();
    final Predicate<String> grantKeyFilter=k->k.startsWith("generation_")||k.startsWith("legacy_")||k.startsWith("approval_")||k.startsWith("nonce_")
        ||k.equals("unsafe")||k.startsWith("level_")||k.startsWith("perms_");
    final Map<String,Boolean> verified=new ConcurrentHashMap<>(); final Set<String> reported=ConcurrentHashMap.newKeySet();
    boolean keyAvailable=true, signingAvailable=true;
    int signCalls;
    Object key(){return keyAvailable?this:null;}
    String sign(String k,Object v){signCalls++;return keyAvailable&&signingAvailable?"hmac:"+payload(k,v):null;}
    // METHODS
    Editor edit(){return new SignedEditor(delegate.edit());}
    void run(){
        String g="generation_demo", l="legacy_demo";
        delegate.values.put(g,"unsigned"); delegate.values.put(l,"legacy");
        keyAvailable=false;
        assert !valid(g,"unsigned") && valid(l,"legacy");
        // Public getters, contains and getAll share checked(); strict data never degrades.
        for (String name : List.of(g, "approval_demo", "nonce_demo")) assert checked(name,"record")==null;
        assert "legacy".equals(checked(l,"legacy"));
        assert Boolean.FALSE.equals(checked("unsafe",true));
        assert Integer.valueOf(PluginTrustLevel.GATED).equals(checked("level_demo",2));
        assert "files,network".equals(checked("perms_demo","files,hooks,network,native"));
        try { getStrictGeneration(g); throw new AssertionError("missing key masqueraded as absence"); }
        catch(IllegalStateException expected){ assert expected.getMessage().contains("signing unavailable"); }
        assert !edit().putString(g,"candidate").putString(l,"changed").commit();
        assert delegate.values.get(g).equals("unsigned") && delegate.values.get(l).equals("legacy");
        edit().putString(g,"candidate").apply(); assert delegate.values.get(g).equals("unsigned");
        keyAvailable=true; seal(false);
        assert delegate.values.containsKey(g) && !delegate.values.containsKey(SIG_PREFIX+g) && valid(l,"legacy");
        try { getStrictGeneration(g); throw new AssertionError("unsigned pointer masqueraded as absence"); }
        catch(IllegalStateException expected){ assert expected.getMessage().contains("authorization invalid"); }
        assert edit().remove(g).commit() && getStrictGeneration(g)==null; // explicit removal is true absence
        assert edit().putString(g,"committed").commit() && valid(g,"committed");
        assert getStrictGeneration(g).equals("committed");
        String signature=(String)delegate.values.get(SIG_PREFIX+g);
        signingAvailable=false;
        assert !valid(g,"committed"); // strict lookup does not trust legacy verified cache
        try { getStrictGeneration(g); throw new AssertionError("invalid signature masqueraded as absence"); }
        catch(IllegalStateException expected){ assert expected.getMessage().contains("authorization invalid"); }
        assert !edit().putString(g,"candidate").commit();
        assert delegate.values.get(g).equals("committed") && delegate.values.get(SIG_PREFIX+g).equals(signature);
        signingAvailable=true; keyAvailable=false;
        assert !valid(g,"committed");
        assert edit().remove(g).commit() && !delegate.values.containsKey(g); // revocation/uninstall allowed

        String a="approval_demo", n="nonce_demo", digest="a".repeat(64), nonce="auth-token";
        // Both strict authorities are invalid when signing unavailable even
        // if a raw value exists and the legacy fallback still accepts grants.
        delegate.values.put(a,digest); delegate.values.put(n,nonce);
        assert getStrictAppApproval(a)==null && !valid(n,nonce) && valid(l,"legacy");
        try { getStrictReplacementNonce(n); throw new AssertionError("unsigned nonce authorized"); }
        catch(IllegalStateException expected) {}
        assert !edit().putString(a,digest).commit() && !edit().putString(n,nonce).commit();
        keyAvailable=true; seal(false);
        assert delegate.values.containsKey(a) && !delegate.values.containsKey(SIG_PREFIX+a) && getStrictAppApproval(a)==null;
        assert delegate.values.containsKey(n) && !delegate.values.containsKey(SIG_PREFIX+n);
        try { getStrictReplacementNonce(n); throw new AssertionError("unsigned nonce migration"); }
        catch(IllegalStateException expected) {}
        // Explicit revocation/orphan cleanup allowed even if no key exists.
        keyAvailable=false; assert edit().remove(a).remove(n).commit();
        keyAvailable=true; assert getStrictAppApproval(a)==null && getStrictReplacementNonce(n)==null;
        // Fresh review and fresh authorization sign normally.
        assert edit().putString(a,digest).putString(n,nonce).commit();
        assert digest.equals(getStrictAppApproval(a)) && nonce.equals(getStrictReplacementNonce(n));
        signingAvailable=false;
        assert getStrictAppApproval(a)==null;
        try { getStrictReplacementNonce(n); throw new AssertionError("nonce cached through failed signing"); }
        catch(IllegalStateException expected) {}
        assert !edit().putString(a,"b".repeat(64)).commit() && !edit().putString(n,"new").commit();
        assert delegate.values.get(a).equals(digest) && delegate.values.get(n).equals(nonce);
        signingAvailable=true;
        // Incorrect raw value/signature types fail closed rather than throwing
        // out a normal app metadata scan.
        delegate.values.put(SIG_PREFIX+a, 42);
        assert getStrictAppApproval(a)==null;
        delegate.values.put(a,42); assert getStrictAppApproval(a)==null;
        // Wrong strict value types and signature types must remain invalid,
        // never mistaken for a genuinely absent generation/nonce.
        for (String strictKey : List.of(g,n)) {
            delegate.values.put(strictKey,42);
            try {
                if(strictKey.equals(g))getStrictGeneration(g);else getStrictReplacementNonce(n);
                throw new AssertionError("wrong strict value type treated as absence");
            } catch(IllegalStateException expected) {assert expected.getMessage().contains("authorization invalid");}
            assert edit().putString(strictKey,"committed").commit();
            delegate.values.put(SIG_PREFIX+strictKey,42);
            try {
                if(strictKey.equals(g))getStrictGeneration(g);else getStrictReplacementNonce(n);
                throw new AssertionError("wrong strict signature type accepted");
            } catch(IllegalStateException expected) {assert expected.getMessage().contains("authorization invalid");}
        }
        // Digest validation remains exact, including malformed signed values.
        for (String bad : List.of("a".repeat(63), "A".repeat(64), "a".repeat(63)+"g", "a".repeat(64)+"\n")) {
            assert edit().putString(a,bad).commit();
            assert getStrictAppApproval(a)==null;
        }
        assert edit().putString(g,"committed").putString(a,digest).putString(n,nonce).commit();
        // Quantitative hot-path budget, matching 224 cached policy calls:
        // each approved call needs both strict authentications, no map clones.
        delegate.allReads=delegate.stringReads=signCalls=0;
        for(int i=0;i<224;i++){
            assert "committed".equals(getStrictGeneration(g));
            assert digest.equals(getStrictAppApproval(a));
        }
        System.out.println("strict-approved allReads="+delegate.allReads+" signCalls="+signCalls+" stringReads="+delegate.stringReads);
        assert delegate.allReads==0 && signCalls==448 && delegate.stringReads==896;
        delegate.allReads=delegate.stringReads=signCalls=0;
        for(int i=0;i<224;i++)assert "committed".equals(getStrictGeneration(g));
        System.out.println("strict-normal allReads="+delegate.allReads+" signCalls="+signCalls+" stringReads="+delegate.stringReads);
        assert delegate.allReads==0 && signCalls==224 && delegate.stringReads==448;
        // Successful recent reads must never mask signer failure, raw
        // revocation, tampering or genuine absence on a subsequent request.
        signingAvailable=false;
        assert getStrictAppApproval(a)==null;
        try {getStrictGeneration(g);throw new AssertionError("cached generation survived signing service loss");}
        catch(IllegalStateException expected){}
        try {getStrictReplacementNonce(n);throw new AssertionError("cached nonce survived signing service loss");}
        catch(IllegalStateException expected){}
        signingAvailable=true;keyAvailable=false;
        try {getStrictGeneration(g);throw new AssertionError("generation survived missing key");}
        catch(IllegalStateException expected){}
        try {getStrictReplacementNonce(n);throw new AssertionError("nonce survived missing key");}
        catch(IllegalStateException expected){}
        assert getStrictAppApproval(a)==null;
        keyAvailable=true;
        assert edit().remove(a).remove(g).remove(n).commit();
        assert getStrictAppApproval(a)==null && getStrictGeneration(g)==null && getStrictReplacementNonce(n)==null;
    }
}
"""
        with tempfile.TemporaryDirectory() as tmp:
            path=Path(tmp)/"SigningFixture.java"
            limit = next(line.strip() for line in source.splitlines() if "static final int VERIFIED_LIMIT =" in line)
            path.write_text(harness.replace("// METHODS", methods).replace("// CACHE_LIMIT", limit))
            subprocess.run(["java","-ea",str(path)],check=True)
