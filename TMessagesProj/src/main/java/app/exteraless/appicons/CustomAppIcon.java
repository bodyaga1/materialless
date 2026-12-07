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

    public static boolean pinSupported(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return false;
        }
        final ShortcutManager manager = context.getSystemService(ShortcutManager.class);
        return manager != null && manager.isRequestPinShortcutSupported();
    }

    /** Просит систему добавить ярлык с сохранённой картинкой на рабочий стол; true, если запрос ушёл. */
    public static boolean pin(Context context, CharSequence label) {
        if (!pinSupported(context)) {
            return false;
        }
        final Bitmap bitmap = load(context);
        if (bitmap == null) {
            return false;
        }
        try {
            final ShortcutManager manager = context.getSystemService(ShortcutManager.class);
            final Intent intent = new Intent(context, LaunchActivity.class);
            intent.setAction(Intent.ACTION_MAIN);
            intent.addCategory(Intent.CATEGORY_LAUNCHER);
            final ShortcutInfo info = new ShortcutInfo.Builder(context, SHORTCUT_ID)
                    .setShortLabel(label)
                    .setIcon(Icon.createWithBitmap(bitmap))
                    .setIntent(intent)
                    .build();
            return manager.requestPinShortcut(info, null);
        } catch (Throwable t) {
            FileLog.e(t);
            return false;
        }
    }
}
