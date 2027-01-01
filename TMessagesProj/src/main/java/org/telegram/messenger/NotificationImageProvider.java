package org.telegram.messenger;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.UriMatcher;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.List;

public class NotificationImageProvider extends ContentProvider implements NotificationCenter.NotificationCenterDelegate {

	private static String authority;
	private static UriMatcher matcher;

	private final Object sync = new Object();

	public static String getAuthority() {
		if (authority == null) {
			authority = ApplicationLoader.getApplicationId() + ".notification_image_provider";
		}
		return authority;
	}

	private static UriMatcher getUriMatcher() {
		if (matcher == null) {
			matcher = new UriMatcher(UriMatcher.NO_MATCH);
			matcher.addURI(getAuthority(), "msg_media_raw/#/*", 1); // content://org.telegram..../msg_media_raw/account/filename.ext
		}
		return matcher;
	}

	@Override
	public boolean onCreate() {
		for (int i = 0; i < UserConfig.MAX_ACCOUNT_COUNT; i++) {
			NotificationCenter.getInstance(i).addObserver(this, NotificationCenter.fileLoaded);
		}
		return true;
	}

	@Override
	public void shutdown() {
		for (int i = 0; i < UserConfig.MAX_ACCOUNT_COUNT; i++) {
			NotificationCenter.getInstance(i).removeObserver(this, NotificationCenter.fileLoaded);
		}
	}

	@Nullable
	@Override
	public Cursor query(@NonNull Uri uri, @Nullable String[] projection, @Nullable String selection, @Nullable String[] selectionArgs, @Nullable String sortOrder) {
		return null;
	}

	@Nullable
	@Override
	public String getType(@NonNull Uri uri) {
		return null;
	}

	@Nullable
	@Override
	public Uri insert(@NonNull Uri uri, @Nullable ContentValues values) {
		return null;
	}

	@Override
	public int delete(@NonNull Uri uri, @Nullable String selection, @Nullable String[] selectionArgs) {
		return 0;
	}

	@Override
	public int update(@NonNull Uri uri, @Nullable ContentValues values, @Nullable String selection, @Nullable String[] selectionArgs) {
		return 0;
	}

	@Nullable
	@Override
	public String[] getStreamTypes(@NonNull Uri uri, @NonNull String mimeTypeFilter) {
		if (mimeTypeFilter.startsWith("*/") || mimeTypeFilter.startsWith("image/")) {
			return new String[]{"image/jpeg", "image/png", "image/webp"};
		}
		return null;
	}

	@Nullable
	@Override
	public ParcelFileDescriptor openFile(@NonNull Uri uri, @NonNull String mode) throws FileNotFoundException {
		if (!"r".equals(mode)) {
			throw new SecurityException("Can only open files for read");
		}
		if (getUriMatcher().match(uri) == 1) {
			List<String> path = uri.getPathSegments();
			int account = Integer.parseInt(path.get(1));
			String name = path.get(2);
			String finalPath = uri.getQueryParameter("final_path");
			String fallbackPath = uri.getQueryParameter("fallback");
			if (account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT || TextUtils.isEmpty(finalPath)) {
				throw new FileNotFoundException("Invalid notification image");
			}
			File finalFile = new File(finalPath);
			ApplicationLoader.postInitApplication();
			if (AndroidUtilities.isInternalUri(Uri.fromFile(finalFile))) {
				throw new SecurityException("trying to read internal file");
			}
			// Each read has its own monotonic deadline. A failed transfer must
			// not retain a stale filename/timestamp or affect another account.
			final long deadline = SystemClock.elapsedRealtime() + 3000;
			synchronized (sync) {
				while (!finalFile.exists()) {
					long remaining = deadline - SystemClock.elapsedRealtime();
					if (remaining <= 0) break;
					try {
						sync.wait(Math.min(remaining, 250));
					} catch (InterruptedException interrupted) {
						Thread.currentThread().interrupt();
						break;
					}
				}
			}
			if (!finalFile.exists()) {
				if (BuildVars.LOGS_ENABLED) {
					FileLog.w("Waiting for " + name + " to download timed out");
				}
				if (TextUtils.isEmpty(fallbackPath)) {
					throw new FileNotFoundException("Download timed out");
				}
				File fallback = new File(fallbackPath);
				if (AndroidUtilities.isInternalUri(Uri.fromFile(fallback))) {
					throw new SecurityException("trying to read internal file");
				}
				return ParcelFileDescriptor.open(fallback, ParcelFileDescriptor.MODE_READ_ONLY);
			}
			if (AndroidUtilities.isInternalUri(Uri.fromFile(finalFile))) {
				throw new SecurityException("trying to read internal file");
			}
			return ParcelFileDescriptor.open(finalFile, ParcelFileDescriptor.MODE_READ_ONLY);
		}
		throw new FileNotFoundException("Invalid URI");
	}

	@Override
	public void didReceivedNotification(int id, int account, Object... args) {
		if (id == NotificationCenter.fileLoaded) {
			synchronized (sync) {
				sync.notifyAll();
			}
		}
	}
}
