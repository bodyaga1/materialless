package app.exteraless.appicons;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.system.Os;

import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;
import org.telegram.ui.LaunchActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Collections;
import java.util.UUID;

/**
 * Своя иконка приложения для рабочего стола.
 * Android не позволяет подменить картинку самой иконки лаунчера, поэтому выбранное
 * изображение становится ярлыком на рабочем столе, который запускает приложение.
 * Больше нигде в приложении эта картинка не используется.
 */
public final class CustomAppIcon {

    private static final String FILE = "custom_app_icon.png";
    private static final String SHORTCUT_ID = "custom_app_icon";
    private static final String APPLIED = "applied";
    private static final String PENDING = "pending_pin";
    private static final int SIZE = 512;
    private static volatile long imageRevision;

    private CustomAppIcon() {
    }

    private static File file(Context context) {
        return new File(context.getFilesDir(), FILE);
    }

    static long imageRevision() {
        return imageRevision;
    }

    public static Bitmap load(Context context) {
        final File f = file(context);
        return f.exists() ? BitmapFactory.decodeFile(f.getAbsolutePath()) : null;
    }

    /** Читает картинку, обрезает по центру до квадрата 512×512 и сохраняет. */
    public static synchronized boolean save(Context context, Uri uri) {
        File temp = null;
        try {
            final BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return false;
            }
            final BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = Math.max(1, Math.min(bounds.outWidth, bounds.outHeight) / SIZE);
            final Bitmap source;
            try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                source = BitmapFactory.decodeStream(in, null, options);
            }
            if (source == null) {
                return false;
            }
            final int side = Math.min(source.getWidth(), source.getHeight());
            final Rect from = new Rect((source.getWidth() - side) / 2, (source.getHeight() - side) / 2,
                    (source.getWidth() + side) / 2, (source.getHeight() + side) / 2);
            final Bitmap square = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
            new Canvas(square).drawBitmap(source, from, new Rect(0, 0, SIZE, SIZE), null);
            temp = File.createTempFile("custom_icon_", ".tmp", context.getFilesDir());
            try (FileOutputStream out = new FileOutputStream(temp)) {
                if (!square.compress(Bitmap.CompressFormat.PNG, 100, out)) return false;
            }
            Os.rename(temp.getAbsolutePath(), file(context).getAbsolutePath());
            imageRevision++;
            prefs(context).edit().remove(PENDING).putBoolean(APPLIED, false).apply();
            return true;
        } catch (Throwable t) {
            FileLog.e(t);
            return false;
        } finally {
            if (temp != null && temp.exists()) temp.delete();
        }
    }

    public static boolean exists(Context context) {
        return file(context).exists();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("custom_app_icon", Context.MODE_PRIVATE);
    }

    /** Выбранная своя иконка уже применена (а не только выбрана для просмотра). */
    public static boolean isApplied(Context context) {
        return exists(context) && prefs(context).getBoolean(APPLIED, false);
    }

    static boolean hasSelection(Context context) {
        return isApplied(context) || prefs(context).contains(PENDING);
    }

    private static ShortcutInfo pinnedIcon(ShortcutManager manager) {
        for (ShortcutInfo info : manager.getPinnedShortcuts()) {
            if (SHORTCUT_ID.equals(info.getId())) return info;
        }
        return null;
    }

    /** Пользователь мог убрать ярлык вручную. Вызывается в фоновой очереди. */
    static synchronized boolean stillApplied(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !isApplied(context)) return false;
        try {
            ShortcutManager manager = context.getSystemService(ShortcutManager.class);
            if (manager == null) return false;
            ShortcutInfo icon = pinnedIcon(manager);
            if (icon != null && icon.isEnabled()) return true;
            prefs(context).edit().putBoolean(APPLIED, false).apply();
        } catch (RuntimeException e) {
            FileLog.e(e);
        }
        return false;
    }

    public static boolean pinSupported(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return false;
        }
        final ShortcutManager manager = context.getSystemService(ShortcutManager.class);
        return manager != null && manager.isRequestPinShortcutSupported();
    }

    public enum Result {UPDATED, PIN_REQUESTED, FAILED}

    private static ShortcutInfo build(Context context, CharSequence label, Bitmap bitmap) {
        final Intent intent = new Intent(context, LaunchActivity.class);
        intent.setAction(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        return new ShortcutInfo.Builder(context, SHORTCUT_ID)
                .setShortLabel(label)
                .setIcon(Icon.createWithBitmap(bitmap))
                .setIntent(intent)
                .build();
    }

    /**
     * Применяет сохранённую картинку. Если ярлык уже стоит на рабочем столе, его картинка
     * заменяется на месте (без нового ярлыка и без подтверждения); новый ярлык создаётся
     * только в первый раз.
     */
    public static synchronized Result apply(Context context, CharSequence label) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return Result.FAILED;
        }
        try {
            final Bitmap bitmap = load(context);
            final ShortcutManager manager = context.getSystemService(ShortcutManager.class);
            if (bitmap == null || manager == null) return Result.FAILED;
            final ShortcutInfo pinned = pinnedIcon(manager);
            if (pinned != null) {
                if (!manager.updateShortcuts(Collections.singletonList(build(context, label, bitmap)))) {
                    return Result.FAILED;
                }
                if (!pinned.isEnabled()) manager.enableShortcuts(Collections.singletonList(SHORTCUT_ID));
                prefs(context).edit().remove(PENDING).putBoolean(APPLIED, true).apply();
                return Result.UPDATED;
            }
            prefs(context).edit().remove(PENDING).putBoolean(APPLIED, false).apply();
            if (!manager.isRequestPinShortcutSupported()) {
                return Result.FAILED;
            }
            String request = UUID.randomUUID().toString();
            Intent intent = new Intent(context, PinResultReceiver.class).setAction(request);
            PendingIntent confirmation = PendingIntent.getBroadcast(context, 0, intent,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_ONE_SHOT);
            boolean sent = false;
            try {
                prefs(context).edit().putString(PENDING, request).apply();
                sent = manager.requestPinShortcut(build(context, label, bitmap), confirmation.getIntentSender());
                if (sent) return Result.PIN_REQUESTED;
            } finally {
                if (!sent) {
                    prefs(context).edit().remove(PENDING).apply();
                    confirmation.cancel();
                }
            }
        } catch (Throwable t) {
            FileLog.e(t);
        }
        return Result.FAILED;
    }

    public static final class PinResultReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            String request = intent.getAction();
            if (request == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
            PendingResult result = goAsync();
            Context app = context.getApplicationContext();
            if (!Utilities.globalQueue.postRunnable(() -> {
                try {
                    confirmPin(app, request);
                } finally {
                    result.finish();
                }
            })) result.finish();
        }
    }

    private static synchronized void confirmPin(Context context, String request) {
        SharedPreferences settings = prefs(context);
        String pending = settings.getString(PENDING, null);
        if (request.equals(pending) && exists(context)) {
            settings.edit().remove(PENDING).putBoolean(APPLIED, true).apply();
        } else if (pending == null && !isApplied(context)) {
            // Подтверждение пришло после сброса, выбора другого фото или возврата к штатной иконке.
            disable(context, false);
        }
    }

    /**
     * Снимает свою иконку с лаунчера, но оставляет сохранённое фото: пункт «Своя иконка»
     * остаётся в списке. Фото удаляет только {@link #reset(Context)} (кнопка «Сброс»).
     */
    public static void unapply(Context context) {
        disable(context, false);
    }

    public static void reset(Context context) {
        disable(context, true);
    }

    static synchronized boolean disable(Context context, boolean reset) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                final ShortcutManager manager = context.getSystemService(ShortcutManager.class);
                if (manager == null && hasSelection(context)) return false;
                if (manager != null) manager.disableShortcuts(Collections.singletonList(SHORTCUT_ID),
                        reset ? "Иконка сброшена" : "Иконка сменена");
            }
            prefs(context).edit().remove(PENDING).putBoolean(APPLIED, false).apply();
            File f = file(context);
            if (!reset || !f.exists()) return true;
            if (!f.delete()) return false;
            imageRevision++;
            return true;
        } catch (Throwable t) {
            FileLog.e(t);
            return false;
        }
    }
}
