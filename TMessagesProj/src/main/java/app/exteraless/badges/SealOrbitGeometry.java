package app.exteraless.badges;

/** A bounded ellipse around the portrait perimeter, not across the face. Units are physical pixels. */
final class SealOrbitGeometry {
    static final int MAX_SEALS = 3;
    static final double PERIOD_SECONDS = 12.0;
    float centerX, centerY, radiusX, radiusY, halfSize;

    boolean fit(float x, float y, float width, float height, float left, float top,
                float right, float bottom, float maxHalfSize, float gap) {
        if (width <= 0 || height <= 0 || right <= left || bottom <= top) return false;
        centerX = x + width * .5f;
        centerY = y + height * .5f;
        halfSize = Math.min(maxHalfSize, Math.min(width, height) * .115f);
        radiusX = Math.min(width * .65f, Math.min(centerX - left, right - centerX) - halfSize - gap);
        radiusY = Math.min(height * .53f, Math.min(centerY - top, bottom - centerY) - halfSize - gap);
        // If a compact or transitioning layout cannot fit the lane, hide the ornament.
        // Keeping the centers outside 36% of the portrait prevents crossing its focal region.
        return halfSize > 0 && radiusX >= width * .36f && radiusY >= height * .36f;
    }

    double phase(double seconds, int index, int count) {
        return Math.PI * 2 * (seconds / PERIOD_SECONDS + (double) index / count) - Math.PI / 3;
    }
    float x(double phase) { return centerX + radiusX * (float) Math.cos(phase); }
    float y(double phase) { return centerY + radiusY * (float) Math.sin(phase); }
    float depth(double phase) { return .82f + .18f * (.5f + .5f * (float) Math.sin(phase)); }
}
