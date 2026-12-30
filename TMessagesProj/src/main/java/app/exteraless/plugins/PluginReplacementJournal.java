package app.exteraless.plugins;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Authenticated write-ahead rollback for plugin replacement or first installation. */
final class PluginReplacementJournal {
    private static final int MAGIC = 0x4d4c5031; // MLP1
    private static final int INITIAL_MAGIC = 0x4d4c5032; // MLP2 initial install
    private static final int PHASED_MAGIC = 0x4d4c5033; // MLP3 authenticated mutation phase
    private static final int PREPARED = 0, STARTED = 1;
    private static final int MAX_STATE_BYTES = 16 * 1024 * 1024;
    private static final int MAX_FILES = 8;

    /** Hard links are forbidden on some Android app volumes. Only a
     * known link-policy/filesystem error admits the exclusive-move fallback. */
    static final class LinkUnavailableException extends IOException {
        LinkUnavailableException(String message, Throwable cause) { super(message, cause); }
    }

    interface Disk {
        void syncDirectory(File directory) throws IOException;
        /** Atomically publish without replacing an existing target; false only on EEXIST. */
        boolean linkInitial(File staged, File target) throws IOException;
        /** Compare filesystem identity, not merely identical bytes. */
        boolean sameInitialFile(File a, File b) throws IOException;
        /** Atomically move a file without replacing an existing target. */
        default boolean moveInitial(File staged, File target) throws IOException {
            throw new IOException("exclusive plugin move unavailable");
        }
        /** Store a unique durable file marker and return its filesystem identity. */
        default String sealMoveFile(File file) throws IOException {
            throw new IOException("plugin move identity unavailable");
        }
        default boolean matchesMovedFile(File file, String identity) throws IOException {
            return false;
        }
        /** Migration never rolls back by deleting an installed file. It already
         * persisted disabled/isolated state, so it only needs exclusive publication. */
        default boolean publishMigration(File staged, File target) throws IOException {
            try { return linkInitial(staged, target); }
            catch (LinkUnavailableException unsupported) {
                try { return moveInitial(staged, target); }
                catch (IOException failure) {
                    throw new IOException(unsupported.getMessage() + "; " + failure.getMessage(), failure);
                }
            }
        }
        String sign(byte[] data) throws IOException;
        void arm(String id, String nonce) throws IOException;
        boolean authorized(String id, String nonce) throws IOException;
        void disarm(String id, String nonce) throws IOException;
        void clearOrphan(String id) throws IOException;
    }

    static final class AuthenticatedState {
        final String id, state, nonce;
        private AuthenticatedState(String id, String state, String nonce) {
            this.id = id;
            this.state = state;
            this.nonce = nonce;
        }
    }

    interface Restore {
        /** Must durably restore the preferences, not just queue an apply(). */
        void restore(AuthenticatedState snapshot) throws Exception;
    }

    private static final class Source {
        final String name;
        final byte[] digest;
        final long modified;
        Source(String name, byte[] digest, long modified) {
            this.name = name;
            this.digest = digest;
            this.modified = modified;
        }
    }

    final String id;
    private final File root, active, plugins;
    private final String state, nonce;
    private final List<Source> sources;
    private final Disk disk;
    private final byte[] initialDigest;
    private final boolean phased;
    private boolean mutationStarted, phaseTransitionAttempted;
    // Only the live journal that observed an exclusive-link collision may abort
    // without removing a source. Startup recovery never trusts this volatile phase.
    private boolean initialCollision;

    private PluginReplacementJournal(File root, File active, File plugins, String id,
                                     String state, String nonce, List<Source> sources, Disk disk, byte[] initialDigest,
                                     boolean phased, boolean mutationStarted) {
        this.root = root;
        this.active = active;
        this.plugins = plugins;
        this.id = id;
        this.state = state;
        this.nonce = nonce;
        this.sources = sources;
        this.disk = disk;
        this.initialDigest = initialDigest;
        this.phased = phased;
        this.mutationStarted = mutationStarted;
    }

    private static void validateId(String id) throws IOException {
        if (id == null || !id.matches("[A-Za-z][A-Za-z0-9_-]{1,31}")) throw new IOException("invalid plugin ID");
    }

