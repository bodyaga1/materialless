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
            assert repo.profileCollectionOf(12).equals(List.of(orbit, support));
            assert repo.profileBadgesOf(12).stream().map(b -> b.getDocumentId()).toList()
                    .equals(List.of(orbit.kind.displayId, support.kind.displayId));
            assert repo.firstCollectible(12).equals(tree);
            assert repo.profileCollectionOf(13).isEmpty();
            profileChoices.set(null, Map.of(12L, List.of()));
            assert repo.profileBadgesOf(12).isEmpty() && repo.displayBadgesOf(12).size() == 1;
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
        try {run(args[0]);} catch (Throwable t) {t.printStackTrace(); System.exit(1);}
    }
}
