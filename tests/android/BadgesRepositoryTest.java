import android.os.SystemClock;
import app.exteraless.badges.*;
import com.exteragram.messenger.badges.BadgesController;
import org.json.*;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import static java.nio.charset.StandardCharsets.UTF_8;

class BadgesRepositoryTest {
    static final BadgesRepository repo = BadgesRepository.INSTANCE;
    static final BlockingQueue<Connection> requests = new LinkedBlockingQueue<>();
    static final List<Boolean> results = new ArrayList<>();
    static final Thread ui = Thread.currentThread();
    static String base, replacement;

    static class Connection extends HttpURLConnection {
        final CountDownLatch ready = new CountDownLatch(1);
        final ByteArrayOutputStream body = new ByteArrayOutputStream();
        volatile boolean closed, disconnected, failRead;
        volatile Thread worker;
        String etag;
        public String getHeaderField(String name) {return "ETag".equalsIgnoreCase(name) ? etag : null;}
        String data;
        Connection(URL url) {super(url);}
        public void connect() {}
        public void disconnect() {disconnected = true;}
        public boolean usingProxy() {return false;}
        public OutputStream getOutputStream() {return body;}
        public int getResponseCode() throws IOException {
            if (ready.getCount() > 0) {
                worker = Thread.currentThread();
                requests.add(this);
            }
            try {
                if (!ready.await(4, TimeUnit.SECONDS)) throw new IOException("No fixture for " + method);
            } catch (InterruptedException e) {throw new IOException(e);}
            return responseCode;
        }
        public InputStream getInputStream() {
            return new ByteArrayInputStream(data.getBytes(UTF_8)) {
                public int read(byte[] b, int off, int length) {
                    if (failRead) throw new UncheckedIOException(new IOException("read error"));
                    return super.read(b, off, length);
                }
                public void close() {closed = true;}
            };
        }
        void respond(int code, String payload) {
            responseCode = code;
            data = payload;
            ready.countDown();
        }
        void existing(String json) {
            respond(200, new JSONObject().put("sha", "before").put("encoding", "base64")
                    .put("content", Base64.getMimeEncoder().encodeToString(json.getBytes(UTF_8))).toString());
        }
        JSONObject requestBody() {return new JSONObject(body.toString(UTF_8));}
        String uploaded() {return new String(Base64.getDecoder().decode(requestBody().getString("content")), UTF_8);}
    }