    private static void validateName(String name) throws IOException {
        if (name == null || name.isEmpty() || name.equals(".") || name.equals("..")
                || name.contains("/") || name.contains("\\")) throw new IOException("invalid transaction filename");
    }

    private static File checkedChild(File parent, String name) throws IOException {
        validateName(name);
        File child = new File(parent.getCanonicalFile(), name);
        if (!child.equals(child.getCanonicalFile())) throw new IOException("plugin transaction encountered a symlink");
        return child;
    }

    private static void checkedMkdir(File directory) throws IOException {
        if (!directory.mkdir() && !directory.isDirectory()) throw new IOException("cannot create replacement journal");
    }

    private static byte[] hash(File file) throws IOException {
        final MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) digest.update(buf, 0, n);
        }
        return digest.digest();
    }

    private static void copySynced(File from, File to) throws IOException {
        try (FileInputStream in = new FileInputStream(from); FileOutputStream out = new FileOutputStream(to)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            out.getFD().sync();
        }
    }

    private static void writeFile(File file, byte[] data) throws IOException {
        try (FileOutputStream stream = new FileOutputStream(file)) {
            stream.write(data);
            stream.getFD().sync();
        }
    }

    /** Both phases are authenticated with the exact same nonce, source set,
     * prior state and initial-candidate digest. A missing/corrupt manifest
     * cannot stand in for proof that mutation never started. */
    private static void writeManifest(File file, String id, String nonce, byte[] stateBytes,
                                      List<Source> sources, Disk disk, byte[] initialDigest, boolean started) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(body)) {
            out.writeInt(PHASED_MAGIC);
            out.writeByte(initialDigest == null ? 0 : 1);
            out.writeByte(started ? STARTED : PREPARED);
            out.writeUTF(id);
            out.writeUTF(nonce);
            out.writeInt(stateBytes.length);
            out.write(stateBytes);
            out.writeInt(sources.size());
            for (Source source : sources) {
                out.writeUTF(source.name);
                out.writeBoolean(source.digest != null);
                if (source.digest != null) {
                    out.write(source.digest);
                    out.writeLong(source.modified);
                }
            }
            if (initialDigest != null) out.write(initialDigest);
        }
        byte[] bytes = body.toByteArray();
        String signature = disk.sign(bytes);
        if (signature == null || signature.isEmpty()) throw new IOException("cannot authenticate replacement journal");
        ByteArrayOutputStream manifest = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(manifest)) {
            out.writeInt(bytes.length);
            out.write(bytes);
            out.writeUTF(signature);
        }
        writeFile(file, manifest.toByteArray());
    }

    /** The caller must not mutate source, runtime or preferences until startMutation returns. */
    static PluginReplacementJournal begin(File root, File plugins, String id, Collection<String> affectedNames,
                                          String state, Disk disk) throws IOException {
        return beginInternal(root, plugins, id, affectedNames, state, disk, null);
    }

    /** One exact absent initial destination and authenticated candidate bytes. */
    static PluginReplacementJournal beginInitial(File root, File plugins, String id, String destination, String state,
                                                 Disk disk, byte[] candidateDigest) throws IOException {
        if (candidateDigest == null || candidateDigest.length != 32 || destination == null
                || !List.of(id+".py", id+".plugin", id+".elyx", id+".eaf").contains(destination)) {
            throw new IOException("invalid initial installation source");
        }
        return beginInternal(root, plugins, id, List.of(destination), state, disk, candidateDigest.clone());
    }

    static PluginReplacementJournal beginInitial(File root, File plugins, String id, String destination, String state,
                                                 Disk disk, String hexDigest) throws IOException {
        if (hexDigest == null || !hexDigest.matches("[0-9a-f]{64}")) throw new IOException("invalid initial source digest");
        byte[] digest = new byte[32];
        for (int i = 0; i < digest.length; i++) {
            digest[i] = (byte) ((Character.digit(hexDigest.charAt(i * 2), 16) << 4)
                    | Character.digit(hexDigest.charAt(i * 2 + 1), 16));
        }
        return beginInitial(root, plugins, id, destination, state, disk, digest);
    }

    private static boolean directoryEntryPresent(File directory, String name) throws IOException {
        String[] entries = directory.list();
        if (entries == null) throw new IOException("cannot inspect initial plugin destination");
        return java.util.Arrays.asList(entries).contains(name);
    }

    private static PluginReplacementJournal beginInternal(File root, File plugins, String id, Collection<String> affectedNames,
                                                           String state, Disk disk, byte[] initialDigest) throws IOException {
        validateId(id);
        if (affectedNames.isEmpty() || affectedNames.size() > MAX_FILES) throw new IOException("invalid replacement file set");
        byte[] stateBytes = state.getBytes(StandardCharsets.UTF_8);
        if (stateBytes.length > MAX_STATE_BYTES) throw new IOException("plugin settings too large to back up safely");
        if (!root.getCanonicalFile().equals(new File(root.getParentFile().getCanonicalFile(), root.getName()))) {
            throw new IOException("invalid replacement journal root");
        }
        checkedMkdir(root);
        disk.syncDirectory(root.getParentFile());
        File active = checkedChild(root, "active-" + id);
        File prepared = checkedChild(root, "prepare-" + id);
        File done = checkedChild(root, "done-" + id);
        if (active.exists() || prepared.exists() || done.exists()) throw new IOException("unfinished plugin replacement; restart to recover");
        checkedMkdir(prepared);
        boolean published = false, armed = false;
        String nonce = java.util.UUID.randomUUID().toString();
        try {
            List<Source> sources = new ArrayList<>();
            Set<String> names = new HashSet<>();
            boolean found = false;
            for (String name : affectedNames) {
                if (name.startsWith(".") || !names.add(name)) throw new IOException("invalid replacement source names");
                File original = checkedChild(plugins, name);
                byte[] digest = null;
                long modified = 0;
                if (initialDigest != null && directoryEntryPresent(plugins, name)) throw new IOException("initial destination already exists");
                if (original.exists()) {
                    if (initialDigest != null) throw new IOException("initial destination already exists");
                    if (!original.isFile()) throw new IOException("plugin source is not a regular file");
                    File backup = new File(prepared, "source-" + sources.size());
                    modified = original.lastModified();
                    copySynced(original, backup);
                    digest = hash(backup);
                    if (!MessageDigest.isEqual(digest, hash(original))) throw new IOException("plugin changed during backup");
                    found = true;
                }
                sources.add(new Source(name, digest, modified));
            }
            if (!found && initialDigest == null) throw new IOException("existing plugin source missing; replacement refused");
            writeManifest(new File(prepared, "manifest"), id, nonce, stateBytes, sources, disk, initialDigest, false);
            disk.syncDirectory(prepared);
            // Make the prepare directory entry durable before arming its nonce.
            disk.syncDirectory(root);
            armed = true;
            disk.arm(id, nonce);
            if (!prepared.renameTo(active)) throw new IOException("cannot publish replacement rollback journal");
            published = true;
            disk.syncDirectory(root);
            return new PluginReplacementJournal(root, active, plugins, id, state, nonce, sources, disk, initialDigest, true, false);
        } finally {
            // No source mutation has happened if begin failed. A published active journal is
            // nevertheless retained for idempotent recovery if syncing its directory failed.
            if (!published) {
                // Keep prepare if disarming fails; startup can clear a genuinely orphaned arm.
                if (armed) disk.disarm(id, nonce);
                removeTree(prepared);
            }
        }
    }

    private static PluginReplacementJournal reopen(File root, File active, File plugins, Disk disk) throws IOException {
        byte[] body;
        String signature;
        try (DataInputStream in = new DataInputStream(new FileInputStream(checkedChild(active, "manifest")))) {
            int size = in.readInt();
            if (size <= 0 || size > MAX_STATE_BYTES + 65536) throw new IOException("invalid replacement manifest length");
            body = new byte[size];
            in.readFully(body);
            signature = in.readUTF();
            if (in.read() != -1) throw new IOException("trailing bytes in replacement journal");
        }
        String expected = disk.sign(body);
        if (expected == null || !MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), signature.getBytes(StandardCharsets.UTF_8))) {
            throw new IOException("replacement journal authentication failed");
        }
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(body))) {
            int magic = in.readInt();
            boolean phased = magic == PHASED_MAGIC;
            if (!phased && magic != MAGIC && magic != INITIAL_MAGIC) throw new IOException("unknown replacement journal format");
            boolean initial = magic == INITIAL_MAGIC, started = true;
            if (phased) {
                int kind = in.readUnsignedByte(), phase = in.readUnsignedByte();
                if ((kind != 0 && kind != 1) || (phase != PREPARED && phase != STARTED)) {
                    throw new IOException("invalid replacement mutation phase");
                }
                initial = kind == 1;
                started = phase == STARTED;
            }
            // Old MLP1/MLP2 have no authenticated prepared phase: they may
            // have mutated immediately after begin and must roll back normally.
            String id = in.readUTF();
            validateId(id);
            String nonce = in.readUTF();
            if (!disk.authorized(id, nonce)) throw new IOException("replacement journal is no longer authorized");
            if (!active.getName().equals("active-" + id)) throw new IOException("replacement identity mismatch");
            int len = in.readInt();
            if (len < 0 || len > MAX_STATE_BYTES) throw new IOException("invalid replacement state length");
            byte[] bytes = new byte[len];
            in.readFully(bytes);
            int count = in.readInt();
            if (count < 1 || count > MAX_FILES) throw new IOException("invalid replacement source count");
            List<Source> sources = new ArrayList<>();
            Set<String> names = new HashSet<>();
            for (int i = 0; i < count; i++) {
                String name = in.readUTF();
                if (name.startsWith(".") || !names.add(name)) throw new IOException("invalid replacement source name");
                if (started) checkedChild(plugins, name);
                else validateName(name); // unmutated recovery never touches live sources
                byte[] digest = null;
                long modified = 0;
                if (in.readBoolean()) {
                    digest = new byte[32];
                    in.readFully(digest);
                    modified = in.readLong();
                }
                sources.add(new Source(name, digest, modified));
            }
            byte[] initialDigest = null;
            if (initial) {
                if (sources.size() != 1 || sources.get(0).digest != null || !List.of(id+".py", id+".plugin", id+".elyx", id+".eaf").contains(sources.get(0).name)) {
                    throw new IOException("invalid initial journal source set");
                }
                initialDigest = new byte[32];
                in.readFully(initialDigest);
            }
            if (in.read() != -1) throw new IOException("trailing replacement state");
            if (!started) {
                // The only legitimate unpublished phase artifact is the
                // manifest temp (possibly partial after a crash). Any private
                // publication/reservation evidence contradicts PREPARED;
                // do not discard such an ambiguous journal as untouched.
                Set<String> allowed = new HashSet<>(List.of("manifest", "manifest-starting"));
                for (int i = 0; i < sources.size(); i++) {
                    if (sources.get(i).digest != null) allowed.add("source-" + i);
                }
                String[] entries = active.list();
                if (entries == null) throw new IOException("cannot inspect replacement mutation phase");
                for (String entry : entries) {
                    if (!allowed.contains(entry)) throw new IOException("prepared replacement contains mutation evidence");
                }
            }
            return new PluginReplacementJournal(root, active, plugins, id,
                    new String(bytes, StandardCharsets.UTF_8), nonce, sources, disk, initialDigest, phased, started);
        }
    }

    /** Digest from the authenticated backup manifest, never a new observation of a mutable path. */
    String expectedSourceDigest(String name) {
        final String hex = "0123456789abcdef";
        for (Source source : sources) {
            if (!source.name.equals(name) || source.digest == null) continue;
            StringBuilder result = new StringBuilder(64);
            for (byte value : source.digest) {
                result.append(hex.charAt((value & 0xFF) >>> 4)).append(hex.charAt(value & 0x0F));
            }
            return result.toString();
        }
        return null;
    }

    private void requireAuthorized() throws IOException {
        if (!disk.authorized(id, nonce)) throw new IOException("replacement journal is no longer authorized");
        // A live nonce alone is insufficient: finish may already have renamed
        // active -> done, then failed directory sync/disarm. That ambiguous
        // commit belongs to startup recovery, never a live source rollback.
        if (!active.equals(checkedChild(root, "active-" + id)) || !active.isDirectory()
                || directoryEntryPresent(root, "done-" + id)) {
            throw new IOException("replacement journal is no longer active; restart to recover");
        }
    }

    /** Publish the authenticated STARTED phase atomically and durably before
     * the caller can perform its first mutation. A crashed pre-rename temp
     * file cannot authorize rollback: the signed main manifest is authoritative. */
    void startMutation() throws IOException {
        requireAuthorized();
        if (mutationStarted) return;
        if (!phased || phaseTransitionAttempted) throw new IOException("replacement mutation phase uncertain; restart to recover");
        phaseTransitionAttempted = true;
        File temp = checkedChild(active, "manifest-starting");
        if (!temp.createNewFile()) throw new IOException("replacement mutation phase already pending");
        writeManifest(temp, id, nonce, state.getBytes(StandardCharsets.UTF_8), sources, disk, initialDigest, true);
        if (!temp.renameTo(checkedChild(active, "manifest"))) throw new IOException("cannot publish replacement mutation phase");
        disk.syncDirectory(active);
        mutationStarted = true;
    }

    boolean hasStartedMutation() { return mutationStarted; }

    private void requireMutationStarted() throws IOException {
        requireAuthorized();
        if (!mutationStarted) throw new IOException("replacement mutation phase not durable");
    }

    private int sourceIndex(String name) throws IOException {
        for (int i = 0; i < sources.size(); i++) if (sources.get(i).name.equals(name)) return i;
        throw new IOException("destination not backed up");
    }

    /** Keep a pinned inode when links are supported. A private copy is safe
     * evidence only after the actual published entry receives signed move proof. */
    private void retainCandidate(File staged, File evidence) throws IOException {
        try {
            if (!disk.linkInitial(staged, evidence)) throw new IOException("replacement candidate evidence exists");
        } catch (LinkUnavailableException unsupported) {
            if (!evidence.createNewFile()) throw new IOException("replacement candidate evidence exists");
            copySynced(staged, evidence);
            if (!MessageDigest.isEqual(hash(staged), hash(evidence))) throw new IOException("replacement candidate changed during copy");
        }
        disk.syncDirectory(active);
    }

    private byte[] moveProofBody(File evidence, File target, String identity) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(body)) {
            out.writeUTF("materialless-plugin-exclusive-move-v1");
            out.writeUTF(id);
            out.writeUTF(nonce);
            out.writeUTF(evidence.getName());
            out.writeUTF(target.getName());
            out.writeUTF(identity);
        }
        return body.toByteArray();
    }

    private boolean publishEvidence(File evidence, File target) throws IOException {
        try {
            return disk.linkInitial(evidence, target);
        } catch (LinkUnavailableException unsupported) {
            try {
                // Both the random file marker and filesystem identity must be
                // authenticated before it can enter the installed namespace.
                String identity = disk.sealMoveFile(evidence);
                if (identity == null || identity.isEmpty() || identity.length() > 512) {
                    throw new IOException("invalid plugin move identity");
                }
                try (FileOutputStream stream = new FileOutputStream(evidence, true)) {
                    stream.getFD().sync();
                }
                File proof = checkedChild(active, evidence.getName() + ".move");
                if (!proof.createNewFile()) throw new IOException("plugin move evidence exists");
                String signature = disk.sign(moveProofBody(evidence, target, identity));
                if (signature == null || signature.isEmpty()) throw new IOException("cannot authenticate plugin move identity");
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                try (DataOutputStream out = new DataOutputStream(bytes)) {
                    out.writeUTF(identity);
                    out.writeUTF(signature);
                }
                writeFile(proof, bytes.toByteArray());
                disk.syncDirectory(active);
                if (!disk.moveInitial(evidence, target)) return false;
                disk.syncDirectory(plugins);
                disk.syncDirectory(active);
                return true;
            } catch (IOException failure) {
                throw new IOException(unsupported.getMessage() + "; " + failure.getMessage(), failure);
            }
        }
    }

    private boolean ownsEvidence(File evidence, File target) throws IOException {
        if (evidence.isFile()) return disk.sameInitialFile(evidence, target);
        // A still-present source (including unexpected non-files) contradicts
        // a completed move. A late unrelated same-byte occupant is not ours.
        if (directoryEntryPresent(active, evidence.getName())) return false;
        File proof = checkedChild(active, evidence.getName() + ".move");
        if (!proof.isFile()) return false;
        try (DataInputStream in = new DataInputStream(new FileInputStream(proof))) {
            String identity = in.readUTF(), signature = in.readUTF();
            if (identity.isEmpty() || identity.length() > 512 || in.read() != -1) return false;
            String expected = disk.sign(moveProofBody(evidence, target, identity));
            return expected != null && MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                    signature.getBytes(StandardCharsets.UTF_8)) && disk.matchesMovedFile(target, identity);
        }
    }

    /** In MLP3 an absent path belongs to this transaction only if one of its
     * sealed, durable evidence links or authenticated move identities proves
     * ownership. A same-name foreign file, including equal bytes, is never ours. */
    private boolean ownsAbsentTarget(int index, File target) throws IOException {
        for (String prefix : List.of("reservation-", "candidate-")) {
            if (ownsEvidence(checkedChild(active, prefix + index), target)) return true;
        }
        return false;
    }

    private void requireOwnedAbsentOccupants() throws IOException {
        if (!phased || initialDigest != null) return;
        for (int i = 0; i < sources.size(); i++) {
            Source source = sources.get(i);
            if (source.digest == null && directoryEntryPresent(plugins, source.name)
                    && !ownsAbsentTarget(i, checkedChild(plugins, source.name))) {
                throw new IOException("replacement destination is not an authenticated transaction source");
            }
        }
    }

    /** Reserve a new canonical path without replacing an existing filesystem entry.
     * Only an absent-in-the-authenticated-manifest destination may be reserved. */
    boolean reserveNewDestination(File dest) throws IOException {
        requireMutationStarted();
        if (initialDigest != null) throw new IOException("initial install uses exclusive publication");
        File target = checkedChild(plugins, dest.getName());
        if (!target.equals(dest.getCanonicalFile())) throw new IOException("invalid replacement destination");
        int index = sourceIndex(target.getName());
        if (sources.get(index).digest != null) return false;
        if (phased) {
            File reservation = checkedChild(active, "reservation-" + index);
            if (!reservation.createNewFile()) throw new IOException("replacement reservation evidence exists");
            writeFile(reservation, new byte[0]);
            disk.syncDirectory(active);
            if (!publishEvidence(reservation, target)) return false;
        } else {
            // Legacy formats retain the previous reservation semantics.
            if (!target.createNewFile()) return false;
        }
        disk.syncDirectory(plugins);
        return true;
    }

    /** Persist the exact staged file before renaming it over an old source. */
    void promote(File staged, File dest) throws IOException {
        requireMutationStarted();
        if (initialDigest != null) throw new IOException("initial install requires exclusive publication");
        File target = checkedChild(plugins, dest.getName());
        if (!target.equals(dest.getCanonicalFile())) throw new IOException("invalid replacement destination");
        int index = sourceIndex(target.getName());
        requireOwnedAbsentOccupants();
        try (FileOutputStream out = new FileOutputStream(staged, true)) {
            out.getFD().sync();
        }
        if (phased && sources.get(index).digest == null) {
            // Retain inode evidence before publishing an absent destination.
            // A prior canonical reservation is the only nonempty namespace
            // entry this branch may replace; otherwise use exclusive linking.
            File evidence = checkedChild(active, "candidate-" + index);
            retainCandidate(staged, evidence);
            if (directoryEntryPresent(plugins, target.getName())) {
                File reservation = checkedChild(active, "reservation-" + index);
                if (!ownsEvidence(reservation, target)) {
                    throw new IOException("replacement destination occupied by unrelated source");
                }
                // Remove only our verified reservation, then use exclusive
                // publication again. A new occupant must never be overwritten.
                if (!target.delete()) throw new IOException("cannot remove owned plugin reservation");
                disk.syncDirectory(plugins);
            }
            if (!publishEvidence(evidence, target)) throw new IOException("replacement destination occupied by unrelated source");
            disk.syncDirectory(plugins);
            if (!staged.delete()) throw new IOException("cannot remove staging link");
        } else if (!staged.renameTo(target)) {
            throw new IOException("cannot replace plugin source");
        }
        disk.syncDirectory(plugins);
    }

    /** Publish only the exact signed initial candidate, atomically and without
     * overwriting any preexisting source. No partially written file is exposed. */
    boolean publishInitial(File staged, File dest) throws IOException {
        requireMutationStarted();
        if (initialDigest == null || sources.size() != 1) throw new IOException("not an initial install journal");
        File target = checkedChild(plugins, dest.getName());
        if (!target.equals(dest.getCanonicalFile()) || !sources.get(0).name.equals(target.getName())
                || !matches(staged, initialDigest)) throw new IOException("invalid initial installation source");
        try (FileOutputStream out = new FileOutputStream(staged, true)) {
            out.getFD().sync();
        }
        // A sealed, durable link to the exact candidate remains until the
        // journal is finalized. Startup can distinguish an unrelated file with
        // identical bytes from our actual published inode even after death.
        File evidence = checkedChild(active, "initial-candidate");
        retainCandidate(staged, evidence);
        if (!matches(evidence, initialDigest)) throw new IOException("cannot retain authenticated initial candidate");
        if (!publishEvidence(evidence, target)) {
            initialCollision = true;
            return false;
        }
        disk.syncDirectory(plugins);
        if (!staged.delete()) throw new IOException("cannot remove staging link");
        return true;
    }

    /** A live no-clobber collision means no candidate source was ever published.
     * Restore prior prefs/refs but never delete the independently occupied path. */
    void abortInitialCollision(Restore restore) throws Exception {
        requireMutationStarted();
        if (initialDigest == null || !initialCollision) throw new IOException("initial collision was not observed");
        restore.restore(new AuthenticatedState(id, state, nonce));
        finish();
    }

    void removeOldSourcesExcept(File kept) throws IOException {
        requireMutationStarted();
        requireOwnedAbsentOccupants();
        for (int i = 0; i < sources.size(); i++) {
            Source source = sources.get(i);
            File file = checkedChild(plugins, source.name);
            if (file.equals(kept.getCanonicalFile())) continue;
            if (phased && source.digest == null) {
                if (!directoryEntryPresent(plugins, source.name)) continue;
                if (!ownsAbsentTarget(i, file)) throw new IOException("unrelated source at previously absent plugin path");
                if (!file.delete()) throw new IOException("cannot remove owned plugin reservation");
            } else if (file.exists() && !file.delete()) {
                throw new IOException("cannot remove old plugin source");
            }
        }
        disk.syncDirectory(plugins);
    }

    private static boolean matches(File file, byte[] digest) throws IOException {
        return file.isFile() && MessageDigest.isEqual(digest, hash(file));
    }

    /** Rollback is retryable. Every backed-up byte survives at the backup or restored path. */
    void rollback(Restore restore) throws Exception {
        requireAuthorized();
        if (!mutationStarted) {
            // The signed PREPARED manifest proves no mutation was authorized.
            // Discard the journal; do not restore preferences or touch any
            // source that appeared or changed during the abandoned review.
            finish();
            return;
        }
        if (initialCollision) {
            // A live state-only abort may have failed partway through restoring
            // prefs. Retry it without ever treating the foreign source as ours.
            abortInitialCollision(restore);
            return;
        }
        // Check every previously absent name before restoring any prior
        // source or state. Unknown occupants fail closed rather than being
        // mistaken for this transaction's reservation or candidate.
        requireOwnedAbsentOccupants();
        // A successful rollback rename frees candidate space and needs no extra source copy.
        // If a process dies between renames, the verified bytes are either still in the
        // private backup or already at the original path. Validate all of them first.
        for (int i = 0; i < sources.size(); i++) {
            Source source = sources.get(i);
            if (source.digest == null) continue;
            File backup = checkedChild(active, "source-" + i);
            File target = checkedChild(plugins, source.name);
            if (!matches(target, source.digest) && !matches(backup, source.digest)) {
                throw new IOException("replacement backup is corrupt or missing");
            }
        }
        for (int i = 0; i < sources.size(); i++) {
            Source source = sources.get(i);
            if (source.digest == null) continue;
            File target = checkedChild(plugins, source.name);
            if (matches(target, source.digest)) continue;
            File backup = checkedChild(active, "source-" + i);
            if (!matches(backup, source.digest) || !backup.renameTo(target)) {
                throw new IOException("cannot restore previous plugin source");
            }
            // Metadata caches are independently invalidated on rollback.
            target.setLastModified(source.modified);
            disk.syncDirectory(plugins);
            disk.syncDirectory(active);
        }
        for (int i = 0; i < sources.size(); i++) {
            Source source = sources.get(i);
            if (source.digest != null) continue;
            File target = checkedChild(plugins, source.name);
            if (initialDigest != null) {
                // Initial rollback may delete only the exact authenticated bytes.
                // A same-name external collision after a process death is not ours.
                if (!directoryEntryPresent(plugins, source.name)) continue;
                File evidence = checkedChild(active, "initial-candidate");
                if (!ownsEvidence(evidence, target) || !matches(target, initialDigest)) {
                    throw new IOException("initial destination is not the authenticated published candidate");
                }
                if (!target.delete()) throw new IOException("cannot remove failed initial source");
            } else if (phased) {
                if (!directoryEntryPresent(plugins, source.name)) continue;
                if (!ownsAbsentTarget(i, target)) throw new IOException("replacement destination is not an authenticated transaction source");
                if (!target.delete()) throw new IOException("cannot remove failed candidate source");
            } else if (target.exists() && !target.delete()) {
                // MLP1 lacked durable ownership evidence. Retain its historical
                // conservative rollback semantics for already-started journals.
                throw new IOException("cannot remove failed candidate source");
            }
        }
        disk.syncDirectory(plugins);
        requireAuthorized();
        restore.restore(new AuthenticatedState(id, state, nonce));
        finish();
    }

    /** Commit only after the caller has durably saved all new prefs and source state. */
    void finish() throws IOException {
        requireAuthorized();
        if (phaseTransitionAttempted && !mutationStarted) throw new IOException("replacement mutation phase uncertain; restart to recover");
        File done = checkedChild(root, "done-" + id);
        if (done.exists() || !active.renameTo(done)) throw new IOException("cannot finalize replacement journal");
        // A failure here leaves an ambiguous commit. Retain the completed backup and
        // block further plugin execution until the next process observes disk state.
        disk.syncDirectory(root);
        disk.disarm(id, nonce);
        // If cleanup fails after a committed transaction, retain done for startup.
        // No subsequent transaction can begin while that marker remains.
        try { removeTree(done); disk.syncDirectory(root); } catch (IOException ignored) { }
    }

    static void recoverAll(File root, File plugins, Disk disk, Restore restore) throws Exception {
        if (!root.getCanonicalFile().equals(new File(root.getParentFile().getCanonicalFile(), root.getName()))) {
            throw new IOException("invalid replacement journal root");
        }
        if (!root.exists()) return;
        File[] entries = root.listFiles();
        if (entries == null) throw new IOException("cannot read plugin replacement journals");
        List<PluginReplacementJournal> active = new ArrayList<>();
        Set<String> activeIds = new HashSet<>();
        for (File entry : entries) {
            String name = entry.getName();
            if (name.startsWith("active-")) {
                PluginReplacementJournal journal = reopen(root, checkedChild(root, name), plugins, disk);
                active.add(journal);
                activeIds.add(journal.id);
            }
        }
        // Clean old completed/unpublished data first so it cannot collide with finalization.
        // Do not clear the signed live nonce based on a stale prepare/done directory.
        for (File entry : entries) {
            String name = entry.getName();
            if (name.startsWith("active-")) continue;
            if (name.equals("snapshots")) {
                removeTree(checkedChild(root, name));
                continue;
            }
            if (!name.startsWith("prepare-") && !name.startsWith("done-")) throw new IOException("unknown plugin replacement journal entry");
            String id = name.substring(name.indexOf('-') + 1);
            validateId(id);
            if (!activeIds.contains(id)) disk.clearOrphan(id);
            removeTree(checkedChild(root, name));
        }
        disk.syncDirectory(root);
        for (PluginReplacementJournal journal : active) journal.rollback(restore);
    }

    private static void removeTree(File directory) throws IOException {
        if (!directory.exists()) return;
        File[] files = directory.listFiles();
        if (files == null) throw new IOException("cannot inspect replacement journal for cleanup");
        for (File file : files) {
            // Journals have only regular files. Never recursively follow a symlink.
            if (!file.equals(file.getCanonicalFile()) || !file.isFile() || !file.delete()) {
                throw new IOException("cannot remove completed replacement journal data");
            }
        }
        if (!directory.delete()) throw new IOException("cannot remove completed replacement journal");
    }
}
