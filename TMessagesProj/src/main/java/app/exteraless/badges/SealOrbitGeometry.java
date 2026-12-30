package app.exteraless.badges;

import org.telegram.ui.Stars.ProfileGiftOrbit;

/** A moving spring target and bounded playfield for the same physics as profile NFT gifts. */
final class SealOrbitGeometry {
    static final int MAX_SEALS = 8;
    static final double PERIOD_SECONDS = 12.0;
    float centerX, centerY, radiusX, radiusY, halfSize;
    float left, right, top, bottom;
    private final ProfileGiftOrbit.Body portrait = new ProfileGiftOrbit.Body();

    boolean fit(float x, float y, float width, float height, float left, float top,
                float right, float bottom, float maxHalfSize, float gap, int count) {
        if (width <= 0 || height <= 0 || right <= left || bottom <= top || count < 1 || count > MAX_SEALS) return false;
        this.left = left;
        this.right = right;
        this.top = top;
        this.bottom = bottom;
        centerX = x + width * .5f;
        centerY = y + height * .5f;
        float halfX = (right - left) * .5f - gap;
        float halfY = (bottom - top) * .5f - gap;
        float available = Math.min(halfX, halfY);
        portrait.x = centerX;
        portrait.y = centerY;
        portrait.radius = Math.min(width, height) * .24f;
        portrait.vx = portrait.vy = 0;
        // Scale crowded miniature models to fit a collision lane, rather than clipping
        // models offscreen or hiding arbitrary members of the owner's ordered selection.
        float packing = count <= 2 ? 2f : 1f + 1f / (float) Math.sin(Math.PI / count);
        halfSize = Math.min(maxHalfSize, Math.min(available * .94f / packing, (available - portrait.radius) * .48f));
        radiusX = Math.min(width * 1.15f, halfX - halfSize);
        radiusY = Math.min(height * .62f, halfY - halfSize);
        return halfSize >= gap * 3f && radiusX >= portrait.radius + halfSize && radiusY >= portrait.radius + halfSize;
    }

    double phase(double seconds, int index, int count) {
        return Math.PI * 2 * (seconds / PERIOD_SECONDS + (double) index / count) - Math.PI / 3;
    }
    float x(double phase) { return Math.max(left + halfSize, Math.min(right - halfSize, centerX + radiusX * (float) Math.cos(phase))); }
    float y(double phase) { return Math.max(top + halfSize, Math.min(bottom - halfSize, centerY + radiusY * (float) Math.sin(phase))); }

    void step(ProfileGiftOrbit.Body[] bodies, int count, ProfileGiftOrbit.Body held, double seconds, float dt, boolean motion) {
        for (int i = 0; i < count; i++) {
            ProfileGiftOrbit.Body body = bodies[i];
            body.radius = halfSize;
            if (body != held) {
                double p = phase(motion ? seconds : 0, i, count);
                if (!motion) {
                    body.vx = body.vy = 0;
                    body.placed = false;
                }
                body.advance(x(p), y(p), dt);
            }
        }
        // A few inexpensive solver passes keep eight elastic bodies in the visible lane.
        // The portrait acts as an immovable obstacle so the central avatar tap stays accessible.
        for (int iteration = 0; iteration < 4; iteration++) {
            for (int i = 0; i < count; i++) {
                ProfileGiftOrbit.Body a = bodies[i];
                for (int j = i + 1; j < count; j++) ProfileGiftOrbit.collide(a, bodies[j], held);
                ProfileGiftOrbit.collide(a, portrait, portrait);
                a.contain(left, right, top, bottom);
            }
        }
    }
}
