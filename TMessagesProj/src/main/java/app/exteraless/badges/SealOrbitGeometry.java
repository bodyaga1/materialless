package app.exteraless.badges;

import org.telegram.ui.Stars.ProfileGiftOrbit;

/** A moving spring target and bounded playfield for the same physics as profile NFT gifts. */
final class SealOrbitGeometry {
    static final int MAX_SEALS = 8;
    static final double PERIOD_SECONDS = 12.0;
    float centerX, centerY, radiusX, radiusY, halfSize;
    float left, right, top, bottom;
    private float originalBottom;
    private boolean sideTrajectory;
    private float trackLeft, trackTop, trackRight, trackBottom, corner, straightX, straightY, quarter, length;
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
        if (width <= 0 || height <= 0 || right <= left || bottom <= top || count < 1) return false;
        this.left = left;
        this.right = right;
        this.top = top;
        this.bottom = bottom;
        originalBottom = bottom;
        sideTrajectory = false;
        centerX = x + width * .5f;
        centerY = y + height * .5f;
        float halfX = (right - left) * .5f - gap;
        float halfY = (bottom - top) * .5f - gap;
        float available = Math.min(halfX, halfY);
        // Scale crowded miniature models to fit a collision lane, rather than clipping
        // models offscreen or hiding arbitrary members of the owner's ordered selection.
        float packing = count <= 2 ? 2f : 1f + 1f / (float) Math.sin(Math.PI / count);
        // The extra mixed-gift capacity needs room for the expanding glass edge
        // and a held body at a corner, not just for its idle circle.
        float packingMargin = count > MAX_SEALS ? .85f : .94f;
        halfSize = Math.min(maxHalfSize, available * packingMargin / packing);
        radiusX = Math.min(width * 1.15f, halfX - halfSize);
        radiusY = Math.min(height * .62f, halfY - halfSize);
        return halfSize >= gap * (count > MAX_SEALS ? 2f : 3f) && radiusX > 0 && radiusY > 0;
    }

    /**
     * The old fit determines the exact seal radius and natural centered ellipse.
     * Only the side-avatar idle target becomes a rounded rectangular route; the
     * physics walls use the entire hero (including its action and Gram rows).
     */
    void setPlayfield(float fullBottom, boolean sideAvatar, float railTop, float railBottom, float sideInset) {
        bottom = Math.max(originalBottom, fullBottom);
        sideTrajectory = false;
        if (!sideAvatar) return;
        trackLeft = left + halfSize + sideInset;
        trackRight = right - halfSize - sideInset;
        trackTop = Math.max(top, railTop) + halfSize;
        trackBottom = Math.min(originalBottom, railBottom) - halfSize;
        corner = Math.min(halfSize * 1.3f, Math.min(trackRight - trackLeft, trackBottom - trackTop) * .5f);
        if (corner <= 0f) return;
        straightX = trackRight - trackLeft - 2f * corner;
        straightY = trackBottom - trackTop - 2f * corner;
        quarter = corner * (float) Math.PI * .5f;
        length = 2f * (straightX + straightY) + 4f * quarter;
        sideTrajectory = length > 0;
    }

    private float railCoordinate(double seconds, int index, int count, boolean x) {
        float distance = (float) (length * (seconds / PERIOD_SECONDS + (double) index / count)) % length;
        if (distance < 0) distance += length;
        for (int segment = 0; segment < 8; segment++) {
            float size = (segment & 1) != 0 ? quarter : segment == 0 || segment == 4 ? straightX : straightY;
            if (distance > size && segment < 7) { distance -= size; continue; }
            switch (segment) {
                case 0: return x ? trackLeft + corner + distance : trackTop;
                case 2: return x ? trackRight : trackTop + corner + distance;
                case 4: return x ? trackRight - corner - distance : trackBottom;
                case 6: return x ? trackLeft : trackBottom - corner - distance;
                default:
                    double angle = (segment - 3) * Math.PI / 4.0 + distance / corner;
                    float cx = segment == 1 || segment == 3 ? trackRight - corner : trackLeft + corner;
                    float cy = segment == 1 || segment == 7 ? trackTop + corner : trackBottom - corner;
                    return x ? cx + corner * (float) Math.cos(angle) : cy + corner * (float) Math.sin(angle);
            }
        }
        return x ? centerX : centerY;
    }

    /** The same idle path expressed as a phase for the liquid-drop solver. */
    void orbitPoint(double phase, float density, double[] out) {
        double seconds = (phase + Math.PI / 3) * PERIOD_SECONDS / (2 * Math.PI);
        out[0] = targetX(seconds, 0, 1) / density;
        out[1] = targetY(seconds, 0, 1) / density;
        out[2] = 0; // Materialless draws every seal in front of the portrait.
    }

    // ETG alone uses the larger, even-distance centered oval. The classic
    // renderer still takes targetX/Y, including its original centered path.
    private static final int ETG_ARC_SAMPLES = 128;
    private final double[] etgArc = new double[ETG_ARC_SAMPLES + 1];
    private float etgCx, etgCy, etgRx = -1f, etgRy = -1f;

    void exteraOrbitPoint(double phase, float density, double[] out) {
        if (sideTrajectory) {
            orbitPoint(phase, density, out);
            return;
        }
        // Keep the original seal size. The taller center lane encloses the
        // avatar/name block instead of sweeping right through the nickname.
        // The extra margin already reserved by fit() is part of the idle lane,
        // never the lower action/Gram drag playfield.
        final float margin = halfSize * 1.22f;
        final float rx = Math.min(radiusX, Math.min(centerX - left - margin, right - centerX - margin));
        final float yTop = top + margin, yBottom = originalBottom - margin;
        final float cy = (yTop + yBottom) * .5f, ry = (yBottom - yTop) * .5f;
        if (!(rx > 0) || !(ry > 0)) {
            orbitPoint(phase, density, out);
            return;
        }
        if (etgCx != centerX || etgCy != cy || etgRx != rx || etgRy != ry) {
            etgCx = centerX; etgCy = cy; etgRx = rx; etgRy = ry;
            double px = rx, py = 0;
            etgArc[0] = 0;
            for (int i = 1; i <= ETG_ARC_SAMPLES; i++) {
                double a = 2 * Math.PI * i / ETG_ARC_SAMPLES;
                double x = rx * Math.cos(a), y = ry * Math.sin(a);
                etgArc[i] = etgArc[i - 1] + Math.hypot(x - px, y - py);
                px = x; py = y;
            }
        }
        double fraction = phase / (2 * Math.PI);
        fraction -= Math.floor(fraction);
        double distance = fraction * etgArc[ETG_ARC_SAMPLES];
        int lo = 0, hi = ETG_ARC_SAMPLES;
        while (hi - lo > 1) {
            int mid = (lo + hi) / 2;
            if (etgArc[mid] <= distance) lo = mid;
            else hi = mid;
        }
        double edge = etgArc[hi] - etgArc[lo];
        double a = 2 * Math.PI * (lo + (edge > 0 ? (distance - etgArc[lo]) / edge : 0)) / ETG_ARC_SAMPLES;
        out[0] = (etgCx + etgRx * Math.cos(a)) / density;
        out[1] = (etgCy + etgRy * Math.sin(a)) / density;
        out[2] = 0;
    }

    float targetX(double seconds, int index, int count) {
        return sideTrajectory ? railCoordinate(seconds, index, count, true) : x(phase(seconds, index, count));
    }

    float targetY(double seconds, int index, int count) {
        return sideTrajectory ? railCoordinate(seconds, index, count, false) : y(phase(seconds, index, count));
    }

    /** Same scroll interval as ProfileGiftsView: all seals reach the moving portrait
     * before it disappears into the collapsed title. The profile already eases diff. */
    static float collapseProgress(float diff) {
        return Math.max(0f, Math.min(1f, (diff - .3f) / .7f));
    }

    /** The NFT collapse uses deceleration horizontally and a linear vertical path.
     * Common progress keeps the elastic bodies separated instead of staggering them
     * through each other. */
    static float collapseXCoordinate(float avatarCenter, float openCenter, float coordinate, float progress) {
        return collapseCoordinate(avatarCenter, openCenter, coordinate, progress * (2f - progress));
    }

    /** Stay fully visible during the trip, fade only as the tiny seals enter the avatar. */
    static float collapseOpacity(float progress) {
        float t = Math.max(0f, Math.min(1f, progress / .24f));
        return t * t * (3f - 2f * t);
    }

    /** The contracting orbit may enter the avatar above the open playfield's top. */
    static float collapseClipTop(float openTop, float progress) {
        return openTop * progress;
    }

    /** Entry has its own clock: a delayed ownership proof or tab switch starts at zero. */
    static float entryProgress(float elapsedSeconds) {
        float t = Math.max(0f, Math.min(1f, elapsedSeconds / .36f));
        return t * t * (3f - 2f * t);
    }

    private static final float SEAL_ENTRY_DURATION = .46f;
    private static final float SEAL_ENTRY_STAGGER = .055f;

    /** Only the presentation is staggered. The shared physics always sees
     * the same full-size, separated bodies, even while a seal is concealed. */
    static float sealEntryStart(int ordinal) { return -Math.max(0, ordinal) * SEAL_ENTRY_STAGGER; }

    static float advanceSealEntry(float clock, float dt, boolean motion) {
        return motion ? Math.min(SEAL_ENTRY_DURATION, clock + Math.max(0f, dt)) : SEAL_ENTRY_DURATION;
    }

    static float sealEntryProgress(float clock) {
        float t = Math.max(0f, Math.min(1f, clock / SEAL_ENTRY_DURATION));
        return t * t * (3f - 2f * t);
    }

    /** At the portrait's edge the seal is behind it. Gently release the mask
     * only at the end so existing foreground orbits are unchanged at rest. */
    static float avatarOcclusion(float progress) {
        float t = Math.max(0f, Math.min(1f, (progress - .78f) / .22f));
        return 1f - t * t * (3f - 2f * t);
    }

    static float collapseCoordinate(float avatarCenter, float openCenter, float coordinate, float progress) {
        return avatarCenter + (coordinate - openCenter) * progress;
    }

    double phase(double seconds, int index, int count) {
        return Math.PI * 2 * (seconds / PERIOD_SECONDS + (double) index / count) - Math.PI / 3;
    }
    float x(double phase) { return Math.max(left + halfSize, Math.min(right - halfSize, centerX + radiusX * (float) Math.cos(phase))); }
    float y(double phase) { return Math.max(top + halfSize, Math.min(originalBottom - halfSize, centerY + radiusY * (float) Math.sin(phase))); }

    void step(ProfileGiftOrbit.Body[] bodies, int count, ProfileGiftOrbit.Body held, double seconds, float dt, boolean motion) {
        step(bodies, count, held, seconds, dt, motion, 0f);
    }

    void step(ProfileGiftOrbit.Body[] bodies, int count, ProfileGiftOrbit.Body held, double seconds, float dt, boolean motion, float pulse) {
        float musicScale = motion && Float.isFinite(pulse) ? 1f + .22f * Math.max(0f, Math.min(1f, pulse)) : 1f;
        boolean pulsing = musicScale > 1f;
        for (int i = 0; i < count; i++) {
            ProfileGiftOrbit.Body body = bodies[i];
            // The audible scale is part of the actual collision/wall radius,
            // not a render-only expansion that can pass through neighbours.
            body.radius = halfSize * musicScale;
            bubbles[i].begin(dt, motion);
            if (body != held) {
                double time = motion ? seconds : 0;
                if (!motion) {
                    body.vx = body.vy = 0;
                    body.placed = false;
                }
                body.advance(targetX(time, i, count), targetY(time, i, count), dt);
            }
            if (pulsing) {
                wallContact(body, bubbles[i]);
                body.contain(left, right, top, bottom);
            }
        }
        // A few passes normally suffice. An enlarged pulsing seal at the wall
        // can leave a crowded pack unresolved in four iterations, so keep
        // projecting only while there is measurable penetration.
        // The portrait is not a physical obstacle. A held seal freely crosses
        // it; only seals and walls collide.
        for (int iteration = 0; iteration < (pulsing ? 48 : 4); iteration++) {
            boolean corrected = false;
            for (int i = 0; i < count; i++) {
                ProfileGiftOrbit.Body a = bodies[i];
                for (int j = i + 1; j < count; j++) {
                    ProfileGiftOrbit.Body b = bodies[j];
                    float dx = b.x - a.x, dy = b.y - a.y;
                    float minimum = Math.max(0, a.radius + b.radius - (pulsing ? .01f : 0f));
                    if (dx * dx + dy * dy >= minimum * minimum) continue;
                    corrected = true;
                    if (motion) contact(a, b, bubbles[i], bubbles[j]);
                    // Keep the grab anchored unless a corner jam won't
                    // separate. Sharing the remaining tiny correction is
                    // preferable to drawing two bubbles through one another.
                    ProfileGiftOrbit.collide(a, b, iteration < 8 ? held : null);
                }
                if (motion) wallContact(a, bubbles[i]);
                a.contain(left, right, top, bottom);
            }
            if (pulsing && !corrected) break;
        }
        if (motion) for (int i = 0; i < count; i++) bubbles[i].finish();
    }
}
