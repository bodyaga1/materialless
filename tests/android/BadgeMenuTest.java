import app.exteraless.badges.BadgesRepository;
import app.exteraless.badges.SupporterBadge;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.BiConsumer;
import java.util.function.IntConsumer;

class BadgeMenuTest {
    boolean closed, isFinished;
    int published;
    static class R {
        static class drawable {
            static final int baseline_code_24 = 1, msg_add = 2, msg_delete = 3, msg_edit = 4;
        }
    }
    record Action(CharSequence label, int icon, boolean destructive, Runnable select) {}
    static class ExpressiveActionSheet {
        final CharSequence title;
        final List<Action> actions = new ArrayList<>();
        boolean swipe = true, nested = true, close;
        void setCanDismissWithSwipe(boolean value) { swipe = value; }
        void setAllowNestedScroll(boolean value) { nested = value; }
        void addCenteredChoice(CharSequence title, boolean primary, boolean textOnly, Runnable action) {
            assert title.equals("Close") && !primary && textOnly && action == null;
            close = true;
        }
        ExpressiveActionSheet(Object context, Object resourcesProvider, CharSequence title) {
            assert context != null;
            this.title = title;
        }
        void addAction(CharSequence label, int icon, boolean destructive, Runnable select) {
            actions.add(new Action(label, icon, destructive, select));
        }
        void addPreviewAction(CharSequence label, int icon, Runnable select) {
            addAction(label, icon, false, select);
        }
    }
    ExpressiveActionSheet sheet;
    Consumer<String> input;
    BiConsumer<Long, String> editor;
    long editorDocument;
    String editorCaption;
    boolean ready() {return !closed;}
    static String tr(String ru, String en) {return en;}
    Object getParentActivity() {return closed ? null : this;}
    Object getResourceProvider() {return null;}
    boolean isRemovingFromStack() {return false;}
    String userTitle(long id) {return Long.toString(id);}
    void showDialog(ExpressiveActionSheet value) {sheet = value;}
    void tap(int index) {
        var current = sheet;
        sheet = null;
        current.actions.get(index).select().run();
    }
    void prompt(String title, String value, boolean secret, Consumer<String> callback) {input = callback;}
    void publish(String message) {published++;}
    void update() {}
    void toast(boolean ok, String message) {assert !ok;}
    static class BulkSealRevoke {
        static void show(BadgeMenuTest host, BadgesRepository.Entry entry) { throw new AssertionError("Unexpected seal menu"); }
        static void showSingle(BadgeMenuTest host, BadgesRepository.Entry entry, int index) { throw new AssertionError("Unexpected seal menu"); }
    }
    static class BaseFragment extends BadgeMenuTest {}
    static class SupporterSheet {
        // SUPPORTER_NAME
    }
    static class BadgePicker {
        static int sealPreview(Object context, SupporterBadge.Kind kind) {return 100 + kind.ordinal();}
        // PICKER_ACTIONS
        static void show(BadgeMenuTest host, CharSequence recipient, long id, String text, BiConsumer<Long, String> apply) {
            assert recipient.equals("12");
            host.editorDocument = id;
            host.editorCaption = text;
            host.editor = apply;
        }
    }
    static boolean ready(BaseFragment f) {return f.ready();}
    static String title(BaseFragment f, long id) {return f.userTitle(id);}
    static void publish(BaseFragment f, String text) {f.publish(text);}
    static void toast(BaseFragment f, boolean ok, String text) {f.toast(ok, text);}
    static void prompt(BaseFragment f, String title, String value, Consumer<String> callback) {f.input = callback;}
    void showCampaignTree(long id, boolean canAdd) {throw new AssertionError("Unexpected campaign grant");}
    // ADMIN_MENU

    void verifySealArt() {
        var gold = new SupporterBadge(SupporterBadge.Kind.SUPPORTER_GOLD, 4, java.time.LocalDate.of(2026, 12, 31));
        var silver = new SupporterBadge(SupporterBadge.Kind.SUPPORTER_SILVER, 2, gold.since);
        var tree = new SupporterBadge(SupporterBadge.Kind.TREE, 7, gold.since);
        var entry = new BadgesRepository.Entry(12, new ArrayList<>(List.of(
                new BadgesRepository.Badge(0, gold.caption()), new BadgesRepository.Badge(51, "ordinary"),
                new BadgesRepository.Badge(0, silver.caption()))));
        final int[] clicked = {-1};
        BadgePicker.showBadgeListActions(this, "12", new CharSequence[]{"Add", "Gold", "Ordinary", "Silver", "Tree", "Revoke seals", "Revoke badges"},
                true, entry, tree, i -> clicked[0] = i);
        checkActions(List.of("Add", "Gold", "Ordinary", "Silver", "Tree", "Revoke seals", "Revoke badges"), new int[]{
                R.drawable.msg_add, 100 + gold.kind.ordinal(), R.drawable.baseline_code_24, 100 + silver.kind.ordinal(),
                100 + tree.kind.ordinal(), R.drawable.msg_delete, R.drawable.msg_delete});
        assert !sheet.swipe && !sheet.nested && sheet.close;
        assert sheet.actions.get(5).destructive() && sheet.actions.get(6).destructive();
        assert BadgePicker.entryLabel(entry.badges.get(0), 0).equals("Gold supporter seal #0004\n2026-12-31");
        assert BadgePicker.entryLabel(entry.badges.get(1), 1).equals("Badge 2: ordinary");
        tap(4); assert clicked[0] == 4;
        BadgePicker.showBadgeListActions(this, "12", new CharSequence[]{"Gold", "Ordinary", "Silver", "Revoke badges"},
                false, entry, null, i -> clicked[0] = i);
        checkActions(List.of("Gold", "Ordinary", "Silver", "Revoke badges"), new int[]{100 + gold.kind.ordinal(),
                R.drawable.baseline_code_24, 100 + silver.kind.ordinal(), R.drawable.msg_delete});
        tap(2); assert clicked[0] == 2;

        // Neither the admin list nor the profile-admin entry invents a bulk
        // ordinary-badge action when the recipient owns only seals.
        var onlySeals = new BadgesRepository.Entry(12, new ArrayList<>(List.of(
                new BadgesRepository.Badge(0, gold.caption()), new BadgesRepository.Badge(0, silver.caption()))));
        showEntryMenu(onlySeals);
        assert !sheet.swipe && !sheet.nested && sheet.close;
        assert sheet.actions.size() == 3 : sheet.actions;
        assert sheet.actions.get(1).label().equals("Gold supporter seal #0004\n2026-12-31");
        assert sheet.actions.get(2).label().equals("Silver supporter seal #0002\n2026-12-31");
        BaseFragment profile = new BaseFragment();
        showEntryMenu(profile, onlySeals);
        assert profile.sheet.actions.size() == 3;
        assert profile.sheet.actions.get(1).label().equals(sheet.actions.get(1).label());
    }

