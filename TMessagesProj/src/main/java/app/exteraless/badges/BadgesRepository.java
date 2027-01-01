package app.exteraless.badges;

import android.os.SystemClock;
import android.util.Base64;

import com.exteragram.messenger.api.dto.BadgeDTO;
import com.exteragram.messenger.api.model.ProfileStatus;
import com.exteragram.messenger.badges.BadgesController;
import com.exteragram.messenger.badges.source.BadgeInfo;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Список бейджей: подписанный JSON с user_id -> (id кастомного эмодзи, текст).
 * Клиенты читают и проверяют подпись, владелец через экран «Бейджи» меняет список и коммитит файл в GitHub.
 */
public final class BadgesRepository {

    public static final BadgesRepository INSTANCE = new BadgesRepository();

    public interface Result {
        void done(boolean ok, String message);
    }

    public interface Listener {
        void onBadgesChanged();
    }

    /** Legacy signed catalogue and chat badge-slot limit. Never enlarge the v1 wire record. */
    public static final int MAX_BADGES = 3;
    /** A fourth owned seal is an explicit profile choice, independent of chat badges. */
    public static final int MAX_PROFILE_SEALS = 4;
    private static boolean isGuitar(Badge badge) {
        SupporterBadge seal = SupporterBadge.parse(badge.documentId, badge.text);
        return seal != null && seal.kind.isGuitar();
    }

    private static boolean isPioneer(Badge badge) {
        SupporterBadge seal = SupporterBadge.parse(badge.documentId, badge.text);
        return seal != null && seal.kind == SupporterBadge.Kind.PIONEER;
    }

    private static boolean isSupporterTier(Badge badge) {
        SupporterBadge seal = SupporterBadge.parse(badge.documentId, badge.text);
        return seal != null && seal.kind.isSupporterTier();
    }

    private static boolean isClaudeOrange(Badge badge) {
        SupporterBadge seal = SupporterBadge.parse(badge.documentId, badge.text);
        return seal != null && seal.kind == SupporterBadge.Kind.CLAUDE_ORANGE;
    }

    private static boolean isModelCollectible(Badge badge) {
        SupporterBadge seal = SupporterBadge.parse(badge.documentId, badge.text);
        return seal != null && seal.kind.isModelCollectible();
    }

    /** Legacy ordinary/collectible slots remain independent from dedicated seal records. */
    public static int legacyBadgeCount(Entry entry) {
        if (entry == null) return 0;
        int count = 0;
        for (Badge badge : entry.badges) if (!isGuitar(badge) && !isPioneer(badge) && !isSupporterTier(badge) && !isClaudeOrange(badge) && !isModelCollectible(badge)) count++;
        return count;
    }

    public static final class Badge {
        public final long documentId;
        public final String text;

        public Badge(long documentId, String text) {
            this.documentId = documentId;
            this.text = clean(text);
        }
    }

    public static boolean isAvailableBadge(Badge badge) {
        SupporterBadge seal = SupporterBadge.parse(badge.documentId, badge.text);
        return seal == null || seal.kind.isAvailable();
    }

    public static final class Entry {
        public final long id;
        public final ArrayList<Badge> badges;
        /** Первый бейдж: для старых мест, где показывается один. */
        public final long documentId;
        public final String text;

        public Entry(long id, long documentId, String text) {
            this(id, single(documentId, text));
        }

        public Entry(long id, ArrayList<Badge> badges) {
            this.id = id;
            this.badges = new ArrayList<>(badges);
            this.documentId = badges.isEmpty() ? 0 : badges.get(0).documentId;
            this.text = badges.isEmpty() ? "" : badges.get(0).text;
        }

        private static ArrayList<Badge> single(long documentId, String text) {
            ArrayList<Badge> list = new ArrayList<>();
            list.add(new Badge(documentId, text));
            return list;
        }
    }

    private static final String SIGN_PREFIX = "materialless-badges-v1";

    // A reserved range outside Telegram peer IDs keeps the catalog readable by older clients.
    private static final long CLIENT_USER_ID_LIMIT = 1L << 52;
    // Keep each signed v1 wire record at three badges so installed v1 clients
    // verify the same canonical bytes. A disjoint range holds guitar seals.
    private static final long OVERFLOW_BASE = Long.MIN_VALUE + 2 * CLIENT_USER_ID_LIMIT;
    private static final long PIONEER_BASE = Long.MIN_VALUE + 3 * CLIENT_USER_ID_LIMIT;

    private static final long SUPPORTER_TIER_BASE = Long.MIN_VALUE + 4 * CLIENT_USER_ID_LIMIT;

    private static final long CLAUDE_ORANGE_BASE = Long.MIN_VALUE + 5 * CLIENT_USER_ID_LIMIT;

    private static final long MODEL_BASE = Long.MIN_VALUE + 6 * CLIENT_USER_ID_LIMIT;

    private static boolean isModelRecord(long id) {
        return id >= MODEL_BASE && id < MODEL_BASE + 4 * CLIENT_USER_ID_LIMIT;
    }

    private static long modelRecordBase(SupporterBadge.Kind kind) {
        return MODEL_BASE + switch (kind) {
            case END_CRYSTAL -> 0L;
            case TOTEM -> CLIENT_USER_ID_LIMIT;
            case SKIPPY -> 2 * CLIENT_USER_ID_LIMIT;
            case GOLDEN_APPLE -> 3 * CLIENT_USER_ID_LIMIT;
            default -> throw new IllegalArgumentException("Invalid model seal");
        };
    }

    private static boolean isClaudeOrangeRecord(long id) {
        return id >= CLAUDE_ORANGE_BASE && id < CLAUDE_ORANGE_BASE + CLIENT_USER_ID_LIMIT;
    }

    private static boolean isSupporterTierRecord(long id) {
        return id >= SUPPORTER_TIER_BASE && id < SUPPORTER_TIER_BASE + CLIENT_USER_ID_LIMIT;
    }

    private static boolean isGuitarRecord(long id) {
        return id >= OVERFLOW_BASE && id < OVERFLOW_BASE + CLIENT_USER_ID_LIMIT;
    }

    private static boolean isPioneerRecord(long id) {
        return id >= PIONEER_BASE && id < PIONEER_BASE + CLIENT_USER_ID_LIMIT;
    }

    private static boolean isOverflowRecord(long id) {
        return isGuitarRecord(id) || isPioneerRecord(id) || isSupporterTierRecord(id) || isClaudeOrangeRecord(id) || isModelRecord(id);
    }

    private static long overflowOwner(long id) {
        return id - (isModelRecord(id) ? MODEL_BASE + (id - MODEL_BASE) / CLIENT_USER_ID_LIMIT * CLIENT_USER_ID_LIMIT : isClaudeOrangeRecord(id) ? CLAUDE_ORANGE_BASE : isSupporterTierRecord(id) ? SUPPORTER_TIER_BASE : isPioneerRecord(id) ? PIONEER_BASE : OVERFLOW_BASE);
    }

    private static boolean isInternalRecord(long id) {
        return isAccessRecord(id) || isOverflowRecord(id);
    }
    private static final String CLIENT_ACCESS_DENIED = "materialless:client-access:denied";

