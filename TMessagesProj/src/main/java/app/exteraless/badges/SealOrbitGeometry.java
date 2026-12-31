package app.exteraless.badges;

import org.telegram.ui.Stars.ProfileGiftOrbit;

/** A moving spring target and bounded playfield for the same physics as profile NFT gifts. */
public final class SealOrbitGeometry {
    static final int MAX_SEALS = 8;
    static final double PERIOD_SECONDS = 12.0;
    float centerX, centerY, radiusX, radiusY, halfSize;
    float left, right, top, bottom;
    final Bubble[] bubbles = new Bubble[MAX_SEALS];
    private boolean side;
    private float trackLeft, trackTop, trackRight, trackBottom, corner, straightX, straightY, quarter, length;

    /** Leave room for the entire 1.3x pressed seal outside the top identity. */
    public static final class SideLayout {
        public final float radius, identityInset, avatarSize, identityCenter, headerHeight, titleWidth;
        public SideLayout(float width, float unit, float preferredAvatar) {
            radius = Math.max(8f * unit, Math.min(18f * unit, width * .04f));
            float extent = radius * 1.3f;
            identityInset = 24f * unit + 2f * extent;
            float available = Math.max(1f, width - 2f * identityInset - 14f * unit);
            avatarSize = Math.min(Math.min(preferredAvatar, available * .5f),
                    Math.max(Math.min(preferredAvatar, 72f * unit), available - 174f * unit));
            titleWidth = Math.max(1f, available - avatarSize);
            float identityHeight = Math.max(76f * unit, avatarSize + 20f * unit);
            identityCenter = 22f * unit + 2f * extent + identityHeight * .5f;
            headerHeight = Math.max(134f * unit, 14f * unit + 4f * extent + identityHeight);
        }
    }

    public static boolean sideFits(float width, float unit) { return width >= 180f * unit; }


    SealOrbitGeometry() {
        for (int i = 0; i < bubbles.length; i++) bubbles[i] = new Bubble();
    }

    /** Visual-only deformation. The shared NFT solver remains authoritative. */
    static final class Bubble {
        float compression, velocity, angle;
        private float hit, hitAngle;
        private float pathOffset, pathVelocity;
        private boolean pathHeld;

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
        for (Bubble bubble : bubbles) {
            bubble.reset();
            bubble.pathOffset = bubble.pathVelocity = 0f;
            bubble.pathHeld = false;
        }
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
        side = false;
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

    /** Rounded capsule in arc lengths, with room for the pressed model. */
    boolean fitSide(float left, float top, float right, float bottom, float radius, int count) {
        if (right <= left || bottom <= top || radius <= 0f || count < 1 || count > MAX_SEALS) return false;
        this.left = left; this.top = top; this.right = right; this.bottom = bottom;
        centerX = (left + right) * .5f;
        centerY = (top + bottom) * .5f;
        halfSize = radius;
        float extent = halfSize * 1.3f;
        trackLeft = left + extent; trackRight = right - extent;
        trackTop = top + extent; trackBottom = bottom - extent;
        corner = Math.min(1.3f * extent, Math.min(trackRight - trackLeft, trackBottom - trackTop) * .5f);
        if (corner <= 0f) return false;
        straightX = trackRight - trackLeft - 2f * corner;
        straightY = trackBottom - trackTop - 2f * corner;
        quarter = corner * (float) Math.PI * .5f;
        length = 2f * (straightX + straightY) + 4f * quarter;
        side = true;
        return length >= count * halfSize * 2.7f;
    }

    private float wrap(float value) {
        value %= length;
        return value < 0f ? value + length : value;
    }

    private float signed(float value) {
        float p = wrap(value);
        return p > length * .5f ? p - length : p;
    }

    private float segmentLength(int segment) {
        return (segment & 1) != 0 ? quarter : segment == 0 || segment == 4 ? straightX : straightY;
    }

    private float sample(int segment, float d, boolean x) {
        switch (segment) {
            case 0: return x ? trackLeft + corner + d : trackTop;
            case 2: return x ? trackRight : trackTop + corner + d;
            case 4: return x ? trackRight - corner - d : trackBottom;
            case 6: return x ? trackLeft : trackBottom - corner - d;
            default:
                double angle = (segment - 3) * Math.PI / 4.0 + d / corner;
                float cx = segment == 1 || segment == 3 ? trackRight - corner : trackLeft + corner;
                float cy = segment == 1 || segment == 7 ? trackTop + corner : trackBottom - corner;
                return x ? cx + corner * (float) Math.cos(angle) : cy + corner * (float) Math.sin(angle);
        }
    }

    private float sample(float distance, boolean x) {
        float d = wrap(distance);
        for (int i = 0; i < 7; i++) {
            float segment = segmentLength(i);
            if (d < segment) return sample(i, d, x);
            d -= segment;
        }
        return sample(7, d, x);
    }

    /** Closest point on straight/quarter-circle segments. */
    private float project(float x, float y) {
        float bestSquare = Float.MAX_VALUE, bestDistance = 0f, offset = 0f;
        for (int i = 0; i < 8; i++) {
            float len = segmentLength(i), d;
            if ((i & 1) == 0) {
                d = switch (i) {
                    case 0 -> x - trackLeft - corner;
                    case 2 -> y - trackTop - corner;
                    case 4 -> trackRight - corner - x;
                    default -> trackBottom - corner - y;
                };
                d = Math.max(0f, Math.min(len, d));
            } else {
                float cx = i == 1 || i == 3 ? trackRight - corner : trackLeft + corner;
                float cy = i == 1 || i == 7 ? trackTop + corner : trackBottom - corner;
                double from = (i - 3) * Math.PI / 4.0;
                double angle = Math.atan2(y - cy, x - cx) - from;
                angle = (angle % (Math.PI * 2) + Math.PI * 2) % (Math.PI * 2);
                if (angle > Math.PI / 2) angle = angle < Math.PI * 1.25 ? Math.PI / 2 : 0;
                d = (float) (angle * corner);
            }
            float dx = sample(i, d, true) - x, dy = sample(i, d, false) - y;
            float squared = dx * dx + dy * dy;
            if (squared < bestSquare) {
                bestSquare = squared;
                bestDistance = offset + d;
            }
            offset += len;
        }
        return wrap(bestDistance);
    }