    void run(String scenario) {
        verifySealArt();
        var repo = BadgesRepository.INSTANCE;
        repo.addBadge(12, 77, "second");
        if (scenario.endsWith("-full")) repo.addBadge(12, 78, "third");
        if (scenario.startsWith("grant-")) {
            BaseFragment fragment = new BaseFragment();
            showEntryMenu(fragment, repo.get(12));
            fragment.choose(scenario.replace("grant-", "menu-"));
        } else {
            showEntryMenu(repo.get(12));
            choose(scenario);
        }
    }

    void choose(String scenario) {
        var repo = BadgesRepository.INSTANCE;
        boolean full = scenario.equals("menu-full");
        assert sheet.title.equals("12");
        int badge = R.drawable.baseline_code_24, add = R.drawable.msg_add, delete = R.drawable.msg_delete;
        checkActions(full
                ? List.of("Badge 1: кофе", "Badge 2: second", "Badge 3: third", "Revoke all ordinary badges")
                : List.of("Add a badge", "Badge 1: кофе", "Badge 2: second", "Revoke all ordinary badges"),
                full ? new int[]{badge, badge, badge, delete} : new int[]{add, badge, badge, delete});
        if (scenario.equals("menu-add")) {
            tap(0);
            assert editor != null && editorDocument == 0 && editorCaption.isEmpty();
            editor.accept(78L, "third");
            assert published == 1 && repo.get(12).badges.size() == 3;
            assert repo.get(12).badges.get(2).documentId == 78 && repo.get(12).badges.get(2).text.equals("third");
            return;
        }
        if (scenario.equals("menu-all-current")) {
            tap(3);
            assert repo.get(12) == null && published == 1;
            return;
        }
        if (scenario.equals("menu-all")) {
            repo.addBadge(12, 78, "third");
            tap(3);
            assert repo.get(12) != null && repo.get(12).badges.size() == 3 && published == 0;
            return;
        }
        if (scenario.equals("menu-old-entry")) repo.removeBadge(12, 0);
        tap(full ? 0 : 1);
        assert sheet.title.equals("Badge 1");
        checkActions(List.of("Change emoji", "Edit text", "Revoke this badge"),
                new int[]{R.drawable.msg_edit, R.drawable.msg_edit, delete});
        if (scenario.equals("menu-revoke")) {
            repo.removeBadge(12, 0);
            tap(2);
        } else if (scenario.equals("menu-revoke-current") || full) {
            tap(2);
        } else if (scenario.equals("menu-emoji")) {
            tap(0);
            assert editor != null && editorDocument == 51 && editorCaption.equals("кофе");
            repo.removeBadge(12, 0);
            editor.accept(98L, editorCaption);
        } else {
            tap(1);
            if (scenario.equals("menu-edit")) repo.removeBadge(12, 0);
            if (scenario.equals("menu-closed")) closed = isFinished = true;
            input.accept("edited");
        }
        var after = repo.get(12);
        assert after != null;
        if (scenario.equals("menu-update")) {
            assert published == 1 && after.documentId == 51 && after.text.equals("edited");
        } else if (scenario.equals("menu-revoke-current") || full) {
            assert published == 1 && after.badges.size() == (full ? 2 : 1) && after.documentId == 77 && after.text.equals("second");
            if (full) assert after.badges.get(1).documentId == 78 && after.badges.get(1).text.equals("third");
        } else if (closed) {
            assert published == 0 && after.text.equals("кофе");
        } else {
            assert published == 0 && after.documentId == 77 && after.text.equals("second");
        }
    }

    void checkActions(List<String> labels, int[] icons) {
        assert sheet.actions.size() == labels.size();
        for (int i = 0; i < labels.size(); i++) {
            Action action = sheet.actions.get(i);
            assert action.label().equals(labels.get(i)) : action.label();
            assert action.icon() == icons[i] : action.icon();
            assert action.destructive() == (icons[i] == R.drawable.msg_delete);
        }
    }
}