    private final HashSet<Long> deniedClientUsers = new HashSet<>();
    private final HashMap<Long, EnumMap<SupporterBadge.Kind, SupporterBadge>> officialSupporters = new HashMap<>();
    private String officialCatalogueFingerprint = "";
    private long officialCatalogueRevision;
    private SealTransferProof cachedTransferProof;
    private final HashMap<Long, EnumMap<SupporterBadge.Kind, SupporterBadge>> transferOwners = new HashMap<>();
    private final TreeMap<Long, Entry> entries = new TreeMap<>();
    private final ArrayDeque<Publication> publications = new ArrayDeque<>();
    private Download download;
    private boolean started;
    private boolean dirty;
    private long revision;
    private long updated;
    private String verifiedJson;
    private String verifiedFingerprint = "";
    private long lastCheck;
    private volatile long displayVersion;
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Runnable autoTick = new Runnable() {
        @Override
        public void run() {
            synchronized (BadgesRepository.this) {
                long interval = BadgesConfig.refreshIntervalMs();
                if (interval > 0 && !dirty && download == null && publications.isEmpty()
                        && SystemClock.elapsedRealtime() - lastCheck >= interval) {
                    refresh(null);
                }
            }
            SealPreferences.refresh();
            SealShowcases.refresh();
            NewYearClaims.refresh();
            SealTransferLedger.refresh();
            AndroidUtilities.runOnUIThread(this, 30_000);
        }
    };

    private BadgesRepository() {
    }

    private static String clean(String text) {
        return text == null ? "" : text.replace('\n', ' ').replace('\r', ' ').replace('|', ' ').trim();
    }

    private void initialize() {
        if (started) return;
        started = true;
        try {
            Snapshot cached = parse(BadgesConfig.cachedJson());
            install(cached);
        } catch (Exception ignored) {
            // Only a verified cache can be used with a conditional request.
        }
        refresh(null);
        SealPreferences.refresh();
        SealShowcases.refresh();
        NewYearClaims.refresh();
        SealTransferLedger.refresh();
        AndroidUtilities.runOnUIThread(autoTick, 30_000);
    }

    public synchronized void ensureStarted() {
        initialize();
    }

