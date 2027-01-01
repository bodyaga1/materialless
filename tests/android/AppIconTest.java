package icons;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import icons.AppIconTest.LauncherIconController.LauncherIcon;

class TestFragment {
    public void onActivityResultFragment(int code, int result, AppIconTest.Intent data) {}
}

public class AppIconTest extends TestFragment {
    static class Queue extends ArrayDeque<Runnable> {
        boolean reject;
        boolean postRunnable(Runnable task) {return !reject && add(task);}
        void drain() {while (!isEmpty()) remove().run();}
    }
    static class Utilities {
        interface Callback<T> {void run(T value);}
        interface Callback0Return<T> {T run();}
        static final Queue globalQueue = new Queue();
    }
    static class AndroidUtilities {
        static final Queue ui = new Queue();
        static void runOnUIThread(Runnable task) {ui.add(task);}
    }
    static void drain() {
        while (!Utilities.globalQueue.isEmpty() || !AndroidUtilities.ui.isEmpty()) {
            Utilities.globalQueue.drain();
            AndroidUtilities.ui.drain();
        }
    }
    static class FileLog {static void e(Object... messages) {}}
    static class Build {
        static class VERSION {static int SDK_INT = 37;}
        static class VERSION_CODES {static final int O = 26, TIRAMISU = 33;}
    }
    static class SharedPreferences {
        final Map<String, Object> data = new HashMap<>();
        boolean failApply;
        boolean getBoolean(String k, boolean d) {return (Boolean)data.getOrDefault(k, d);}
        String getString(String k, String d) {return (String)data.getOrDefault(k, d);}
        boolean contains(String k) {return data.containsKey(k);}
        Editor edit() {return new Editor();}
        class Editor {
            final Map<String, Object> changes = new HashMap<>();
            Editor putBoolean(String k, boolean v) {changes.put(k, v); return this;}
            Editor putString(String k, String v) {changes.put(k, v); return this;}
            Editor remove(String k) {changes.put(k, null); return this;}
            void apply() {if (failApply) throw new IllegalStateException("synthetic apply failure"); changes.forEach((k,v) -> {if (v == null) data.remove(k); else data.put(k, v);});}
        }
    }
    static class Context {
        static final int MODE_PRIVATE = 0;
        final SharedPreferences preferences = new SharedPreferences();
        final ShortcutManager manager = new ShortcutManager();
        final PackageManager pm = new PackageManager();
        Context getApplicationContext() {return this;}
        Context getApplicationInfo() {return this;}
        String loadLabel(PackageManager pm) {return "test";}
        String getPackageName() {return "app.test";}
        File getFilesDir() {return new File(".");}
        Context getContentResolver() {return this;}
        InputStream openInputStream(Uri uri) {return new ByteArrayInputStream(new byte[]{1});}
        PackageManager getPackageManager() {return pm;}
        ShortcutManager getSystemService(Class<ShortcutManager> cls) {return manager;}
        SharedPreferences getSharedPreferences(String name, int mode) {return preferences;}
    }
    static class ApplicationLoader {static final Context applicationContext = new Context();}
    static class Uri {}
    record Rect(int x1,int y1,int x2,int y2) {}
    static class BitmapFactory {
        static boolean fail, failFile;
        static int fileDecodes;
        static Runnable afterDecode;
        static class Options {boolean inJustDecodeBounds; int outWidth, outHeight, inSampleSize;}
        static Bitmap decodeStream(InputStream in, Object padding, Options opts) {
            opts.outWidth = 811; opts.outHeight = 510;
            return fail || opts.inJustDecodeBounds ? null : new Bitmap();
        }
        static Bitmap decodeFile(String name) {
            fileDecodes++;
            Bitmap result;
            try {
                result = failFile || new File(name).length() == 0 ? null : new Bitmap(Files.readString(Path.of(name)));
            } catch (IOException e) {return null;}
            if (afterDecode != null) {
                Runnable action = afterDecode;
                afterDecode = null;
                action.run();
            }
            return result;
        }
    }
    static class Bitmap {
        enum Config {ARGB_8888}
        enum CompressFormat {PNG}
        static String error;
        final String content;
        Bitmap() {this("");}
        Bitmap(String content) {this.content = content;}
        static Bitmap createBitmap(int w, int h, Config config) {assert w == 512 && h == 512; return new Bitmap();}
        int getWidth() {return 811;}
        int getHeight() {return 510;}
        boolean compress(CompressFormat format, int quality, OutputStream out) throws IOException {
            out.write("new".getBytes());
            if ("throw".equals(error)) throw new IOException("no space");
            return !"false".equals(error);
        }
    }
    static class Canvas {
        Canvas(Bitmap b) {}
        void drawBitmap(Bitmap src, Rect from, Rect to, Object paint) {
            assert from.equals(new Rect(150, 0, 660, 510)) && to.equals(new Rect(0, 0, 512, 512));
        }
    }
    static class Os {
        static void rename(String src, String dest) throws IOException {
            if ("rename".equals(Bitmap.error)) throw new IOException("rename rejected");
            Files.move(Path.of(src), Path.of(dest), StandardCopyOption.REPLACE_EXISTING);
        }
    }
    static class Icon {static Icon createWithBitmap(Bitmap bitmap) {return new Icon();}}
    static class Intent {
        static final String ACTION_MAIN = "main", CATEGORY_LAUNCHER = "launcher";
        String action;
        final Class<?> receiver;
        Intent(Context c, Class<?> type) {receiver = type;}
        Intent setAction(String value) {action = value; return this;}
        String getAction() {return action;}
        Uri getData() {return new Uri();}
        void addCategory(String category) {}
    }
    abstract static class BroadcastReceiver {
        abstract public void onReceive(Context c, Intent intent);
        static class PendingResult {void finish() {}}
        PendingResult goAsync() {return new PendingResult();}
    }
    static class PendingIntent {
        static final int FLAG_IMMUTABLE = 1, FLAG_ONE_SHOT = 2, FLAG_CANCEL_CURRENT = 4;
        final Intent intent;
        PendingIntent(Intent intent) {this.intent = intent;}
        static PendingIntent getBroadcast(Context context, int code, Intent intent, int flags) {return new PendingIntent(intent);}
        PendingIntent getIntentSender() {return this;}
        void cancel() {}
        void send(Context c) throws Exception {
            ((BroadcastReceiver)intent.receiver.getDeclaredConstructor().newInstance()).onReceive(c, intent);
            drain();
        }
    }
    static class ShortcutInfo {
        final String id;
        boolean enabled = true;
        ShortcutInfo(String id) {this.id = id;}
        String getId() {return id;}
        boolean isEnabled() {return enabled;}
        static class Builder {
            final ShortcutInfo info;
            Builder(Context c, String id) {info = new ShortcutInfo(id);}
            Builder setShortLabel(CharSequence label) {return this;}
            Builder setIcon(Icon icon) {return this;}
            Builder setIntent(Intent intent) {return this;}
            ShortcutInfo build() {return info;}
        }
    }
    static class ShortcutManager {
        boolean supported = true, pinned, reject, throwing, locked, failDisable, failRequest;
        int requests, updates;
        final ShortcutInfo icon = new ShortcutInfo("custom_app_icon");
        final List<PendingIntent> results = new ArrayList<>();
        boolean isRequestPinShortcutSupported() {return supported;}
        List<ShortcutInfo> getPinnedShortcuts() {
            if (locked) throw new IllegalStateException("locked");
            var other = new ShortcutInfo("unrelated");
            return pinned ? List.of(other, icon) : List.of(other);
        }
        boolean requestPinShortcut(ShortcutInfo s, PendingIntent callback) {
            assert s.id.equals(icon.id);
            requests++;
            results.add(callback);
            return supported && !failRequest;
        }
        void approve(int index) throws Exception {
            pinned = icon.enabled = true;
            assert results.get(index) != null : "no confirmation receiver";
            results.get(index).send(ApplicationLoader.applicationContext);
        }
        boolean updateShortcuts(List<ShortcutInfo> list) {
            assert list.size() == 1 && list.get(0).id.equals(icon.id);
            updates++;
            if (throwing) throw new IllegalStateException("update rejected");
            return !reject;
        }
        void enableShortcuts(List<String> ids) {assert ids.equals(List.of(icon.id)); icon.enabled = true;}
        void disableShortcuts(List<String> ids, CharSequence label) {
            assert ids.equals(List.of(icon.id));
            if (failDisable) throw new IllegalStateException("disable rejected");
            icon.enabled = false;
        }
    }
    record ComponentName(String pkg, String name) {}
    static class PackageManager {
        static final int COMPONENT_ENABLED_STATE_DEFAULT = 0, COMPONENT_ENABLED_STATE_ENABLED = 1,
                COMPONENT_ENABLED_STATE_DISABLED = 2, DONT_KILL_APP = 1;
        record ComponentEnabledSetting(ComponentName name, int state, int flags) {}
        final Map<ComponentName,Integer> states = new HashMap<>();
        int writes, batches, failAt;
        boolean disappeared;
        int getComponentEnabledSetting(ComponentName name) {return states.getOrDefault(name, 0);}
        void setComponentEnabledSetting(ComponentName name, int state, int flags) {
            if (++writes == failAt) throw new IllegalStateException("write failed");
            states.put(name, state);
            disappeared |= enabled().isEmpty();
        }
        void setComponentEnabledSettings(List<ComponentEnabledSetting> settings) {
            batches++;
            if (failAt != 0) throw new IllegalStateException("batch failed");
            for (var s : settings) states.put(s.name(), s.state());
        }
        List<LauncherIcon> enabled() {
            return Arrays.stream(LauncherIcon.values()).filter(LauncherIconController::isEnabled).toList();
        }
    }
    static class Activity {
        static final int RESULT_OK = -1;
        int calls;
        Activity getSplashScreen() {return this;}
        void setSplashScreenTheme(int id) {calls++;}
    }
    static class LaunchActivity {static final Activity instance = new Activity();}
    // CONTROLLER
    // CUSTOM
    static class AppIcons {
        static boolean locked(LauncherIcon icon) {return false;}
        static int tint(int c) {return c;}
        static int accent(Object... args) {return 0;}
        // MANAGER
    }
    static class View {
        static final int VISIBLE = 0, GONE = 8;
        boolean selected;
        int visibility = VISIBLE;
        void set(LauncherIcon icon) {}
        void set(LauncherIcon icon, boolean fade) {}
        void setSelected(boolean value) {selected = value;}
        boolean isSelected() {return selected;}
        void invalidate() {}
        Context getContext() {return ApplicationLoader.applicationContext;}
        void setText(CharSequence text, boolean animated) {}
        void setVisibility(int visibility) {this.visibility = visibility;}
        void setCustom(Bitmap b, CharSequence label) {}
        void setEnabled(boolean value) {}
        void setLoading(boolean value) {}
    }
    static class ImageView extends View {
        Bitmap bitmap;
        int assignments;
        void setImageBitmap(Bitmap bitmap) {this.bitmap = bitmap; assignments++;}
    }
    static class AppIconCell extends View {
        LauncherIcon icon;
        AppIconCell(LauncherIcon icon) {this.icon = icon;}
        LauncherIcon getIcon() {return icon;}
        @Override void set(LauncherIcon icon, boolean selected) {this.icon = icon; setSelected(selected);}
    }
    static class RecyclerView {
        static class ViewHolder {
            final View itemView;
            ViewHolder(View v) {itemView = v;}
        }
    }
    static class ListView {
        final ArrayList<View> children = new ArrayList<>();
        int getChildCount() {return children.size();}
        View getChildAt(int i) {return children.get(i);}
    }
    static class PremiumFeatureBottomSheet {PremiumFeatureBottomSheet(Object... args) {}}
    static class PremiumPreviewFragment {static int PREMIUM_FEATURE_APPLICATION_ICONS;}
    static class FloatingDockConfig {static String tr(String ru, String en) {return en;}}
    static class R {
        static class string {static int AppIconsApply;}
        static class raw {static int error = 1, info = 2;}
    }
    static class AppIconBulletinLayout {AppIconBulletinLayout(Object... args) {}}
    static class Bulletin {
        static int DURATION_SHORT, shown;
        static Bulletin make(Object... args) {return new Bulletin();}
        void show() {shown++;}
    }
    static class BulletinFactory {
        static int last;
        static BulletinFactory of(Object screen) {return new BulletinFactory();}
        Bulletin createSimpleBulletin(int icon, CharSequence text) {last = icon; return new Bulletin();}
    }
    static final LauncherIcon light = LauncherIcon.MATERIALLESS_LIGHT, dark = LauncherIcon.EXTERALESS;
    static final int REQUEST_CUSTOM_ICON = 5217;
    View heroView = new View(), resetButton = new View(), button = new View();
    final Context context = ApplicationLoader.applicationContext;
    final PackageManager pm = context.pm;
    final ShortcutManager sm = context.manager;
    LauncherIcon appliedIcon = light, previewIcon = light;
    boolean isFinished;
    boolean isFinishing() {return isFinished;}
    void finishFragment() {isFinished = true;}
    Context getParentActivity() {return isFinished ? null : context;}
    Context getContext() {return getParentActivity();}
    Object getResourceProvider() {return null;}
    void showDialog(Object d) {}
    String getString(int id) {return "icon";}
    void animateTint(int tint) {}
    int heroUpdates;
    void updateHeroNeighbors() {heroUpdates++;}
    void pickCustomIcon() {throw new AssertionError("unexpected picker");}
    ListView listView;
    final List<LauncherIcon> icons = List.of(light, dark);
    CustomCell visibleCell() {
        listView = new ListView();
        CustomCell c = new CustomCell();
        listView.children.add(c);
        listView.children.add(new AppIconCell(light));
        listView.children.add(new AppIconCell(dark));
        new Adapter().onBindViewHolder(new RecyclerView.ViewHolder(c), 0);
        return c;
    }
    private void assertPhoto(CustomCell c, String expected) {
        assert (c.image.bitmap == null ? expected == null : c.image.bitmap.content.equals(expected)) : "wrong thumbnail";
        assert c.plus.visibility == (expected == null ? View.VISIBLE : View.GONE) : "wrong placeholder";
    }
    private void previewOther() {preview(previewIcon == light ? dark : light);}
    void testPreview(String scenario) throws Exception {
        if (scenario.equals("preview-absent")) Files.delete(photo);
        CustomCell c = visibleCell();
        assertPhoto(c, scenario.equals("preview-absent") ? null : "old");
        switch (scenario) {
            case "preview-stock" -> {
                for (int i = 0; i < 20; i++) {
                    LauncherIcon other = previewIcon == light ? dark : light;
                    preview(other, i % 2 == 0);
                    drain();
                    assert !c.isSelected() && previewIcon == other;
                    for (int index = 1; index <= 2; index++) {
                        AppIconCell stock = (AppIconCell) listView.getChildAt(index);
                        assert stock.isSelected() == (stock.icon == other);
                    }
                }
                assert heroUpdates == 20;
                assert BitmapFactory.fileDecodes == 1 : "decode count: " + BitmapFactory.fileDecodes;
                assert c.image.assignments == 1;
            }
            case "preview-custom-selection" -> {
                selectSavedCustom();
                assert c.isSelected() && customSelected;
                int decodes = BitmapFactory.fileDecodes;
                previewOther();
                assert !c.isSelected() && !customSelected;
                assertPhoto(c, "old");
                assert BitmapFactory.fileDecodes == decodes;
            }
            case "preview-external-replace-reset" -> {
                // A previous fragment may finish a queued task after a new cell has bound.
                AppIconTest previous = new AppIconTest();
                previous.onActivityResultFragment(REQUEST_CUSTOM_ICON, Activity.RESULT_OK, new Intent(context, null));
                previous.isFinished = true;
                drain();
                previewOther();
                assertPhoto(c, "new");
                int decodes = BitmapFactory.fileDecodes;
                previewOther();
                assert BitmapFactory.fileDecodes == decodes;
                CustomAppIcon.reset(context);
                previewOther();
                assertPhoto(c, null);
                int assignments = c.image.assignments;
                previewOther();
                assert c.image.assignments == assignments;
            }
            case "preview-rebind" -> {
                assert CustomAppIcon.save(context, new Uri());
                new Adapter().onBindViewHolder(new RecyclerView.ViewHolder(c), 0);
                assertPhoto(c, "new");
                int decodes = BitmapFactory.fileDecodes;
                refreshCells();
                assert BitmapFactory.fileDecodes == decodes + 1;
                decodes = BitmapFactory.fileDecodes;
                assertPhoto(new AppIconTest().visibleCell(), "new");
                assert BitmapFactory.fileDecodes == decodes + 1;
                CustomAppIcon.reset(context);
                new Adapter().onBindViewHolder(new RecyclerView.ViewHolder(c), 0);
                assertPhoto(c, null);
            }
            case "preview-failed-mutation" -> {
                int decodes = BitmapFactory.fileDecodes;
                for (String error : List.of("false", "throw", "rename")) {
                    Bitmap.error = error;
                    assert !CustomAppIcon.save(context, new Uri());
                    previewOther();
                    assertPhoto(c, "old");
                }
                sm.failDisable = true;
                assert !CustomAppIcon.disable(context, true);
                previewOther();
                assertPhoto(c, "old");
                assert BitmapFactory.fileDecodes == decodes;
            }
            case "preview-prefs-failure" -> {
                context.preferences.failApply = true;
                assert !CustomAppIcon.save(context, new Uri());
                context.preferences.failApply = false;
                previewOther();
                assertPhoto(c, "new");
                int decodes = BitmapFactory.fileDecodes;
                context.preferences.failApply = true;
                assert !CustomAppIcon.disable(context, true);
                context.preferences.failApply = false;
                previewOther();
                assertPhoto(c, "new");
                assert BitmapFactory.fileDecodes == decodes;
            }
            case "preview-concurrent-mutation" -> {
                BitmapFactory.afterDecode = () -> {assert CustomAppIcon.save(context, new Uri());};
                refreshCells(); // changed during the decode, so its revision is not valid
                previewOther();
                assertPhoto(c, "new");
                int decodes = BitmapFactory.fileDecodes;
                previewOther();
                assert BitmapFactory.fileDecodes == decodes;
            }
            case "preview-unreadable" -> {
                BitmapFactory.failFile = true;
                refreshCells();
                assertPhoto(c, null);
                BitmapFactory.failFile = false;
                previewOther();
                assertPhoto(c, "old");
            }
            case "preview-absent" -> {
                int assignments = c.image.assignments;
                previewOther();
                assert c.image.assignments == assignments;
                assert CustomAppIcon.save(context, new Uri());
                previewOther();
                assertPhoto(c, "new");
            }
            default -> throw new AssertionError(scenario);
        }
    }
    String customTitle() {return "custom";}
    // SCREEN

