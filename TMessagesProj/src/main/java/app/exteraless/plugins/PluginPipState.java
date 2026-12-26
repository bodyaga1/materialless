package app.exteraless.plugins;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.FileLog;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Offline reconciliation of the pip manifest, before the plugin interpreter starts.
 * The rollback input is the authenticated, per-ID previous-reference snapshot. */
final class PluginPipState {
    private static final long MAX_MANIFEST_BYTES = 16 * 1024 * 1024;

    interface SyncDirectory { void sync(File directory) throws IOException; }

    private static String text(JSONObject value, String key) throws Exception {
        Object raw = value.get(key);
        if (!(raw instanceof String)) throw new IOException("invalid pip package identity");
        return (String) raw;
    }

    private static File identityPath(File root, String name, JSONObject entry) throws Exception {
        String version = text(entry, "version");
        String path = text(entry, "path");
        if (!name.matches("[a-z0-9]+(?:-[a-z0-9]+)*")
                || !version.matches("[A-Za-z0-9][A-Za-z0-9.!+_-]{0,255}")) {
            throw new IOException("invalid managed pip package identity");
        }
        File expected = new File(new File(root, name), version);
        File recorded = new File(path);
        if (!recorded.isAbsolute() || !expected.equals(expected.getCanonicalFile())
                || Files.isSymbolicLink(expected.getParentFile().toPath()) || Files.isSymbolicLink(expected.toPath())
                || !expected.equals(recorded)) {
            throw new IOException("invalid managed pip package path");
        }
        return expected;
    }

    private static void deleteTree(Path path) throws IOException {
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return;
        if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
            try (DirectoryStream<Path> children = Files.newDirectoryStream(path)) {
                for (Path child : children) deleteTree(child);
            }
        }
        Files.delete(path); // removes a symlink/hardlink entry, never follows its target
    }

    static void reconcileDisk(File pluginDir, String id, JSONObject prior, SyncDirectory sync) throws Exception {
        if (PluginSinkGate.refuseFromPlugin("restorePipReferences", false)) throw new IOException("not allowed");
        if (id == null || !id.matches("[A-Za-z][A-Za-z0-9_-]{1,31}") || prior == null) {
            throw new IOException("invalid previous pip dependency references");
        }
        File parent = pluginDir.getParentFile();
        if (parent == null) throw new IOException("invalid plugins directory");
        File managedPlugins = new File(parent.getCanonicalFile(), pluginDir.getName());
        if (!managedPlugins.equals(pluginDir.getCanonicalFile()) || Files.isSymbolicLink(managedPlugins.toPath())) throw new IOException("invalid plugins directory");
        File root = new File(managedPlugins, "shared_libs");
        if (!root.equals(root.getCanonicalFile()) || Files.isSymbolicLink(root.toPath())) throw new IOException("invalid managed pip directory");
        File manifest = new File(root, "manifest.json");
        if (!manifest.equals(manifest.getCanonicalFile()) || Files.isSymbolicLink(manifest.toPath())) throw new IOException("invalid pip manifest path");
        if (Files.notExists(manifest.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            if (prior.length() != 0) throw new IOException("previous pip manifest is missing");
            return;
        }
        if (!manifest.isFile() || manifest.length() > MAX_MANIFEST_BYTES) throw new IOException("invalid pip manifest");
        byte[] raw;
        try (FileInputStream input = new FileInputStream(manifest); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if ((long) output.size() + count > MAX_MANIFEST_BYTES) throw new IOException("pip manifest is too large");
                output.write(buffer, 0, count);
            }
            raw = output.toByteArray();
        }
        JSONObject document = new JSONObject(new String(raw, StandardCharsets.UTF_8));
        JSONObject packages = document.getJSONObject("packages");
        Map<String, File> paths = new LinkedHashMap<>();
        Iterator<String> names = packages.keys();
        while (names.hasNext()) {
            String name = names.next();
            JSONObject entry = packages.getJSONObject(name);
            paths.put(name, identityPath(root, name, entry));
            JSONArray refs = entry.getJSONArray("plugins");
            if (refs.length() == 0) throw new IOException("invalid pip dependency references");
            for (int i = 0; i < refs.length(); i++) {
                Object ref = refs.get(i);
                if (!(ref instanceof String) || ((String) ref).isEmpty()) throw new IOException("invalid pip dependency references");
            }
        }
        // Validate ALL previous identities before mutating anything. A missing or
        // changed old version cannot be reconstructed by reference reconciliation.
        names = prior.keys();
        while (names.hasNext()) {
            String name = names.next();
            JSONObject old = prior.getJSONObject(name);
            if (old.length() != 2 || !paths.containsKey(name)
                    || !paths.get(name).equals(identityPath(root, name, old))
                    || !paths.get(name).getPath().equals(text(old, "path"))
                    || !text(packages.getJSONObject(name), "version").equals(text(old, "version"))) {
                throw new IOException("previous pip dependency identity changed");
            }
        }
        List<File> orphans = new ArrayList<>();
        boolean changed = false;
        for (String name : paths.keySet()) {
            JSONObject entry = packages.getJSONObject(name);
            JSONArray refs = entry.getJSONArray("plugins");
            boolean hasOwner = false;
            JSONArray remaining = new JSONArray();
            for (int i = 0; i < refs.length(); i++) {
                String ref = refs.getString(i);
                if (id.equals(ref)) hasOwner = true;
                else remaining.put(ref);
            }
            if (prior.has(name)) {
                if (!hasOwner) {
                    refs.put(id);
                    changed = true;
                }
            } else if (hasOwner) {
                changed = true;
                if (remaining.length() == 0) {
                    orphans.add(paths.get(name));
                    packages.remove(name);
                } else {
                    entry.put("plugins", remaining);
                }
            }
        }
        if (!changed) {
            // A previous attempt may have atomically replaced the manifest but
            // failed its directory fsync. Verify durability before finalizing A.
            sync.sync(root);
            return;
        }
        byte[] encoded = document.toString(2).getBytes(StandardCharsets.UTF_8);
        if (encoded.length > MAX_MANIFEST_BYTES) throw new IOException("pip manifest is too large");
        // The source/settings journal remains live during reconciliation. If a
        // process dies during deletion, the unchanged old manifest identifies the
        // candidate-only orphan again on restart. Never remove another owner's path.
        for (File orphan : orphans) {
            try {
                if (orphan.equals(orphan.getCanonicalFile())) deleteTree(orphan.toPath());
            } catch (IOException e) {
                FileLog.e("PluginPipState: unable to clean unreferenced package cache", e);
            }
        }
        File staged = File.createTempFile(".manifest-rollback-", ".tmp", root);
        try {
            try (FileOutputStream stream = new FileOutputStream(staged)) {
                stream.write(encoded);
                stream.getFD().sync();
            }
            if (!staged.renameTo(manifest)) throw new IOException("cannot restore pip manifest");
            sync.sync(root);
        } finally {
            if (staged.exists() && !staged.delete()) FileLog.w("PluginPipState: could not remove temporary manifest");
        }
    }
}
