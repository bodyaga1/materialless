package app.exteraless.appicons;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;

import org.telegram.messenger.FileLog;
import org.telegram.ui.LaunchActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Collections;

/**
 * Своя иконка приложения для рабочего стола.
 * Android не позволяет подменить картинку самой иконки лаунчера, поэтому выбранное
 * изображение становится ярлыком на рабочем столе, который запускает приложение.
 * Больше нигде в приложении эта картинка не используется.
 */
public final class CustomAppIcon {

    private static final String FILE = "custom_app_icon.png";
    private static final String SHORTCUT_ID = "custom_app_icon";
    private static final int SIZE = 512;

    private CustomAppIcon() {
    }

    private static File file(Context context) {
        return new File(context.getFilesDir(), FILE);
    }

    public static Bitmap load(Context context) {
        final File f = file(context);
        return f.exists() ? BitmapFactory.decodeFile(f.getAbsolutePath()) : null;
    }

    /** Читает картинку, обрезает по центру до квадрата 512×512 и сохраняет. */
    public static boolean save(Context context, Uri uri) {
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
            try (FileOutputStream out = new FileOutputStream(file(context))) {
                square.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            return true;
        } catch (Throwable t) {
            FileLog.e(t);
            return false;
        }
    }

    public static boolean exists(Context context) {
        return file(context).exists();
    }

    private static android.content.SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("custom_app_icon", Context.MODE_PRIVATE);
    }

    /** Выбранная своя иконка уже применена (а не только выбрана для просмотра). */
    public static boolean isApplied(Context context) {
        return exists(context) && prefs(context).getBoolean("applied", false);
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
    public static Result apply(Context context, CharSequence label) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return Result.FAILED;
        }
        final Bitmap bitmap = load(context);
        final ShortcutManager manager = context.getSystemService(ShortcutManager.class);
        if (bitmap == null || manager == null) {
            return Result.FAILED;
        }
        try {
            boolean pinned = false;
            for (ShortcutInfo info : manager.getPinnedShortcuts()) {
                if (SHORTCUT_ID.equals(info.getId())) {
                    pinned = true;
                    break;
                }
            }
            if (pinned) {
                manager.enableShortcuts(Collections.singletonList(SHORTCUT_ID));
                manager.updateShortcuts(Collections.singletonList(build(context, label, bitmap)));
                prefs(context).edit().putBoolean("applied", true).apply();
                return Result.UPDATED;
            }
            if (!manager.isRequestPinShortcutSupported()) {
                return Result.FAILED;
            }
            if (manager.requestPinShortcut(build(context, label, bitmap), null)) {
                prefs(context).edit().putBoolean("applied", true).apply();
                return Result.PIN_REQUESTED;
            }
        } catch (Throwable t) {
            FileLog.e(t);
        }
        return Result.FAILED;
    }

    /** Сброс: удаляет сохранённую картинку и отключает ярлык; обычная иконка приложения остаётся. */
    /**
     * Снимает свою иконку с лаунчера, но оставляет сохранённое фото: пункт «Своя иконка»
     * остаётся в списке. Фото удаляет только {@link #reset(Context)} (кнопка «Сброс»).
     */
    public static void unapply(Context context) {
        try {
            prefs(context).edit().putBoolean("applied", false).apply();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                final ShortcutManager manager = context.getSystemService(ShortcutManager.class);
                if (manager != null) {
                    manager.disableShortcuts(Collections.singletonList(SHORTCUT_ID), "Иконка сменена");
                }
            }
        } catch (Throwable t) {
            FileLog.e(t);
        }
    }

    public static void reset(Context context) {
        try {
            final File f = file(context);
            if (f.exists()) {
                f.delete();
            }
            prefs(context).edit().putBoolean("applied", false).apply();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                final ShortcutManager manager = context.getSystemService(ShortcutManager.class);
                if (manager != null) {
                    manager.disableShortcuts(Collections.singletonList(SHORTCUT_ID), "Иконка сброшена");
                }
            }
        } catch (Throwable t) {
            FileLog.e(t);
        }
    }
}