    final Path photo = Path.of("custom_app_icon.png");
    boolean active() {return CustomAppIcon.isApplied(context);}
    CustomAppIcon.Result request() {return CustomAppIcon.apply(context, "icon");}
    void activate() {
        sm.pinned = true;
        assert request() == CustomAppIcon.Result.UPDATED && active();
    }
    void run(String s) throws Exception {
        Files.writeString(photo, "old");
        if (s.startsWith("preview-")) {testPreview(s); return;}
        switch (s) {
            case "disable-fail-stock" -> {
                activate(); sm.failDisable = true; previewIcon = dark;
                apply(); drain();
                assert BulletinFactory.last == R.raw.error && active();
                assert pm.enabled().equals(List.of(light)) && appliedIcon == light : "changed launcher despite failure";
            }
            case "retry-confirmed", "removed-manually" -> {
                customSelected = customDirty = true;
                apply(); drain(); sm.approve(0);
                if (s.equals("removed-manually")) sm.pinned = false;
                apply(); drain();
                assert sm.updates == 0;
                assert sm.requests == (sm.pinned ? 1 : 2) && isFinished == sm.pinned;
            }
            case "pending-stock" -> {
                assert request() == CustomAppIcon.Result.PIN_REQUESTED;
                apply(); drain(); sm.approve(0);
                assert !active() && !sm.icon.enabled && Files.exists(photo);
            }
            case "recreated", "custom-closed" -> {
                customSelected = customDirty = true;
                apply(); Utilities.globalQueue.drain();
                if (s.equals("recreated")) button = new View(); else isFinished = true;
                drain(); assert Bulletin.shown == 0;
            }
            case "reset-fail-ui" -> {
                activate(); sm.failDisable = true; customSelected = true;
                resetCustom(); drain();
                assert active() && customSelected && BulletinFactory.last == R.raw.error;
            }
            case "custom-queue-rejected" -> {
                Utilities.globalQueue.reject = true;
                customSelected = customDirty = true;
                apply(); drain();
                assert BulletinFactory.last == R.raw.error && sm.requests == 0;
                Utilities.globalQueue.reject = false;
                apply(); drain(); assert sm.requests == 1;
            }
            case "failed-request" -> {
                sm.failRequest = true;
                assert request() == CustomAppIcon.Result.FAILED && !CustomAppIcon.hasSelection(context);
            }
            case "startup-fail" -> {
                pm.failAt = 1;
                pm.states.put(dark.getComponentName(context), 1);
                LauncherIconController.tryFixLauncherIconIfNeeded();
                assert !pm.enabled().isEmpty();
            }
            case "write", "write-false", "write-throw", "write-rename", "decode-failed", "new-photo" -> {
                activate();
                Bitmap.error = s.replace("write-", "");
                BitmapFactory.fail = s.equals("decode-failed");
                boolean saved = CustomAppIcon.save(context, new Uri());
                boolean expected = s.equals("write") || s.equals("new-photo");
                assert saved == expected;
                assert Files.readString(photo).equals(expected ? "new" : "old");
                assert new File(".").list().length == 1 : "temporary file left behind";
                if (!expected || s.equals("new-photo")) assert active() != expected;
            }
            case "request", "decline-retry", "approve", "late-reset", "late-unapply", "late-photo", "late-retry" -> {
                assert request() == CustomAppIcon.Result.PIN_REQUESTED;
                if (s.equals("request")) {assert !active(); return;}
                if (s.equals("decline-retry")) {assert !active(); assert request() == CustomAppIcon.Result.PIN_REQUESTED; assert sm.requests == 2; return;}
                if (s.equals("late-reset")) CustomAppIcon.reset(context);
                if (s.equals("late-unapply")) CustomAppIcon.unapply(context);
                if (s.equals("late-photo")) assert CustomAppIcon.save(context, new Uri());
                if (s.equals("late-retry")) assert request() == CustomAppIcon.Result.PIN_REQUESTED;
                sm.approve(0);
                assert active() == s.equals("approve");
                if (s.equals("late-retry")) {sm.approve(1); assert active();}
                else assert sm.icon.enabled == s.equals("approve");
            }
            case "unsupported", "old-android", "locked", "missing" -> {
                if (s.equals("unsupported")) sm.supported = false;
                if (s.equals("old-android")) Build.VERSION.SDK_INT = 25;
                if (s.equals("locked")) sm.locked = true;
                if (s.equals("missing")) Files.delete(photo);
                assert request() == CustomAppIcon.Result.FAILED && !active() && sm.requests == 0;
            }
            case "update", "rate-limit", "failed-update" -> {
                sm.pinned = true; sm.icon.enabled = false;
                sm.reject = s.equals("rate-limit"); sm.throwing = s.equals("failed-update");
                boolean success = s.equals("update");
                assert request() == (success ? CustomAppIcon.Result.UPDATED : CustomAppIcon.Result.FAILED);
                assert sm.updates == 1 && sm.requests == 0 && sm.icon.enabled == success && active() == success;
            }
            case "unapply", "reset", "failed-disable", "failed-reset" -> {
                activate();
                sm.failDisable = s.startsWith("failed");
                if (s.endsWith("reset")) CustomAppIcon.reset(context); else CustomAppIcon.unapply(context);
                assert Files.exists(photo) == !s.equals("reset");
                assert active() == sm.failDisable && sm.icon.enabled == sm.failDisable;
            }
            case "same-stock", "different-stock", "stock-fail", "stock-closed", "double-tap" -> {
                activate();
                if (!s.equals("same-stock")) previewIcon = dark;
                if (s.equals("stock-fail")) pm.failAt = 1;
                apply();
                if (s.equals("double-tap")) apply();
                assert active() && Bulletin.shown == 0 && !isFinished : "premature UI success or shortcut disabled";
                if (s.equals("stock-closed")) isFinished = true;
                drain();
                assert active() == s.equals("stock-fail") && sm.icon.enabled == active();
                assert Files.exists(photo);
                assert pm.enabled().equals(List.of(s.equals("stock-fail") ? light : previewIcon));
                if (s.equals("stock-closed")) assert Bulletin.shown == 0;
                if (s.equals("stock-fail")) assert BulletinFactory.last == R.raw.error && appliedIcon == light;
                if (s.equals("double-tap")) assert Bulletin.shown == 1;
            }
            case "custom-worker", "custom-retry" -> {
                customSelected = customDirty = true;
                apply();
                if (s.equals("custom-worker")) assert sm.requests == 0;
                drain();
                assert sm.requests == 1;
                apply(); drain();
                assert sm.requests == 2 && !isFinished;
            }
            case "save-worker" -> {
                onActivityResultFragment(REQUEST_CUSTOM_ICON, Activity.RESULT_OK, new Intent(context, null));
                assert Files.readString(photo).equals("old");
                drain(); assert Files.readString(photo).equals("new") && customSelected;
            }
            case "reset-worker" -> {
                activate(); customSelected = true; resetCustom();
                assert active() && Files.exists(photo);
                drain(); assert !active() && !Files.exists(photo) && !customSelected;
            }
            case "alias-pre33", "alias-33", "alias-fail", "alias-rollback" -> {
                Build.VERSION.SDK_INT = s.equals("alias-33") ? 33 : 32;
                pm.failAt = s.equals("alias-fail") ? 1 : s.equals("alias-rollback") ? 2 : 0;
                try {LauncherIconController.setIcon(dark);} catch (RuntimeException e) {assert pm.failAt != 0;}
                assert !pm.disappeared : "no launchable component during switch";
                assert pm.enabled().equals(List.of(pm.failAt == 0 ? dark : light)) : pm.enabled();
                if (Build.VERSION.SDK_INT == 33) assert pm.batches == 1 && pm.writes == 0;
            }
            case "alias-multiple", "alias-none" -> {
                if (s.equals("alias-none")) pm.states.put(light.getComponentName(context), 2);
                else pm.states.put(dark.getComponentName(context), 1);
                LauncherIconController.tryFixLauncherIconIfNeeded();
                assert pm.enabled().equals(List.of(s.equals("alias-none") ? light : dark));
            }
            case "pending-fail", "pending-repeat", "pending-success", "queue-rejected" -> {
                if (s.equals("pending-fail")) pm.failAt = 1;
                Utilities.globalQueue.reject = s.equals("queue-rejected");
                AppIcons.apply(dark);
                if (s.equals("pending-repeat")) {
                    AppIcons.apply(light); AppIcons.apply(dark);
                    Utilities.globalQueue.remove().run(); Utilities.globalQueue.remove().run();
                    pm.states.clear();
                    assert AppIcons.current() == dark : "earlier request cleared the latest choice";
                }
                drain();
                boolean success = s.equals("pending-repeat") || s.equals("pending-success");
                assert AppIcons.current() == (success ? dark : light);
                assert LaunchActivity.instance.calls == (success ? 1 : 0);
            }
            default -> throw new AssertionError(s);
        }
    }
    public static void main(String[] args) throws Exception {new AppIconTest().run(args[0]);}
}