    public void addListener(Listener listener) {
        listeners.addIfAbsent(listener);
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    public long displayVersion() {
        return displayVersion;
    }

    private void notifyChanged() {
        displayVersion++;
        if (listeners.isEmpty()) return;
        AndroidUtilities.runOnUIThread(() -> {
            for (Listener listener : listeners) listener.onBadgesChanged();
        });
    }

    public synchronized ArrayList<Entry> list() {
        ensureStarted();
        ArrayList<Entry> result = new ArrayList<>(entries.size());
        for (Entry e : entries.values()) {
            if (!isInternalRecord(e.id)) result.add(new Entry(e.id, e.badges));
        }
        return result;
    }

    /** Presentation only. Campaign grants come from their independently signed issuer;
     * never insert them into entries, the editable owner catalogue or publication queue. */
    public synchronized ArrayList<Entry> adminRecipients() {
        ensureStarted();
        TreeMap<Long, Entry> display = new TreeMap<>();
        for (Entry entry : list()) {
            ArrayList<Badge> visible = new ArrayList<>(entry.badges);
            visible.removeIf(badge -> !isAvailableBadge(badge));
            if (!visible.isEmpty()) display.put(entry.id, new Entry(entry.id, visible));
        }
        for (long id : NewYearClaims.owners()) {
            SupporterBadge tree = campaignTree(id);
            if (tree == null) continue;
            Entry manual = display.get(id);
            ArrayList<Badge> badges = manual == null ? new ArrayList<>() : new ArrayList<>(manual.badges);
            badges.add(new Badge(0, tree.caption()));
            display.put(id, new Entry(id, badges));
        }
        return new ArrayList<>(display.values());
    }

    public synchronized SupporterBadge adminCampaignTree(long id) {
        ensureStarted();
        return campaignTree(id);
    }

    public void refreshCampaignClaims() {
        NewYearClaims.retry();
    }

    /** All issued badges, including the independent guitar set; empty if none. */
    public synchronized List<BadgeDTO> badgesOf(long id) {
        ensureStarted();
        if (isInternalRecord(id)) return Collections.emptyList();
        Entry e = entries.get(id);
        ArrayList<BadgeDTO> result = new ArrayList<>(e == null ? 1 : e.badges.size() + 1);
        boolean hasTree = false;
        for (Badge b : e == null ? Collections.<Badge>emptyList() : e.badges) {
            if (SupporterBadge.reserved(b.documentId, b.text)) {
                SupporterBadge supporter = SupporterBadge.parse(b.documentId, b.text);
                if (supporter != null && supporter.kind.isAvailable() && supporter.equals(verifiedSupporter(id, supporter.kind))
                        && !(SealTransferProof.configured() && SealTransferProof.transferable(supporter))) {
                    result.add(new BadgeDTO(supporter.kind.displayId, supporter.caption()));
                    hasTree |= supporter.kind == SupporterBadge.Kind.TREE;
                }
            } else {
                result.add(new BadgeDTO(b.documentId, b.text));
            }
        }
        if (!hasTree) {
            SupporterBadge tree = campaignTree(id);
            if (tree != null) result.add(new BadgeDTO(tree.kind.displayId, tree.caption()));
        }
        SealTransferProof proof = transferProof();
        if (SealTransferProof.configured()) for (SupporterBadge.Kind kind : SupporterBadge.Kind.availableKinds()) {
            if (!SealTransferProof.transferable(kind)) continue;
            SupporterBadge seal = transferredCollectible(id, kind, proof);
            if (seal != null) result.add(new BadgeDTO(seal.kind.displayId, seal.caption()));
        }
        return Collections.unmodifiableList(result);
    }

    public synchronized Entry get(long userId) {
        ensureStarted();
        if (isInternalRecord(userId)) return null;
        Entry e = entries.get(userId);
        return e == null ? null : new Entry(e.id, e.badges);
    }

    /** Only the official signed snapshot, not an unsaved edit or local/plugin badge, confers support status. */
    public synchronized SupporterBadge supporterOf(long id) {
        return collectibleOf(id, SupporterBadge.DISPLAY_ID);
    }

    public synchronized SupporterBadge collectibleOf(long id, long displayId) {
        initialize();
        SupporterBadge.Kind kind = SupporterBadge.Kind.fromDisplayId(displayId);
        return kind == null ? null : collectibleOf(id, kind, transferProof());
    }

    private SupporterBadge collectibleOf(long id, SupporterBadge.Kind kind, SealTransferProof proof) {
        if (!kind.isAvailable()) return null;
        SupporterBadge verified = verifiedSupporter(id, kind);
        if (SealTransferProof.configured() && SealTransferProof.transferable(kind)
                && (verified == null || verified.number != 0)) return transferredCollectible(id, kind, proof);
        Entry current = entries.get(id);
        if (verified != null && current != null) {
            for (Badge badge : current.badges) {
                if (verified.equals(SupporterBadge.parse(badge.documentId, badge.text))) return verified;
            }
        }
        return kind == SupporterBadge.Kind.TREE ? campaignTree(id) : null;
    }

    public synchronized boolean transferOwnershipReady() {
        return !SealTransferProof.configured() || transferProof() != null;
    }

    private SealTransferProof transferProof() {
        return SealTransferLedger.current(officialCatalogueFingerprint, officialCatalogueRevision);
    }

    // A public proof must never roll a known newer signed owner catalogue
    // backwards. An unsigned/local-only catalogue does not establish a fence.
    synchronized boolean transferCatalogueObsolete(SealTransferProof proof) {
        return !officialCatalogueFingerprint.isEmpty() && (proof.revision < officialCatalogueRevision
                || proof.revision == officialCatalogueRevision && !proof.catalogue.equals(officialCatalogueFingerprint));
    }

    private SupporterBadge transferredCollectible(long id, SupporterBadge.Kind kind, SealTransferProof proof) {
        // An expired, incomplete or mismatched overlay never shows an original
        // source and a new holder from different snapshots.
        if (proof == null) return null;
        if (cachedTransferProof != proof) {
            cachedTransferProof = proof;
            transferOwners.clear();
            HashSet<String> duplicates = new HashSet<>();
            for (var origin : officialSupporters.entrySet()) {
                Entry source = entries.get(origin.getKey());
                if (source == null) continue;
                for (SupporterBadge seal : origin.getValue().values()) {
                    if (!SealTransferProof.transferable(seal)) continue;
                    boolean stillPresent = false;
                    for (Badge badge : source.badges) if (seal.equals(SupporterBadge.parse(badge.documentId, badge.text))) {
                        stillPresent = true;
                        break;
                    }
                    if (!stillPresent) continue;
                    long holder = proof.holder(origin.getKey(), seal);
                    if (!validClientUserId(holder)) continue;
                    SupporterBadge reserved = verifiedSupporter(holder, seal.kind);
                    if (reserved != null && reserved.number == 0) continue;
                    String slot = holder + "|" + seal.kind;
                    EnumMap<SupporterBadge.Kind, SupporterBadge> owned = transferOwners.computeIfAbsent(holder,
                            ignored -> new EnumMap<>(SupporterBadge.Kind.class));
                    // Even a conflicting signed overlay never displays two
                    // same-kind seals for the recipient.
                    if (duplicates.contains(slot)) continue;
                    if (owned.put(seal.kind, seal) != null) {
                        owned.remove(seal.kind);
                        duplicates.add(slot);
                    }
                }
            }
        }
        EnumMap<SupporterBadge.Kind, SupporterBadge> owned = transferOwners.get(id);
        return owned == null ? null : owned.get(kind);
    }

    private SupporterBadge campaignTree(long id) {
        if (verifiedSupporter(id, SupporterBadge.Kind.TREE) != null) return null;
        SupporterBadge tree = NewYearClaims.owned(id);
        if (tree == null) return null;
        // The offline owner's authoritative catalogue takes precedence over the
        // limited campaign issuer, including in the event of a legacy collision.
        for (EnumMap<SupporterBadge.Kind, SupporterBadge> byKind : officialSupporters.values()) {
            SupporterBadge signed = byKind.get(SupporterBadge.Kind.TREE);
            if (signed != null && signed.number == tree.number) return null;
        }
        return tree;
    }

    synchronized void presentationChanged() {
        notifyChanged();
    }

    public synchronized List<SupporterBadge> collectionOf(long id) {
        initialize();
        SealTransferProof proof = transferProof();
        ArrayList<SupporterBadge> result = new ArrayList<>();
        for (SupporterBadge.Kind kind : SupporterBadge.Kind.availableKinds()) {
            SupporterBadge badge = collectibleOf(id, kind, proof);
            if (badge != null) result.add(badge);
        }
        return Collections.unmodifiableList(result);
    }

    public boolean showcaseReady() { return SealShowcases.ready(); }

    public boolean showcaseHidden(long owner) {
        SealShowcases.Choice choice = SealShowcases.choice(owner);
        return choice != null && choice.hidden();
    }

    public synchronized List<SupporterBadge> orbitSealsOf(long id) {
        List<SupporterBadge> owned = collectionOf(id);
        SealShowcases.Choice choice = SealShowcases.choice(id);
        if (!SealShowcases.ready() || choice == null || !choice.orbit()) return Collections.emptyList();
        List<SupporterBadge> selected = SealShowcases.orbitSelectedOwned(owned, choice);
        return Collections.unmodifiableList(new ArrayList<>(selected.subList(0, Math.min(8, selected.size()))));
    }

    public synchronized List<SupporterBadge> showcaseOf(long id) {
        List<SupporterBadge> owned = collectionOf(id);
        if (!SealShowcases.ready()) return Collections.emptyList();
        return SealShowcases.visible(owned, SealShowcases.choice(id));
    }

    /** Only the explicitly visible name selection; showcase and orbit remain independent. */
    public synchronized List<SupporterBadge> profileCollectionOf(long id) {
        if (!SealPreferences.showInName(id)) return Collections.emptyList();
        List<SupporterBadge> owned = collectionOf(id);
        if (owned.isEmpty()) return Collections.emptyList();
        SupporterBadge main = SealPreferences.preferred(id);
        if (!owned.contains(main)) main = owned.get(0);
        List<SupporterBadge> selected = SealPreferences.visibleProfile(id);
        int limit = selected == null ? MAX_BADGES : MAX_PROFILE_SEALS;
        if (selected == null) selected = owned;
        ArrayList<SupporterBadge> result = new ArrayList<>();
        // Preserve the saved order when the main seal already fits; otherwise
        // reserve its slot without treating orbit/showcase preferences as ownership.
        for (SupporterBadge badge : selected) {
            if (owned.contains(badge) && !result.contains(badge)) result.add(badge);
            if (result.size() == limit) break;
        }
        if (!result.contains(main)) {
            result.add(0, main);
            if (result.size() > limit) result.remove(result.size() - 1);
        }
        return Collections.unmodifiableList(result);
    }

    private static List<BadgeDTO> visibleBadges(ArrayList<BadgeDTO> badges, int limit) {
        if (badges.size() <= limit) return Collections.unmodifiableList(badges);
        ArrayList<BadgeDTO> visible = new ArrayList<>(limit);
        // Preserve the historic order for existing combinations. Only when
        // the expanded collection exceeds this surface's slots do we
        // reserve those slots for the user's selected collectibles first.
        for (BadgeDTO badge : badges) {
            if (SupporterBadge.isDisplayId(badge.getDocumentId())) visible.add(badge);
            if (visible.size() == limit) return Collections.unmodifiableList(visible);
        }
        for (BadgeDTO badge : badges) {
            if (!SupporterBadge.isDisplayId(badge.getDocumentId())) visible.add(badge);
            if (visible.size() == limit) break;
        }
        return Collections.unmodifiableList(visible);
    }

    public synchronized List<BadgeDTO> profileBadgesOf(long id) {
        ArrayList<BadgeDTO> result = new ArrayList<>();
        for (BadgeDTO badge : badgesOf(id)) {
            if (!SupporterBadge.isDisplayId(badge.getDocumentId())) result.add(badge);
        }
        List<SupporterBadge> selected = profileCollectionOf(id);
        for (SupporterBadge badge : selected) {
            result.add(new BadgeDTO(badge.kind.displayId, badge.caption()));
        }
        return visibleBadges(result, Math.max(MAX_BADGES, selected.size()));
    }

    /** Keep ordinary badges; only the selected, verified collectible is shown beside a name. */
    public synchronized List<BadgeDTO> displayBadgesOf(long id) {
        List<BadgeDTO> all = badgesOf(id);
        if (all.isEmpty()) return all;
        SupporterBadge main = firstCollectible(id);
        ArrayList<BadgeDTO> result = new ArrayList<>();
        for (BadgeDTO badge : all) {
            if (!SupporterBadge.isDisplayId(badge.getDocumentId()) || main != null && badge.getDocumentId() == main.kind.displayId)
                result.add(badge);
        }
        return visibleBadges(result, MAX_BADGES);
    }

    /** Raw preferred collectible for the collection / showcase, even while hidden beside names. */
    public synchronized SupporterBadge preferredCollectible(long id) {
        List<SupporterBadge> owned = collectionOf(id);
        SupporterBadge choice = SealPreferences.preferred(id);
        if (choice != null && owned.contains(choice)) return choice;
        return owned.isEmpty() ? null : owned.get(0);
    }

    /** All single-slot nickname renderers honor the public visibility preference. */
    public synchronized SupporterBadge firstCollectible(long id) {
        return SealPreferences.showInName(id) ? preferredCollectible(id) : null;
    }

    private SupporterBadge verifiedSupporter(long id, SupporterBadge.Kind kind) {
        EnumMap<SupporterBadge.Kind, SupporterBadge> byKind = officialSupporters.get(id);
        return byKind == null ? null : byKind.get(kind);
    }

    /** Manual issuance through the existing owner's signed publication workflow. */
    public synchronized boolean grantSupporter(long id, SupporterBadge supporter) {
        return grantSupporter(id, supporter, -1);
    }

    public synchronized boolean grantSupporter(long id, SupporterBadge supporter, int account) {
        if (supporter == null || supporter.kind == SupporterBadge.Kind.PIONEER) return false;
        return grantVerifiedSeal(id, supporter, account);
    }

    /**
     * Only the catalogue signing owner can issue this distinction after personally
     * reviewing dated evidence of the account's early participation. No telemetry,
     * installation token, self-report or local flag is treated as proof.
     */
    public synchronized boolean grantPioneerAfterVerification(long id, SupporterBadge pioneer) {
        return grantPioneerAfterVerification(id, pioneer, -1);
    }

    public synchronized boolean grantPioneerAfterVerification(long id, SupporterBadge pioneer, int account) {
        return pioneer != null && pioneer.kind == SupporterBadge.Kind.PIONEER && grantVerifiedSeal(id, pioneer, account);
    }

    public enum SealGrantStatus {
        AVAILABLE, INVALID, NOT_AUTHORIZED, ZERO_RESERVED, CAMPAIGN_RESERVED,
        NO_SLOT, ALREADY_ISSUED, DRAFT_PENDING, SERIAL_IN_USE, OWNERSHIP_PENDING
    }

    /** The same admission check is used by the editor and the synchronized mutation. */
    public synchronized SealGrantStatus checkSealGrant(long id, SupporterBadge.Kind kind, int number, int account) {
        initialize();
        if (!BadgesConfig.canPublishClientAccess() || !validClientUserId(id)) return SealGrantStatus.NOT_AUTHORIZED;
        if (kind == null || !kind.isAvailable() || number < 0 || number > 999999999) return SealGrantStatus.INVALID;
        if (number == 0 && (account < 0 || account >= org.telegram.messenger.UserConfig.MAX_ACCOUNT_COUNT
                || org.telegram.messenger.UserConfig.getInstance(account).getClientUserId() != id)) return SealGrantStatus.ZERO_RESERVED;
        if (NewYearClaims.configured() && kind == SupporterBadge.Kind.TREE
                && (number != 0 || NewYearClaims.owned(id) != null)) return SealGrantStatus.CAMPAIGN_RESERVED;

        // A pending revocation does not free either this owner's kind or its serial.
        if (verifiedSupporter(id, kind) != null) return SealGrantStatus.ALREADY_ISSUED;
        Entry old = entries.get(id);
        if (old != null) {
            for (Badge badge : old.badges) {
                SupporterBadge existing = SupporterBadge.parse(badge.documentId, badge.text);
                if (existing != null && existing.kind == kind) {
                    return dirty ? SealGrantStatus.DRAFT_PENDING : SealGrantStatus.ALREADY_ISSUED;
                }
            }
        }
        if (usesLegacySealSlot(kind) && legacyBadgeCount(old) >= MAX_BADGES) return SealGrantStatus.NO_SLOT;
        return usedSealNumbers(kind).contains(number) ? SealGrantStatus.SERIAL_IN_USE : SealGrantStatus.AVAILABLE;
    }

    static boolean usesLegacySealSlot(SupporterBadge.Kind kind) {
        return !kind.isGuitar() && kind != SupporterBadge.Kind.PIONEER
                && !kind.isSupporterTier() && kind != SupporterBadge.Kind.CLAUDE_ORANGE && !kind.isModelCollectible();
    }

    /** Bulk issuance also refuses uncertain or already transferred ownership. */
    public synchronized SealGrantStatus checkBulkSealGrant(long id, SupporterBadge.Kind kind, int number, int account) {
        SealGrantStatus status = checkSealGrant(id, kind, number, account);
        if (status != SealGrantStatus.AVAILABLE) return status;
        if (SealTransferProof.configured() && SealTransferProof.transferable(kind)) {
            if (!transferOwnershipReady()) return SealGrantStatus.OWNERSHIP_PENDING;
            if (collectibleOf(id, kind.displayId) != null) return SealGrantStatus.ALREADY_ISSUED;
        }
        return SealGrantStatus.AVAILABLE;
    }

    /** Exactly the confirmed set is staged in a single revision, or nothing changes. */
    public synchronized boolean grantAllSeals(long id, java.util.List<SupporterBadge> selected, int account,
                                               boolean pioneerEvidenceVerified) {
        initialize();
        if (selected == null || selected.isEmpty() || selected.size() > SupporterBadge.Kind.availableKinds().length) return false;
        EnumSet<SupporterBadge.Kind> kinds = EnumSet.noneOf(SupporterBadge.Kind.class);
        Entry old = entries.get(id);
        int slots = legacyBadgeCount(old);
        for (SupporterBadge seal : selected) {
            if (seal == null || !kinds.add(seal.kind)
                    || seal.kind == SupporterBadge.Kind.PIONEER && !pioneerEvidenceVerified
                    || checkBulkSealGrant(id, seal.kind, seal.number, account) != SealGrantStatus.AVAILABLE
                    || usesLegacySealSlot(seal.kind) && ++slots > MAX_BADGES) return false;
        }
        ArrayList<Badge> list = old == null ? new ArrayList<>() : new ArrayList<>(old.badges);
        for (SupporterBadge seal : selected) list.add(new Badge(0, seal.caption()));
        entries.put(id, new Entry(id, list));
        edited();
        return true;
    }

    private HashSet<Integer> usedSealNumbers(SupporterBadge.Kind kind) {
        HashSet<Integer> used = new HashSet<>();
        for (Entry entry : entries.values()) {
            for (Badge badge : entry.badges) {
                SupporterBadge existing = SupporterBadge.parse(badge.documentId, badge.text);
                if (existing != null && existing.kind == kind) used.add(existing.number);
            }
        }
        // Include the authoritative snapshot even after a draft revokes a seal.
        for (EnumMap<SupporterBadge.Kind, SupporterBadge> byKind : officialSupporters.values()) {
            SupporterBadge existing = byKind.get(kind);
            if (existing != null) used.add(existing.number);
        }
        return used;
    }

    /** Suggest only an unused positive serial; #0000 must always be deliberately entered by the owner. */
    public synchronized int nextFreeSealNumber(SupporterBadge.Kind kind) {
        initialize();
        if (!BadgesConfig.canPublishClientAccess() || kind == null) return -1;
        HashSet<Integer> used = usedSealNumbers(kind);
        int number = 1;
        while (number <= 999999999 && used.contains(number)) number++;
        return number <= 999999999 ? number : -1;
    }

    private boolean grantVerifiedSeal(long id, SupporterBadge supporter, int account) {
        if (supporter == null || checkSealGrant(id, supporter.kind, supporter.number, account) != SealGrantStatus.AVAILABLE) return false;
        Entry old = entries.get(id);
        ArrayList<Badge> list = old == null ? new ArrayList<>() : new ArrayList<>(old.badges);
        list.add(new Badge(0, supporter.caption()));
        entries.put(id, new Entry(id, list));
        edited();
        return true;
    }

    private static long serialKey(SupporterBadge badge) {
        return ((long) badge.kind.ordinal() << 32) | badge.number;
    }

    private boolean updateSupporters(Snapshot snapshot) {
        HashMap<Long, EnumMap<SupporterBadge.Kind, SupporterBadge>> next = new HashMap<>();
        HashMap<Long, Integer> counts = new HashMap<>();
        if (snapshot.authoritative) {
            for (Entry entry : snapshot.entries.values()) {
                if (!validClientUserId(entry.id)) continue;
                EnumMap<SupporterBadge.Kind, SupporterBadge> byKind = new EnumMap<>(SupporterBadge.Kind.class);
                EnumSet<SupporterBadge.Kind> duplicates = EnumSet.noneOf(SupporterBadge.Kind.class);
                for (Badge badge : entry.badges) {
                    SupporterBadge supporter = SupporterBadge.parse(badge.documentId, badge.text);
                    if (supporter == null) continue;
                    counts.merge(serialKey(supporter), 1, Integer::sum);
                    if (byKind.put(supporter.kind, supporter) != null) duplicates.add(supporter.kind);
                }
                byKind.keySet().removeAll(duplicates);
                if (!byKind.isEmpty()) next.put(entry.id, byKind);
            }
            for (EnumMap<SupporterBadge.Kind, SupporterBadge> byKind : next.values()) {
                byKind.values().removeIf(badge -> counts.get(serialKey(badge)) != 1);
            }
            next.values().removeIf(EnumMap::isEmpty);
        }
        if (next.equals(officialSupporters)) return false;
        officialSupporters.clear();
        officialSupporters.putAll(next);
        return true;
    }

    public static boolean validClientUserId(long userId) {
        return userId > 0 && userId < CLIENT_USER_ID_LIMIT;
    }

    private static boolean isAccessRecord(long id) {
        return id > Long.MIN_VALUE && id < Long.MIN_VALUE + CLIENT_USER_ID_LIMIT;
    }

    public synchronized boolean isClientAccessDenied(long userId) {
        initialize();
        return deniedClientUsers.contains(userId);
    }

    public synchronized boolean hasClientAccessRestriction(long userId) {
        initialize();
        return validClientUserId(userId) && isDenial(entries.get(Long.MIN_VALUE + userId));
    }

    /** A signed restriction and its optional unpublished edit, never a normal badge entry. */
    public static final class AccessRestriction {
        public final long userId;
        public final boolean published;
        public final boolean denied;

        private AccessRestriction(long userId, boolean published, boolean denied) {
            this.userId = userId;
            this.published = published;
            this.denied = denied;
        }

        public boolean pending() { return published != denied; }
    }

    /** Sorted, defensive view of the verified access list; only a signing owner can see draft changes. */
    public synchronized List<AccessRestriction> clientAccessRestrictions() {
        initialize();
        TreeMap<Long, AccessRestriction> result = new TreeMap<>();
        boolean showDraft = dirty && BadgesConfig.canPublishClientAccess();
        for (Long userId : deniedClientUsers) {
            boolean desired = !showDraft || isDenial(entries.get(Long.MIN_VALUE + userId));
            result.put(userId, new AccessRestriction(userId, true, desired));
        }
        if (showDraft) {
            for (Entry entry : entries.values()) {
                if (!isDenial(entry)) continue;
                long userId = entry.id - Long.MIN_VALUE;
                if (!result.containsKey(userId)) result.put(userId, new AccessRestriction(userId, false, true));
            }
        }
        return Collections.unmodifiableList(new ArrayList<>(result.values()));
    }

    public synchronized void setClientAccessDenied(long userId, boolean denied) {
        initialize();
        if (!BadgesConfig.canPublishClientAccess() || !validClientUserId(userId)) return;
        long key = Long.MIN_VALUE + userId;
        if (denied) {
            if (isDenial(entries.get(key))) return;
            entries.put(key, new Entry(key, 0, CLIENT_ACCESS_DENIED));
        } else if (entries.remove(key) == null) {
            return;
        }
        edited();
    }

    private static boolean isDenial(Entry entry) {
        return entry != null && isAccessRecord(entry.id) && entry.badges.size() == 1
                && entry.documentId == 0 && CLIENT_ACCESS_DENIED.equals(entry.text);
    }

    private boolean updateClientAccess(Snapshot snapshot) {
        if (!snapshot.authoritative) return false;
        HashSet<Long> next = new HashSet<>();
        for (Entry e : snapshot.entries.values()) {
            if (isDenial(e)) next.add(e.id - Long.MIN_VALUE);
        }
        if (deniedClientUsers.equals(next)) return false;
        deniedClientUsers.clear();
        deniedClientUsers.addAll(next);
        return true;
    }

    public synchronized long pendingRevision() {
        return dirty ? revision : -1;
    }

    // A menu refers to the badges it displayed. An index alone can point at a different badge later.
    private boolean matches(Entry shown) {
        if (isInternalRecord(shown.id)) return false;
        Entry current = entries.get(shown.id);
        if (current == null || current.badges.size() != shown.badges.size()) return false;
        for (int i = 0; i < current.badges.size(); i++) {
            Badge a = current.badges.get(i), b = shown.badges.get(i);
            if (a.documentId != b.documentId || !a.text.equals(b.text)) return false;
        }
        return true;
    }

    public synchronized boolean setBadge(Entry shown, int index, long doc, String text) {
        if (!matches(shown) || index < 0 || index >= shown.badges.size()
                || SupporterBadge.reserved(doc, text)
                || SupporterBadge.reserved(shown.badges.get(index).documentId, shown.badges.get(index).text)) return false;
        setBadge(shown.id, index, doc, text);
        return true;
    }

    public synchronized boolean removeBadge(Entry shown, int index) {
        if (!matches(shown) || index < 0 || index >= shown.badges.size()) return false;
        Badge badge = shown.badges.get(index);
        if (!canRemoveBadge(shown.id, badge)) return false;
        removeBadgeInternal(shown.id, index);
        return true;
    }

    public synchronized boolean remove(Entry shown) {
        if (!matches(shown)) return false;
        remove(shown.id);
        return true;
    }

    /** Signed manual grants still held by their original recipient. A pending
     * draft, campaign claim, transferred-in seal or transferred-out grant is not
     * a candidate for this bulk operation. */
    public synchronized List<SupporterBadge> revocableSeals(Entry shown) {
        initialize();
        ArrayList<SupporterBadge> result = new ArrayList<>();
        if (shown == null || !BadgesConfig.canPublishClientAccess()
                || !validClientUserId(shown.id) || !matches(shown)) return result;
        SealTransferProof proof = transferProof();
        for (Badge badge : shown.badges) {
            SupporterBadge seal = SupporterBadge.parse(badge.documentId, badge.text);
            if (seal != null && seal.equals(verifiedSupporter(shown.id, seal.kind))
                    && seal.equals(collectibleOf(shown.id, seal.kind, proof))) result.add(seal);
        }
        return Collections.unmodifiableList(result);
    }

    /** A single seal is revocable only when the exact signed grant is still
     * held by its original recipient, just like the bulk action. */
    public synchronized SupporterBadge revocableSeal(Entry shown, int index) {
        if (shown == null || index < 0 || index >= shown.badges.size()) return null;
        Badge badge = shown.badges.get(index);
        SupporterBadge seal = SupporterBadge.parse(badge.documentId, badge.text);
        return seal != null && revocableSeals(shown).contains(seal) ? seal : null;
    }

    public synchronized boolean removeSingleSeal(Entry shown, int index, SupporterBadge confirmed) {
        if (confirmed == null || !confirmed.equals(revocableSeal(shown, index))) return false;
        removeBadgeInternal(shown.id, index);
        return true;
    }

    /** The confirmed snapshot must match exactly, including transfer ownership. */
    public synchronized boolean removeAllSeals(Entry shown, List<SupporterBadge> confirmed) {
        if (confirmed == null || confirmed.isEmpty() || !revocableSeals(shown).equals(confirmed)) return false;
        ArrayList<Badge> remaining = new ArrayList<>(shown.badges);
        remaining.removeIf(badge -> {
            SupporterBadge seal = SupporterBadge.parse(badge.documentId, badge.text);
            return seal != null && confirmed.contains(seal);
        });
        replaceAfterBulkRemoval(shown.id, remaining);
        return true;
    }

    /** Ordinary badge menu must never remove collectible seals as a side effect. */
    public synchronized boolean removeAllOrdinaryBadges(Entry shown) {
        if (shown == null || !matches(shown)) return false;
        ArrayList<Badge> remaining = new ArrayList<>(shown.badges);
        if (!remaining.removeIf(badge -> !SupporterBadge.reserved(badge.documentId, badge.text))) return false;
        replaceAfterBulkRemoval(shown.id, remaining);
        return true;
    }

    private void replaceAfterBulkRemoval(long id, ArrayList<Badge> remaining) {
        if (remaining.isEmpty()) entries.remove(id);
        else entries.put(id, new Entry(id, remaining));
        edited();
    }

    /** Старое поведение: заменяет все бейджи пользователя одним. */
    public synchronized void put(long userId, long documentId, String text) {
        if (isInternalRecord(userId) || SupporterBadge.reserved(documentId, text)) return;
        initialize();
        entries.put(userId, new Entry(userId, documentId, text));
        edited();
    }

    /** @return false, если у пользователя уже {@link #MAX_BADGES} бейджа. */
    public synchronized boolean addBadge(long userId, long documentId, String text) {
        if (isInternalRecord(userId) || SupporterBadge.reserved(documentId, text)) return false;
        initialize();
        Entry old = entries.get(userId);
        ArrayList<Badge> list = old == null ? new ArrayList<>() : new ArrayList<>(old.badges);
        if (legacyBadgeCount(old) >= MAX_BADGES) {
            return false;
        }
        list.add(new Badge(documentId, text));
        entries.put(userId, new Entry(userId, list));
        edited();
        return true;
    }

    public synchronized void setBadge(long userId, int index, long documentId, String text) {
        if (isInternalRecord(userId) || SupporterBadge.reserved(documentId, text)) return;
        initialize();
        Entry old = entries.get(userId);
        if (old == null || index < 0 || index >= old.badges.size()
                || SupporterBadge.reserved(old.badges.get(index).documentId, old.badges.get(index).text)) {
            return;
        }
        ArrayList<Badge> list = new ArrayList<>(old.badges);
        list.set(index, new Badge(documentId, text));
        entries.put(userId, new Entry(userId, list));
        edited();
    }

    private boolean canRemoveBadge(long userId, Badge badge) {
        SupporterBadge seal = SupporterBadge.parse(badge.documentId, badge.text);
        return !SealTransferProof.configured() || seal == null || !SealTransferProof.transferable(seal)
                || seal.equals(collectibleOf(userId, seal.kind, transferProof()));
    }

    public synchronized void removeBadge(long userId, int index) {
        if (isInternalRecord(userId)) return;
        initialize();
        Entry old = entries.get(userId);
        if (old == null || index < 0 || index >= old.badges.size() || !canRemoveBadge(userId, old.badges.get(index))) {
            return;
        }
        removeBadgeInternal(userId, index);
    }

    private void removeBadgeInternal(long userId, int index) {
        ArrayList<Badge> list = new ArrayList<>(entries.get(userId).badges);
        list.remove(index);
        if (list.isEmpty()) {
            entries.remove(userId);
        } else {
            entries.put(userId, new Entry(userId, list));
        }
        edited();
    }

    public synchronized void remove(long userId) {
        if (isInternalRecord(userId)) return;
        initialize();
        if (entries.remove(userId) != null) edited();
    }

    private void edited() {
        cachedTransferProof = null;
        revision++;
        dirty = true;
        apply();
        notifyChanged();
    }

    private void apply() {
        HashMap<Long, BadgeInfo> badges = new HashMap<>();
        for (Entry e : entries.values()) {
            if (isInternalRecord(e.id) || e.badges.isEmpty()) {
                continue;
            }
            // The compatibility API only exposes real Telegram emoji IDs.
            for (Badge badge : e.badges) {
                if (!SupporterBadge.reserved(badge.documentId, badge.text)) {
                    badges.put(e.id, new BadgeInfo(new BadgeDTO(badge.documentId, badge.text), ProfileStatus.DEFAULT, false));
                    break;
                }
            }
        }
        BadgesController.INSTANCE.getApiBadgeSource().replaceAll(badges);
    }

    // ------------------------------------------------------------------ подпись

    private static String canonical(long updated, Iterable<Entry> list) {
        StringBuilder sb = new StringBuilder(SIGN_PREFIX).append('\n').append(updated).append('\n');
        for (Entry e : list) {
            sb.append(e.id);
            for (Badge b : e.badges) {
                sb.append('|').append(b.documentId).append('|').append(b.text);
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private static final class Snapshot {
        final String json;
        final long updated;
        final int minutes;
        final boolean authoritative;
        final TreeMap<Long, Entry> entries;
        String fingerprint = "";

        Snapshot(String json, long updated, int minutes, boolean authoritative, TreeMap<Long, Entry> entries) {
            this.json = json;
            this.updated = updated;
            this.minutes = minutes;
            this.authoritative = authoritative;
            this.entries = entries;
        }
    }

    private static Snapshot parse(String json) throws Exception {
        JSONObject root = new JSONObject(json);
        long updated = root.getLong("updated");
        JSONArray users = root.getJSONArray("users");
        TreeMap<Long, Entry> parsed = new TreeMap<>();
        if (users != null) {
            for (int i = 0; i < users.length(); i++) {
                JSONObject u = users.getJSONObject(i);
                Entry e;
                JSONArray arr = u.optJSONArray("badges");
                if (arr != null && arr.length() > 0) {
                    ArrayList<Badge> list = new ArrayList<>();
                    for (int j = 0; j < arr.length() && j < MAX_BADGES; j++) {
                        JSONObject b = arr.getJSONObject(j);
                        list.add(new Badge(b.getLong("doc"), b.optString("text", "")));
                    }
                    e = new Entry(u.getLong("id"), list);
                } else {
                    e = new Entry(u.getLong("id"), u.getLong("doc"), u.optString("text", ""));
                }
                parsed.put(e.id, e);
            }
        }
        String message = canonical(updated, parsed.values());
        String signature = root.optString("sig", null);
        boolean authoritative = BadgesCrypto.verify(BadgesConfig.OWNER_PUBLIC_KEY, message, signature);
        if (!authoritative && !BadgesCrypto.verify(BadgesConfig.localPublicKey(), message, signature)) {
            throw new IOException("bad signature");
        }
        // Interpret overflow only after verifying the exact v1 wire representation.
        // Old clients preserve/verify these reserved rows but never confer seals
        // on synthetic peer IDs; new clients merge them into the actual owner.
        TreeMap<Long, Entry> merged = new TreeMap<>(parsed);
        // A guitar is only admitted from its typed extension record; do not
        // allow a signed or legacy base row to bypass the independent slots.
        for (Entry entry : parsed.values()) {
            if (isInternalRecord(entry.id)) continue;
            ArrayList<Badge> legacy = new ArrayList<>(entry.badges);
            legacy.removeIf(badge -> isGuitar(badge) || isPioneer(badge) || isSupporterTier(badge) || isClaudeOrange(badge) || isModelCollectible(badge));
            if (legacy.isEmpty()) merged.remove(entry.id);
            else if (legacy.size() != entry.badges.size()) merged.put(entry.id, new Entry(entry.id, legacy));
        }
        for (Entry entry : parsed.values()) {
            if (!isOverflowRecord(entry.id)) continue;
            merged.remove(entry.id);
            long owner = overflowOwner(entry.id);
            if (!validClientUserId(owner)) continue;
            Entry base = merged.get(owner);
            ArrayList<Badge> list = base == null ? new ArrayList<>() : new ArrayList<>(base.badges);
            boolean pioneerRecord = isPioneerRecord(entry.id);
            boolean tierRecord = isSupporterTierRecord(entry.id);
            boolean claudeRecord = isClaudeOrangeRecord(entry.id);
            boolean modelRecord = isModelRecord(entry.id);
            if ((pioneerRecord || claudeRecord || modelRecord) && entry.badges.size() != 1 || tierRecord && entry.badges.size() > MAX_BADGES) continue;
            for (Badge badge : entry.badges) {
                if (modelRecord ? isModelCollectible(badge) && modelRecordBase(SupporterBadge.parse(badge.documentId, badge.text).kind) + owner == entry.id : claudeRecord ? isClaudeOrange(badge) : tierRecord ? isSupporterTier(badge) : pioneerRecord ? isPioneer(badge) : isGuitar(badge)) list.add(badge);
            }
            if (!list.isEmpty()) merged.put(owner, new Entry(owner, list));
        }
        Snapshot snapshot = new Snapshot(json, updated, root.optInt("refresh", -1), authoritative, merged);
        snapshot.fingerprint = catalogueFingerprint(message);
        return snapshot;
    }

    private static String catalogueFingerprint(String message) throws Exception {
        byte[] bytes = MessageDigest.getInstance("SHA-256").digest(message.getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder(64);
        for (byte value : bytes) hex.append(Character.forDigit((value & 0xff) >>> 4, 16))
                .append(Character.forDigit(value & 15, 16));
        return hex.toString();
    }

    private boolean updateCatalogueIdentity(Snapshot snapshot) {
        String fingerprint = snapshot.authoritative ? snapshot.fingerprint : "";
        boolean changed = !officialCatalogueFingerprint.equals(fingerprint) || officialCatalogueRevision != snapshot.updated;
        officialCatalogueFingerprint = fingerprint;
        officialCatalogueRevision = snapshot.updated;
        cachedTransferProof = null;
        if (changed) transferOwners.clear();
        return changed;
    }

    private void install(Snapshot snapshot) {
        boolean catalogueChanged = updateCatalogueIdentity(snapshot);
        boolean changed = !canonical(0, entries.values()).equals(canonical(0, snapshot.entries.values()));
        updated = snapshot.updated;
        verifiedJson = snapshot.json;
        verifiedFingerprint = snapshot.fingerprint;
        dirty = false;
        entries.clear();
        entries.putAll(snapshot.entries);
        apply();
        boolean supporterChanged = updateSupporters(snapshot);
        if (updateClientAccess(snapshot) || changed || supporterChanged || SealTransferProof.configured() && catalogueChanged) notifyChanged();
        if (catalogueChanged) SealTransferLedger.catalogueChanged();
    }

    private static String buildSigned(Publication publication, long updated) throws Exception {
        JSONObject root = new JSONObject();
        root.put("v", 1);
        root.put("updated", updated);
        root.put("refresh", publication.minutes);
        TreeMap<Long, Entry> wire = new TreeMap<>();
        for (Entry entry : publication.entries.values()) {
            ArrayList<Badge> legacy = new ArrayList<>();
            ArrayList<Badge> guitars = new ArrayList<>();
            ArrayList<Badge> pioneers = new ArrayList<>();
            ArrayList<Badge> tiers = new ArrayList<>();
            ArrayList<Badge> claude = new ArrayList<>();
            for (Badge badge : entry.badges) {
                if (isModelCollectible(badge)) {
                    if (!validClientUserId(entry.id)) throw new IOException("invalid model seal owner");
                    long recordId = modelRecordBase(SupporterBadge.parse(badge.documentId, badge.text).kind) + entry.id;
                    if (wire.containsKey(recordId)) throw new IOException("duplicate model seal");
                    wire.put(recordId, new Entry(recordId, badge.documentId, badge.text));
                } else (isClaudeOrange(badge) ? claude : isSupporterTier(badge) ? tiers : isPioneer(badge) ? pioneers : isGuitar(badge) ? guitars : legacy).add(badge);
            }
            if (legacy.size() > MAX_BADGES || guitars.size() > MAX_BADGES || pioneers.size() > 1 || tiers.size() > MAX_BADGES || claude.size() > 1
                    || (!guitars.isEmpty() || !pioneers.isEmpty() || !tiers.isEmpty() || !claude.isEmpty()) && !validClientUserId(entry.id)) throw new IOException("invalid badge capacity");
            if (!legacy.isEmpty()) wire.put(entry.id, new Entry(entry.id, legacy));
            if (!guitars.isEmpty()) {
                long recordId = OVERFLOW_BASE + entry.id;
                wire.put(recordId, new Entry(recordId, guitars));
            }
            if (!tiers.isEmpty()) {
                long recordId = SUPPORTER_TIER_BASE + entry.id;
                wire.put(recordId, new Entry(recordId, tiers));
            }
            if (!claude.isEmpty()) {
                long recordId = CLAUDE_ORANGE_BASE + entry.id;
                wire.put(recordId, new Entry(recordId, claude));
            }
            if (!pioneers.isEmpty()) {
                long recordId = PIONEER_BASE + entry.id;
                wire.put(recordId, new Entry(recordId, pioneers));
            }
        }
        JSONArray users = new JSONArray();
        for (Entry e : wire.values()) {
            JSONObject u = new JSONObject();
            u.put("id", e.id);
            // doc/text — первый бейдж, их читают прежние версии; badges — все (до трёх)
            u.put("doc", e.documentId);
            u.put("text", e.text);
            JSONArray arr = new JSONArray();
            for (Badge b : e.badges) {
                JSONObject bo = new JSONObject();
                bo.put("doc", b.documentId);
                bo.put("text", b.text);
                arr.put(bo);
            }
            u.put("badges", arr);
            users.put(u);
        }
        root.put("users", users);
        root.put("sig", BadgesCrypto.sign(publication.key, canonical(updated, wire.values())));
        return root.toString(2);
    }

    // ------------------------------------------------------------------ сеть

    private static void post(Result cb, boolean ok, String message) {
        if (cb != null) {
            AndroidUtilities.runOnUIThread(() -> cb.done(ok, message));
        }
    }

    private static String readAll(HttpURLConnection connection) throws IOException {
        try (InputStream in = connection.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return out.toString("UTF-8");
        }
    }

    private static final class Download {
        final long revision;
        final String etag;
        final List<Result> callbacks = new ArrayList<>();

        Download(long revision, String etag) {
            this.revision = revision;
            this.etag = etag;
        }
    }

    public void refresh(Result cb) {
        refresh(-1, cb);
    }

    /** Only a manual reload may discard the specific pending edits the owner confirmed. */
    public synchronized void refresh(long discardRevision, Result cb) {
        initialize();
        if (!publications.isEmpty() || discardRevision != pendingRevision()) {
            post(cb, false, "pending changes");
            return;
        }
        if (download != null && download.revision == revision) {
            if (cb != null) download.callbacks.add(cb);
            return;
        }
        boolean useCache = !dirty && verifiedJson != null && verifiedJson.equals(BadgesConfig.cachedJson());
        Download request = new Download(revision, useCache ? BadgesConfig.etag() : "");
        download = request;
        if (cb != null) request.callbacks.add(cb);
        new Thread(() -> fetch(request), "badges-refresh").start();
    }

    private record Downloaded(Snapshot snapshot, String etag) {}

    private static Downloaded readCatalogue(String source, String etag) throws Exception {
        String url = source + (source.contains("?") ? "&" : "?") + "t=" + System.currentTimeMillis();
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setUseCaches(false);
            c.setRequestProperty("Cache-Control", "no-cache");
            if (!etag.isEmpty()) c.setRequestProperty("If-None-Match", etag);
            int code = c.getResponseCode();
            if (code == 200) return new Downloaded(parse(readAll(c)), c.getHeaderField("ETag"));
            if (code == 304 && !etag.isEmpty()) return new Downloaded(null, null);
            throw new IOException("HTTP " + code);
        } finally {
            c.disconnect();
        }
    }

    private String catalogueError(Snapshot candidate) {
        if (candidate == null) return null;
        if (SealTransferProof.configured() && !officialCatalogueFingerprint.isEmpty() && !candidate.authoritative) {
            return "untrusted catalogue response";
        }
        // Compare signed canonical bytes, not whitespace, JSON ordering or a
        // new ECDSA signature over the same bytes. Different contents at the
        // same revision and genuinely older catalogues still fail closed.
        if (candidate.updated < updated || candidate.updated == updated && verifiedJson != null
                && !candidate.fingerprint.equals(verifiedFingerprint)) return "stale response";
        return null;
    }

    private void fetch(Download request) {
        Downloaded downloaded = null;
        String error = null;
        try {
            downloaded = readCatalogue(BadgesConfig.DATA_URL, request.etag);
        } catch (Exception e) {
            error = String.valueOf(e.getMessage());
        }
        boolean retryOfficial;
        synchronized (this) {
            retryOfficial = request == download && request.revision == revision
                    && (!officialCatalogueFingerprint.isEmpty() || BadgesConfig.localPublicKey().isEmpty()
                        || BadgesConfig.OWNER_PUBLIC_KEY.equals(BadgesConfig.localPublicKey()))
                    && (error != null || downloaded != null && catalogueError(downloaded.snapshot()) != null);
        }
        if (retryOfficial) {
            // Different GitHub raw cache key for the same public main ref.
            // Never send the catalogue admin token to this public read.
            try {
                Downloaded alternative = readCatalogue(BadgesConfig.DATA_URL.replace("/main/", "/refs/heads/main/"), "");
                synchronized (this) {
                    if (alternative.snapshot() != null && alternative.snapshot().authoritative
                            && catalogueError(alternative.snapshot()) == null) {
                        downloaded = alternative;
                        error = null;
                    }
                }
            } catch (Exception ignored) {
                // Preserve the original real error and the last verified snapshot.
            }
        }
        synchronized (this) {
            if (request != download || request.revision != revision) {
                error = "list changed";
            } else if (error == null && downloaded != null) {
                Snapshot result = downloaded.snapshot();
                error = catalogueError(result);
                if (error == null && result == null) {
                    BadgesConfig.setFetchedAt(System.currentTimeMillis());
                    lastCheck = SystemClock.elapsedRealtime();
                } else if (error == null) {
                    install(result);
                    saveCache(result.json, downloaded.etag(), result.minutes);
                }
            }
            if (request == download) download = null;
        }
        for (Result cb : request.callbacks) post(cb, error == null, error);
    }

    private void saveCache(String json, String etag, int minutes) {
        BadgesConfig.saveCache(json, System.currentTimeMillis(), etag, minutes);
        lastCheck = SystemClock.elapsedRealtime();
    }

    private static final class Publication {
        final int minutes = BadgesConfig.autoMinutes();
        final String repo = BadgesConfig.repo();
        final String path = BadgesConfig.path();
        final String branch = BadgesConfig.branch();
        final String token = BadgesConfig.token();
        final String key = BadgesConfig.privateKey();
        final TreeMap<Long, Entry> entries;
        final long revision;
        final Result callback;

        Publication(TreeMap<Long, Entry> entries, long revision, Result callback) {
            // Internal entries are replaced, never mutated or returned to callers.
            this.entries = new TreeMap<>(entries);
            this.revision = revision;
            this.callback = callback;
        }
    }

    private static void configure(HttpURLConnection c, String method, String token) throws IOException {
        c.setRequestMethod(method);
        c.setConnectTimeout(10000);
        c.setReadTimeout(20000);
        c.setUseCaches(false);
        c.setRequestProperty("Authorization", "Bearer " + token);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
    }

    public synchronized void publish(Result cb) {
        initialize();
        if (!BadgesConfig.isOwner() || BadgesConfig.repo().isEmpty() || BadgesConfig.token().isEmpty()) {
            post(cb, false, BadgesConfig.isOwner() ? "no repo/token" : "no key");
            return;
        }
        download = null;
        publications.addLast(new Publication(entries, revision, cb));
        if (publications.size() == 1) new Thread(this::publishQueued, "badges-publish").start();
    }

    private void publishQueued() {
        while (true) {
            Publication job;
            String base;
            long timestamp;
            synchronized (this) {
                job = publications.getFirst();
                base = verifiedJson;
                timestamp = Math.max(System.currentTimeMillis(), updated + 1);
            }
            String error = null;
            try {
                String json = upload(job, base, timestamp);
                synchronized (this) {
                    Snapshot published = parse(json);
                    updated = timestamp;
                    verifiedJson = json;
                    verifiedFingerprint = published.fingerprint;
                    if (revision == job.revision) dirty = false;
                    saveCache(json, null, job.minutes);
                    if (BadgesConfig.isOfficialCatalog(job.repo, job.branch, job.path)) {
                        // Publish and ordinary refresh must advance the same
                        // signed catalogue identity. Otherwise a fresh set of
                        // origins could be paired with the previous proof.
                        boolean catalogueChanged = updateCatalogueIdentity(published);
                        boolean supporterChanged = updateSupporters(published);
                        if (updateClientAccess(published) || supporterChanged || SealTransferProof.configured() && catalogueChanged) notifyChanged();
                        if (catalogueChanged) SealTransferLedger.catalogueChanged();
                    }
                }
            } catch (Exception e) {
                error = String.valueOf(e.getMessage());
            }
            synchronized (this) {
                publications.removeFirst();
                post(job.callback, error == null, error);
                if (publications.isEmpty()) return;
            }
        }
    }

    private static String upload(Publication job, String base, long timestamp) throws Exception {
        String api = "https://api.github.com/repos/" + job.repo + "/contents/" + job.path;
        String sha = null;
        HttpURLConnection get = (HttpURLConnection) new URL(api + "?ref=" + job.branch).openConnection();
        try {
            configure(get, "GET", job.token);
            int code = get.getResponseCode();
            if (code == 200) {
                JSONObject file = new JSONObject(readAll(get));
                sha = file.getString("sha");
                if (sha.isEmpty() || base == null || !"base64".equals(file.optString("encoding"))) {
                    throw new IOException("reload list first");
                }
                String remote = new String(Base64.decode(file.getString("content"), Base64.DEFAULT), StandardCharsets.UTF_8);
                if (!base.trim().equals(remote.trim())) throw new IOException("remote list changed");
            } else if (code != 404) {
                throw new IOException("GitHub " + code);
            }
        } finally {
            get.disconnect();
        }
        String json = buildSigned(job, timestamp);
        JSONObject body = new JSONObject();
        body.put("message", "badges update");
        body.put("content", Base64.encodeToString(json.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
        body.put("branch", job.branch);
        if (sha != null) body.put("sha", sha);
        HttpURLConnection put = (HttpURLConnection) new URL(api).openConnection();
        try {
            configure(put, "PUT", job.token);
            put.setDoOutput(true);
            put.setRequestProperty("Content-Type", "application/json");
            try (OutputStream os = put.getOutputStream()) {
                os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = put.getResponseCode();
            if (code != 200 && code != 201) throw new IOException("GitHub " + code);
            return json;
        } finally {
            put.disconnect();
        }
    }
}
