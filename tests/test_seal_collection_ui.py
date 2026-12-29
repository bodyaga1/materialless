"""Collection entry points keep issued seals separate from the public preference."""
from pathlib import Path
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"

def test_profile_collection_row_and_click():
    profile = (JAVA / "org/telegram/ui/ProfileActivity.java").read_text()
    rows = java_block(profile, "public void updateRowsIds()")
    assert "sealCollectionRow = -1;" in rows
    assert "shouldShowSealCollection()" in rows
    helper = java_block(profile, "private boolean shouldShowSealCollection()")
    assert "collectionOf(userId).isEmpty()" in helper
    assert "transferOwnershipReady()" in helper and "lastKnownSealCollectionOwner == userId" in helper
    assert "lastKnownSealCollectionOwner = 0" in helper
    assert "sealCollectionRow = rowCount++" in rows
    assert "new app.exteraless.badges.ProfileSealCollectionCard" in profile
    assert "new app.exteraless.badges.SealCollectionActivity(userId)" in profile
    assert "if (newItemPosition == sealCollectionRow) return false;" in profile
    assert "put(++pointer, sealCollectionRow, sparseIntArray);" in profile

def test_main_seal_choice_and_previews():
    root = JAVA / "app/exteraless/badges"
    screen = (root / "SealCollectionActivity.java").read_text()
    preference = (root / "SealPreferences.java").read_text()
    controller = (JAVA / "com/exteragram/messenger/badges/BadgesController.java").read_text()
    settings = (JAVA / "app/exteraless/settings/MateriallessSettingsActivity.java").read_text()
    assert "Badge" in screen and "collectionOf(owner)" in screen
    assert "if (own())" in screen and "toggleProfile(badge)" in screen
    assert "selected.size() >= BadgesRepository.MAX_PROFILE_SEALS" in screen
    assert "В профиле уже четыре печати" in screen and "Four seals in your profile" in screen
    assert 'tr("В профиле: ", "In profile: ")' in screen
    assert "array.length() > BadgesRepository.MAX_PROFILE_SEALS" in preference
    assert "selected.size() > BadgesRepository.MAX_PROFILE_SEALS" in preference
    assert "seal.setOnClickListener(v -> open.run())" in screen
    assert "seal.setContinuousShowcase(true)" in screen
    assert "SharedLocalPremium.linkForGifts" in screen
    assert "getClientUserId() != owner" in preference
    assert "collectibleOf(owner, badge.kind.displayId)" in preference
    assert "displayBadgesOf(id)" in controller
    assert "profileBadgesOf(user.id)" in controller
    assert "selectProfile(currentAccount, owner, selected" in screen
    assert "SealCollectionActivity(getUserConfig().getClientUserId())" in settings


def test_collection_uses_the_same_edge_to_edge_glass_host_as_stats():
    screen = (JAVA / "app/exteraless/badges/SealCollectionActivity.java").read_text()
    stats = (JAVA / "app/exteraless/settings/MateriallessStatsActivity.java").read_text()
    view = java_block(screen, "public View createView(Context context)")
    assert 'public boolean isSupportEdgeToEdge() { return true; }' in screen
    for part in ('FrameLayout root = new FrameLayout(context)', 'SectionsScrollView scroll = new SectionsScrollView(',
                 'scroll.setDrawBackground(false)', 'root.addView(scroll, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)',
                 'applyStandaloneSettingsHeader(scroll)'):
        assert part in view and part in stats
    assert 'fragmentView = root' in view and 'fragmentView = scroll' not in view
    assert 'actionBar.setTitle(tr("Коллекция", "Collection"))' in view
    assert 'content.setPadding(dp(16), dp(8), dp(16), dp(16))' in view


def test_collection_tiles_keep_buttons_on_the_same_baseline():
    screen = (JAVA / "app/exteraless/badges/SealCollectionActivity.java").read_text()
    render = java_block(screen, "private void render(boolean force)")
    tile = java_block(screen, "private LinearLayout makeTile(")
    assert 'new LinearLayout.LayoutParams(0, -1, 1)' in render
    assert 'if (!main) name.setMinLines(2)' in tile
    assert tile.index('new LinearLayout.LayoutParams(0, 0, 1f)') < tile.index('TextView details = button')
    assert "✓" not in tile
    assert 'profile.setSelected(inProfile)' in tile and 'toggleProfile(badge)' in tile
    assert 'tr("В профиле", "In profile")' in tile
    assert 'profile.setContentDescription(inProfile ? tr("Убрать из профиля"' in tile


