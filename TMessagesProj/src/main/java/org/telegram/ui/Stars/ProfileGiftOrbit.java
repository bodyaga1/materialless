package org.telegram.ui.Stars;

/** Spring motion towards an orbit with elastic collisions between draggable gifts. */
public final class ProfileGiftOrbit {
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
            float damping = 1f - 2.8f * seconds;
            vx = (vx + (targetX - x) * 13f * seconds) * damping;
            vy = (vy + (targetY - y) * 13f * seconds) * damping;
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
                vx = x <= minX ? Math.abs(vx) * .55f : -Math.abs(vx) * .55f;
            }
            float limit = Math.max(top + radius, bottom - radius);
            if (y < top + radius || y > limit) {
                y = Math.max(top + radius, Math.min(limit, y));
                vy = y <= top + radius ? Math.abs(vy) * .55f : -Math.abs(vy) * .55f;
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
        float impulse = 1.65f * closingSpeed;
        first.vx -= nx * impulse * shareFirst;
        first.vy -= ny * impulse * shareFirst;
        second.vx += nx * impulse * shareSecond;
        second.vy += ny * impulse * shareSecond;
    }
}