    private float distance(double seconds, int index, int count) {
        return wrap((float) (length * (seconds / PERIOD_SECONDS + (double) index / count)));
    }

    private void stepSide(ProfileGiftOrbit.Body[] bodies, int count, ProfileGiftOrbit.Body held,
                          double seconds, float dt, boolean motion) {
        float gap = halfSize * 2.7f;
        double time = motion ? seconds : 0;
        for (int i = 0; i < count; i++) {
            ProfileGiftOrbit.Body body = bodies[i];
            Bubble bubble = bubbles[i];
            body.radius = halfSize;
            bubble.begin(dt, motion);
            float base = distance(time, i, count);
            if (!body.placed) {
                bubble.pathOffset = bubble.pathVelocity = 0f;
                bubble.pathHeld = false;
                body.placed = true;
            }
            if (body == held) {
                float target = signed(project(body.x, body.y) - base);
                float delta = signed(target - bubble.pathOffset);
                float limit = motion ? Math.max(halfSize * .5f, dt * halfSize * 45f) : length;
                bubble.pathOffset = signed(bubble.pathOffset + Math.max(-limit, Math.min(limit, delta)));
                bubble.pathHeld = true;
            } else if (!motion) {
                bubble.pathOffset = bubble.pathVelocity = 0f;
                bubble.pathHeld = false;
            } else {
                if (bubble.pathHeld) {
                    float d = base + bubble.pathOffset;
                    float tx = sample(d + .5f, true) - sample(d - .5f, true);
                    float ty = sample(d + .5f, false) - sample(d - .5f, false);
                    bubble.pathVelocity = body.vx * tx + body.vy * ty;
                    bubble.pathHeld = false;
                }
                bubble.pathVelocity = (bubble.pathVelocity - signed(bubble.pathOffset) * 13f * dt) * (1f - 3.8f * dt);
                bubble.pathOffset = signed(bubble.pathOffset + bubble.pathVelocity * dt);
                if (Math.abs(bubble.pathOffset) < halfSize * .005f && Math.abs(bubble.pathVelocity) < halfSize * .02f) {
                    bubble.pathOffset = bubble.pathVelocity = 0f;
                }
            }
        }
        // Keep collision response on the rail rather than through identity.
        for (int pass = 0; pass < 6; pass++) {
            for (int i = 0; i < count; i++) for (int j = i + 1; j < count; j++) {
                Bubble a = bubbles[i], b = bubbles[j];
                float ai = distance(time, i, count) + a.pathOffset;
                float bi = distance(time, j, count) + b.pathOffset;
                float delta = signed(bi - ai);
                float overlap = gap - Math.abs(delta);
                if (overlap <= 0f) continue;
                float sign = delta < 0 ? -1f : 1f;
                float ashare = bodies[i] == held ? 0f : bodies[j] == held ? 1f : .5f;
                float bshare = 1f - ashare;
                if (motion) {
                    float dx = sample(bi, true) - sample(ai, true), dy = sample(bi, false) - sample(ai, false);
                    float norm = Math.max(.001f, (float) Math.hypot(dx, dy));
                    float closing = (a.pathVelocity - b.pathVelocity) * sign;
                    a.contact(dx / norm, dy / norm, overlap, closing, halfSize);
                    b.contact(-dx / norm, -dy / norm, overlap, closing, halfSize);
                    if (closing > 0f) {
                        a.pathVelocity -= sign * 1.5f * closing * ashare;
                        b.pathVelocity += sign * 1.5f * closing * bshare;
                    }
                }
                a.pathOffset = signed(a.pathOffset - sign * overlap * ashare);
                b.pathOffset = signed(b.pathOffset + sign * overlap * bshare);
            }
        }
        for (int i = 0; i < count; i++) {
            Bubble bubble = bubbles[i];
            ProfileGiftOrbit.Body body = bodies[i];
            float d = distance(time, i, count) + bubble.pathOffset;
            body.x = sample(d, true);
            body.y = sample(d, false);
            if (body != held) {
                float v = motion ? length / (float) PERIOD_SECONDS + bubble.pathVelocity : 0f;
                body.vx = (sample(d + .5f, true) - sample(d - .5f, true)) * v;
                body.vy = (sample(d + .5f, false) - sample(d - .5f, false)) * v;
            }
            if (motion) bubble.finish();
        }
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
        return avatarCenter + (coordinate - avatarCenter) * progress;
    }

    double phase(double seconds, int index, int count) {
        return Math.PI * 2 * (seconds / PERIOD_SECONDS + (double) index / count) - Math.PI / 3;
    }
    float x(double phase) { return Math.max(left + halfSize, Math.min(right - halfSize, centerX + radiusX * (float) Math.cos(phase))); }
    float y(double phase) { return Math.max(top + halfSize, Math.min(bottom - halfSize, centerY + radiusY * (float) Math.sin(phase))); }

    void step(ProfileGiftOrbit.Body[] bodies, int count, ProfileGiftOrbit.Body held, double seconds, float dt, boolean motion) {
        if (side) {
            stepSide(bodies, count, held, seconds, dt, motion);
            return;
        }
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
        // The portrait is not a physical obstacle. A held seal freely crosses
        // it; only seals and walls collide.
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
