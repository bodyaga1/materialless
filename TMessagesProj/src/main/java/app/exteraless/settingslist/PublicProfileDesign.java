package app.exteraless.settingslist;

import org.json.JSONObject;
import app.exteraless.features.AvatarShapeIds;

/** Explicitly shareable presentation only. Never contains photo or Telegram account data. */
public record PublicProfileDesign(int style, int shape, int frame, int crop, boolean palette, boolean hideStar) {
    public PublicProfileDesign {
        if (!ProfileStudioStyle.valid(style) || !AvatarShapeIds.available(shape) || !AvatarFrameValues.validPreference(frame)
                || !AvatarPhotoCropValues.validPreference(crop) || AvatarPhotoCropValues.decode(crop).encode() != crop)
            throw new IllegalArgumentException("Invalid public profile design");
    }

    public static PublicProfileDesign decode(JSONObject data) {
        if (data == null) return null;
        try {
            int palette = readInt(data, "design_palette"), hide = readInt(data, "design_hide_star");
            if (palette < 0 || palette > 1 || hide < 0 || hide > 1) return null;
            return new PublicProfileDesign(readInt(data, "design_style"), readInt(data, "design_shape"),
                    readInt(data, "design_frame"), readInt(data, "design_crop"), palette == 1, hide == 1);
        } catch (Exception ignored) {
            return null;
        }
    }

    /** An old/malformed public response is not a confirmed deletion. */
    public static boolean isAbsent(JSONObject data) {
        if (data == null) return true;
        for (String field : new String[]{"design_style", "design_shape", "design_frame", "design_crop", "design_palette", "design_hide_star"}) {
            if (data.opt(field) != JSONObject.NULL) return false;
        }
        return true;
    }

    private static int readInt(JSONObject data, String field) {
        Object value = data.opt(field);
        if (!(value instanceof Integer) && !(value instanceof Long)) throw new IllegalArgumentException(field);
        long n = ((Number) value).longValue();
        if (n < 0 || n > Integer.MAX_VALUE) throw new IllegalArgumentException(field);
        return (int)n;
    }

    public JSONObject encode() {
        try {
            return new JSONObject().put("design_style", style).put("design_shape", shape).put("design_frame", frame)
                    .put("design_crop", crop).put("design_palette", palette ? 1 : 0).put("design_hide_star", hideStar ? 1 : 0);
        } catch (Exception impossible) {
            throw new IllegalStateException(impossible);
        }
    }
    public PublicProfileDesign withStyle(int value) { return new PublicProfileDesign(value, shape, frame, crop, palette, hideStar); }
    public PublicProfileDesign withShape(int value) { return new PublicProfileDesign(style, value, frame, crop, palette, hideStar); }
    public PublicProfileDesign withFrame(int value) { return new PublicProfileDesign(style, shape, value, crop, palette, hideStar); }
    public PublicProfileDesign withCrop(AvatarPhotoCropValues value) { return new PublicProfileDesign(style, shape, frame, value.encode(), palette, hideStar); }
    public PublicProfileDesign withPalette(boolean value) { return new PublicProfileDesign(style, shape, frame, crop, value, hideStar); }
    public PublicProfileDesign withHideStar(boolean value) { return new PublicProfileDesign(style, shape, frame, crop, palette, value); }
}
