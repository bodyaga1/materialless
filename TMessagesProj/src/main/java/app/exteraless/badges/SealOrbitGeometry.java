package app.exteraless.badges;

import org.telegram.ui.Stars.ProfileGiftOrbit;

/** A moving spring target and bounded playfield for the same physics as profile NFT gifts. */
final class SealOrbitGeometry {
    static final int MAX_SEALS = 8;
    static final double PERIOD_SECONDS = 12.0;
    float centerX, centerY, radiusX, radiusY, halfSize;
    float left, right, top, bottom;
    final Bubble[] bubbles = new Bubble[MAX_SEALS];

    SealOrbitGeometry() {
        for (int i = 0; i < bubbles.length; i++) bubbles[i] = new Bubble();
    }

    /** Visual-only deformation. The shared NFT solver remains authoritative. */
    static final class Bubble {
        float compression, velocity, angle;
        private float hit, hitAngle;

        void reset() {
            compression = velocity = angle = hit = hitAngle = 0;
        }

        void begin(float dt, boolean motion) {
            hit = 0;
            if (!motion) {
                reset();
                return;
            }
            // Underdamped spring, integrated once per display frame, not per
            // collision solver iteration. Bounds keep the bubble legible.
            velocity += (-324f * compression - 14f * velocity) * dt;
            compression += velocity * dt;
            if (compression < -.14f || compression > 1f) {
                compression = Math.max(-.14f, Math.min(1f, compression));
                velocity = 0;
            }
            if (Math.abs(compression) < .001f && Math.abs(velocity) < .02f) {
                compression = velocity = 0;
            }
        }

        void contact(float nx, float ny, float overlap, float closingSpeed, float radius) {
            if (radius <= 0 || overlap <= 0) return;
            // Relative penetration also handles the finger moving a held body
            // through another seal; closing speed adds a stronger impact on a fling.
            float strength = Math.min(1f, overlap / radius * .85f
                    + Math.max(0, closingSpeed) / radius * .055f);
            if (strength > hit) {
                hit = strength;
                hitAngle = (float) Math.toDegrees(Math.atan2(ny, nx));
            }
        }

        void finish() {
            if (hit > 0 && hit >= compression) {
                angle = hitAngle;
                compression = hit;
                velocity = Math.max(velocity, 0);
            }
        }

        float along() { return 1f - .20f * compression; }
        float across() { return 1f + .085f * compression; }
    }

    void resetBubbles() {
        for (Bubble bubble : bubbles) bubble.reset();
    }

    private void contact(ProfileGiftOrbit.Body a, ProfileGiftOrbit.Body b, Bubble first, Bubble second) {
        float dx = b.x - a.x, dy = b.y - a.y;
        float minimum = a.radius + b.radius;
        float squared = dx * dx + dy * dy;
        if (squared >= minimum * minimum) return;
        float distance = (float) Math.sqrt(squared);
        float nx = distance > .001f ? dx / distance : 1f;
        float ny = distance > .001f ? dy / distance : 0f;
        float closingSpeed = (a.vx - b.vx) * nx + (a.vy - b.vy) * ny;
        first.contact(nx, ny, minimum - distance, closingSpeed, a.radius);
        if (second != null) second.contact(-nx, -ny, minimum - distance, closingSpeed, b.radius);
    }

    private void wallContact(ProfileGiftOrbit.Body body, Bubble bubble) {
        float minX = left + body.radius, maxX = Math.max(minX, right - body.radius);
        float minY = top + body.radius, maxY = Math.max(minY, bottom - body.radius);
        if (body.x < minX) bubble.contact(-1, 0, minX - body.x, -body.vx, body.radius);
        else if (body.x > maxX) bubble.contact(1, 0, body.x - maxX, body.vx, body.radius);
        if (body.y < minY) bubble.contact(0, -1, minY - body.y, -body.vy, body.radius);
        else if (body.y > maxY) bubble.contact(0, 1, body.y - maxY, body.vy, body.radius);
    }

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
        // Scale crowded miniature models to fit a collision lane, rather than clipping
        // models offscreen or hiding arbitrary members of the owner's ordered selection.
        float packing = count <= 2 ? 2f : 1f + 1f / (float) Math.sin(Math.PI / count);
        halfSize = Math.min(maxHalfSize, available * .94f / packing);
        radiusX = Math.min(width * 1.15f, halfX - halfSize);
        radiusY = Math.min(height * .62f, halfY - halfSize);
        return halfSize >= gap * 3f && radiusX > 0 && radiusY > 0;
    }

    /** Same open/closed interval as profile premium-emoji backgrounds, eased continuously. */
    static float collapseProgress(float diff) {
        float t = Math.max(0f, Math.min(1f, (diff / .85f - .2f) / .8f));
        return t * t * (3f - 2f * t);
    }

    /** Entry has its own clock: a delayed ownership proof or tab switch starts at zero. */
    static float entryProgress(float elapsedSeconds) {
        float t = Math.max(0f, Math.min(1f, elapsedSeconds / .36f));
        return t * t * (3f - 2f * t);
    }

    static float collapseCoordinate(float avatarCenter, float openCenter, float coordinate, float progress) {
        return avatarCenter + (coordinate - openCenter) * progress;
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
            bubbles[i].begin(dt, motion);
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
        // The avatar is drawn above this layer, but is not a physical obstacle.
        // A held seal can pass freely underneath it; only seals and walls collide.
        for (int iteration = 0; iteration < 4; iteration++) {
            for (int i = 0; i < count; i++) {
                ProfileGiftOrbit.Body a = bodies[i];
                for (int j = i + 1; j < count; j++) {
                    if (motion) contact(a, bodies[j], bubbles[i], bubbles[j]);
                    ProfileGiftOrbit.collide(a, bodies[j], held);
                }
                if (motion) wallContact(a, bubbles[i]);
                a.contain(left, right, top, bottom);
            }
        }
        if (motion) for (int i = 0; i < count; i++) bubbles[i].finish();
    }
}
