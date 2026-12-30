package app.exteraless.plugins;

import java.io.File;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Exercises real file operations and recovery after interruption at journal boundaries. */
public class PluginReplacementJournalTest {
    static final class Disk implements PluginReplacementJournal.Disk {
        boolean refuseSign, failAuthorizationOnce, refuseLinks, refuseMove, refuseMarker;
        File failSync;
        static final String MARKER = "materialless-test-move";
        final java.util.Map<String,String> nonces = new java.util.HashMap<>();
        public void arm(String id,String nonce) throws IOException { if(nonces.putIfAbsent(id,nonce)!=null) throw new IOException("already armed"); }
        public boolean authorized(String id,String nonce) { if(failAuthorizationOnce){failAuthorizationOnce=false;return false;}return nonce.equals(nonces.get(id)); }
        public void disarm(String id,String nonce) throws IOException { if(nonces.containsKey(id) && !authorized(id,nonce)) throw new IOException("nonce changed"); nonces.remove(id); }
        public void clearOrphan(String id) { nonces.remove(id); }
        @Override public String sign(byte[] data) throws IOException {
            if (refuseSign) throw new IOException("key unavailable");
            try {
                Mac m = Mac.getInstance("HmacSHA256");
                m.init(new SecretKeySpec(new byte[32], "HmacSHA256"));
                return HexFormat.of().formatHex(m.doFinal(data));
            } catch (Exception e) { throw new IOException(e); }
        }
        @Override public boolean linkInitial(File staged, File target) throws IOException {
            if (refuseLinks) throw new PluginReplacementJournal.LinkUnavailableException("synthetic EPERM", null);
            try { Files.createLink(target.toPath(), staged.toPath()); return true; }
            catch (java.nio.file.FileAlreadyExistsException collision) { return false; }
        }
        @Override public boolean sameInitialFile(File a, File b) throws IOException {
            return Files.isSameFile(a.toPath(), b.toPath());
        }
        @Override public boolean moveInitial(File staged, File target) throws IOException {
            if (refuseMove) throw new IOException("synthetic ENOSYS");
            // Serial host filesystem fixture; the actual kernel NOREPLACE
            // operation is tested independently in test_plugin_exclusive_move.py.
            try {Files.move(staged.toPath(), target.toPath()); return true;}
            catch (java.nio.file.FileAlreadyExistsException collision) {return false;}
        }
        private String fileIdentity(File file, byte[] marker) throws IOException {
            return Files.readAttributes(file.toPath(), java.nio.file.attribute.BasicFileAttributes.class,
                    java.nio.file.LinkOption.NOFOLLOW_LINKS).fileKey() + ":" + HexFormat.of().formatHex(marker);
        }
        private java.nio.file.attribute.UserDefinedFileAttributeView attrs(File file) {
            return Files.getFileAttributeView(file.toPath(), java.nio.file.attribute.UserDefinedFileAttributeView.class,
                    java.nio.file.LinkOption.NOFOLLOW_LINKS);
        }
        @Override public String sealMoveFile(File file) throws IOException {
            if (refuseMarker) throw new IOException("synthetic marker unsupported");
            byte[] marker = java.util.UUID.randomUUID().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
            attrs(file).write(MARKER, java.nio.ByteBuffer.wrap(marker));
            return fileIdentity(file, marker);
        }
        @Override public boolean matchesMovedFile(File file, String identity) throws IOException {
            if (!attrs(file).list().contains(MARKER)) return false;
            java.nio.ByteBuffer marker = java.nio.ByteBuffer.allocate(attrs(file).size(MARKER));
            attrs(file).read(MARKER, marker);
            return identity.equals(fileIdentity(file, marker.array()));
        }
        @Override public void syncDirectory(File directory) throws IOException {
            if (directory.equals(failSync)) throw new IOException("injected directory sync failure");
            try (FileChannel fc = FileChannel.open(directory.toPath(), StandardOpenOption.READ)) { fc.force(true); }
        }
    }
    static class Fixture {
        final File home = Files.createTempDirectory("plugin-update-test").toFile();
        final File root = new File(home, ".plugin-replacements");
        final File plugins = new File(home, "plugins");
        final File old = new File(plugins, "example.py");
        final File alternate = new File(plugins, "example.plugin");
        final File replacement = new File(plugins, "example.elyx");
        final Disk disk = new Disk();
        final List<String> restores = new ArrayList<>();
        Fixture() throws Exception {
            plugins.mkdir();
            Files.writeString(old.toPath(), "old source");
            Files.writeString(alternate.toPath(), "old alternate");
        }
        PluginReplacementJournal begin() throws Exception {
            return PluginReplacementJournal.begin(root, plugins, "example", List.of("example.py", "example.plugin", "example.elyx"), "old settings and grants", disk);
        }
        void promote(PluginReplacementJournal trial) throws Exception {
            trial.startMutation();
            File stage = new File(plugins, ".plugin-install-test.elyx");
            Files.writeString(stage.toPath(), "new candidate");
            trial.promote(stage, replacement);
            trial.removeOldSourcesExcept(replacement);
        }
        void recover() throws Exception {
            PluginReplacementJournal.recoverAll(root, plugins, disk, state -> restores.add(state.id+":"+state.state));
        }
        void expectOld() throws Exception {
            check(Files.readString(old.toPath()).equals("old source"), "old source lost");
            check(Files.readString(alternate.toPath()).equals("old alternate"), "old alternate lost");
            check(!replacement.exists(), "unapproved replacement remained");
            check(restores.equals(List.of("example:old settings and grants")), "settings not restored exactly once");
        }
        void close() throws IOException {
            try (var paths = Files.walk(home.toPath())) {
                for (var p : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
            }
        }
    }
    static void check(boolean cond, String message) { if (!cond) throw new AssertionError(message); }
    static void expectFailure(Action a) throws Exception { try { a.run(); throw new AssertionError("expected failure"); } catch (IOException expected) {} }
    interface Action { void run() throws Exception; }
    static void rewriteLegacyManifest(File file, Disk disk, int magic) throws Exception {
        byte[] body;
        try (DataInputStream in=new DataInputStream(new FileInputStream(file))) {body=new byte[in.readInt()];in.readFully(body);}
        ByteArrayOutputStream old=new ByteArrayOutputStream();
        try(DataOutputStream out=new DataOutputStream(old)){out.writeInt(magic);out.write(body,6,body.length-6);}
        byte[] bytes=old.toByteArray();
        try(DataOutputStream out=new DataOutputStream(new FileOutputStream(file))){out.writeInt(bytes.length);out.write(bytes);out.writeUTF(disk.sign(bytes));}
    }
    public static void main(String[] args) throws Exception {
        // Crash after durable PREPARED but before any mutation: an independently
        // occupied previously absent canonical alternate must not be deleted,
        // even if the untouched finish attempt failed before renaming active.
        Fixture f = new Fixture();
        try {
            var trial=f.begin();
            Files.writeString(f.replacement.toPath(),"foreign alternate");
            Files.writeString(f.old.toPath(),"external edit while preparing");
            f.disk.failAuthorizationOnce=true;expectFailure(trial::finish);
            f.recover();
            check(Files.readString(f.replacement.toPath()).equals("foreign alternate")&&Files.readString(f.old.toPath()).equals("external edit while preparing")
                    &&f.restores.isEmpty()&&!new File(f.root,"active-example").exists(),"PREPARED cold recovery restored state or removed foreign source");
        } finally {f.close();}
        // A signed PREPARED phase with contradictory mutation evidence or an
        // authenticated but invalid phase value must fail closed, not silently
        // discard a transaction whose state can no longer be proved.
        f=new Fixture();
        try {
            f.begin();File active=new File(f.root,"active-example");
            Files.writeString(new File(active,"reservation-2").toPath(),"unexpected evidence");
            expectFailure(f::recover);check(active.isDirectory()&&f.old.isFile()&&f.restores.isEmpty(),"contradictory prepared manifest discarded");
        } finally {f.close();}
        f=new Fixture();
        try {
            f.begin();File manifest=new File(f.root,"active-example/manifest");byte[] body;
            try(DataInputStream in=new DataInputStream(new FileInputStream(manifest))){body=new byte[in.readInt()];in.readFully(body);}
            body[5]=2;
            try(DataOutputStream out=new DataOutputStream(new FileOutputStream(manifest))){out.writeInt(body.length);out.write(body);out.writeUTF(f.disk.sign(body));}
            expectFailure(f::recover);check(manifest.isFile()&&f.old.isFile()&&f.restores.isEmpty(),"invalid signed phase assumed unmutated");
        } finally {f.close();}
        // A started crash before source promotion still restores prior state.
        f=new Fixture();
        try {var trial=f.begin();trial.startMutation();f.recover();f.expectOld();}finally{f.close();}
        // A newly reserved canonical destination is a journaled mutation: a crash
        // before staged publication recovers the original source and removes the placeholder.
        f = new Fixture();
        try {
            var trial=f.begin();trial.startMutation();check(trial.reserveNewDestination(f.replacement),"canonical reservation failed");
            check(f.replacement.isFile() && f.replacement.length()==0,"reservation was not an empty source");
            f.recover();f.expectOld();
        } finally { f.close(); }
        // A collision after prepare but before reservation is not ours to overwrite.
        f = new Fixture();
        try {
            var trial=f.begin();trial.startMutation();Files.writeString(f.replacement.toPath(),"unrelated canonical collision");
            check(!trial.reserveNewDestination(f.replacement),"reservation clobbered an existing source");
            trial.finish(); // no mutation; discard backup without deleting the collision
            check(Files.readString(f.replacement.toPath()).equals("unrelated canonical collision") && f.old.isFile(),"collision was overwritten or deleted");
        } finally { f.close(); }
        // A STARTED reservation loses the exclusive link. If finish itself fails,
        // cold recovery must neither delete the foreign path nor restore state
        // provisionally over a source it does not own.
        f=new Fixture();
        try {
            var trial=f.begin();trial.startMutation();Files.writeString(f.replacement.toPath(),"foreign reserved collision");
            check(!trial.reserveNewDestination(f.replacement),"foreign reservation accepted");
            f.disk.failAuthorizationOnce=true;expectFailure(trial::finish);
            expectFailure(f::recover);
            check(f.old.isFile()&&f.alternate.isFile()&&Files.readString(f.replacement.toPath()).equals("foreign reserved collision")&&f.restores.isEmpty(),"cold recovery deleted a foreign reservation collision");
            Files.delete(f.replacement.toPath());f.recover();f.expectOld();
        } finally {f.close();}
        // A candidate at a previously absent path retains exact inode evidence,
        // not just bytes. An independently replaced same-byte inode is foreign.
        f=new Fixture();
        try {
            var trial=f.begin();f.promote(trial);
            Files.delete(f.replacement.toPath());Files.writeString(f.replacement.toPath(),"new candidate");
            expectFailure(f::recover);
            check(f.replacement.isFile()&&f.restores.isEmpty()&&!f.old.exists(),"foreign same-byte candidate was removed or partial rollback occurred");
            Files.delete(f.replacement.toPath());f.recover();f.expectOld();
        } finally {f.close();}
        // A PREPARED journal cannot promote, reserve, or publish source; a
        // failed phase signature leaves only its signed PREPARED manifest.
        f=new Fixture();
        try {
            var trial=f.begin();File stage=new File(f.plugins,".stage.py");Files.writeString(stage.toPath(),"candidate");
            expectFailure(()->trial.promote(stage,new File(stage.getParentFile(),"example.elyx")));
            expectFailure(()->trial.reserveNewDestination(new File(stage.getParentFile(),"example.elyx")));
            f.disk.refuseSign=true;expectFailure(trial::startMutation);f.disk.refuseSign=false;
            Files.writeString(f.replacement.toPath(),"foreign after failed start");
            expectFailure(()->trial.rollback(state->{throw new AssertionError("ambiguous live rollback restored state");}));
            f.recover();check(f.restores.isEmpty()&&Files.readString(f.replacement.toPath()).equals("foreign after failed start"),"failed phase signing authorized rollback");
        } finally {f.close();}
        // A failed fsync after atomic STARTED publication is ambiguous in the
        // live process; no mutation methods may proceed and cold recovery
        // treats the valid persisted STARTED manifest conservatively.
        f=new Fixture();
        try {
            var trial=f.begin();f.disk.failSync=new File(f.root,"active-example");
            expectFailure(trial::startMutation);check(!trial.hasStartedMutation(),"start admitted before directory fsync");
            File replacement=f.replacement;expectFailure(()->trial.reserveNewDestination(replacement));
            f.disk.failSync=null;f.recover();f.expectOld();
        } finally {f.close();}
        // Crash after new source publication and deletion of old source variants.
        f = new Fixture();
        try { var trial=f.begin(); f.promote(trial); f.recover(); f.expectOld(); } finally { f.close(); }
        // Preference restoration fails AFTER source rollback renames. A second process can resume.
        f = new Fixture();
        try {
            var trial=f.begin(); f.promote(trial);
            expectFailure(() -> trial.rollback(state -> { throw new IOException("storage fail"); }));
            check(f.old.isFile(), "source not restored before preference retry");
            f.recover(); f.expectOld();
        } finally { f.close(); }
        // A completed transaction is never rolled back, including a failure to sync the done-marker directory.
        f = new Fixture();
        try {
            var trial=f.begin(); f.promote(trial);
            f.disk.failSync=f.root;
            expectFailure(trial::finish);
            f.disk.failSync=null;
            f.recover();
            check(Files.readString(f.replacement.toPath()).equals("new candidate") && f.restores.isEmpty(), "committed source wrongly rolled back");
        } finally { f.close(); }
        // A prepare entry must be fsynced before arming a durable nonce; a crash
        // at this boundary cannot strand a live nonce with no recoverable directory.
        f = new Fixture();
        try {
            f.disk.failSync=f.root;
            expectFailure(f::begin);
            check(f.disk.nonces.isEmpty(), "nonce armed before prepare entry was durable");
            check(f.old.isFile() && f.alternate.isFile(), "pre-arm failure changed source");
            f.disk.failSync=null;
            var trial=f.begin();trial.startMutation();f.recover();f.expectOld();
        } finally { f.close(); }
        // Startup deletes transient abandoned source snapshots without parsing them.
        f = new Fixture();
        try {
            File snapshots = new File(f.root, "snapshots");
            check(snapshots.mkdirs(), "snapshot fixture directory");
            Files.writeString(new File(snapshots,"leftover.py").toPath(),"untrusted bytes");
            f.recover();
            check(!snapshots.exists() && f.restores.isEmpty(), "abandoned parser snapshot not cleaned");
        } finally { f.close(); }
        // An unavailable signing key or unauthenticated journal never authorizes restored grants.
        f = new Fixture();
        try {
            f.disk.refuseSign=true;
            expectFailure(f::begin);
            check(f.old.isFile() && f.alternate.isFile() && !f.replacement.exists(), "failed prepare modified files");
        } finally { f.close(); }
        f = new Fixture();
        try {
            var trial=f.begin(); f.promote(trial);
            File manifest=new File(f.root,"active-example/manifest");
            byte[] data=Files.readAllBytes(manifest.toPath()); data[7]^=1; Files.write(manifest.toPath(),data);
            expectFailure(f::recover);
            check(f.replacement.isFile() && f.restores.isEmpty() && manifest.exists(), "unauthenticated rollback consumed journal");
        } finally { f.close(); }
        // A replay of an old, still correctly signed journal after a committed transaction is refused.
        f = new Fixture();
        try {
            var trial=f.begin();
            File active=new File(f.root,"active-example");
            File copy=new File(f.home,"saved-journal"); copy.mkdir();
            for (File file : active.listFiles()) Files.copy(file.toPath(),new File(copy,file.getName()).toPath());
            f.promote(trial); trial.finish();
            check(copy.renameTo(active),"could not stage replay fixture");
            expectFailure(f::recover);
            check(f.replacement.isFile() && f.restores.isEmpty(),"signed but obsolete journal restored after disarm");
        } finally { f.close(); }
        // A first install has no previous source. Recovery must delete only its
        // authenticated candidate and restore prior state, including stale/orphan
        // per-ID settings/refs that existed before this attempted installation.
        for (boolean published : new boolean[]{false,true}) {
            f = new Fixture();
            try {
                File target = new File(f.plugins,"fresh.py");
                File stage = new File(f.plugins,".fresh-stage.py");
                Files.writeString(stage.toPath(),"exact first-install candidate");
                byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(stage.toPath()));
                var initial=PluginReplacementJournal.beginInitial(f.root,f.plugins,"fresh","fresh.py","prior settings/grants/pip refs",f.disk,digest);initial.startMutation();
                if(published) check(initial.publishInitial(stage,target),"initial publication refused");
                f.recover();
                check(!target.exists() && f.old.isFile() && f.alternate.isFile()
                        && f.restores.equals(List.of("fresh:prior settings/grants/pip refs")),"initial crash did not restore absence/prior state");
            } finally {f.close();}
        }
        // A mutated private stage cannot become the first installed source.
        f=new Fixture();
        try {
            File target=new File(f.plugins,"fresh.py"),stage=new File(f.plugins,".fresh-stage.py");
            Files.writeString(stage.toPath(),"reviewed candidate");
            byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(stage.toPath()));
            var initial=PluginReplacementJournal.beginInitial(f.root,f.plugins,"fresh","fresh.py","prior",f.disk,digest);initial.startMutation();
            Files.writeString(stage.toPath(),"changed candidate");
            expectFailure(()->initial.publishInitial(stage,target));
            f.recover();check(!target.exists()&&f.restores.equals(List.of("fresh:prior")),"changed initial stage was published");
        } finally {f.close();}
        // Exclusive link failure must not overwrite an independently occupied
        // destination. A live observed collision can restore just prior state.
        f=new Fixture();
        try {
            File target=new File(f.plugins,"fresh.py"), stage=new File(f.plugins,".fresh-stage.py");
            Files.writeString(stage.toPath(),"candidate");
            byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(stage.toPath()));
            var initial=PluginReplacementJournal.beginInitial(f.root,f.plugins,"fresh","fresh.py","prior",f.disk,digest);initial.startMutation();
            Files.writeString(target.toPath(),"unrelated collision");
            check(!initial.publishInitial(stage,target),"initial publication clobbered an occupied path");
            List<String> restores = f.restores;
            initial.abortInitialCollision(state -> restores.add(state.id+":"+state.state));
            check(Files.readString(target.toPath()).equals("unrelated collision")&&f.restores.equals(List.of("fresh:prior")),"collision abort lost unrelated source or prior state");
            final Fixture occupied = f;
            expectFailure(()->PluginReplacementJournal.beginInitial(occupied.root,occupied.plugins,"fresh","fresh.py","prior",occupied.disk,digest));
        } finally {f.close();}
        // A failed state-only abort on a known collision must retry state-only
        // even when the independent file happens to contain identical bytes.
        f=new Fixture();
        try {
            File target=new File(f.plugins,"fresh.py"),stage=new File(f.plugins,".fresh-stage.py");
            Files.writeString(stage.toPath(),"identical external bytes");
            byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(stage.toPath()));
            var initial=PluginReplacementJournal.beginInitial(f.root,f.plugins,"fresh","fresh.py","prior",f.disk,digest);initial.startMutation();
            Files.writeString(target.toPath(),"identical external bytes");
            check(!initial.publishInitial(stage,target),"expected identical-byte collision");
            expectFailure(()->initial.abortInitialCollision(state->{throw new IOException("restore interrupted");}));
            List<String> restores=f.restores;
            initial.rollback(state->restores.add(state.id+":"+state.state));
            check(Files.readString(target.toPath()).equals("identical external bytes")&&restores.equals(List.of("fresh:prior")),"generic live rollback deleted same-byte collision");
        } finally {f.close();}
        // Process death discards the live collision flag; retained private inode
        // evidence still prevents deleting the unrelated same-byte source.
        f=new Fixture();
        try {
            File target=new File(f.plugins,"fresh.py"),stage=new File(f.plugins,".fresh-stage.py");
            Files.writeString(stage.toPath(),"identical external bytes");
            byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(stage.toPath()));
            var initial=PluginReplacementJournal.beginInitial(f.root,f.plugins,"fresh","fresh.py","prior",f.disk,digest);initial.startMutation();
            Files.writeString(target.toPath(),"identical external bytes");
            check(!initial.publishInitial(stage,target),"expected collision before recovery");
            expectFailure(f::recover);
            check(target.isFile()&&f.restores.isEmpty()&&Files.readString(target.toPath()).equals("identical external bytes"),"startup deleted unrelated same-byte source");
        } finally {f.close();}
        // A done marker may be durable despite a later sync/disarm error. A live
        // generic rollback MUST NOT delete/restore anything in that phase.
        f=new Fixture();
        try {
            File target=new File(f.plugins,"fresh.py"),stage=new File(f.plugins,".fresh-stage.py");
            Files.writeString(stage.toPath(),"committed candidate");
            byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(stage.toPath()));
            var initial=PluginReplacementJournal.beginInitial(f.root,f.plugins,"fresh","fresh.py","prior",f.disk,digest);initial.startMutation();
            check(initial.publishInitial(stage,target),"initial publication failed");
            f.disk.failSync=f.root;expectFailure(initial::finish);
            boolean[] restored={false};
            expectFailure(()->initial.rollback(state->restored[0]=true));
            check(!restored[0]&&Files.readString(target.toPath()).equals("committed candidate"),"rollback after done marker mutated committed source/state");
            f.disk.failSync=null;f.recover();
            check(f.restores.isEmpty()&&Files.readString(target.toPath()).equals("committed candidate"),"startup changed done transaction");
        } finally {f.close();}
        // After a process death, unknown bytes at the absent initial path are
        // never authorized for deletion, even though recovery must fail closed.
        f=new Fixture();
        try {
            File target=new File(f.plugins,"fresh.py"),stage=new File(f.plugins,".fresh-stage.py");
            Files.writeString(stage.toPath(),"candidate");
            byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(stage.toPath()));
            var initial=PluginReplacementJournal.beginInitial(f.root,f.plugins,"fresh","fresh.py","prior",f.disk,digest);initial.startMutation();
            Files.writeString(target.toPath(),"unexpected independently written source");
            expectFailure(f::recover);
            check(Files.readString(target.toPath()).equals("unexpected independently written source")&&f.restores.isEmpty(),"recovery removed unknown initial destination");
        } finally {f.close();}
        // Once the first install has been fully committed, cold recovery must
        // retain the new exact source, not mistake it for an interrupted trial.
        f=new Fixture();
        try {
            File target=new File(f.plugins,"fresh.py"),stage=new File(f.plugins,".fresh-stage.py");
            Files.writeString(stage.toPath(),"committed candidate");
            byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(stage.toPath()));
            var initial=PluginReplacementJournal.beginInitial(f.root,f.plugins,"fresh","fresh.py","prior",f.disk,digest);initial.startMutation();
            check(initial.publishInitial(stage,target),"initial publication failed");initial.finish();f.recover();
            check(Files.readString(target.toPath()).equals("committed candidate")&&f.restores.isEmpty(),"committed initial source rolled back");
        } finally {f.close();}
        // PREPARED first installation has no source or state mutation;
        // recovery discards it even if a foreign target has appeared.
        f=new Fixture();
        try {
            File target=new File(f.plugins,"fresh.py"), stage=new File(f.plugins,".fresh-stage.py");
            Files.writeString(stage.toPath(),"candidate");byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(stage.toPath()));
            var initial=PluginReplacementJournal.beginInitial(f.root,f.plugins,"fresh","fresh.py","prior",f.disk,digest);
            expectFailure(()->initial.publishInitial(stage,target));
            Files.writeString(target.toPath(),"foreign initial owner");f.recover();
            check(Files.readString(target.toPath()).equals("foreign initial owner")&&f.restores.isEmpty()&&!new File(f.root,"active-fresh").exists(),"prepared initial recovery mutated source/state");
        } finally {f.close();}
        // Real historical manifest layout compatibility: no signed phase in
        // MLP1/MLP2 means rollback is conservative, not discard as PREPARED.
        f=new Fixture();
        try {
            var trial=f.begin();f.promote(trial);rewriteLegacyManifest(new File(f.root,"active-example/manifest"),f.disk,0x4d4c5031);
            f.recover();f.expectOld();
        } finally {f.close();}
        f=new Fixture();
        try {
            File target=new File(f.plugins,"fresh.py"),stage=new File(f.plugins,".fresh-stage.py");Files.writeString(stage.toPath(),"candidate");
            byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(stage.toPath()));
            var initial=PluginReplacementJournal.beginInitial(f.root,f.plugins,"fresh","fresh.py","prior",f.disk,digest);initial.startMutation();check(initial.publishInitial(stage,target),"initial publication failed");
            rewriteLegacyManifest(new File(f.root,"active-fresh/manifest"),f.disk,0x4d4c5032);
            f.recover();check(!target.exists()&&f.restores.equals(List.of("fresh:prior")),"MLP2 recovery treated as unmutated");
        } finally {f.close();}
        // An Android volume denying hard links still supports atomic installs
        // and rollback via sealed move identity. Reinstall after successful
        // uninstallation must get a fresh nonce and identity.
        f=new Fixture();
        try {
            f.disk.refuseLinks=true;
            File target=new File(f.plugins,"fresh.elyx");
            for (int attempt=0;attempt<2;attempt++) {
                File stage=new File(f.plugins,".fresh-stage.elyx");
                Files.writeString(stage.toPath(),"harmless archive candidate");
                byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(stage.toPath()));
                var initial=PluginReplacementJournal.beginInitial(f.root,f.plugins,"fresh","fresh.elyx","prior",f.disk,digest);
                initial.startMutation();
                check(initial.publishInitial(stage,target)&&!stage.exists(),"hardlink-free absent install failed");
                if(attempt==0) {
                    // Simulate process death at publication; proof, not volatile state,
                    // authorizes deleting our candidate and restoring prior state.
                    f.recover();
                    check(!target.exists()&&f.restores.equals(List.of("fresh:prior")),"move-only cold rollback failed");
                } else {
                    initial.finish();f.recover();
                    check(Files.readString(target.toPath()).equals("harmless archive candidate"),"committed move-only install lost");
                }
            }
        }finally{f.close();}
        // Move-only replacements with a previously absent canonical path,
        // including a signed reservation, must recover the old exact source.
        for(boolean promoted:new boolean[]{false,true}) {
            f=new Fixture();
            try {
                f.disk.refuseLinks=true;var trial=f.begin();trial.startMutation();
                check(trial.reserveNewDestination(f.replacement),"move-only reservation failed");
                if(promoted) {
                    File staged=new File(f.plugins,".stage.elyx");Files.writeString(staged.toPath(),"new candidate");
                    trial.promote(staged,f.replacement);trial.removeOldSourcesExcept(f.replacement);
                }
                f.recover();f.expectOld();
            }finally{f.close();}
        }
        // Equal content does not make an independent occupant ours.
        f=new Fixture();
        try {
            f.disk.refuseLinks=true;
            File target=new File(f.plugins,"fresh.py"),stage=new File(f.plugins,".stage.py");
            Files.writeString(stage.toPath(),"same bytes");
            byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(stage.toPath()));
            var initial=PluginReplacementJournal.beginInitial(f.root,f.plugins,"fresh","fresh.py","prior",f.disk,digest);
            initial.startMutation();
            Files.writeString(target.toPath(),"same bytes");
            check(!initial.publishInitial(stage,target),"move-only publish clobbered an occupied path");
            expectFailure(f::recover);
            check(Files.readString(target.toPath()).equals("same bytes")&&f.restores.isEmpty(),"cold collision lost unrelated source");
            List<String> restores=f.restores;initial.abortInitialCollision(state->restores.add(state.id+":"+state.state));
            check(target.isFile(),"live collision removed unrelated source");
        }finally{f.close();}
        // Once the move completed, an unrelated replacement at the same path
        // is not owned even though bytes match (and even if inode reuse occurs).
        f=new Fixture();
        try {
            f.disk.refuseLinks=true;
            File target=new File(f.plugins,"fresh.py"),stage=new File(f.plugins,".stage.py");
            Files.writeString(stage.toPath(),"same bytes");
            byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(stage.toPath()));
            var initial=PluginReplacementJournal.beginInitial(f.root,f.plugins,"fresh","fresh.py","prior",f.disk,digest);
            initial.startMutation();check(initial.publishInitial(stage,target),"move-only fixture");
            Files.delete(target.toPath());Files.writeString(target.toPath(),"same bytes");
            expectFailure(f::recover);
            check(Files.readString(target.toPath()).equals("same bytes")&&f.restores.isEmpty(),"move proof claimed new same-byte source");
        }finally{f.close();}
        // Tampered move proof/marker and unavailable fallback fail closed.
        for(boolean proofTamper:new boolean[]{false,true}) {
            f=new Fixture();
            try {
                f.disk.refuseLinks=true;
                File target=new File(f.plugins,"fresh.py"),stage=new File(f.plugins,".stage.py");
                Files.writeString(stage.toPath(),"candidate");
                byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(stage.toPath()));
                var initial=PluginReplacementJournal.beginInitial(f.root,f.plugins,"fresh","fresh.py","prior",f.disk,digest);
                initial.startMutation();check(initial.publishInitial(stage,target),"move-only fixture");
                if(proofTamper) {
                    File proof=new File(f.root,"active-fresh/initial-candidate.move");
                    byte[] data=Files.readAllBytes(proof.toPath());data[data.length-1]^=1;Files.write(proof.toPath(),data);
                } else f.disk.attrs(target).delete(Disk.MARKER);
                expectFailure(f::recover);
                check(target.exists()&&f.restores.isEmpty(),"invalid move evidence claimed source");
            }finally{f.close();}
        }
        for(boolean refusedMarker:new boolean[]{false,true}) {
            f=new Fixture();
            try {
                f.disk.refuseLinks=true;f.disk.refuseMarker=refusedMarker;f.disk.refuseMove=!refusedMarker;
                File target=new File(f.plugins,"fresh.py"),stage=new File(f.plugins,".stage.py");
                Files.writeString(stage.toPath(),"candidate");
                byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(stage.toPath()));
                var initial=PluginReplacementJournal.beginInitial(f.root,f.plugins,"fresh","fresh.py","prior",f.disk,digest);
                initial.startMutation();
                try {initial.publishInitial(stage,target);throw new AssertionError("unsupported move succeeded");}
                catch(IOException expected) {check(expected.getMessage().contains("EPERM")&&expected.getMessage().contains(refusedMarker?"marker unsupported":"ENOSYS"),"underlying errno lost");}
                f.recover();check(!target.exists()&&f.restores.equals(List.of("fresh:prior")),"unavailable move mutated source");
            }finally{f.close();}
        }
        System.out.println("real replacement journal recovery tests passed");
    }
}
