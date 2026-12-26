"""Actual Java reference restoration even when prior plugin never reloads."""
from pathlib import Path
import shutil, subprocess, tempfile, unittest
from java_source import java_block
ROOT=Path(__file__).resolve().parents[1]
JAVA=ROOT/"TMessagesProj/src/main/java/app/exteraless/plugins"
@unittest.skipUnless(shutil.which("java"),"JDK required")
class ElyxReferenceRestore(unittest.TestCase):
    def test_disabled_old_alias_restored_from_authenticated_pointer(self):
        src=(JAVA/"PluginReplacementState.java").read_text()
        methods="\n".join(java_block(src,k) for k in ("private static void removeReferenceTree(","private static File verifiedElyxReferenceTarget(","static void restoreElyxReference(",
            "private static boolean validArtifactId(", "private static boolean hasActiveArtifactJournal(",
            "static void cleanupElyxGenerations("))
        policy=(JAVA/"PluginVersionRequirements.java").read_text()
        fingerprint=java_block(policy,"static String fingerprint(")
        harness=r"""
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.security.*;
class ReferenceFixture { public static void main(String[] args) throws Exception { new ReferenceFixture().run(); }
    static class PluginsConstants {static final String PLUGIN_EXT_ELYX=".elyx",PLUGIN_EXT_EAF=".eaf";}
    static class PluginVersionRequirements { // FINGERPRINT
    }
    static void requireHost() {}
    static class Disk { void syncDirectory(File directory) {} }
    static final Disk DISK=new Disk();
    // METHODS
    void run() throws Exception {
        Path plugins=Files.createTempDirectory("elyx-reference");
        String id="demo";
        Path archive=plugins.resolve("demo.elyx"); Files.writeString(archive,"old archive");
        String digest=PluginVersionRequirements.fingerprint(archive.toFile());
        String generation=digest+"-"+"a".repeat(32);
        Path base=plugins.resolve(".elyx_extracted/demo"); Files.createDirectories(base);
        Path old=base.resolve(generation), failed=base.resolve("failed");
        Files.createDirectory(old); Files.createDirectory(failed);
        Files.writeString(old.resolve(".elyx_complete"),digest);
        Files.writeString(old.resolve("main.py"),"old live synced");
        Files.writeString(failed.resolve("main.py"),"failed candidate");
        Path ref=plugins.resolve("ElyxPlugins"); Files.createDirectory(ref);
        Path alias=ref.resolve(id); Files.createSymbolicLink(alias,failed);
        // A restored signed pointer + old source while plugin remains disabled;
        // no Python lifecycle reload occurs to fix this alias.
        restoreElyxReference(plugins.toFile(),id,Set.of(archive.toString()),digest+":"+generation);
        assert Files.isSymbolicLink(alias) && alias.toRealPath().equals(old.toRealPath());
        assert Files.readString(alias.resolve("main.py")).equals("old live synced");
        assert Files.exists(failed.resolve("main.py"));
        // Legacy no-pointer rollback chooses only exact old digest marker.
        Files.delete(alias); Files.createSymbolicLink(alias,failed);
        Path legacy=base.resolve(digest.substring(0,16)); Files.createDirectory(legacy);
        Files.writeString(legacy.resolve(".elyx_complete"),digest);
        restoreElyxReference(plugins.toFile(),id,Set.of(archive.toString()),null);
        assert alias.toRealPath().equals(legacy.toRealPath());
        // If prior source was plain or no valid generation exists, remove the
        // stale candidate alias without deleting its target.
        Files.delete(archive); Files.delete(alias); Files.createSymbolicLink(alias,failed);
        restoreElyxReference(plugins.toFile(),id,Set.of(archive.toString()),null);
        assert !Files.exists(alias,LinkOption.NOFOLLOW_LINKS) && Files.exists(failed.resolve("main.py"));
        // Bounded cleanup after finalized replacements preserves committed
        // generation, its same-stem wheel, and ordinary live-sync code.
        Files.writeString(archive,"old archive");
        Path libs=plugins.resolve("elyx_local_libs/demo"); Files.createDirectories(libs);
        Path oldWheel=libs.resolve(generation).resolve("same"); Files.createDirectories(oldWheel);
        Files.writeString(oldWheel.resolve("helper.py"),"old wheel");
        String failedName="b".repeat(64)+"-"+"b".repeat(32);
        Path candidate=base.resolve(failedName); Files.createDirectory(candidate);
        Files.writeString(candidate.resolve(".elyx_complete"),"b".repeat(64));
        Path badWheel=libs.resolve(failedName).resolve("same"); Files.createDirectories(badWheel);
        Files.writeString(badWheel.resolve("helper.py"),"failed wheel");
        Files.createSymbolicLink(alias,candidate);
        Path journals=plugins.resolve(".plugin-replacements"); Files.createDirectory(journals);
        Files.createDirectory(journals.resolve("active-demo"));
        assert hasActiveArtifactJournal(journals.toFile(),id);
        // Android may expose the same legitimate parent under /data/data or
        // /data/user/0. Resolve that parent, but reject a symlink of the actual
        // journal root itself (which could redirect recovery/cleanup).
        Path parentAlias=Files.createTempDirectory("elyx-parent-alias").resolve("alias");
        Files.createSymbolicLink(parentAlias,plugins);
        assert hasActiveArtifactJournal(parentAlias.resolve(".plugin-replacements").toFile(),id);
        Path invalidJournal=plugins.resolve("wrong-journal");
        Files.createSymbolicLink(invalidJournal,journals);
        try {hasActiveArtifactJournal(invalidJournal.toFile(),id);throw new AssertionError("journal symlink accepted");}
        catch(IOException expected) {}
        Files.delete(invalidJournal); Files.delete(parentAlias); Files.delete(parentAlias.getParent());
        Files.delete(journals.resolve("active-demo"));
        assert !hasActiveArtifactJournal(journals.toFile(),id);
        cleanupElyxGenerations(plugins.toFile(),id,Set.of(archive.toString()),digest+":"+generation,false);
        assert Files.exists(old.resolve("main.py")) && Files.exists(oldWheel.resolve("helper.py"));
        assert alias.toRealPath().equals(old.toRealPath());
        assert !Files.exists(candidate) && !Files.exists(badWheel.getParent());
        // Repeat failed trials: each finalized rollback prunes only abandoned generation.
        for(int i=0;i<3;i++) {
            String abandoned="c".repeat(64)+"-"+String.format("%032x",i);
            Path dir=base.resolve(abandoned); Files.createDirectory(dir);
            Path wheel=libs.resolve(abandoned); Files.createDirectory(wheel);
            cleanupElyxGenerations(plugins.toFile(),id,Set.of(archive.toString()),digest+":"+generation,false);
            assert !Files.exists(dir) && !Files.exists(wheel) && Files.exists(old);
        }
        // Committed successful replacement moves the keep pointer; obsolete
        // previous generation and wheel may be removed now, not during trial.
        Files.writeString(archive,"new archive");
        String nextDigest=PluginVersionRequirements.fingerprint(archive.toFile());
        String nextGeneration=nextDigest+"-"+"d".repeat(32);
        Path next=base.resolve(nextGeneration); Files.createDirectory(next);
        Files.writeString(next.resolve(".elyx_complete"),nextDigest);
        Path nextWheel=libs.resolve(nextGeneration); Files.createDirectory(nextWheel);
        cleanupElyxGenerations(plugins.toFile(),id,Set.of(archive.toString()),nextDigest+":"+nextGeneration,false);
        assert Files.exists(next) && Files.exists(nextWheel) && !Files.exists(old) && !Files.exists(oldWheel.getParent());
        assert alias.toRealPath().equals(next.toRealPath());
        // Startup previous crash: signed generation survived but alias points
        // at an abandoned candidate. Restore it even without a plugin load.
        Path interrupted=base.resolve(failedName); Files.createDirectory(interrupted);
        Files.delete(alias); Files.createSymbolicLink(alias,interrupted);
        cleanupElyxGenerations(plugins.toFile(),id,Set.of(archive.toString()),nextDigest+":"+nextGeneration,true);
        assert alias.toRealPath().equals(next.toRealPath()) && !Files.exists(interrupted);
        // Startup with a still-signed pointer A and a current disabled source B
        // must not erase B's pre-generation live-sync tree or bundled wheels.
        Files.writeString(archive,"old archive");
        if (!Files.exists(legacy)) Files.createDirectory(legacy);
        Files.writeString(legacy.resolve(".elyx_complete"),digest);
        Files.writeString(legacy.resolve("main.py"),"disabled B live-sync edits");
        Path legacyWheel=libs.resolve(legacy.getFileName()).resolve("same");
        Files.createDirectories(legacyWheel);
        Files.writeString(legacyWheel.resolve("helper.py"),"disabled B wheel");
        Path startupAbandoned=base.resolve(failedName); Files.createDirectory(startupAbandoned);
        cleanupElyxGenerations(plugins.toFile(),id,Set.of(archive.toString()),nextDigest+":"+nextGeneration,true);
        assert Files.exists(next) && Files.exists(nextWheel) && !Files.exists(startupAbandoned);
        assert Files.readString(legacy.resolve("main.py")).equals("disabled B live-sync edits");
        assert Files.readString(legacyWheel.resolve("helper.py")).equals("disabled B wheel");
        // Same prior signed pointer, but current source has a legacy filename
        // unknown to startup's canonical discovery. Preserve legacy-shaped
        // trees/wheels until the real metadata scan or load resolves identity.
        Path unknown=plugins.resolve("legacy-filename.elyx"); Files.move(archive,unknown);
        Files.createDirectory(startupAbandoned);
        cleanupElyxGenerations(plugins.toFile(),id,Set.of(),nextDigest+":"+nextGeneration,true);
        assert Files.exists(next) && !Files.exists(startupAbandoned);
        assert Files.exists(legacy.resolve("main.py")) && Files.exists(legacyWheel.resolve("helper.py"));
        Files.move(unknown,archive);
        // Disabled legacy rollback/no pointer preserves matching legacy tree,
        // while startup without canonical source keeps unknown old legacy trees.
        Files.writeString(archive,"old archive");
        if (!Files.exists(legacy)) Files.createDirectory(legacy);
        Files.writeString(legacy.resolve(".elyx_complete"),digest);
        Files.writeString(legacy.resolve("main.py"),"legacy edited");
        cleanupElyxGenerations(plugins.toFile(),id,Set.of(archive.toString()),null,false);
        assert Files.readString(legacy.resolve("main.py")).equals("legacy edited") && !Files.exists(next);
        assert alias.toRealPath().equals(legacy.toRealPath());
        Path abandoned=base.resolve(failedName); Files.createDirectory(abandoned);
        Files.delete(archive);
        cleanupElyxGenerations(plugins.toFile(),id,Set.of(),null,true);
        assert Files.exists(legacy) && !Files.exists(abandoned);
        // Missing signed generation is not authority for blind cleanup.
        Path leftover=base.resolve(failedName); Files.createDirectory(leftover);
        try {cleanupElyxGenerations(plugins.toFile(),id,Set.of(),nextDigest+":"+nextGeneration,true);throw new AssertionError("blind GC");}
        catch(IOException expected) {assert Files.exists(leftover);}
    }
}
"""
        with tempfile.TemporaryDirectory() as tmp:
            path=Path(tmp)/"ReferenceFixture.java"
            path.write_text(harness.replace("// FINGERPRINT",fingerprint).replace("// METHODS", methods))
            subprocess.run(["java","-ea",str(path)],check=True)