    static Connection request(String method) throws Exception {
        Connection c = requests.poll(2, TimeUnit.SECONDS);
        assert c != null : "Missing " + method;
        assert c.getRequestMethod().equals(method) : c.getRequestMethod();
        return c;
    }
    static void done(boolean ok, String message) {
        assert Thread.currentThread() == ui;
        results.add(ok);
    }
    static void expect(Boolean... expected) throws Exception {
        while (results.size() < expected.length) {
            Runnable task = AndroidUtilities.ui.poll(2, TimeUnit.SECONDS);
            assert task != null : "Missing callback after " + results + ", extra requests: " + requests.size();
            task.run();
        }
        assert results.equals(Arrays.asList(expected)) : results;
        assert AndroidUtilities.ui.isEmpty();
        results.clear();
    }
    static String signed(long updated, long doc) throws Exception {
        JSONObject item = new JSONObject().put("id", 12).put("doc", doc).put("text", "кофе");
        String message = "materialless-badges-v1\n" + updated + "\n12|" + doc + "|кофе\n";
        return new JSONObject().put("v", 1).put("updated", updated).put("users", new JSONArray().put(item))
                .put("sig", BadgesCrypto.sign(BadgesConfig.privateKey(), message)).toString();
    }
    static void check(long doc) {
        assert repo.get(12).documentId == doc : repo.get(12).documentId;
        assert repo.badgesOf(12).get(0).getDocumentId() == doc;
        assert BadgesController.INSTANCE.getApiBadgeSource().getBadge(12, true).getDocumentId() == doc;
    }
    static void waitFor(java.util.function.BooleanSupplier condition) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (!condition.getAsBoolean() && System.nanoTime() < end) {
            Runnable task = AndroidUtilities.ui.poll(20, TimeUnit.MILLISECONDS);
            if (task != null) task.run();
        }
        assert condition.getAsBoolean() : "timed out waiting for transfer response";
    }

    static JSONObject signedTransfer(String key, long revision, String digest, long version, long issued,
                                     JSONArray rows) throws Exception {
        long expires = issued + 90_000;
        StringBuilder text = new StringBuilder("materialless-seal-transfer-v1\n").append(revision).append('\n')
                .append(digest).append('\n').append(version).append('\n').append(issued).append('\n').append(expires).append('\n');
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            text.append(row.getLong("origin")).append('|').append(row.getString("caption")).append('|')
                    .append(row.getLong("holder")).append('|').append(row.getLong("sequence")).append('|')
                    .append(row.getLong("invalidated")).append('\n');
        }
        return new JSONObject().put("revision",revision).put("catalogue",digest).put("version",version)
                .put("issued",issued).put("expires",expires).put("rows",rows)
                .put("signature",BadgesCrypto.sign(key,text.toString()));
    }

    static void exerciseTransferRefresh() throws Exception {
        Class<?> ledger = Class.forName("app.exteraless.badges.SealTransferLedger");
        var current = ledger.getDeclaredField("current"); current.setAccessible(true);
        var due = ledger.getDeclaredField("nextCheck"); due.setAccessible(true);
        var loading = ledger.getDeclaredField("loading"); loading.setAccessible(true);
        var failed = ledger.getDeclaredField("readFailed"); failed.setAccessible(true);
        var error = ledger.getDeclaredField("readError"); error.setAccessible(true);
        var activeRead = ledger.getDeclaredField("activeRead"); activeRead.setAccessible(true);
        var refresh = ledger.getDeclaredMethod("refresh", boolean.class); refresh.setAccessible(true);
        var verifier = ledger.getDeclaredField("verification"); verifier.setAccessible(true);
        Class<?> verified = Class.forName("app.exteraless.badges.SealTransferLedger$Verified");
        var deadline = verified.getDeclaredField("validUntil"); deadline.setAccessible(true);
        Class<?> snapshot = Class.forName("app.exteraless.badges.BadgesRepository$Snapshot");
        var snapshotCtor = snapshot.getDeclaredConstructor(String.class,long.class,int.class,boolean.class,TreeMap.class);
        snapshotCtor.setAccessible(true);
        var fingerprint = snapshot.getDeclaredField("fingerprint"); fingerprint.setAccessible(true);
        var install = BadgesRepository.class.getDeclaredMethod("install",snapshot); install.setAccessible(true);
        var queue = app.exteraless.premium.SharedLocalPremium.proofRequests;
        app.exteraless.premium.SharedLocalPremium.captureProof = true;
        String key = System.getProperty("materialless.fixture.transfer"), digest = "a".repeat(64), nextDigest = "b".repeat(64);
        TreeMap<Long,BadgesRepository.Entry> entries = new TreeMap<>();
        java.time.LocalDate date = java.time.LocalDate.parse("2026-12-29");
        ArrayList<BadgesRepository.Badge> source = new ArrayList<>();
        for (SupporterBadge.Kind kind : SupporterBadge.Kind.values()) {
            if (kind.isModelCollectible()) continue; // existing transfer fixture covers the original eleven kinds
            source.add(new BadgesRepository.Badge(0,new SupporterBadge(kind,1,date).caption()));
        }
        entries.put(10L,new BadgesRepository.Entry(10,source));
        Object initial = snapshotCtor.newInstance(base,200L,15,true,entries);
        fingerprint.set(initial,digest);
        install.invoke(repo,initial);
        assert !repo.transferOwnershipReady() && repo.collectionOf(10).size() == 7;
        waitFor(() -> !queue.isEmpty());

        try {
            // First read may already be 15s old at the Worker. Renew before
            // the 75s remaining lease expires, rather than at the 60s tick.
            long issued = System.currentTimeMillis()-14_000;
            JSONObject first = signedTransfer(key,200,digest,1,issued,new JSONArray());
            queue.remove().done(first,null);
            waitFor(() -> repo.transferOwnershipReady());
            assert repo.collectionOf(10).size()==11;
            long oldDeadline = deadline.getLong(current.get(null));
            long next = due.getLong(null);
            assert oldDeadline - next >= 39_000 : "no early renewal margin";
            assert next > SystemClock.now && next - SystemClock.now <= 40_000;

            // Network error and invalid signature retain the current verified
            // ownership for its original lease, including the name/profile.
            SystemClock.now=next;
            refresh.invoke(null,false);
            waitFor(() -> !queue.isEmpty());
            queue.remove().done(null,"network");
            assert repo.transferOwnershipReady() && repo.collectionOf(10).size()==11;
            assert deadline.getLong(current.get(null))==oldDeadline;
            assert due.getLong(null)-SystemClock.now <= 5_000;
            assert failed.getBoolean(null) && error.get(null).equals("network");
            // Refresh visibly returns to pending, even after an earlier failure.
            // A stalled callback is fenced at timeout and cannot extend the prior lease.
            refresh.invoke(null,true);
            waitFor(() -> !queue.isEmpty());
            assert !failed.getBoolean(null) && error.get(null).equals("");
            var staleCallback=queue.remove();
            Object stalled=activeRead.get(null);
            var timeout=stalled.getClass().getDeclaredField("timeout"); timeout.setAccessible(true);
            Runnable watchdog=(Runnable)timeout.get(stalled);
            watchdog.run();
            assert !loading.getBoolean(null) && failed.getBoolean(null) && error.get(null).equals("timeout");
            staleCallback.done(signedTransfer(key,200,digest,99,System.currentTimeMillis(),new JSONArray()),null);
            assert current.get(null)!=null && deadline.getLong(current.get(null))==oldDeadline;
            long display = repo.displayVersion();
            SystemClock.now=due.getLong(null);
            refresh.invoke(null,false);
            waitFor(() -> !queue.isEmpty());
            queue.remove().done(new JSONObject(first.toString()).put("version",99),null);
            waitFor(() -> {
                try {return !loading.getBoolean(null);} catch (Exception e) {throw new RuntimeException(e);}
            });
            assert repo.transferOwnershipReady() && repo.collectionOf(10).size()==11;
            assert repo.displayVersion()==display && deadline.getLong(current.get(null))==oldDeadline;
            assert failed.getBoolean(null) && error.get(null).equals("unverified");

            // A genuine same-state renewal avoids reconstructing the profile.
            SystemClock.now=due.getLong(null);
            refresh.invoke(null,false);
            waitFor(() -> !queue.isEmpty());
            long newerIssued=System.currentTimeMillis();
            JSONObject renewed=signedTransfer(key,200,digest,1,newerIssued,new JSONArray());
            queue.remove().done(renewed,null);
            waitFor(() -> {
                try {return !loading.getBoolean(null);} catch (Exception e) {throw new RuntimeException(e);}
            });
            long renewedDeadline=deadline.getLong(current.get(null));
            assert renewedDeadline>oldDeadline && repo.displayVersion()==display;
            // A switch of Telegram accounts cannot change the contents of
            // the globally signed catalogue/proof or leak another owner's badge.
            org.telegram.messenger.UserConfig.selectedAccount=1;
            SystemClock.now+=2_000;
            refresh.invoke(null,true);
            waitFor(() -> !queue.isEmpty());
            queue.remove().done(renewed,null);
            waitFor(() -> {
                try {return !loading.getBoolean(null);} catch (Exception e) {throw new RuntimeException(e);}
            });
            assert deadline.getLong(current.get(null))==renewedDeadline;
            assert repo.collectionOf(10).size()==11 && repo.collectionOf(11).isEmpty();

            // Verified later ownership replaces, never mixes with, the old one.
            SupporterBadge orbit=new SupporterBadge(SupporterBadge.Kind.ORBIT,1,date);
            JSONObject moved=new JSONObject().put("origin",10L).put("caption",orbit.caption()).put("holder",11L)
                    .put("sequence",1).put("invalidated",0);
            JSONObject moveProof=signedTransfer(key,200,digest,2,newerIssued+1,new JSONArray().put(moved));
            refresh.invoke(null,true);
            waitFor(() -> !queue.isEmpty()); queue.remove().done(moveProof,null);
            waitFor(() -> repo.collectionOf(11).contains(orbit));
            assert repo.collectionOf(10).size()==10;
            // A replay of version 1 cannot restore the original owner.
            refresh.invoke(null,true);
            waitFor(() -> !queue.isEmpty()); queue.remove().done(renewed,null);
            waitFor(() -> {
                try {return !loading.getBoolean(null);} catch (Exception e) {throw new RuntimeException(e);}
            });
            assert repo.collectionOf(11).contains(orbit) && repo.collectionOf(10).size()==10;
            // Even a signed conflicting version 2 state is inadmissible.
            JSONObject conflicting=signedTransfer(key,200,digest,2,newerIssued+2,
                    new JSONArray().put(new JSONObject(moved.toString()).put("holder",12)));
            refresh.invoke(null,true);
            waitFor(() -> !queue.isEmpty()); queue.remove().done(conflicting,null);
            waitFor(() -> {
                try {return !loading.getBoolean(null);} catch (Exception e) {throw new RuntimeException(e);}
            });
            assert repo.collectionOf(11).contains(orbit) && repo.collectionOf(12).isEmpty();

            // A newer proof with a different catalogue cannot be combined
            // with old origins. Catalogue sync is requested immediately.
            JSONObject tombstone=new JSONObject(moved.toString()).put("invalidated",1);
            JSONObject newer=signedTransfer(key,201,nextDigest,3,newerIssued+3,new JSONArray().put(tombstone));
            refresh.invoke(null,true);
            waitFor(() -> !queue.isEmpty()); queue.remove().done(newer,null);
            waitFor(() -> !repo.transferOwnershipReady());
            assert repo.collectionOf(10).size()==7 && repo.collectionOf(11).isEmpty();
            Connection catalogueRead=request("GET");
            catalogueRead.respond(503,"offline");
            catalogueRead.worker.join(2000);
            assert !repo.transferOwnershipReady();
            waitFor(() -> {
                try {return !loading.getBoolean(null);} catch (Exception e) {throw new RuntimeException(e);}
            });
            assert failed.getBoolean(null) && error.get(null).equals("catalogue_mismatch");
            // The matching authoritative catalogue arrives; the tombstoned
            // seal remains absent and no former owner is restored.
            Object matching=snapshotCtor.newInstance(base,201L,15,true,entries);
            fingerprint.set(matching,nextDigest); install.invoke(repo,matching);
            assert repo.transferOwnershipReady() && repo.collectionOf(10).size()==10 && repo.collectionOf(11).isEmpty();
            long last=deadline.getLong(current.get(null));
            SystemClock.now=last+1;
            assert !repo.transferOwnershipReady() && repo.collectionOf(10).size()==7;
            refresh.invoke(null,true);
            waitFor(() -> !queue.isEmpty()); queue.remove().done(newer,null);
            waitFor(() -> {
                try {return !loading.getBoolean(null);} catch (Exception e) {throw new RuntimeException(e);}
            });
            assert !repo.transferOwnershipReady() && current.get(null)==null;
        } finally {
            ((ExecutorService)verifier.get(null)).shutdownNow();
        }
    }

    static void run(String scenario) throws Exception {
        String[] keys = BadgesCrypto.generateKeys();
        BadgesConfig.setKeys(keys[0], keys[1]);
        BadgesConfig.setRepo("test/badges");
        BadgesConfig.setToken("offline-fixture");
        base = signed(100, 51);
        replacement = signed(200, 52);
        long now = System.currentTimeMillis();
        BadgesConfig.setCachedJson(scenario.equals("damaged") || scenario.equals("etag-damaged") ? "{" : base);
        if (scenario.equals("etag-damaged") || scenario.equals("etag-304")) BadgesConfig.setEtag("previous");
        if (scenario.equals("start-only")) BadgesConfig.setAutoMinutes(0);
        BadgesConfig.setFetchedAt(switch (scenario) {
            case "expired" -> now - BadgesConfig.REFRESH_INTERVAL_MS - 1;
            case "future" -> now + BadgesConfig.REFRESH_INTERVAL_MS;
            default -> now;
        });
        var writes = ApplicationLoader.applicationContext.prefs.writes;
        writes.clear();
        if (scenario.equals("cold-edit")) repo.addBadge(-2, 31, "channel");
        repo.ensureStarted();
        Connection initial = request("GET");
        assert AndroidUtilities.delayed.size() == 1;
        if (scenario.equals("start-shared")) {
            repo.refresh(BadgesRepositoryTest::done);
            initial.respond(200, replacement);
            expect(true);
            check(52);
            return;
        }
        if (scenario.startsWith("etag-")) {
            boolean valid = scenario.equals("etag-304");
            assert Objects.equals(initial.getRequestProperty("If-None-Match"), valid ? "previous" : null);
            initial.respond(304, "");
            initial.worker.join(2000);
            assert !initial.worker.isAlive();
            assert (BadgesConfig.fetchedAt() > now) == valid;
            if (valid) check(51);
            assert initial.disconnected;
            return;
        }
        boolean firstRefresh = List.of("expired", "damaged", "future").contains(scenario);
        initial.respond(200, firstRefresh ? replacement : base);
        initial.worker.join(2000);
        assert !initial.worker.isAlive();
        writes.clear();
        if (firstRefresh) {
            check(52);
            assert requests.isEmpty();
            return;
        }
        if (scenario.equals("cold-edit")) {
            check(51);
            assert repo.get(-2).documentId == 31;
            return;
        }
        if (scenario.equals("experimental-seals-disabled")) {
            var date = java.time.LocalDate.parse("2026-12-30");
            var entries = new TreeMap<Long, BadgesRepository.Entry>();
            var original = new ArrayList<BadgesRepository.Badge>();
            var supporter = new SupporterBadge(1, date);
            original.add(new BadgesRepository.Badge(0, supporter.caption()));
            for (var kind : SupporterBadge.Kind.values()) if (kind.isModelCollectible()) {
                original.add(new BadgesRepository.Badge(0, new SupporterBadge(kind, 1, date).caption()));
            }
            entries.put(15L, new BadgesRepository.Entry(15, original));
            var snapshot = Class.forName("app.exteraless.badges.BadgesRepository$Snapshot");
            var ctor = snapshot.getDeclaredConstructor(String.class, long.class, int.class, boolean.class, TreeMap.class);
            ctor.setAccessible(true);
            var install = BadgesRepository.class.getDeclaredMethod("install", snapshot);
            install.setAccessible(true);
            install.invoke(repo, ctor.newInstance(base, 200L, 5, true, entries));
            var owner = BadgesConfig.class.getDeclaredField("officialSigningKey");
            owner.setAccessible(true); owner.set(null, true);
            BadgesConfig.setRepo("bodyaga1/materialless-badges");
            org.telegram.messenger.UserConfig.clientUserId = 15;
            assert repo.get(15).badges.size() == 5;
            assert repo.collectionOf(15).equals(List.of(supporter));
            assert repo.badgesOf(15).size() == 1;
            assert repo.adminRecipients().get(0).badges.size() == 1;
            assert repo.revocableSeals(repo.get(15)).equals(List.of(supporter));
            for (var kind : SupporterBadge.Kind.values()) if (kind.isModelCollectible()) {
                assert repo.collectibleOf(15, kind.displayId) == null;
                assert repo.nextFreeSealNumber(kind) == 2;
                assert repo.checkSealGrant(16, kind, 2, 0) == BadgesRepository.SealGrantStatus.INVALID;
                assert !repo.grantSupporter(16, new SupporterBadge(kind, 2, date), 0);
                assert !repo.grantAllSeals(16, List.of(new SupporterBadge(kind, 2, date)), 0, true);
            }
            assert repo.pendingRevision() == -1 && repo.get(15).badges.size() == 5;
            return;
        }
        if (scenario.equals("bulk-seal-grant")) {
            var date = java.time.LocalDate.parse("2026-12-30");
            var support = new SupporterBadge(1, date);
            var orbit = new SupporterBadge(SupporterBadge.Kind.ORBIT, 1, date);
            var tree = new SupporterBadge(SupporterBadge.Kind.TREE, 1, date);
            var pioneer = new SupporterBadge(SupporterBadge.Kind.PIONEER, 1, date);
            var gold = new SupporterBadge(SupporterBadge.Kind.SUPPORTER_GOLD, 1, date);
            assert !repo.grantAllSeals(15, List.of(support, orbit), 0, false);
            var owner = BadgesConfig.class.getDeclaredField("officialSigningKey");
            owner.setAccessible(true); owner.set(null, true);
            BadgesConfig.setRepo("bodyaga1/materialless-badges");
            org.telegram.messenger.UserConfig.clientUserId = 15;
            assert repo.grantSupporter(16, orbit, 0);
            long before = repo.pendingRevision();
            assert !repo.grantAllSeals(15, List.of(support, orbit), 0, false); // occupied serial
            assert !repo.grantAllSeals(15, List.of(support, pioneer), 0, false); // evidence not reviewed
            assert !repo.grantAllSeals(15, List.of(support, support), 0, true); // duplicate kind
            assert !repo.grantAllSeals(17, List.of(new SupporterBadge(0, date), gold), 0, true);
            assert repo.pendingRevision() == before && repo.get(15) == null && repo.get(17) == null;
            assert repo.addBadge(12, 88, "ordinary second");
            before = repo.pendingRevision();
            var orbit2 = new SupporterBadge(SupporterBadge.Kind.ORBIT, 2, date);
            assert !repo.grantAllSeals(12, List.of(support, orbit2), 0, false); // only one base slot
            assert repo.get(12).badges.size() == 2 && repo.pendingRevision() == before;
            assert repo.grantAllSeals(15, List.of(support, orbit2, tree, pioneer, gold), 0, true);
            assert repo.pendingRevision() == before + 1; // one atomic edit
            assert repo.get(15).badges.size() == 5 && repo.collectionOf(15).isEmpty();
            before = repo.pendingRevision();
            assert !repo.grantAllSeals(15, List.of(new SupporterBadge(2, date)), 0, true);
            assert repo.get(15).badges.size() == 5 && repo.pendingRevision() == before;
            assert repo.grantAllSeals(15, List.of(new SupporterBadge(SupporterBadge.Kind.CLAUDE_ORANGE, 0, date)), 0, false);
            assert repo.get(15).badges.size() == 6;
            return;
        }
        if (scenario.equals("seal-grant-preflight")) {
            var date = java.time.LocalDate.parse("2026-12-30");
            var kind = SupporterBadge.Kind.SUPPORTER;
            var one = new SupporterBadge(1, date);
            var two = new SupporterBadge(2, date);
            var entries = new TreeMap<Long, BadgesRepository.Entry>();
            entries.put(10L, new BadgesRepository.Entry(10, 0, one.caption()));
            entries.put(11L, new BadgesRepository.Entry(11, 0, two.caption()));
            entries.put(12L, new BadgesRepository.Entry(12, new ArrayList<>(List.of(
                    new BadgesRepository.Badge(101, "first"), new BadgesRepository.Badge(102, "second")))));
            entries.put(13L, new BadgesRepository.Entry(13, new ArrayList<>(List.of(
                    new BadgesRepository.Badge(103, "first"), new BadgesRepository.Badge(104, "second"),
                    new BadgesRepository.Badge(105, "third")))));
            var snapshot = Class.forName("app.exteraless.badges.BadgesRepository$Snapshot");
            var ctor = snapshot.getDeclaredConstructor(String.class, long.class, int.class, boolean.class, TreeMap.class);
            ctor.setAccessible(true);
            var install = BadgesRepository.class.getDeclaredMethod("install", snapshot);
            install.setAccessible(true);
            install.invoke(repo, ctor.newInstance(base, 200L, 5, true, entries));
            assert repo.checkSealGrant(12, kind, 2, 0) == BadgesRepository.SealGrantStatus.NOT_AUTHORIZED;
            var owner = BadgesConfig.class.getDeclaredField("officialSigningKey");
            owner.setAccessible(true);
            owner.set(null, true);
            BadgesConfig.setRepo("bodyaga1/materialless-badges");
            org.telegram.messenger.UserConfig.clientUserId = 15;
            var available = BadgesRepository.SealGrantStatus.AVAILABLE;
            assert repo.nextFreeSealNumber(kind) == 3;
            assert repo.nextFreeSealNumber(SupporterBadge.Kind.ORBIT) == 1;
            assert repo.checkSealGrant(12, kind, 2, 0) == BadgesRepository.SealGrantStatus.SERIAL_IN_USE;
            assert repo.checkSealGrant(12, kind, 0, 0) == BadgesRepository.SealGrantStatus.ZERO_RESERVED;
            assert repo.checkSealGrant(15, kind, 0, 0) == available;
            assert repo.checkSealGrant(12, kind, -1, 0) == BadgesRepository.SealGrantStatus.INVALID;
            assert repo.checkSealGrant(13, kind, 3, 0) == BadgesRepository.SealGrantStatus.NO_SLOT;
            assert repo.checkSealGrant(12, kind, 3, 0) == available;
            assert repo.pendingRevision() == -1; // read-only suggestions don't issue anything
            assert !repo.grantSupporter(12, two, 0);
            assert repo.grantSupporter(12, new SupporterBadge(3, date), 0);
            assert repo.collectionOf(12).isEmpty(); // unpublished grants remain unverified
            assert repo.nextFreeSealNumber(kind) == 4;
            assert repo.checkSealGrant(14, kind, 3, 0) == BadgesRepository.SealGrantStatus.SERIAL_IN_USE;
            assert repo.checkSealGrant(12, kind, 4, 0) == BadgesRepository.SealGrantStatus.DRAFT_PENDING;
            assert repo.removeBadge(repo.get(11), 0);
            assert repo.checkSealGrant(14, kind, 2, 0) == BadgesRepository.SealGrantStatus.SERIAL_IN_USE;
            assert repo.checkSealGrant(11, kind, 4, 0) == BadgesRepository.SealGrantStatus.ALREADY_ISSUED;
            assert repo.nextFreeSealNumber(kind) == 4; // uncommitted revocation doesn't release serial
            return;
        }
        if (scenario.equals("bulk-seal-revoke")) {
            var date = java.time.LocalDate.parse("2026-12-29");
            var seal = new SupporterBadge(42, date);
            var silver = new SupporterBadge(SupporterBadge.Kind.SUPPORTER_SILVER, 15, date);
            var entries = new TreeMap<Long, BadgesRepository.Entry>();
            entries.put(12L, new BadgesRepository.Entry(12, new ArrayList<>(List.of(
                    new BadgesRepository.Badge(101, "ordinary"),
                    new BadgesRepository.Badge(0, seal.caption()),
                    new BadgesRepository.Badge(0, silver.caption())))));
            var snapshot = Class.forName("app.exteraless.badges.BadgesRepository$Snapshot");
            var ctor = snapshot.getDeclaredConstructor(String.class, long.class, int.class, boolean.class, TreeMap.class);
            ctor.setAccessible(true);
            var install = BadgesRepository.class.getDeclaredMethod("install", snapshot);
            install.setAccessible(true);
            install.invoke(repo, ctor.newInstance(base, 200L, 5, true, entries));
            var shown = repo.get(12);
            assert repo.revocableSeals(shown).isEmpty();
            var owner = BadgesConfig.class.getDeclaredField("officialSigningKey");
            owner.setAccessible(true);
            owner.set(null, true);
            BadgesConfig.setRepo("bodyaga1/materialless-badges");
            org.telegram.messenger.UserConfig.clientUserId = 15;
            var confirmed = repo.revocableSeals(shown);
            assert confirmed.equals(List.of(seal, silver));
            assert repo.pendingRevision() == -1;
            assert repo.revocableSeal(shown, 0) == null;
            assert repo.revocableSeal(shown, 1).equals(seal);
            assert !repo.removeSingleSeal(shown, 1, silver);
            assert !repo.removeSingleSeal(shown, 0, seal);
            assert !repo.removeAllSeals(shown, List.of(seal));
            assert !repo.removeAllSeals(shown, List.of());
            assert repo.pendingRevision() == -1;
            assert repo.removeAllOrdinaryBadges(shown);
            assert repo.get(12).badges.size() == 2;
            assert !repo.removeAllSeals(shown, confirmed);
            assert !repo.removeSingleSeal(shown, 1, seal); // stale row index
            var current = repo.get(12);
            assert repo.addBadge(12, 102, "new ordinary");
            assert !repo.removeAllSeals(current, confirmed);
            current = repo.get(12);
            assert repo.removeSingleSeal(current, 0, seal);
            assert repo.get(12).badges.size() == 2;
            assert !repo.removeSingleSeal(current, 1, silver); // snapshot stale
            current = repo.get(12);
            assert repo.removeAllSeals(current, List.of(silver));
            assert repo.get(12).badges.size() == 1;
            assert repo.get(12).text.equals("new ordinary");
            assert !repo.removeAllSeals(current, confirmed);
            return;
        }
        if (scenario.equals("supporter-catalogue")) {
            SupporterBadge seal = new SupporterBadge(42, java.time.LocalDate.parse("2026-12-28"));
            String caption = seal.caption();
            assert caption.equals("materialless Supporter #0042 · 2026-12-28");
            assert SupporterBadge.parse(0, caption).equals(seal);
            assert SupporterBadge.parse(51, caption) == null;
            assert SupporterBadge.parse(0, caption.replace("2026-12-28", "2026-02-31")) == null;
            assert SupporterBadge.parse(0, caption.replace("0042", "00042")) == null;
            assert !repo.grantSupporter(13, seal); // local signing key cannot issue official support
            assert !repo.addBadge(13, 0, caption);
            assert !repo.addBadge(13, SupporterBadge.DISPLAY_ID, caption);

            JSONObject record = new JSONObject().put("id", 12).put("doc", 0).put("text", caption);
            JSONArray users = new JSONArray().put(record);
            String message = "materialless-badges-v1\n200\n12|0|" + caption + "\n";
            String catalog = new JSONObject().put("v", 1).put("updated", 200).put("users", users)
                    .put("sig", BadgesCrypto.sign(BadgesConfig.privateKey(), message)).toString();
            repo.refresh(BadgesRepositoryTest::done);
            request("GET").respond(200, catalog);
            expect(true);
            assert repo.supporterOf(12) == null;
            assert repo.badgesOf(12).isEmpty();
            assert BadgesController.INSTANCE.getApiBadgeSource().getBadge(12, true) == null;

            // Isolate the post-verification path using an authoritative fixture; no owner's private key.
            Class<?> clazz = Class.forName("app.exteraless.badges.BadgesRepository$Snapshot");
            var ctor = clazz.getDeclaredConstructor(String.class, long.class, int.class, boolean.class, TreeMap.class);
            ctor.setAccessible(true);
            var install = BadgesRepository.class.getDeclaredMethod("install", clazz);
            install.setAccessible(true);
            TreeMap<Long, BadgesRepository.Entry> entries = new TreeMap<>();
            entries.put(12L, new BadgesRepository.Entry(12, 0, caption));
            install.invoke(repo, ctor.newInstance(catalog, 201L, 15, true, entries));
            assert seal.equals(repo.supporterOf(12));
            assert repo.badgesOf(12).get(0).getDocumentId() == SupporterBadge.DISPLAY_ID;
            assert !repo.setBadge(repo.get(12), 0, 123, "fake edit");
            assert repo.supporterOf(12).equals(seal);
            entries.put(13L, new BadgesRepository.Entry(13, 0, caption));
            install.invoke(repo, ctor.newInstance(catalog, 202L, 15, true, entries));
            assert repo.supporterOf(12) == null && repo.supporterOf(13) == null;
            assert repo.badgesOf(12).isEmpty() && repo.badgesOf(13).isEmpty();
            entries.remove(13L);
            install.invoke(repo, ctor.newInstance(catalog, 203L, 15, true, entries));
            assert repo.removeBadge(repo.get(12), 0);
            assert repo.supporterOf(12) == null;
            install.invoke(repo, ctor.newInstance(catalog, 204L, 15, false, entries));
            assert repo.badgesOf(12).isEmpty();
            return;
        }
        if (scenario.equals("collectible-catalogue")) {
            var date = java.time.LocalDate.parse("2026-12-29");
            SupporterBadge support = new SupporterBadge(42, date);
            SupporterBadge tree = new SupporterBadge(SupporterBadge.Kind.TREE, 42, date);
            SupporterBadge orbit = new SupporterBadge(SupporterBadge.Kind.ORBIT, 42, date);
            assert support.caption().equals("materialless Supporter #0042 · 2026-12-29");
            assert tree.caption().equals(support.caption() + " · NewYear2027");
            assert orbit.caption().equals(support.caption() + " · Orbit");
            assert !tree.equals(orbit) && !tree.equals(support);
            JSONArray records = new JSONArray();
            StringBuilder signed = new StringBuilder("materialless-badges-v1\n200\n12");
            for (SupporterBadge badge : List.of(support, tree, orbit)) {
                assert badge.equals(SupporterBadge.parse(0, badge.caption()));
                assert SupporterBadge.Kind.fromDisplayId(badge.kind.displayId) == badge.kind;
                assert SupporterBadge.isDisplayId(badge.kind.displayId);
                assert SupporterBadge.reserved(0, badge.caption());
                assert SupporterBadge.reserved(badge.kind.displayId, "");
                assert SupporterBadge.parse(badge.kind.displayId, badge.caption()) == null;
                assert SupporterBadge.parse(0, badge.caption().replace("#0042", "#00042")) == null;
                assert !repo.grantSupporter(13, badge);
                assert !repo.addBadge(13, 0, badge.caption());
                assert !repo.addBadge(13, badge.kind.displayId, "fake");
                records.put(new JSONObject().put("doc", 0).put("text", badge.caption()));
                signed.append("|0|").append(badge.caption());
            }
            String unknown = support.caption() + " · Unreleased";
            assert SupporterBadge.reserved(0, unknown) && SupporterBadge.parse(0, unknown) == null;
            assert SupporterBadge.parse(0, tree.caption() + " ") == null;
            assert SupporterBadge.Kind.fromDisplayId(12) == null;
            assert !SupporterBadge.isDisplayId(0);
            signed.append("\n");
            JSONObject record = new JSONObject().put("id", 12).put("badges", records);
            String catalog = new JSONObject().put("v", 1).put("updated", 200).put("users", new JSONArray().put(record))
                    .put("sig", BadgesCrypto.sign(BadgesConfig.privateKey(), signed.toString())).toString();
            repo.refresh(BadgesRepositoryTest::done);
            request("GET").respond(200, catalog);
            expect(true);
            assert repo.badgesOf(12).isEmpty();
            assert repo.supporterOf(12) == null;
            assert repo.collectibleOf(12, tree.kind.displayId) == null;
            assert repo.collectibleOf(12, orbit.kind.displayId) == null;
            assert BadgesController.INSTANCE.getApiBadgeSource().getBadge(12, true) == null;

            // Post-verification fixture with all three varieties and overlapping
            // numbers. No real owner key, publication, or network is needed.
            Class<?> clazz = Class.forName("app.exteraless.badges.BadgesRepository$Snapshot");
            var ctor = clazz.getDeclaredConstructor(String.class, long.class, int.class, boolean.class, TreeMap.class);
            ctor.setAccessible(true);
            var install = BadgesRepository.class.getDeclaredMethod("install", clazz);
            install.setAccessible(true);
            var all = new ArrayList<BadgesRepository.Badge>();
            for (SupporterBadge badge : List.of(support, tree, orbit)) {
                all.add(new BadgesRepository.Badge(0, badge.caption()));
            }
            TreeMap<Long, BadgesRepository.Entry> entries = new TreeMap<>();
            entries.put(12L, new BadgesRepository.Entry(12, all));
            install.invoke(repo, ctor.newInstance(catalog, 201L, 15, true, entries));
            assert support.equals(repo.supporterOf(12));
            assert tree.equals(repo.collectibleOf(12, tree.kind.displayId));
            assert orbit.equals(repo.collectibleOf(12, orbit.kind.displayId));
            assert repo.collectibleOf(12, 12) == null;
            assert repo.badgesOf(12).stream().map(b -> b.getDocumentId()).toList()
                    .equals(List.of(support.kind.displayId, tree.kind.displayId, orbit.kind.displayId));
            assert repo.collectionOf(12).equals(List.of(support, tree, orbit));
            assert repo.firstCollectible(12).equals(support);
            assert repo.displayBadgesOf(12).size() == 1;
            var preferenceClass = Class.forName("app.exteraless.badges.SealPreferences");
            var choices = preferenceClass.getDeclaredField("choices");
            choices.setAccessible(true);
            // Presentation data is not an issuer, even if a service response contains
            // a real badge belonging to someone else or an incorrect serial.
            choices.set(null, Map.of(12L, tree, 13L, orbit));
            assert repo.firstCollectible(12).equals(tree);
            assert repo.displayBadgesOf(12).get(0).getDocumentId() == tree.kind.displayId;
            assert repo.profileCollectionOf(12).equals(List.of(support, tree, orbit));
            assert repo.profileBadgesOf(12).size() == 3;
            var profileChoices = preferenceClass.getDeclaredField("profileChoices");
            profileChoices.setAccessible(true);
            profileChoices.set(null, Map.of(12L, List.of(orbit, support), 13L, List.of(tree)));
            assert repo.profileCollectionOf(12).equals(List.of(tree, orbit, support));
            assert repo.profileBadgesOf(12).stream().map(b -> b.getDocumentId()).toList()
                    .equals(List.of(tree.kind.displayId, orbit.kind.displayId, support.kind.displayId));
            assert repo.firstCollectible(12).equals(tree);
            var hiddenNames = preferenceClass.getDeclaredField("hiddenNames");
            hiddenNames.setAccessible(true);
            var readyNames = preferenceClass.getDeclaredField("preferenceSnapshotReady");
            readyNames.setAccessible(true);
            readyNames.setBoolean(null, false);
            assert repo.firstCollectible(12) == null && repo.profileBadgesOf(12).isEmpty();
            assert repo.preferredCollectible(12).equals(tree) && repo.collectionOf(12).size() == 3;
            readyNames.setBoolean(null, true);
            hiddenNames.set(null, Set.of(12L));
            assert repo.firstCollectible(12) == null;
            assert repo.preferredCollectible(12).equals(tree);
            assert repo.displayBadgesOf(12).isEmpty() && repo.profileBadgesOf(12).isEmpty();
            assert repo.profileCollectionOf(12).isEmpty();
            assert repo.collectionOf(12).equals(List.of(support, tree, orbit));
            assert repo.badgesOf(12).size() == 3;
            assert choices.get(null).equals(Map.of(12L, tree, 13L, orbit));
            assert profileChoices.get(null).equals(Map.of(12L, List.of(orbit, support), 13L, List.of(tree)));
            hiddenNames.set(null, Set.of());
            assert repo.firstCollectible(12).equals(tree);
            assert repo.profileCollectionOf(12).equals(List.of(tree, orbit, support));
            assert repo.profileCollectionOf(13).isEmpty();
            profileChoices.set(null, Map.of(12L, List.of()));
            assert repo.profileCollectionOf(12).equals(List.of(tree));
            assert repo.profileBadgesOf(12).get(0).getDocumentId() == tree.kind.displayId && repo.displayBadgesOf(12).size() == 1;
            profileChoices.set(null, Map.of(12L, List.of(support, tree, orbit)));
            assert repo.collectionOf(12).size() == 3;
            assert repo.firstCollectible(13) == null && repo.collectionOf(13).isEmpty();
            choices.set(null, Map.of(12L, new SupporterBadge(SupporterBadge.Kind.ORBIT, 99, date)));
            assert repo.firstCollectible(12).equals(support);
            choices.set(null, Map.of(12L, tree));
            assert BadgesController.INSTANCE.getApiBadgeSource().getBadge(12, true) == null;
            assert !repo.setBadge(repo.get(12), 1, 123, "fake edit");

            // Same-kind serial collision across users invalidates that series
            // entry only. Other kinds with that number are still valid.
            entries.put(13L, new BadgesRepository.Entry(13, 0, tree.caption()));
            install.invoke(repo, ctor.newInstance(catalog, 202L, 15, true, entries));
            assert repo.collectibleOf(12, tree.kind.displayId) == null && repo.collectibleOf(13, tree.kind.displayId) == null;
            assert repo.firstCollectible(12).equals(support); // invalidated selection falls back
            assert repo.profileCollectionOf(12).equals(List.of(support, orbit));
            assert support.equals(repo.supporterOf(12));
            assert orbit.equals(repo.collectibleOf(12, orbit.kind.displayId));
            assert repo.badgesOf(12).size() == 2 && repo.badgesOf(13).isEmpty();

            // Even distinct serials of a kind on one peer are invalid; do not
            // hide the unrelated badge or fall through as a generic emoji.
            var impossible = new ArrayList<BadgesRepository.Badge>();
            impossible.add(new BadgesRepository.Badge(0, tree.caption()));
            impossible.add(new BadgesRepository.Badge(0, new SupporterBadge(SupporterBadge.Kind.TREE, 43, date).caption()));
            impossible.add(new BadgesRepository.Badge(0, orbit.caption()));
            entries.remove(13L);
            entries.put(12L, new BadgesRepository.Entry(12, impossible));
            install.invoke(repo, ctor.newInstance(catalog, 203L, 15, true, entries));
            assert repo.collectibleOf(12, tree.kind.displayId) == null;
            assert orbit.equals(repo.collectibleOf(12, orbit.kind.displayId));
            assert repo.badgesOf(12).size() == 1;

            entries.put(12L, new BadgesRepository.Entry(12, all));
            entries.put(14L, new BadgesRepository.Entry(14, 0, unknown));
            install.invoke(repo, ctor.newInstance(catalog, 204L, 15, true, entries));
            assert repo.badgesOf(14).isEmpty();

            // Simulate owner authorization only for the in-memory grant
            // admission tests. No signature is created with the real key.
            var owner = BadgesConfig.class.getDeclaredField("officialSigningKey");
            owner.setAccessible(true);
            owner.set(null, true);
            BadgesConfig.setRepo("bodyaga1/materialless-badges");
            assert BadgesConfig.canPublishClientAccess();
            assert !repo.grantSupporter(15, tree);
            assert !repo.grantSupporter(15, support);
            assert !repo.grantSupporter(15, orbit);
            assert !repo.grantSupporter(12, new SupporterBadge(SupporterBadge.Kind.TREE, 44, date));
            SupporterBadge tree44 = new SupporterBadge(SupporterBadge.Kind.TREE, 44, date);
            assert repo.grantSupporter(15, tree44);
            assert repo.collectibleOf(15, tree.kind.displayId) == null;
            assert repo.badgesOf(15).isEmpty();
            assert !repo.grantSupporter(15, new SupporterBadge(SupporterBadge.Kind.TREE, 45, date));
            assert !repo.grantSupporter(16, tree44);
            assert repo.grantSupporter(15, new SupporterBadge(44, date));
            assert repo.grantSupporter(15, new SupporterBadge(SupporterBadge.Kind.ORBIT, 44, date));
            assert !repo.addBadge(15, 123, "fourth");
            assert repo.removeBadge(repo.get(12), 1);
            assert repo.collectibleOf(12, tree.kind.displayId) == null;
            assert !repo.grantSupporter(16, tree); // pending revocation blocks the old serial
            assert support.equals(repo.supporterOf(12));
            assert orbit.equals(repo.collectibleOf(12, orbit.kind.displayId));

            install.invoke(repo, ctor.newInstance(catalog, 205L, 15, false, entries));
            assert repo.badgesOf(12).isEmpty();
            assert repo.collectibleOf(12, orbit.kind.displayId) == null;
            return;
        }
        if (scenario.equals("guitar-catalogue")) {
            var date = java.time.LocalDate.parse("2026-12-29");
            var owned = Arrays.stream(SupporterBadge.Kind.values()).filter(kind -> kind != SupporterBadge.Kind.PIONEER && kind != SupporterBadge.Kind.CLAUDE_ORANGE && !kind.isSupporterTier() && !kind.isModelCollectible()).map(kind -> new SupporterBadge(kind, 42, date)).toList();
            assert owned.size() == 6;
            for (SupporterBadge badge : owned) {
                assert badge.equals(SupporterBadge.parse(0, badge.caption()));
                assert !repo.grantSupporter(12, badge);
                assert !repo.addBadge(12, 0, badge.caption());
                assert !repo.addBadge(12, badge.kind.displayId, "fake");
            }
            assert owned.get(3).caption().endsWith(" · GuitarYui");
            assert owned.get(4).caption().endsWith(" · GuitarMio");
            assert owned.get(5).caption().endsWith(" · GuitarAzusa");
            assert !SupporterBadge.parse(0, owned.get(3).caption()).equals(owned.get(4));
            var owner = BadgesConfig.class.getDeclaredField("officialSigningKey");
            owner.setAccessible(true);
            owner.set(null, true);
            BadgesConfig.setRepo("bodyaga1/materialless-badges");
            for (SupporterBadge badge : owned) assert repo.grantSupporter(15, badge);
            assert repo.get(15).badges.size() == 6;
            assert BadgesRepository.legacyBadgeCount(repo.get(15)) == 3;
            assert !repo.addBadge(15, 123, "fourth");
            assert !repo.grantSupporter(15, new SupporterBadge(SupporterBadge.Kind.GUITAR_YUI, 43, date));
            assert !repo.grantSupporter(16, owned.get(3));
            assert repo.collectionOf(15).isEmpty(); // draft is not official ownership
            repo.setClientAccessDenied(15, true);
            assert repo.hasClientAccessRestriction(15);
            var publicationClass = Class.forName("app.exteraless.badges.BadgesRepository$Publication");
            var publicationCtor = publicationClass.getDeclaredConstructor(TreeMap.class, long.class, BadgesRepository.Result.class);
            publicationCtor.setAccessible(true);
            var entriesField = BadgesRepository.class.getDeclaredField("entries");
            entriesField.setAccessible(true);
            var buildSigned = BadgesRepository.class.getDeclaredMethod("buildSigned", publicationClass, long.class);
            buildSigned.setAccessible(true);
            String json = (String) buildSigned.invoke(null, publicationCtor.newInstance(entriesField.get(repo), 1L, null), 200L);
            JSONObject root = new JSONObject(json);
            JSONArray rows = root.getJSONArray("users");
            // Recompute exactly what a v1 legacy parser sees. It caps each
            // array at 3 and uses the signed, sorted ID rows.
            StringBuilder legacy = new StringBuilder("materialless-badges-v1\n200\n");
            long overflow = Long.MIN_VALUE + 2 * (1L << 52) + 15;
            boolean found = false;
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.getJSONObject(i);
                long id = row.getLong("id");
                JSONArray badges = row.getJSONArray("badges");
                assert badges.length() <= 3;
                legacy.append(id);
                for (int j = 0; j < Math.min(3, badges.length()); j++) {
                    JSONObject badge = badges.getJSONObject(j);
                    legacy.append('|').append(badge.getLong("doc")).append('|').append(badge.getString("text"));
                }
                if (id == overflow) {
                    found = true;
                    assert badges.length() == 3 && badges.getJSONObject(0).getString("text").endsWith("GuitarYui");
                }
                legacy.append('\n');
            }
            assert found && BadgesCrypto.verify(keys[0], legacy.toString(), root.getString("sig"));
            assert !BadgesRepository.validClientUserId(overflow);
            assert repo.get(overflow) == null && !repo.addBadge(overflow, 123, "fake");
            var parse = BadgesRepository.class.getDeclaredMethod("parse", String.class);
            parse.setAccessible(true);
            Object snapshot = parse.invoke(null, json);
            Class<?> clazz = snapshot.getClass();
            var parsedEntries = clazz.getDeclaredField("entries");
            parsedEntries.setAccessible(true);
            var merged = (TreeMap<Long, BadgesRepository.Entry>) parsedEntries.get(snapshot);
            assert merged.get(15L).badges.size() == 6 && !merged.containsKey(overflow);
            var ctor = clazz.getDeclaredConstructor(String.class, long.class, int.class, boolean.class, TreeMap.class);
            ctor.setAccessible(true);
            var install = BadgesRepository.class.getDeclaredMethod("install", clazz);
            install.setAccessible(true);
            install.invoke(repo, snapshot);
            assert repo.collectionOf(15).isEmpty(); // local signature is insufficient
            install.invoke(repo, ctor.newInstance(json, 201L, 15, true, merged));
            assert repo.collectionOf(15).equals(owned);
            assert repo.profileCollectionOf(15).equals(owned.subList(0, 3));
            assert repo.displayBadgesOf(15).size() == 1;
            var preferenceClass = Class.forName("app.exteraless.badges.SealPreferences");
            var choices = preferenceClass.getDeclaredField("choices");
            choices.setAccessible(true);
            choices.set(null, Map.of(15L, owned.get(5)));
            assert repo.firstCollectible(15).equals(owned.get(5));
            assert repo.displayBadgesOf(15).get(0).getDocumentId() == owned.get(5).kind.displayId;
            var profileChoices = preferenceClass.getDeclaredField("profileChoices");
            profileChoices.setAccessible(true);
            // A verified owner can explicitly select four in any order;
            // the main seal always has a slot beside the profile name.
            var four = List.of(owned.get(3), owned.get(0), owned.get(4), owned.get(5));
            var parseProfile = preferenceClass.getDeclaredMethod("parseProfile", JSONArray.class);
            parseProfile.setAccessible(true);
            var fourJson = new JSONArray(four.stream().map(SupporterBadge::caption).toList());
            assert four.equals(parseProfile.invoke(null, fourJson));
            assert parseProfile.invoke(null, new JSONArray(owned.stream().map(SupporterBadge::caption).toList())) == null;
            assert parseProfile.invoke(null, new JSONArray(List.of(four.get(0).caption(), four.get(0).caption()))) == null;
            assert parseProfile.invoke(null, new JSONArray(List.of("fake"))) == null;
            profileChoices.set(null, Map.of(15L, four, 16L, four));
            assert repo.profileCollectionOf(15).equals(four);
            assert repo.profileBadgesOf(15).stream().map(b -> b.getDocumentId()).toList()
                .equals(four.stream().map(b -> b.kind.displayId).toList());
            assert repo.firstCollectible(15).equals(owned.get(5));
            assert repo.displayBadgesOf(15).size() == 1;
            assert repo.profileCollectionOf(16).isEmpty();
            profileChoices.set(null, Map.of(15L, owned.subList(0, 4)));
            assert repo.profileCollectionOf(15).equals(List.of(owned.get(5), owned.get(0), owned.get(1), owned.get(2)));
            // Incorrect serial cannot appear even in a four-slot preference.
            var wrongSerial = new SupporterBadge(owned.get(3).kind, 999999, date);
            profileChoices.set(null, Map.of(15L, List.of(wrongSerial, owned.get(0), owned.get(4), owned.get(5))));
            assert repo.profileCollectionOf(15).equals(four.subList(1, 4));
            assert repo.isClientAccessDenied(15);
            assert repo.list().stream().noneMatch(entry -> entry.id == overflow);
            assert repo.addBadge(12, 123, "unrelated");
            String republished = (String) buildSigned.invoke(null, publicationCtor.newInstance(entriesField.get(repo), 2L, null), 201L);
            Object republishedSnapshot = parse.invoke(null, republished);
            var roundTrip = (TreeMap<Long, BadgesRepository.Entry>) parsedEntries.get(republishedSnapshot);
            assert roundTrip.get(15L).badges.stream().map(b -> b.text).toList().equals(owned.stream().map(SupporterBadge::caption).toList());
            assert roundTrip.get(12L).badges.size() == 2;
            assert roundTrip.containsKey(Long.MIN_VALUE + 15);
            // Even a validly signed malformed base record cannot grant a guitar;
            // nor can an ordinary badge or deny marker be injected in the extension.
            long malformedOverflow = Long.MIN_VALUE + 2 * (1L << 52) + 99;
            String malformed = "materialless-badges-v1\n203\n" + malformedOverflow +
                    "|0|materialless:client-access:denied|123|ordinary\n99|0|" + owned.get(3).caption() + "|51|legacy\n";
            JSONArray malformedRows = new JSONArray()
                    .put(new JSONObject().put("id", malformedOverflow).put("badges", new JSONArray()
                        .put(new JSONObject().put("doc", 0).put("text", "materialless:client-access:denied"))
                        .put(new JSONObject().put("doc", 123).put("text", "ordinary"))))
                    .put(new JSONObject().put("id", 99).put("badges", new JSONArray()
                        .put(new JSONObject().put("doc", 0).put("text", owned.get(3).caption()))
                        .put(new JSONObject().put("doc", 51).put("text", "legacy"))));
            Object malformedSnapshot = parse.invoke(null, new JSONObject().put("v", 1).put("updated", 203)
                    .put("users", malformedRows).put("sig", BadgesCrypto.sign(keys[1], malformed)).toString());
            var malformedMerged = (TreeMap<Long, BadgesRepository.Entry>) parsedEntries.get(malformedSnapshot);
            assert malformedMerged.size() == 1 && malformedMerged.get(99L).badges.size() == 1;
            assert malformedMerged.get(99L).documentId == 51;
            assert !repo.setBadge(repo.get(15), 3, 123, "fake edit");
            merged.put(16L, new BadgesRepository.Entry(16, 0, owned.get(3).caption()));
            install.invoke(repo, ctor.newInstance(json, 202L, 15, true, merged));
            assert repo.collectibleOf(15, owned.get(3).kind.displayId) == null;
            assert repo.collectibleOf(16, owned.get(3).kind.displayId) == null;
            assert repo.collectibleOf(15, owned.get(4).kind.displayId).equals(owned.get(4));
            assert repo.removeBadge(repo.get(15), 4);
            assert repo.collectibleOf(15, owned.get(4).kind.displayId) == null;
            assert !repo.grantSupporter(16, owned.get(4)); // pending revocation does not free serial
            // A full legacy row must not hide a chosen guitar behind the
            // drawable's pre-existing three-item visual limit.
            var extra = new ArrayList<BadgesRepository.Badge>();
            for (int i = 0; i < 3; i++) extra.add(new BadgesRepository.Badge(101 + i, "ordinary " + i));
            var guitars = owned.subList(3, 6).stream()
                    .map(guitar -> new SupporterBadge(guitar.kind, 88, date)).toList();
            for (SupporterBadge guitar : guitars) extra.add(new BadgesRepository.Badge(0, guitar.caption()));
            merged.put(17L, new BadgesRepository.Entry(17, extra));
            install.invoke(repo, ctor.newInstance(json, 204L, 15, true, merged));
            assert repo.badgesOf(17).size() == 6;
            choices.set(null, Map.of(17L, guitars.get(2)));
            assert repo.displayBadgesOf(17).stream().map(b -> b.getDocumentId()).toList()
                    .equals(List.of(guitars.get(2).kind.displayId, 101L, 102L));
            profileChoices.set(null, Map.of(17L, List.of(guitars.get(2), guitars.get(0), guitars.get(1))));
            assert repo.profileBadgesOf(17).stream().map(b -> b.getDocumentId()).toList()
                    .equals(List.of(guitars.get(2).kind.displayId, guitars.get(0).kind.displayId, guitars.get(1).kind.displayId));
            profileChoices.set(null, Map.of(17L, List.of()));
            assert repo.profileBadgesOf(17).stream().map(b -> b.getDocumentId()).toList().equals(List.of(guitars.get(2).kind.displayId, 101L, 102L));
            return;
        }
        if (scenario.equals("pioneer-catalogue")) {
            var date = java.time.LocalDate.parse("2026-12-29");
            SupporterBadge pioneer = new SupporterBadge(SupporterBadge.Kind.PIONEER, 0, date);
            assert pioneer.caption().equals("materialless Supporter #0000 · 2026-12-29 · Pioneer");
            assert pioneer.equals(SupporterBadge.parse(0, pioneer.caption()));
            assert SupporterBadge.Kind.fromDisplayId(Long.MIN_VALUE + 200) == SupporterBadge.Kind.PIONEER;
            assert !repo.grantSupporter(15, pioneer);
            assert !repo.grantPioneerAfterVerification(15, pioneer); // local key has no authority
            assert !repo.addBadge(15, 0, pioneer.caption());
            assert !repo.addBadge(15, pioneer.kind.displayId, "fake");
            var owner = BadgesConfig.class.getDeclaredField("officialSigningKey");
            owner.setAccessible(true);
            owner.set(null, true);
            BadgesConfig.setRepo("bodyaga1/materialless-badges");
            var all = Arrays.stream(SupporterBadge.Kind.values()).map(kind -> new SupporterBadge(kind, 0, date)).toList();
            assert all.size() == 15;
            assert SupporterBadge.Kind.fromDisplayId(Long.MIN_VALUE + 204) == SupporterBadge.Kind.CLAUDE_ORANGE;
            assert SupporterBadge.Kind.fromDisplayId(Long.MIN_VALUE + 203) == SupporterBadge.Kind.SUPPORTER_SILVER;
            org.telegram.messenger.UserConfig.clientUserId = 15;
            for (SupporterBadge badge : all.subList(0, 6)) {
                assert !repo.grantSupporter(15, badge);
                assert !repo.grantSupporter(16, badge, 0);
                assert repo.grantSupporter(15, badge, 0);
            }
            assert !repo.grantSupporter(15, pioneer); // generic grant cannot bypass reviewed route
            assert !repo.grantPioneerAfterVerification(15, all.get(0));
            assert !repo.grantPioneerAfterVerification(-15, pioneer);
            assert !repo.grantPioneerAfterVerification(15, pioneer);
            assert repo.grantPioneerAfterVerification(15, pioneer, 0);
            assert !repo.grantPioneerAfterVerification(15, new SupporterBadge(pioneer.kind, 72, date));
            assert !repo.grantPioneerAfterVerification(16, pioneer);
            for (SupporterBadge badge : all.subList(7, 15)) {
                assert badge.label().equals("#0000");
                assert badge.equals(SupporterBadge.parse(0, badge.caption()));
                assert !repo.addBadge(16, 0, badge.caption());
                assert repo.grantSupporter(15, badge, 0) == badge.kind.isAvailable();
                assert !repo.grantSupporter(16, badge);
                assert !repo.grantSupporter(15, new SupporterBadge(badge.kind, 1, date));
            }
            SupporterBadge silverOne = new SupporterBadge(SupporterBadge.Kind.SUPPORTER_SILVER, 1, date);
            assert repo.grantSupporter(16, silverOne, 0);
            assert !repo.grantSupporter(17, silverOne, 0);
            assert !repo.grantSupporter(16, all.get(9), 0);
            assert repo.removeBadge(repo.get(16), 0);
            assert repo.get(15).badges.size() == 11;
            assert BadgesRepository.legacyBadgeCount(repo.get(15)) == 3;
            assert repo.collectionOf(15).isEmpty(); // unpublished draft is not proof
            repo.setClientAccessDenied(15, true);
            var publicationClass = Class.forName("app.exteraless.badges.BadgesRepository$Publication");
            var publicationCtor = publicationClass.getDeclaredConstructor(TreeMap.class, long.class, BadgesRepository.Result.class);
            publicationCtor.setAccessible(true);
            var entriesField = BadgesRepository.class.getDeclaredField("entries");
            entriesField.setAccessible(true);
            var buildSigned = BadgesRepository.class.getDeclaredMethod("buildSigned", publicationClass, long.class);
            buildSigned.setAccessible(true);
            // Simulate records already issued by the previous beta; no new model grant is allowed.
            var historical = (TreeMap<Long, BadgesRepository.Entry>) entriesField.get(repo);
            var prior = new ArrayList<>(repo.get(15).badges);
            for (SupporterBadge badge : all.subList(11, 15)) prior.add(new BadgesRepository.Badge(0, badge.caption()));
            historical.put(15L, new BadgesRepository.Entry(15, prior));
            String json = (String) buildSigned.invoke(null, publicationCtor.newInstance(historical, 1L, null), 200L);
            JSONObject root = new JSONObject(json);
            JSONArray rows = root.getJSONArray("users");
            long pioneerRow = Long.MIN_VALUE + 3 * (1L << 52) + 15;
            long tierRow = Long.MIN_VALUE + 4 * (1L << 52) + 15;
            long guitarRow = Long.MIN_VALUE + 2 * (1L << 52) + 15;
            long claudeRow = Long.MIN_VALUE + 5 * (1L << 52) + 15;
            StringBuilder legacy = new StringBuilder("materialless-badges-v1\n200\n");
            boolean foundPioneer = false, foundGuitar = false, foundTier = false, foundClaude = false;
            int modelRows = 0;
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.getJSONObject(i);
                long id = row.getLong("id");
                JSONArray badges = row.getJSONArray("badges");
                assert badges.length() <= 3;
                legacy.append(id);
                for (int j = 0; j < Math.min(3, badges.length()); j++) {
                    JSONObject badge = badges.getJSONObject(j);
                    legacy.append('|').append(badge.getLong("doc")).append('|').append(badge.getString("text"));
                }
                legacy.append('\n');
                if (id == pioneerRow) {
                    foundPioneer = true;
                    assert badges.length() == 1 && badges.getJSONObject(0).getString("text").equals(pioneer.caption());
                }
                if (id == tierRow) {
                    foundTier = true;
                    assert badges.length() == 3;
                    assert badges.getJSONObject(0).getString("text").endsWith("SupporterGold");
                    assert badges.getJSONObject(1).getString("text").endsWith("SupporterDiamond");
                    assert badges.getJSONObject(2).getString("text").endsWith("SupporterSilver");
                }
                if (id == claudeRow) {
                    foundClaude = true;
                    assert badges.length() == 1 && badges.getJSONObject(0).getString("text").endsWith("ClaudeOrange");
                }
                if (id >= Long.MIN_VALUE + 6 * (1L << 52) + 15 && id <= Long.MIN_VALUE + 9 * (1L << 52) + 15) {
                    int slot = (int) ((id - (Long.MIN_VALUE + 6 * (1L << 52))) / (1L << 52));
                    assert badges.length() == 1 && badges.getJSONObject(0).getString("text").equals(all.get(11 + slot).caption());
                    assert repo.get(id) == null && !repo.addBadge(id, 123, "fake");
                    modelRows++;
                }
                if (id == guitarRow) {
                    foundGuitar = true;
                    assert badges.length() == 3;
                }
            }
            assert foundPioneer && foundGuitar && foundTier && foundClaude && modelRows == 4;
            assert BadgesCrypto.verify(keys[0], legacy.toString(), root.getString("sig"));
            assert repo.get(pioneerRow) == null && !repo.addBadge(pioneerRow, 123, "fake");
            var parse = BadgesRepository.class.getDeclaredMethod("parse", String.class);
            parse.setAccessible(true);
            Object snapshot = parse.invoke(null, json);
            Class<?> clazz = snapshot.getClass();
            var parsedEntries = clazz.getDeclaredField("entries");
            parsedEntries.setAccessible(true);
            var merged = (TreeMap<Long, BadgesRepository.Entry>) parsedEntries.get(snapshot);
            assert merged.get(15L).badges.size() == 15 && !merged.containsKey(tierRow) && !merged.containsKey(pioneerRow) && !merged.containsKey(guitarRow) && !merged.containsKey(claudeRow);
            var ctor = clazz.getDeclaredConstructor(String.class, long.class, int.class, boolean.class, TreeMap.class);
            ctor.setAccessible(true);
            var install = BadgesRepository.class.getDeclaredMethod("install", clazz);
            install.setAccessible(true);
            install.invoke(repo, snapshot);
            assert repo.collectibleOf(15, pioneer.kind.displayId) == null; // local signature insufficient
            install.invoke(repo, ctor.newInstance(json, 201L, 15, true, merged));
            assert repo.collectionOf(15).equals(all.subList(0, 11));
            assert repo.profileCollectionOf(15).size() == 3;
            assert repo.isClientAccessDenied(15);
            assert repo.list().stream().noneMatch(entry -> entry.id == pioneerRow);
            var preferenceClass = Class.forName("app.exteraless.badges.SealPreferences");
            var choices = preferenceClass.getDeclaredField("choices");
            choices.setAccessible(true);
            choices.set(null, Map.of(15L, pioneer, 16L, pioneer));
            assert repo.firstCollectible(15).equals(pioneer);
            assert repo.firstCollectible(16) == null;
            assert repo.displayBadgesOf(15).get(0).getDocumentId() == pioneer.kind.displayId;
            var profileChoices = preferenceClass.getDeclaredField("profileChoices");
            profileChoices.setAccessible(true);
            profileChoices.set(null, Map.of(15L, List.of(pioneer, all.get(4), all.get(5)), 16L, List.of(pioneer)));
            assert repo.profileCollectionOf(15).equals(List.of(pioneer, all.get(4), all.get(5)));
            profileChoices.set(null, Map.of(15L, List.of(pioneer, all.get(7), all.get(8), all.get(9))));
            assert repo.profileCollectionOf(15).equals(List.of(pioneer, all.get(7), all.get(8), all.get(9)));
            assert repo.profileCollectionOf(16).isEmpty();
            assert !repo.setBadge(repo.get(15), 6, 123, "fake edit");
            assert repo.addBadge(12, 123, "unrelated");
            String republished = (String) buildSigned.invoke(null, publicationCtor.newInstance(entriesField.get(repo), 2L, null), 201L);
            Object republishedSnapshot = parse.invoke(null, republished);
            var roundTrip = (TreeMap<Long, BadgesRepository.Entry>) parsedEntries.get(republishedSnapshot);
            assert roundTrip.get(15L).badges.size() == 15;
            assert roundTrip.containsKey(Long.MIN_VALUE + 15);
            // Wrong typed rows must not confer a Pioneer award.
            long malformedRow = Long.MIN_VALUE + 3 * (1L << 52) + 99;
            String malformed = "materialless-badges-v1\n203\n" + malformedRow + "|0|" + pioneer.caption()
                    + "|0|" + pioneer.caption() + "\n99|0|" + pioneer.caption() + "|51|legacy\n";
            JSONArray malformedRows = new JSONArray()
                    .put(new JSONObject().put("id", malformedRow).put("badges", new JSONArray()
                        .put(new JSONObject().put("doc", 0).put("text", pioneer.caption()))
                        .put(new JSONObject().put("doc", 0).put("text", pioneer.caption()))))
                    .put(new JSONObject().put("id", 99).put("badges", new JSONArray()
                        .put(new JSONObject().put("doc", 0).put("text", pioneer.caption()))
                        .put(new JSONObject().put("doc", 51).put("text", "legacy"))));
            Object badSnapshot = parse.invoke(null, new JSONObject().put("v", 1).put("updated", 203)
                    .put("users", malformedRows).put("sig", BadgesCrypto.sign(keys[1], malformed)).toString());
            var badMerged = (TreeMap<Long, BadgesRepository.Entry>) parsedEntries.get(badSnapshot);
            assert badMerged.size() == 1 && badMerged.get(99L).badges.size() == 1 && badMerged.get(99L).documentId == 51;
            // Model captions cannot bypass typed signed records or appear under the wrong type.
            long wrongModelRow = Long.MIN_VALUE + 6 * (1L << 52) + 99;
            String wrongModel = all.get(12).caption(); // TOTEM in crystal record
            String badModelCanonical = "materialless-badges-v1\n204\n" + wrongModelRow + "|0|" + wrongModel
                    + "\n99|0|" + all.get(11).caption() + "|51|legacy\n";
            JSONArray modelRowsMalformed = new JSONArray()
                    .put(new JSONObject().put("id", wrongModelRow).put("badges", new JSONArray()
                        .put(new JSONObject().put("doc", 0).put("text", wrongModel))))
                    .put(new JSONObject().put("id", 99).put("badges", new JSONArray()
                        .put(new JSONObject().put("doc", 0).put("text", all.get(11).caption()))
                        .put(new JSONObject().put("doc", 51).put("text", "legacy"))));
            Object badModelSnapshot = parse.invoke(null, new JSONObject().put("v", 1).put("updated", 204)
                    .put("users", modelRowsMalformed).put("sig", BadgesCrypto.sign(keys[1], badModelCanonical)).toString());
            var badModelMerged = (TreeMap<Long, BadgesRepository.Entry>) parsedEntries.get(badModelSnapshot);
            assert badModelMerged.size() == 1 && badModelMerged.get(99L).badges.size() == 1 && badModelMerged.get(99L).documentId == 51;
            merged.put(16L, new BadgesRepository.Entry(16, 0, pioneer.caption()));
            install.invoke(repo, ctor.newInstance(json, 202L, 15, true, merged));
            assert repo.collectibleOf(15, pioneer.kind.displayId) == null;
            assert repo.collectibleOf(16, pioneer.kind.displayId) == null;
            assert repo.collectibleOf(15, all.get(4).kind.displayId).equals(all.get(4));
            merged.remove(16L);
            install.invoke(repo, ctor.newInstance(json, 203L, 15, true, merged));
            // Revocation hides the award, but the serial is still reserved until
            // the signed owner catalogue publishes the change.
            int idx = 0;
            while (!repo.get(15).badges.get(idx).text.equals(pioneer.caption())) idx++;
            assert repo.removeBadge(repo.get(15), idx);
            assert repo.collectibleOf(15, pioneer.kind.displayId) == null;
            assert !repo.grantPioneerAfterVerification(16, pioneer);
            assert !repo.grantPioneerAfterVerification(15, pioneer, 0);
            TreeMap<Long, BadgesRepository.Entry> revokedEntries = new TreeMap<>(merged);
            revokedEntries.put(15L, repo.get(15));
            install.invoke(repo, ctor.newInstance(json, 204L, 15, true, revokedEntries));
            assert repo.grantPioneerAfterVerification(15, pioneer, 0);
            return;
        }
        if (scenario.equals("new-year-grants")) {
            Class<?> grantClass = Class.forName("app.exteraless.badges.NewYearGrant");
            var verify = grantClass.getDeclaredMethod("verify", JSONObject.class, String.class);
            verify.setAccessible(true);
            String[] issuer = BadgesCrypto.generateKeys();
            String date = "2026-12-31";
            String signed = "materialless-new-year-2027-v1\n37\n2\n" + date;
            JSONObject row = new JSONObject().put("telegram_user_id", 37L).put("serial", 2)
                    .put("issued_on", date).put("signature", BadgesCrypto.sign(issuer[1], signed));
            Object grant = verify.invoke(null, row, issuer[0]);
            assert grant != null;
            assert verify.invoke(null, row, "") == null;
            assert verify.invoke(null, row, keys[0]) == null;
            assert verify.invoke(null, new JSONObject(row.toString()).put("telegram_user_id", 38), issuer[0]) == null;
            assert verify.invoke(null, new JSONObject(row.toString()).put("serial", 3), issuer[0]) == null;
            assert verify.invoke(null, new JSONObject(row.toString()).put("issued_on", "2027-01-01"), issuer[0]) == null;
            for (String validDate : List.of("2027-01-07", "2027-01-08", "2027-01-14")) {
                assert verify.invoke(null, new JSONObject(row.toString()).put("issued_on", validDate)
                        .put("signature", BadgesCrypto.sign(issuer[1], "materialless-new-year-2027-v1\n37\n2\n" + validDate)), issuer[0]) != null;
            }
            for (String invalidDate : List.of("2026-12-30", "2027-01-15", "2026-12-28")) {
                assert verify.invoke(null, new JSONObject(row.toString()).put("issued_on", invalidDate)
                        .put("signature", BadgesCrypto.sign(issuer[1], "materialless-new-year-2027-v1\n37\n2\n" + invalidDate)), issuer[0]) == null;
            }
            assert verify.invoke(null, new JSONObject(row.toString()).put("serial", 1)
                    .put("signature", BadgesCrypto.sign(issuer[1], "materialless-new-year-2027-v1\n37\n1\n" + date)), issuer[0]) == null;
            assert verify.invoke(null, new JSONObject(row.toString()).put("signature",
                    BadgesCrypto.sign(issuer[1], "materialless-badges-v1\n37\n2\n" + date)), issuer[0]) == null;
            Class<?> claims = Class.forName("app.exteraless.badges.NewYearClaims");
            var campaignStart = claims.getDeclaredField("START");
            var campaignEnd = claims.getDeclaredField("END");
            campaignStart.setAccessible(true);
            campaignEnd.setAccessible(true);
            long start = java.time.Instant.parse("2026-12-31T00:00:00Z").toEpochMilli();
            long end = java.time.Instant.parse("2027-01-15T00:00:00Z").toEpochMilli();
            assert campaignStart.getLong(null) == start && campaignEnd.getLong(null) == end;
            var updateStatus = claims.getDeclaredMethod("updateStatus", JSONObject.class);
            updateStatus.setAccessible(true);
            var serverTime = claims.getDeclaredField("serverTime");
            serverTime.setAccessible(true);
            updateStatus.invoke(null, new JSONObject().put("starts_at", start)
                    .put("ends_at", java.time.Instant.parse("2027-01-08T00:00:00Z").toEpochMilli())
                    .put("server_time", start).put("configured", true));
            assert serverTime.getLong(null) == 0; // stale Worker deadline is not trusted
            updateStatus.invoke(null, new JSONObject().put("starts_at", start).put("ends_at", end)
                    .put("server_time", start).put("configured", true));
            assert serverTime.getLong(null) == start;
            var merge = claims.getDeclaredMethod("merge", List.class, boolean.class);
            merge.setAccessible(true);
            assert Boolean.TRUE.equals(merge.invoke(null, List.of(grant), false));
            SupporterBadge tree = new SupporterBadge(SupporterBadge.Kind.TREE, 2, java.time.LocalDate.parse(date));
            assert repo.get(37) == null; // not injected into the offline owner's signed catalogue
            assert repo.list().stream().noneMatch(entry -> entry.id == 37);
            var display = repo.adminRecipients().stream().filter(entry -> entry.id == 37).findFirst().orElseThrow();
            assert display.badges.size() == 1 && display.badges.get(0).text.equals(tree.caption());
            assert tree.equals(repo.adminCampaignTree(37));
            assert repo.get(37) == null && repo.pendingRevision() < 0;

            assert tree.equals(repo.collectibleOf(37, tree.kind.displayId));
            assert tree.equals(repo.firstCollectible(37));
            assert repo.collectionOf(37).equals(List.of(tree));
            assert repo.profileCollectionOf(37).equals(List.of(tree));
            assert repo.displayBadgesOf(37).get(0).getDocumentId() == tree.kind.displayId;
            assert repo.profileBadgesOf(37).get(0).getDocumentId() == tree.kind.displayId;
            assert repo.supporterOf(37) == null;
            assert repo.collectibleOf(37, SupporterBadge.Kind.ORBIT.displayId) == null;
            // Another signed claim with the same serial or another serial for the
            // same owner is rejected rather than replacing an immutable grant.
            for (long[] duplicate : new long[][]{{38, 2}, {37, 3}}) {
                JSONObject bad = new JSONObject(row.toString()).put("telegram_user_id", duplicate[0]).put("serial", duplicate[1])
                        .put("signature", BadgesCrypto.sign(issuer[1], "materialless-new-year-2027-v1\n" + duplicate[0]
                                + "\n" + duplicate[1] + "\n" + date));
                Object conflict = verify.invoke(null, bad, issuer[0]);
                assert conflict != null;
                assert Boolean.FALSE.equals(merge.invoke(null, List.of(conflict), false));
                assert tree.equals(repo.collectibleOf(37, tree.kind.displayId));
                assert repo.collectionOf(38).isEmpty();
            }
            // An authoritative legacy/manual catalogue claim has priority.
            Class<?> snapshot = Class.forName("app.exteraless.badges.BadgesRepository$Snapshot");
            var constructor = snapshot.getDeclaredConstructor(String.class, long.class, int.class, boolean.class, TreeMap.class);
            constructor.setAccessible(true);
            var install = BadgesRepository.class.getDeclaredMethod("install", snapshot);
            install.setAccessible(true);
            TreeMap<Long, BadgesRepository.Entry> entries = new TreeMap<>();
            SupporterBadge legacy = new SupporterBadge(SupporterBadge.Kind.TREE, 1, java.time.LocalDate.parse("2026-12-28"));
            entries.put(12L, new BadgesRepository.Entry(12, 0, legacy.caption()));
            entries.put(38L, new BadgesRepository.Entry(38, 0, tree.caption()));
            install.invoke(repo, constructor.newInstance(base, 201L, 15, true, entries));
            assert legacy.equals(repo.collectibleOf(12, tree.kind.displayId));
            assert repo.collectibleOf(37, tree.kind.displayId) == null;
            assert repo.displayBadgesOf(37).isEmpty();
            return;
        }
        if (scenario.equals("access-restrictions-list")) {
            Class<?> snapshot = Class.forName("app.exteraless.badges.BadgesRepository$Snapshot");
            var constructor = snapshot.getDeclaredConstructor(String.class, long.class, int.class, boolean.class, TreeMap.class);
            constructor.setAccessible(true);
            var install = BadgesRepository.class.getDeclaredMethod("install", snapshot);
            install.setAccessible(true);
            String denial = "materialless:client-access:denied";
            TreeMap<Long, BadgesRepository.Entry> entries = new TreeMap<>();
            entries.put(Long.MIN_VALUE + 42, new BadgesRepository.Entry(Long.MIN_VALUE + 42, 0, denial));
            entries.put(Long.MIN_VALUE + 12, new BadgesRepository.Entry(Long.MIN_VALUE + 12, 0, denial));
            entries.put(Long.MIN_VALUE + 22, new BadgesRepository.Entry(Long.MIN_VALUE + 22, 42, denial)); // malformed
            entries.put(31L, new BadgesRepository.Entry(31, 0, denial)); // not an access record
            install.invoke(repo, constructor.newInstance(base, 201L, 15, true, entries));
            var list = repo.clientAccessRestrictions();
            assert list.size() == 2 && list.get(0).userId == 12 && list.get(1).userId == 42;
            assert list.get(0).published && list.get(0).denied && !list.get(0).pending();
            assert repo.list().size() == 1;
            assert repo.get(Long.MIN_VALUE + 42) == null;
            boolean immutable = false;
            try { list.clear(); } catch (UnsupportedOperationException e) { immutable = true; }
            assert immutable;
            var owner = BadgesConfig.class.getDeclaredField("officialSigningKey");
            owner.setAccessible(true);
            owner.set(null, true);
            BadgesConfig.setRepo("bodyaga1/materialless-badges");
            assert BadgesConfig.canPublishClientAccess();
            repo.setClientAccessDenied(12, false);
            repo.setClientAccessDenied(23, true);
            repo.setClientAccessDenied(-1, true);
            list = repo.clientAccessRestrictions();
            assert list.size() == 3 && list.get(0).userId == 12 && list.get(1).userId == 23 && list.get(2).userId == 42;
            assert list.get(0).published && !list.get(0).denied && list.get(0).pending();
            assert !list.get(1).published && list.get(1).denied && list.get(1).pending();
            assert repo.isClientAccessDenied(12) && !repo.isClientAccessDenied(23);
            owner.set(null, false);
            list = repo.clientAccessRestrictions(); // no privileged draft visibility
            assert list.size() == 2 && list.get(0).denied && list.get(0).published && !list.get(0).pending();
            return;
        }
        if (scenario.equals("transfer-refresh")) {
            exerciseTransferRefresh();
            return;
        }
        if (scenario.equals("transfer-proof")) {
            Class<?> proofClass = Class.forName("app.exteraless.badges.SealTransferProof");
            var pinField = proofClass.getDeclaredField("ISSUER_PUBLIC_KEY");
            pinField.setAccessible(true);
            String pin = (String) pinField.get(null), privateKey = System.getProperty("materialless.fixture.transfer");
            assert !pin.isEmpty() && !pin.equals(BadgesConfig.OWNER_PUBLIC_KEY);
            var verify = proofClass.getDeclaredMethod("verify", JSONObject.class, String.class, long.class);
            verify.setAccessible(true);
            Class<?> ledgerClass = Class.forName("app.exteraless.badges.SealTransferLedger");
            Class<?> verifiedClass = Class.forName("app.exteraless.badges.SealTransferLedger$Verified");
            var verifiedCtor=verifiedClass.getDeclaredConstructor(proofClass,long.class);
            verifiedCtor.setAccessible(true);
            var current=ledgerClass.getDeclaredField("current"); current.setAccessible(true);
            Class<?> snapshotClass=Class.forName("app.exteraless.badges.BadgesRepository$Snapshot");
            var snapshotCtor=snapshotClass.getDeclaredConstructor(String.class,long.class,int.class,boolean.class,TreeMap.class);
            snapshotCtor.setAccessible(true);
            var fingerprint=snapshotClass.getDeclaredField("fingerprint"); fingerprint.setAccessible(true);
            var install=BadgesRepository.class.getDeclaredMethod("install",snapshotClass); install.setAccessible(true);
            long catalogueRevision=200, issued=System.currentTimeMillis(), expires=issued+90_000;
            String digest="a".repeat(64), changedDigest="b".repeat(64);
            var date=java.time.LocalDate.parse("2026-12-29");
            SupporterBadge orbit=new SupporterBadge(SupporterBadge.Kind.ORBIT,1,date);
            SupporterBadge guitar=new SupporterBadge(SupporterBadge.Kind.GUITAR_YUI,1,date);
            SupporterBadge tree=new SupporterBadge(SupporterBadge.Kind.TREE,1,date);
            SupporterBadge supporter=new SupporterBadge(4,date);
            TreeMap<Long,BadgesRepository.Entry> entries=new TreeMap<>();
            ArrayList<BadgesRepository.Badge> source=new ArrayList<>();
            for(SupporterBadge seal:List.of(orbit,guitar,tree,supporter))source.add(new BadgesRepository.Badge(0, seal.caption()));
            entries.put(10L,new BadgesRepository.Entry(10,source));
            SupporterBadge reserved=new SupporterBadge(SupporterBadge.Kind.ORBIT,0,date);
            SupporterBadge gold=new SupporterBadge(SupporterBadge.Kind.SUPPORTER_GOLD,0,date);
            entries.put(14L,new BadgesRepository.Entry(14,0,reserved.caption()));
            source.add(new BadgesRepository.Badge(0,gold.caption()));
            entries.put(10L,new BadgesRepository.Entry(10,source));
            Object snap=snapshotCtor.newInstance(base,catalogueRevision,15,true,entries);
            fingerprint.set(snap,digest);install.invoke(repo,snap);
            // Cold start with a configured issuer never trusts the origin alone.
            assert repo.collectibleOf(10,orbit.kind.displayId)==null && repo.collectibleOf(10,guitar.kind.displayId)==null;
            assert repo.collectibleOf(10,tree.kind.displayId).equals(tree) && repo.supporterOf(10).equals(supporter);
            assert repo.collectibleOf(14,reserved.kind.displayId).equals(reserved) && repo.collectibleOf(10,gold.kind.displayId).equals(gold);
            assert repo.badgesOf(14).get(0).getDocumentId()==reserved.kind.displayId;

            String prefix="materialless-seal-transfer-v1\n"+catalogueRevision+"\n"+digest+"\n";
            JSONObject empty=new JSONObject().put("revision",catalogueRevision).put("catalogue",digest).put("version",1)
                    .put("issued",issued).put("expires",expires).put("rows",new JSONArray())
                    .put("signature",BadgesCrypto.sign(privateKey,prefix+"1\n"+issued+"\n"+expires+"\n"));
            Object initialProof=verify.invoke(null,empty,pin,issued);
            assert initialProof!=null;
            current.set(null,verifiedCtor.newInstance(initialProof,SystemClock.elapsedRealtime()+60_000));
            assert orbit.equals(repo.collectibleOf(10,orbit.kind.displayId)) && guitar.equals(repo.collectibleOf(10,guitar.kind.displayId));
            var ownerKey = BadgesConfig.class.getDeclaredField("officialSigningKey");
            ownerKey.setAccessible(true);
            ownerKey.set(null, true);
            BadgesConfig.setRepo("bodyaga1/materialless-badges");
            var originalEntry = repo.get(10);
            assert repo.revocableSeal(originalEntry, 0).equals(orbit);
            assert repo.revocableSeal(originalEntry, 1).equals(guitar);

            JSONObject movedOrbit=new JSONObject().put("origin",10L).put("caption",orbit.caption()).put("holder",11L).put("sequence",1).put("invalidated",0);
            JSONObject movedGuitar=new JSONObject().put("origin",10L).put("caption",guitar.caption()).put("holder",12L).put("sequence",1).put("invalidated",0);
            // Same lexical order as SQL ORDER BY asset.
            String lines="10|"+guitar.caption()+"|12|1|0\n10|"+orbit.caption()+"|11|1|0\n";
            JSONObject moved=new JSONObject(empty.toString()).put("version",2).put("rows",new JSONArray().put(movedGuitar).put(movedOrbit))
                    .put("signature",BadgesCrypto.sign(privateKey,prefix+"2\n"+issued+"\n"+expires+"\n"+lines));
            Object movedProof=verify.invoke(null,moved,pin,issued);
            assert movedProof!=null;
            assert verify.invoke(null,moved,BadgesConfig.OWNER_PUBLIC_KEY,issued)==null;
            assert verify.invoke(null,moved,pin,expires)==null;
            assert verify.invoke(null,new JSONObject(moved.toString()).put("catalogue",changedDigest),pin,issued)==null;
            JSONObject tampered=new JSONObject(moved.toString());
            tampered.getJSONArray("rows").getJSONObject(1).put("holder",13);
            assert verify.invoke(null,tampered,pin,issued)==null;
            // A correctly signed but out-of-scope Tree grant is still rejected.
            JSONObject wrong=new JSONObject(empty.toString()).put("version",2)
                    .put("rows",new JSONArray().put(new JSONObject(movedOrbit.toString()).put("caption",tree.caption())))
                    .put("signature",BadgesCrypto.sign(privateKey,prefix+"2\n"+issued+"\n"+expires+"\n10|"+tree.caption()+"|11|1|0\n"));
            assert verify.invoke(null,wrong,pin,issued)==null;
            // PIONEER (including when the separate enum is merged) is not in this issuer's scope.
            String pioneer=tree.caption().replace("NewYear2027","Pioneer");
            wrong.put("rows",new JSONArray().put(new JSONObject(movedOrbit.toString()).put("caption",pioneer)))
                    .put("signature",BadgesCrypto.sign(privateKey,prefix+"2\n"+issued+"\n"+expires+"\n10|"+pioneer+"|11|1|0\n"));
            assert verify.invoke(null,wrong,pin,issued)==null;
            for (String caption: List.of(reserved.caption(),gold.caption(),new SupporterBadge(SupporterBadge.Kind.SUPPORTER_DIAMOND,0,date).caption(),new SupporterBadge(SupporterBadge.Kind.SUPPORTER_SILVER,0,date).caption())) {
                wrong.put("rows",new JSONArray().put(new JSONObject(movedOrbit.toString()).put("caption",caption)))
                    .put("signature",BadgesCrypto.sign(privateKey,prefix+"2\n"+issued+"\n"+expires+"\n10|"+caption+"|11|1|0\n"));
                assert verify.invoke(null,wrong,pin,issued)==null;
            }
            String anotherOrbit=new SupporterBadge(SupporterBadge.Kind.ORBIT,2,date).caption();
            JSONObject conflict=new JSONObject(movedOrbit.toString()).put("origin",14).put("caption",anotherOrbit);
            JSONObject duplicates=new JSONObject(moved.toString()).put("rows",new JSONArray().put(movedOrbit).put(conflict))
                    .put("signature",BadgesCrypto.sign(privateKey,prefix+"2\n"+issued+"\n"+expires+"\n10|"+orbit.caption()+"|11|1|0\n14|"+anotherOrbit+"|11|1|0\n"));
            assert verify.invoke(null,duplicates,pin,issued)==null;
            current.set(null,verifiedCtor.newInstance(movedProof,SystemClock.elapsedRealtime()+60_000));
            assert repo.collectibleOf(10,orbit.kind.displayId)==null && repo.collectibleOf(10,guitar.kind.displayId)==null;
            assert orbit.equals(repo.collectibleOf(11,orbit.kind.displayId)) && guitar.equals(repo.collectibleOf(12,guitar.kind.displayId));
            assert repo.collectionOf(10).containsAll(List.of(tree,supporter));
            assert repo.collectionOf(11).equals(List.of(orbit)) && repo.profileCollectionOf(12).equals(List.of(guitar));
            assert repo.displayBadgesOf(11).get(0).getDocumentId()==orbit.kind.displayId;
            assert repo.profileBadgesOf(12).get(0).getDocumentId()==guitar.kind.displayId;
            assert repo.badgesOf(10).stream().noneMatch(b->b.getDocumentId()==orbit.kind.displayId || b.getDocumentId()==guitar.kind.displayId);
            // An ownership change after the acknowledgement but before the
            // action must prevent BOTH single revoke and legacy direct editing.
            assert repo.revocableSeal(originalEntry, 0) == null;
            assert !repo.removeSingleSeal(originalEntry, 0, orbit);
            assert !repo.removeBadge(originalEntry, 1);
            repo.removeBadge(10, 0);
            assert repo.get(10).badges.size() == source.size();
            assert orbit.equals(repo.collectibleOf(11,orbit.kind.displayId));
            // Expired or mismatched proof hides ALL transferable seals, never
            // falling back to an old original owner.
            current.set(null,verifiedCtor.newInstance(movedProof,SystemClock.elapsedRealtime()-1));
            assert repo.collectibleOf(10,orbit.kind.displayId)==null && repo.collectibleOf(11,orbit.kind.displayId)==null;
            entries.remove(10L);
            Object revoked=snapshotCtor.newInstance(base,201L,15,true,entries);
            fingerprint.set(revoked,changedDigest);install.invoke(repo,revoked);
            current.set(null,verifiedCtor.newInstance(movedProof,SystemClock.elapsedRealtime()+60_000));
            assert repo.collectibleOf(11,orbit.kind.displayId)==null && repo.collectibleOf(12,guitar.kind.displayId)==null;
            // Even a new signature anchored to a current catalogue cannot
            // resurrect a root absent from the authoritative catalogue.
            JSONObject absent=new JSONObject(moved.toString()).put("revision",201).put("catalogue",changedDigest).put("version",3)
                    .put("signature",BadgesCrypto.sign(privateKey,"materialless-seal-transfer-v1\n201\n"+changedDigest+"\n3\n"+issued+"\n"+expires+"\n"+lines));
            Object absentProof=verify.invoke(null,absent,pin,issued);assert absentProof!=null;
            current.set(null,verifiedCtor.newInstance(absentProof,SystemClock.elapsedRealtime()+60_000));
            assert repo.collectibleOf(11,orbit.kind.displayId)==null && repo.collectibleOf(12,guitar.kind.displayId)==null;
            return;
        }
        if (scenario.equals("local-key-client-access")) {
            long key = Long.MIN_VALUE + 12;
            String value = "materialless:client-access:denied";
            JSONObject record = new JSONObject().put("id", key).put("doc", 0).put("text", value);
            String message = "materialless-badges-v1\n200\n" + key + "|0|" + value + "\n";
            String catalog = new JSONObject().put("v", 1).put("updated", 200).put("users", new JSONArray().put(record))
                    .put("sig", BadgesCrypto.sign(BadgesConfig.privateKey(), message)).toString();
            repo.refresh(BadgesRepositoryTest::done);
            request("GET").respond(200, catalog);
            expect(true);

            assert !repo.isClientAccessDenied(12);
            assert repo.clientAccessRestrictions().isEmpty();
            assert repo.list().isEmpty();
            assert repo.get(key) == null && repo.badgesOf(key).isEmpty();
            assert !repo.addBadge(key, 1, "badge");
            repo.setClientAccessDenied(13, true);
            assert !repo.hasClientAccessRestriction(13);
            assert repo.pendingRevision() == -1;
            return;
        }
        if (scenario.startsWith("menu-") || scenario.startsWith("grant-")) {
            new BadgeMenuTest().run(scenario);
            return;
        }
        switch (scenario) {
            case "confirmed", "changed-since-confirm", "failed-reload", "edit-while-reloading" -> {
                repo.put(12, 64, "pending");
                long revision = repo.pendingRevision();
                assert revision >= 0;
                if (scenario.equals("changed-since-confirm")) repo.put(12, 65, "another");
                repo.refresh(revision, BadgesRepositoryTest::done);
                if (!scenario.equals("changed-since-confirm")) {
                    Connection get = request("GET");
                    if (scenario.equals("edit-while-reloading")) repo.put(12, 65, "another");
                    get.respond(scenario.equals("failed-reload") ? 503 : 200, replacement);
                }
                boolean accepted = scenario.equals("confirmed");
                expect(accepted);
                assert requests.isEmpty();
                check(accepted ? 52 : scenario.equals("failed-reload") ? 64 : 65);
                assert (repo.pendingRevision() == -1) == accepted;
            }
            case "start-only", "auto-refresh", "long-session" -> {
                SystemClock.now += BadgesConfig.REFRESH_INTERVAL_MS + 1000;
                AndroidUtilities.delayed.remove().run();
                assert AndroidUtilities.delayed.size() == 1;
                if (scenario.equals("start-only")) {
                    assert requests.poll(100, TimeUnit.MILLISECONDS) == null;
                    return;
                }
                Connection tick = request("GET");
                tick.respond(200, replacement);
                tick.worker.join(2000);
                check(52);
            }
            case "listener" -> {
                int[] notified = {0};
                long initialVersion = repo.displayVersion();
                BadgesRepository.Listener listener = () -> {
                    assert Thread.currentThread() == ui;
                    notified[0]++;
                };
                repo.addListener(listener);
                repo.addListener(listener);
                for (String json : new String[]{base, replacement, replacement}) {
                    repo.refresh(BadgesRepositoryTest::done);
                    request("GET").respond(200, json);
                    expect(true);
                }
                assert notified[0] == 1;
                assert repo.displayVersion() == initialVersion + 1;
                repo.removeListener(listener);
                repo.put(12, 9, "new");
                assert AndroidUtilities.ui.isEmpty();
                assert repo.displayVersion() == initialVersion + 2;
            }
            case "snapshot-dto" -> {
                repo.badgesOf(12).get(0).setText("external mutation");
                assert repo.badgesOf(12).get(0).getText().equals("кофе");
            }
            case "dirty-refresh" -> {
                repo.remove(12);
                repo.refresh(BadgesRepositoryTest::done);
                expect(false);
                assert requests.isEmpty() && repo.get(12) == null;
            }
            case "late-publish" -> {
                repo.refresh(BadgesRepositoryTest::done);
                Connection late = request("GET");
                repo.put(12, 63, "new");
                repo.publish(BadgesRepositoryTest::done);
                request("GET").existing(base);
                Connection put = request("PUT");
                put.respond(200, "{}");
                expect(true);
                late.respond(200, replacement);
                expect(false);
                check(63);
                assert BadgesConfig.cachedJson().equals(put.uploaded());
            }
            case "publish-create", "publish-no-content", "publish-error", "publish-retry" -> {
                repo.put(12, 80, "one");
                repo.publish(BadgesRepositoryTest::done);
                Connection get = request("GET");
                if (scenario.equals("publish-create")) {
                    get.respond(404, "");
                    Connection put = request("PUT");
                    assert !put.requestBody().has("sha");
                    put.respond(201, "{}");
                    expect(true);
                    assert get.disconnected && put.disconnected;
                } else {
                    get.respond(scenario.equals("publish-no-content") ? 200 : 503, "{\"sha\":\"unread\"}");
                    expect(false);
                    assert get.disconnected && requests.isEmpty();
                    check(80);
                    if (scenario.equals("publish-retry")) {
                        repo.publish(BadgesRepositoryTest::done);
                        request("GET").existing(base);
                        request("PUT").respond(200, "{}");
                        expect(true);
                        check(80);
                    }
                }
            }
            case "fresh" -> {
                check(51);
                assert requests.poll(100, TimeUnit.MILLISECONDS) == null;
            }
            case "snapshot" -> {
                repo.list().get(0).badges.clear();
                repo.get(12).badges.clear();
                assert repo.get(12).badges.size() == 1;
                assert repo.addBadge(12, 99, "new");
                check(51);
            }
            case "limit" -> {
                assert repo.addBadge(12, 22, "two");
                assert repo.addBadge(12, 23, "three");
                assert !repo.addBadge(12, 24, "four");
                repo.removeBadge(12, 0);
                check(22);
                repo.removeBadge(12, 1);
                repo.removeBadge(12, 0);
                assert repo.badgesOf(12).isEmpty() && repo.get(12) == null;
            }
            case "shared", "shared-error" -> {
                repo.refresh(BadgesRepositoryTest::done);
                Connection get = request("GET");
                repo.refresh(BadgesRepositoryTest::done);
                boolean ok = scenario.equals("shared");
                get.respond(ok ? 200 : 503, replacement);
                expect(ok, ok);
                check(ok ? 52 : 51);
                assert requests.isEmpty();
            }
            case "same-signed-revision" -> {
                repo.refresh(BadgesRepositoryTest::done);
                request("GET").respond(200, new JSONObject(base).toString(2));
                expect(true); check(51);
            }
            case "reject-old", "unchanged-time", "invalid", "truncated", "edit", "remove", "retry", "atomic-cache",
                 "close-refresh", "close-error", "close-read-error" -> {
                repo.refresh(BadgesRepositoryTest::done);
                Connection get = request("GET");
                if (scenario.equals("edit")) repo.setBadge(12, 0, 61, "mine");
                if (scenario.equals("remove")) repo.remove(12);
                get.failRead = scenario.equals("close-read-error");
                get.respond(scenario.equals("close-error") ? 404 : 200, switch (scenario) {
                    case "reject-old" -> signed(90, 15);
                    case "unchanged-time" -> signed(100, 15);
                    case "invalid" -> replacement.replace("кофе", "tea");
                    case "retry", "truncated" -> "{";
                    default -> replacement;
                });
                boolean ok = scenario.equals("atomic-cache") || scenario.equals("close-refresh");
                expect(ok);
                if (scenario.equals("remove")) assert repo.get(12) == null;
                else check(ok ? 52 : scenario.equals("edit") ? 61 : 51);
                assert BadgesConfig.cachedJson().equals(ok ? replacement : base);
                if (scenario.equals("atomic-cache")) assert writes.equals(List.of(Set.of("cache_json", "fetched_at", "etag", "remote_auto_minutes"))) : writes;
                if (scenario.startsWith("close-")) assert get.disconnected && (get.getResponseCode() == 404 || get.closed);
                if (scenario.equals("retry")) {
                    repo.refresh(BadgesRepositoryTest::done);
                    request("GET").respond(200, replacement);
                    expect(true);
                    check(52);
                }
            }
            case "publish", "publish-failure", "close-publish", "during-publish", "after-publish",
                 "queued-edits", "changed-branch", "remote-changed" -> {
                repo.addBadge(12, 76, "\nhello|world ");
                repo.publish(BadgesRepositoryTest::done);
                Connection get = request("GET");
                if (scenario.equals("changed-branch")) BadgesConfig.setBranch("other");
                if (scenario.equals("queued-edits")) {
                    repo.setBadge(12, 0, 71, "second");
                    repo.publish(BadgesRepositoryTest::done);
                }
                if (scenario.equals("during-publish")) {
                    repo.refresh(BadgesRepositoryTest::done);
                    expect(false);
                    assert requests.isEmpty();
                }
                get.existing(scenario.equals("remote-changed") ? replacement : base);
                if (scenario.equals("remote-changed")) {
                    expect(false);
                    assert requests.isEmpty() && BadgesConfig.cachedJson().equals(base);
                    return;
                }
                Connection put = request("PUT");
                assert put.requestBody().getString("branch").equals("main");
                assert put.requestBody().getString("sha").equals("before");
                String json = put.uploaded();
                JSONObject first = new JSONObject(json).getJSONArray("users").getJSONObject(0);
                assert first.getLong("doc") == 51 && first.getString("text").equals("кофе");
                assert first.getJSONArray("badges").getJSONObject(1).getString("text").equals("hello world");
                boolean ok = !scenario.equals("publish-failure");
                put.respond(ok ? 200 : 409, "{}");
                expect(ok);
                assert BadgesConfig.cachedJson().equals(ok ? json : base);
                if (scenario.equals("close-publish")) assert get.closed && get.disconnected && put.disconnected;
                if (scenario.equals("queued-edits")) {
                    request("GET").existing(json);
                    Connection next = request("PUT");
                    assert new JSONObject(next.uploaded()).getJSONArray("users").getJSONObject(0).getLong("doc") == 71;
                    next.respond(200, "{}");
                    expect(true);
                    assert BadgesConfig.cachedJson().equals(next.uploaded());
                    check(71);
                }
                if (scenario.equals("after-publish")) {
                    repo.refresh(BadgesRepositoryTest::done);
                    request("GET").respond(200, base);
                    expect(false);
                    assert repo.badgesOf(12).size() == 2 && BadgesConfig.cachedJson().equals(json);
                }
            }
            default -> throw new AssertionError(scenario);
        }
    }

    public static void main(String[] args) throws Exception {
        URL.setURLStreamHandlerFactory(protocol -> protocol.equals("https") ? new URLStreamHandler() {
            protected URLConnection openConnection(URL url) {return new Connection(url);}
        } : null);
        // Most catalogue-only fixtures start with a previously confirmed, empty
        // legacy preference snapshot. The cold-start gate itself is tested above.
        var preferences = Class.forName("app.exteraless.badges.SealPreferences");
        var ready = preferences.getDeclaredField("preferenceSnapshotReady");
        ready.setAccessible(true);
        ready.setBoolean(null, true);
        try {run(args[0]);} catch (Throwable t) {t.printStackTrace(); System.exit(1);}
    }
}
