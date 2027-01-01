package org.telegram.ui.Stars;

/** Spring motion towards an orbit with elastic collisions between draggable gifts. */
public final class ProfileGiftOrbit {
    /** One shared spring law for every seal renderer. */
    public static float springVelocity(float velocity, float displacement, float seconds) {
        return (velocity + displacement * 13f * seconds) * (1f - 2.8f * seconds);
    }

    /** The native bubbles' restitution: 65% reflected normal speed. */
    public static float collisionImpulse(float closingSpeed) {
        return 1.65f * Math.max(0, closingSpeed);
    }

    public static float wallVelocity(float velocity, boolean low) {
        return (low ? Math.abs(velocity) : -Math.abs(velocity)) * .55f;
    }

    public static final class Body {
        public float x, y, vx, vy;
        public float radius;
        public boolean placed;

        public void advance(float targetX, float targetY, float seconds) {
            if (!placed) {
                x = targetX;
                y = targetY;
                placed = true;
                return;
            }
            vx = springVelocity(vx, targetX - x, seconds);
            vy = springVelocity(vy, targetY - y, seconds);
            x += vx * seconds;
            y += vy * seconds;
        }

        public void contain(float width, float top, float bottom) {
            contain(0, width, top, bottom);
        }

        public void contain(float left, float right, float top, float bottom) {
            float minX = left + radius, maxX = Math.max(minX, right - radius);
            if (x < minX || x > maxX) {
                x = Math.max(minX, Math.min(maxX, x));
                vx = wallVelocity(vx, x <= minX);
            }
            float limit = Math.max(top + radius, bottom - radius);
            if (y < top + radius || y > limit) {
                y = Math.max(top + radius, Math.min(limit, y));
                vy = wallVelocity(vy, y <= top + radius);
            }
        }
    }

    public static void collide(Body first, Body second, Body dragged) {
        float dx = second.x - first.x, dy = second.y - first.y;
        float minimum = first.radius + second.radius;
        float square = dx * dx + dy * dy;
        if (square >= minimum * minimum) return;
        float distance = (float) Math.sqrt(square);
        float nx = distance > .001f ? dx / distance : 1f;
        float ny = distance > .001f ? dy / distance : 0f;
        float shareFirst = first == dragged ? 0f : second == dragged ? 1f : .5f;
        float shareSecond = 1f - shareFirst;
        float overlap = minimum - distance;
        first.x -= nx * overlap * shareFirst;
        first.y -= ny * overlap * shareFirst;
        second.x += nx * overlap * shareSecond;
        second.y += ny * overlap * shareSecond;

        float closingSpeed = (first.vx - second.vx) * nx + (first.vy - second.vy) * ny;
        if (closingSpeed <= 0f) return;
        float impulse = collisionImpulse(closingSpeed);
        first.vx -= nx * impulse * shareFirst;
        first.vy -= ny * impulse * shareFirst;
        second.vx += nx * impulse * shareSecond;
        second.vy += ny * impulse * shareSecond;
    }
}