def test_unpaired_received_seal_does_not_collapse_under_scroll_measurement():
    screen = (JAVA / "app/exteraless/badges/SealCollectionActivity.java").read_text()
    render = java_block(screen, "private void render(boolean force)")
    lone = java_block(render, "if (row != null && row.getChildCount() == 1)")
    # Horizontal LinearLayout ignores MATCH_PARENT child height in a wrap-content
    # row when a zero-height sibling isn't MATCH_PARENT. The unpaired tile must
    # contribute its measured height, and the empty placeholder preserves width.
    assert "tileParams.height = LinearLayout.LayoutParams.WRAP_CONTENT;" in lone
    assert lone.index("tile.setLayoutParams(tileParams)") < lone.index("row.addView(new View(context), spacer)")
    assert "new LinearLayout.LayoutParams(0, 0, 1)" in lone
    # The seasonal offer remains the first card, above the owned collection.
    assert render.index("addNewYearGift(context, campaignState)") < render.index("addHero(context, main)")


def test_new_year_gift_claim_uses_verified_session_and_reveal():
    root = JAVA / "app/exteraless/badges"
    screen = (root / "SealCollectionActivity.java").read_text()
    claims = (root / "NewYearClaims.java").read_text()
    sheet = (root / "SupporterSheet.java").read_text()
    view = (root / "SupporterSealView.java").read_text()
    render = java_block(screen, "private void render(boolean force)")
    tile = java_block(screen, "private void addNewYearGift(")
    claim = java_block(screen, "private void claimNewYear()")
    session = java_block(screen, "private void withSession(boolean claiming")
    assert "own() && peer != null && NewYearClaims.configured()" in render
    assert "noneMatch(badge -> badge.kind == SupporterBadge.Kind.TREE)" in render
    assert "case UPCOMING" in tile and "case OPEN" in tile and "case CLOSED" in tile
    assert "owner ID will be visible in materialless" in tile
    assert "withSession(true, this::claimNewYear)" in tile
    assert "SharedLocalPremium.linkForGifts" in session
    assert "NewYearClaims.claim(currentAccount, owner" in claim and "data != null && badge != null" in claim
    assert "SupporterSheet.showClaimed(this, peer(), badge)" in claim
    assert "UserConfig.getInstance(account).getClientUserId() != owner" in claims
    assert "NewYearGrant.verify(row, NewYearGrant.ISSUER_PUBLIC_KEY)" in claims
    assert "grant.owner != owner" in claims
    assert "collectibleOf(user.id, badge.kind.displayId)" in sheet
    assert "if (claimed) seal.setCelebration();" in sheet
    assert "if (celebration) drawCelebration(canvas, extent)" in view
    assert "LiteMode.isEnabled(LiteMode.FLAG_PARTICLES)" in java_block(view, "private void drawCelebration(")


def test_seal_transfer_consent_and_stale_ownership():
    root = JAVA / "app/exteraless/badges"
    ui = (root / "SealTransferUi.java").read_text()
    screen = (root / "SealCollectionActivity.java").read_text()
    proof = (root / "SealTransferProof.java").read_text()
    repository = (root / "BadgesRepository.java").read_text()
    preferences = (root / "SealPreferences.java").read_text()
    assert "kind == SupporterBadge.Kind.ORBIT || kind != null && kind.isGuitar()" in proof
    assert "materialless-seal-transfer-v1" in proof and "BadgesCrypto.verify(pin" in proof
    assert "SealTransferProof.configured() && SealTransferProof.transferable(kind)" in repository
    assert "if (proof == null) return null;" in repository
    assert "SealTransferLedger.current(officialCatalogueFingerprint, officialCatalogueRevision)" in repository
    assert "compatibilityNotice()" in ui and "Older versions can show the previous owner" in ui
    assert "Номер" in screen or "номер" in screen
    assert "The seal remains yours until" in ui and "sender loses ownership" in ui
    assert 'addCenteredChoice(tr("Принять", "Accept")' in ui
    assert "SealTransferLedger.verify(data.optJSONObject" in ui
    assert "SharedLocalPremium.linkForGifts" in ui
    assert "transferReadyForChoice()" in screen and 'result.done(null, "ownership_pending")' in preferences


def test_fourth_profile_seal_is_not_a_legacy_catalogue_or_chat_slot():
    root = JAVA / "app/exteraless/badges"
    repo = (root / "BadgesRepository.java").read_text()
    drawable = (root / "MultiBadgeDrawable.java").read_text()
    profile = (JAVA / "org/telegram/ui/ProfileActivity.java").read_text()
    premium = (JAVA / "app/exteraless/premium/SharedLocalPremium.java").read_text()
    assert "MAX_BADGES = 3" in repo and "MAX_PROFILE_SEALS = 4" in repo
    assert "Math.min(MAX_BADGES, owned.size())" in java_block(repo, "public synchronized List<SupporterBadge> profileCollectionOf")
    assert "owned.contains(badge)" in repo and "result.size() == MAX_PROFILE_SEALS" in repo
    assert "visibleBadges(result, MAX_BADGES)" in java_block(repo, "public synchronized List<BadgeDTO> displayBadgesOf")
    assert "profile ? PROFILE_MAX : MAX" in drawable
    assert "this(parent, sizePx, cacheType, false)" in drawable
    assert "CACHE_TYPE_KEYBOARD, true)" in java_block(profile, "private Drawable getBadgeDrawable")
    assert '"&profile_limit=4"' in premium
