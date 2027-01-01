/*
 * Adapted from exteraGram for Android, v13.5.0 (216aa7de4398173b2b7e484e08aba1a81300f521).
 * Copyright @exteraGram, 2022-2026.
 * https://github.com/exteraSquad/exteraGram
 * GNU GPL v3 or later; see ADDITIONAL_TERMS.exteragram.md.
 */
package app.exteraless.badges;

import org.telegram.ui.Stars.ProfileGiftOrbit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;

/**
 * The profile's gifts as drops on three tilted rings round the avatar, and their physics: the drops keep formation (one
 * speed for all, each its equal share of the circle, one knocked out of place catches up), a finger spins the rings or
 * takes a drop, which grows on a jelly spring, follows the finger on a tether and, thrown, flies back to its ring knocking
 * the others on its way and going round the avatar. The liquid lags the drop's motion (its pull) and a knock dents it.
 * Units are dp, the screen's y down; times in seconds.
 */
public final class ExteraSealOrbitPhysics {

    /** A gift's ring: tilted towards the viewer, an ellipse on the screen, its near half below the middle. */
    public static final class Ring {
        /** The major semi-axis, the ring's plane against the view ray (0 edge-on, 90 face-on), its turn in the screen's plane. */
        final double radius, tilt, roll;
        /** A drop's radius at rest on it. */
        final double size;

        Ring(double radius, double tiltDegrees, double rollDegrees, double size) {
            this.radius = radius;
            this.tilt = Math.toRadians(tiltDegrees);
            this.roll = Math.toRadians(rollDegrees);
            this.size = size;
        }
    }

    /** How much a held drop grows: the gift's picture is a small bitmap and blurs past about this. */
    static final double HELD_SCALE = 2;

    /** Inner, middle, outer: they never cross, and their far halves go behind the avatar. */
    static final Ring[] RINGS = {
        new Ring(96, 30, 14, 30),
        new Ring(138, 26, -10, 26),
        new Ring(176, 22, 6, 22)
    };

    /** The first gift on the middle ring, the second inner, the third outer, then around: three apart share a ring. */
    static int ringIndex(int gift) {
        return gift % 3 == 0 ? 1 : gift % 3 == 1 ? 0 : 2;
    }

    public static final int EVENT_NONE = 0, EVENT_GRABBED = 1, EVENT_SPIN_STARTED = 2, EVENT_RELEASED = 3, EVENT_TAPPED = 4;

    public static final class Satellite {
        public final long id;
        int index;
        final Ring ring;
        public final int ringIndex;
        double angle;
        /** Stable materialless slot offset from the one shared phase clock. */
        double slotOffset = Double.NaN;
        /** Along the ring, rad/s. */
        double speed;
        /** Away from the ring, and its velocity. */
        double ox, oy, oz, ovx, ovy, ovz;
        // The moving slot's screen velocity is added for real elastic contact.
        double homeVX, homeVY;
        /** 0 at rest, 1 {@link #HELD_SCALE} times as large: a spring, a little past both. */
        public double grow;
        double growVelocity;
        /** A tap's pop start, NaN when none. */
        double pop = Double.NaN;
        /** The liquid lagging the motion. */
        public double pullX, pullY;
        double pullVX, pullVY;
        double vx, vy, lastX, lastY;
        boolean hasLast;
        /** A knock's dent, its direction and depth. */
        public double squashX, squashY;
        double squashVX, squashVY;
        /** Where it is: x, y on the screen, z towards the viewer (below 0 behind the avatar). */
        public double x, y, z;
        /** Its radius this frame, the tap's pop included. */
        public double radius;
        double restRadius;
        /** Physical footprint of the rendered glass rim and model, including beat/pop/stretch. */
        double collisionRadius;
        public boolean held;
        /** The beat's wobble, a spring after the throb. */
        double jelly, jellyVelocity;
        /** Inner light with the beat, 0…1. */
        public double glow;
        /** 1 as usual, more with the bass and the beat. */
        public double liquid = 1;
        /** Thrown and not yet back on its ring: only it knocks others. */
        boolean launched;
        /** 0 gone, 1 here: a new drop springs in past 1, a removed one shrinks out. */
        public double presence;
        double presenceVelocity;
        boolean leaving;

        Satellite(long id, int index, double angle, double speed) {
            this.id = id;
            this.index = index;
            this.ringIndex = ExteraSealOrbitPhysics.ringIndex(index);
            this.ring = RINGS[ringIndex];
            this.angle = angle;
            this.speed = speed;
        }

        /** Depth for drawing order: the held drop in front of everything. */
        public double order() {
            return z + (held ? 500 : 0);
        }
    }

    private static final double MAX_SPEED = 8;
    /** The ring a spin is measured on: every ring turns by the same angle. */
    private static final double REFERENCE = 138;
    /** A touch within this many drop radii takes the drop. */
    private static final double REACH = 1.1;
    /** A release this soon and this still is a tap. */
    private static final double TAP_DURATION = 0.5;
    private static final double PRESENCE_STIFFNESS = 160, PRESENCE_DAMPING = 9.5;

    public double centerX, centerY, avatarRadius = 60;
    // The materialless side portrait is not the centre of the wider card.
    public double avatarX = Double.NaN, avatarY = Double.NaN;
    private double portraitX() { return Double.isNaN(avatarX) ? centerX : avatarX; }
    private double portraitY() { return Double.isNaN(avatarY) ? centerY : avatarY; }
    /** The rings' and drops' size against the design's. */
    public double scale = 1;
    /** Where a held drop may go: the header. */
    public double minX, minY, maxX = 400, maxY = 400;
    /** rad/s: a turn in about 18 s; 0 when animations are off. */
    private double cruise = 0.35;
    private double direction = 1;
    private double crowd = 1;
    /** The music's extra turn, rad/s, and its beat eased. */
    private double groove, throb;
    private SealOrbitGeometry materialPath;
    private float pathDensity = 1f;
    private double musicOn, musicBeat, musicBass, musicEnergy;
    private double materialPhase = -Math.PI / 3, materialSpeed = cruise;
    private double holdAnchorX, holdAnchorY;
    private double heldX, heldY, lastHeldTargetX, lastHeldTargetY, heldVX, heldVY;

    void setMaterialPath(SealOrbitGeometry path, float density) {
        materialPath = path;
        pathDensity = Math.max(.001f, density);
    }

    void setMusic(boolean playing, float beat, float bass, float energy) {
        musicOn = playing ? 1 : 0;
        musicBeat = playing ? Math.max(0, Math.min(1, beat)) : 0;
        musicBass = playing ? Math.max(0, Math.min(1, bass)) : 0;
        musicEnergy = playing ? Math.max(0, Math.min(1, energy)) : 0;
    }

    double materialBubbleRadius() {
        return materialPath.halfSize * .89f / pathDensity;
    }

    void clearMusic() {
        setMusic(false, 0, 0, 0);
        groove = throb = 0;
        for (Satellite s : satellites) {
            s.jelly = s.jellyVelocity = s.glow = 0;
            s.liquid = 1;
        }
    }
    /** A fast attack follows the actual kick; release retains a soft physical tail. */
    public double throb() {
        return throb;
    }

    public final ArrayList<Satellite> satellites = new ArrayList<>();

    private static final int TOUCH_NONE = 0, TOUCH_SPIN = 1, TOUCH_HOLD = 2;
    private int touch = TOUCH_NONE;
    private Satellite holding;
    private double holdSince;
    private double translationX, translationY, lastTranslationX;

    private final double[] point = new double[3];
    private final HashMap<Satellite, Double> lag = new HashMap<>();
    private final HashMap<Satellite, double[]> dents = new HashMap<>();
    private final ArrayList<Satellite> order = new ArrayList<>();

    public void setCruise(double cruise) {
        if (this.cruise == cruise) {
            return;
        }
        this.cruise = cruise;
        materialSpeed = cruise * direction;
        for (Satellite s : satellites) {
            s.speed = cruise * direction;
        }
    }

    /** Smaller drops the more there are: 1 up to three, then 0.92 at four, on by 0.06 a gift down to 0.5. */
    static double crowdScale(int count) {
        return count <= 3 ? 1 : Math.max(0.5, 0.92 - 0.06 * (count - 4));
    }

    /** The ring's point at `angle`: nearest the viewer at π/2, where the ring is below the middle. */
    private void ringPoint(Ring ring, double angle, double[] out) {
        if (materialPath != null) {
            materialPath.exteraOrbitPoint(angle, pathDensity, out);
            return;
        }
        final double r = ring.radius * scale;
        final double x = Math.cos(angle) * r;
        final double y = Math.sin(angle) * r * Math.sin(ring.tilt);
        final double z = Math.sin(angle) * r * Math.cos(ring.tilt);
        out[0] = centerX + x * Math.cos(ring.roll) - y * Math.sin(ring.roll);
        out[1] = centerY + x * Math.sin(ring.roll) + y * Math.cos(ring.roll);
        out[2] = z;
    }

    /** The angle on the near half nearest to (x, y). */
    private double nearestFront(Ring ring, double x, double y) {
        double best = Math.PI / 2, bestDistance = Double.MAX_VALUE;
        for (int step = 0; step <= 72; ++step) {
            final double a = materialPath != null ? 2 * Math.PI * step / 72.0 : Math.PI * (0.08 + 0.84 * step / 72.0);
            ringPoint(ring, a, point);
            final double distance = Math.hypot(point[0] - x, point[1] - y);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = a;
            }
        }
        return best;
    }

    /** The tangent at `angle`, screen dp per radian, into out[0..1]. */
    private void tangent(Ring ring, double angle, double[] out) {
        ringPoint(ring, angle + 0.001, point);
        final double ax = point[0], ay = point[1];
        ringPoint(ring, angle - 0.001, point);
        out[0] = (ax - point[0]) / 0.002;
        out[1] = (ay - point[1]) / 0.002;
    }

    /** The bounds of all the rings with their drops at rest, as (halfWidth, halfHeight) round the centre. */
    public void ringsExtent(float[] out) {
        double w = 0, h = 0;
        for (Ring ring : RINGS) {
            final double margin = materialPath != null ? materialBubbleRadius() : ring.size * scale * 1.4;
            for (int step = 0; step < 36; ++step) {
                ringPoint(ring, Math.PI * 2 * step / 36, point);
                w = Math.max(w, Math.abs(point[0] - centerX) + margin);
                h = Math.max(h, Math.abs(point[1] - centerY) + margin);
            }
            if (materialPath != null) break; // all seals now share one path
        }
        out[0] = (float) w;
        out[1] = (float) h;
    }

    /** The gifts on the orbits, in order: kept ones keep their place, new ones spring in, removed ones shrink out. */
    public void setIds(long[] ids, boolean appear) {
        final HashMap<Long, Integer> indices = new HashMap<>();
        for (int i = 0; i < ids.length; ++i) {
            if (!indices.containsKey(ids[i])) {
                indices.put(ids[i], i);
            }
        }
        for (Satellite s : satellites) {
            final Integer index = indices.get(s.id);
            if (index != null) {
                s.index = index;
                s.leaving = false;
            } else {
                s.leaving = true;
            }
        }
        double base = materialPath != null ? materialPhase : 0.6;
        Satellite first = null;
        for (Satellite s : satellites) {
            if (!s.leaving && (first == null || s.index == 0)) {
                first = s;
            }
        }
        if (first != null && materialPath == null) {
            base = first.angle;
        }
        for (int index = 0; index < ids.length; ++index) {
            if (indices.get(ids[index]) != index || find(ids[index]) != null) {
                continue;
            }
            double angle = materialPath != null ? base + 2 * Math.PI * index / Math.max(ids.length, 1)
                    : base + 2 * Math.PI / 3 * (index % 3);
            if (materialPath == null) {
                for (Satellite s : satellites) {
                    if (!s.leaving && s.index == index - 3) {
                        angle = s.angle + Math.PI;
                        break;
                    }
                }
            }
            final Satellite s = new Satellite(ids[index], index, angle, cruise * direction);
            if (materialPath != null) s.slotOffset = 2 * Math.PI * index / Math.max(ids.length, 1);
            if (!appear) {
                s.presence = 1;
            }
            satellites.add(s);
        }
        if (holding != null && holding.leaving) {
            holding = null;
            touch = TOUCH_NONE;
        }
        Collections.sort(satellites, (a, b) -> a.leaving != b.leaving ? (a.leaving ? 1 : -1) : Integer.compare(a.index, b.index));
    }

    public Satellite find(long id) {
        for (int i = 0; i < satellites.size(); ++i) {
            if (satellites.get(i).id == id) {
                return satellites.get(i);
            }
        }
        return null;
    }

    /** A little past critical damping for a unit-mass spring of stiffness k. */
    private static double damping(double k) {
        return 2.2 * Math.sqrt(k);
    }

    /**
     * Advance the liquid-drop solver; Materialless supplies the shared path and live local rhythm.
     */
    public void step(double rawDt, double now, boolean reduceMotion) {
        // A long pause is no reason to fly half a turn at once. The shared 2-D
        // Materialless plane additionally needs short steps during a fast throw;
        // even at 30Hz a drop cannot tunnel through a neighbouring bubble.
        final double dt = Math.min(Math.max(rawDt, 0), 1.0 / 30.0);
        int steps = materialPath == null ? 1 : Math.max(1, (int) Math.ceil(dt * 120));
        double fromX = 0, fromY = 0, targetX = 0, targetY = 0;
        final boolean sweep = materialPath != null && holding != null;
        if (sweep) {
            // The finger owns the seal's world position, with the original
            // grab offset. Sweep the entire segment so a fast swipe cannot
            // teleport through other glass bodies between display frames.
            final double r = Math.max(materialBubbleRadius() / .89, holding.collisionRadius);
            fromX = holding.x;
            fromY = holding.y;
            targetX = Math.max(minX + r, Math.min(Math.max(minX + r, maxX - r), holdAnchorX + translationX));
            targetY = Math.max(minY + r, Math.min(Math.max(minY + r, maxY - r), holdAnchorY + translationY));
            steps = Math.max(steps, Math.min(96, (int) Math.ceil(Math.hypot(targetX - fromX, targetY - fromY) / Math.max(2, r * .42))));
            heldVX = dt > 0 ? (targetX - lastHeldTargetX) / dt : 0;
            heldVY = dt > 0 ? (targetY - lastHeldTargetY) / dt : 0;
            double velocity = Math.hypot(heldVX, heldVY);
            if (velocity > 1500) {
                heldVX *= 1500 / velocity;
                heldVY *= 1500 / velocity;
            }
            lastHeldTargetX = targetX;
            lastHeldTargetY = targetY;
        }
        double step = dt / steps;
        for (int i = 0; i < steps; i++) {
            if (sweep) {
                double t = (i + 1.0) / steps;
                heldX = fromX + (targetX - fromX) * t;
                heldY = fromY + (targetY - fromY) * t;
            }
            advance(step, now - dt + step * (i + 1), reduceMotion);
        }
    }

    private void advance(double dt, double now, boolean reduceMotion) {
        if (materialPath == null) formation();
        int members = 0;
        for (Satellite s : satellites) {
            if (!s.leaving) members++;
        }
        if (materialPath != null && touch != TOUCH_SPIN) {
            // A held or thrown seal owns its old slot; every slot advances at
            // the same rate. Only a deliberate spin changes the clock speed.
            materialSpeed += (cruise * direction - materialSpeed) * (1 - Math.exp(-dt / .9));
            if (reduceMotion && cruise == 0) materialSpeed = 0;
            materialPhase = wrap(materialPhase + materialSpeed * dt);
        }
        crowd += (crowdScale(Math.max(members, 1)) - crowd) * (1 - Math.exp(-dt / 0.4));
        final double on = reduceMotion ? 0 : musicOn, beat = on * musicBeat, bass = on * musicBass, energy = on * musicEnergy;
        groove += ((materialPath == null ? cruise * direction * on * 0.35 * energy : 0) - groove) * (1 - Math.exp(-dt / 0.4));
        throb = reduceMotion ? 0 : throb + (beat - throb) * (1 - Math.exp(-dt / (beat > throb ? .018 : .045)));
        for (int i = 0; i < satellites.size(); ++i) {
            final Satellite s = satellites.get(i);
            s.held = s == holding;
            if (materialPath != null) {
                double targetOffset = 2 * Math.PI * s.index / Math.max(1, members);
                if (Double.isNaN(s.slotOffset)) s.slotOffset = wrap(s.angle - materialPhase);
                // Changing the selected set can redistribute slots; a drag/release
                // cannot. Ease changes instead of sorting by the moving bubbles.
                s.slotOffset += wrap(targetOffset - s.slotOffset) * (reduceMotion ? 1 : 1 - Math.exp(-dt / .3));
                s.angle = materialPhase + s.slotOffset;
                s.speed = materialSpeed;
            } else if (!s.held) {
                if (touch != TOUCH_SPIN) {
                    // back to the common speed, corrected towards its place in the formation; never to a stop
                    final Double l = lag.get(s);
                    final double correction = Math.min(Math.max(-0.6 * (l == null ? 0 : l), -0.55), 0.55);
                    final double target = cruise * direction * (1 + correction * (cruise > 0 ? 1 : 0));
                    s.speed += (target - s.speed) * (1 - Math.exp(-dt / 0.9));
                }
                s.speed = Math.min(Math.max(s.speed, -MAX_SPEED), MAX_SPEED);
                s.angle += (s.speed + groove) * dt;
            }
            // growing overshoots, like jelly; with reduced motion no spring does
            s.growVelocity += (200 * ((s.held ? 1 : 0) - s.grow) - (reduceMotion ? damping(200) : 15) * s.growVelocity) * dt;
            s.grow += s.growVelocity * dt;
            // arriving overshoots, leaving does not
            s.presenceVelocity += (PRESENCE_STIFFNESS * ((s.leaving ? 0 : 1) - s.presence) - (reduceMotion ? damping(PRESENCE_STIFFNESS) : (s.leaving ? 14 : PRESENCE_DAMPING)) * s.presenceVelocity) * dt;
            s.presence += s.presenceVelocity * dt;
            if (s.leaving) {
                s.presence = Math.max(s.presence, 0);
            }
            final double lift = Math.min(Math.max(s.grow, 0), 1);
            ringPoint(s.ring, s.angle, point);
            final double homeX = point[0], homeY = point[1], homeZ = point[2];
            if (materialPath != null) {
                tangent(s.ring, s.angle, rate);
                s.homeVX = rate[0] * materialSpeed;
                s.homeVY = rate[1] * materialSpeed;
                if (s.held) {
                    // Same unrestricted screen-space attachment as Materialless.
                    // No tether, lift offset or forced slowdown beneath a finger.
                    s.ox = heldX - homeX;
                    s.oy = heldY - homeY;
                    s.ovx = heldVX - s.homeVX;
                    s.ovy = heldVY - s.homeVY;
                } else if (reduceMotion) {
                    s.ovx += (-90 * s.ox - damping(90) * s.ovx) * dt;
                    s.ovy += (-90 * s.oy - damping(90) * s.ovy) * dt;
                    s.ox += s.ovx * dt;
                    s.oy += s.ovy * dt;
                } else {
                    // Apply the native underdamped spring in the moving slot's
                    // reference frame. The idle orbit stays precise while a
                    // thrown or knocked seal preserves inertia and overshoots.
                    s.ovx = ProfileGiftOrbit.springVelocity((float) s.ovx, (float) -s.ox, (float) dt);
                    s.ovy = ProfileGiftOrbit.springVelocity((float) s.ovy, (float) -s.oy, (float) dt);
                    s.ox += s.ovx * dt;
                    s.oy += s.ovy * dt;
                }
                s.oz = s.ovz = 0; // the Materialless playfield is a single plane.
            } else {
                // Original exteraGram three-ring mode keeps its native tether.
                double tx = 0, ty = 0, tz = 0;
                if (s.held) {
                    final double margin = s.restRadius * 0.45;
                    final double length = Math.hypot(translationX, translationY);
                    final double k = length > 0.01 ? (length - 55 * Math.tanh(length / 110)) / length : 0;
                    final double px = soften(homeX + translationX * k - 34 * lift, minX + margin, maxX - margin);
                    final double py = soften(homeY + translationY * k - 46 * lift, minY + margin, maxY - margin);
                    tx = px - homeX;
                    ty = py - homeY;
                    tz = Math.max(0, 40 - homeZ);
                }
                final double k = s.held ? 260 : 90;
                final double c = s.held ? (reduceMotion ? damping(260) : 26) : (reduceMotion ? damping(90) : 9);
                s.ovx += ((tx - s.ox) * k - s.ovx * c) * dt;
                s.ovy += ((ty - s.oy) * k - s.ovy * c) * dt;
                s.ovz += ((tz - s.oz) * k - s.ovz * c) * dt;
                s.ox += s.ovx * dt;
                s.oy += s.ovy * dt;
                s.oz += s.ovz * dt;
            }
            s.x = homeX + s.ox;
            s.y = homeY + s.oy;
            s.z = homeZ + s.oz;
            final double beatPulse = Math.max(0, throb);
            final double stiffness = 170 - 35 * s.ringIndex;
            s.jellyVelocity += (stiffness * (throb - s.jelly) - (reduceMotion ? damping(stiffness) : 12) * s.jellyVelocity) * dt;
            s.jelly += s.jellyVelocity * dt;
            s.glow = Math.min(0.20 * on * bass + 0.80 * throb, 1);
            s.liquid = Math.min(1 + 0.4 * on * bass + 0.5 * Math.abs(s.jelly), 1.5);
            // back on its ring: it knocks no more
            if (s.launched && Math.sqrt(s.ox * s.ox + s.oy * s.oy + s.oz * s.oz) < 3 && Math.sqrt(s.ovx * s.ovx + s.ovy * s.ovy + s.ovz * s.ovz) < 30) {
                s.launched = false;
            }
            // smaller behind the avatar, larger in front; none on the held drop
            final double depth = homeZ / (s.ring.radius * scale);
            final double perspective = 1 + 0.32 * depth * (1 - lift);
            if (materialPath != null) {
                // Match the native shell and model size at every point, including its 30% press growth.
                s.restRadius = materialBubbleRadius() * (1 + .30 * lift) * Math.max(0, Math.min(1, s.presence))
                        * (1 + (.22 * beatPulse + .035 * bass) * (1 - .45 * lift));
            } else {
                s.restRadius = s.ring.size * scale * crowd * (1 + (HELD_SCALE - 1) * lift) * perspective * Math.max(s.presence, 0) * (1 + 0.12 * beatPulse + 0.02 * on * bass);
            }
        }
        for (int i = satellites.size() - 1; i >= 0; --i) {
            final Satellite s = satellites.get(i);
            if (s.leaving && s.presence < 0.02) {
                satellites.remove(i);
            }
        }
        if (materialPath == null) strike(dt);
        else advanceMaterialDents(dt, reduceMotion);
        for (int i = 0; i < satellites.size(); ++i) {
            final Satellite s = satellites.get(i);
            final double rx = s.x - centerX, ry = s.y - centerY;
            // the screen velocity, smoothed over frames
            if (s.hasLast && dt > 0) {
                final double kv = 1 - Math.exp(-dt / 0.05);
                s.vx += ((rx - s.lastX) / dt - s.vx) * kv;
                s.vy += ((ry - s.lastY) / dt - s.vy) * kv;
            }
            s.lastX = rx;
            s.lastY = ry;
            s.hasLast = true;
            // the liquid lags: its pull springs towards minus the velocity; a held drop is also stretched home
            double lagX = -s.vx * 0.03, lagY = -s.vy * 0.03;
            if (s.held && materialPath == null) {
                final double away = Math.hypot(s.ox, s.oy);
                if (away > 1) {
                    final double tension = Math.min(away / 220, 1) * s.restRadius * 0.4;
                    lagX -= s.ox / away * tension;
                    lagY -= s.oy / away * tension;
                }
            }
            final double pullDamping = reduceMotion ? damping(170) : 9;
            s.pullVX += (170 * (lagX - s.pullX) - pullDamping * s.pullVX) * dt;
            s.pullVY += (170 * (lagY - s.pullY) - pullDamping * s.pullVY) * dt;
            s.pullX += s.pullVX * dt;
            s.pullY += s.pullVY * dt;
            double bounce = 0;
            if (!Double.isNaN(s.pop)) {
                final double t = now - s.pop;
                bounce = Math.exp(-6 * t) * Math.sin(16 * t);
                if (t > 1.5) {
                    s.pop = Double.NaN;
                }
            }
            s.radius = s.restRadius * (1 + 0.1 * bounce);
        }
        if (materialPath != null) separateMaterialDrops(dt, reduceMotion);
    }

    /**
     * The shader's shapeReach() is the loose drawing/culling rectangle, not its rim.
     * Bound the actual deformed glass outline: wobble's three sine amplitudes sum to .09;
     * pull uses the same .8 limit and quadratic inverse as the glass SDF. Include the
     * independent 3D model (radius / .89). The diffuse halo is light, not solid glass.
     */
    static double visualRadius(Satellite s) {
        double radius = s.radius;
        if (!(radius > 0)) return 0;
        double pull = Math.min(Math.hypot(s.pullX, s.pullY), .8 * radius);
        double stretch = pull / radius;
        double wobble = 1.05 * (1 - .45 * Math.max(0, Math.min(1, s.grow))) * s.liquid;
        double dent = Math.min(.25, Math.hypot(s.squashX, s.squashY));
        double rim = (1 + .09 * wobble) / (1 - .25 * dent);
        double inverse = 2 * rim / (1 + Math.sqrt(Math.max(.001, 1 - .48 * stretch * rim)));
        return Math.max(radius / .89, radius * (1 + .7 * stretch) * inverse + .45 * pull);
    }

    /** Position-based, all-pairs contact. No seal can pass through another in 2D even
     * when it is simply cruising, held, popping or being pushed by the music. Correct
     * the spring offsets (never the chosen size or home trajectory); respect the full
     * card bounds and give the finger-owned seal priority unless a wall blocks its peer. */
    private void separateMaterialDrops(double dt, boolean reduceMotion) {
        for (Satellite s : satellites) {
            // Bound the existing liquid dent so the rendered footprint is finite.
            double dent = Math.hypot(s.squashX, s.squashY);
            if (dent > .25) {
                s.squashX *= .25 / dent;
                s.squashY *= .25 / dent;
            }
            // The liquid stretch must not turn a dragged seal into a body three times
            // wider than its model. Keep the distinctive wobble/pull, but cap the
            // *deformation*, not the base radius or the finger/throw playfield.
            // In particular a bystander's contact correction must not amplify
            // that contact by continually enlarging its liquid shell.
            double pull = Math.hypot(s.pullX, s.pullY);
            double maxPull = s.radius * (s.held ? .22 : s.launched ? .14 : .08);
            if (pull > maxPull && pull > 0) {
                s.pullX *= maxPull / pull;
                s.pullY *= maxPull / pull;
            }
            s.collisionRadius = visualRadius(s);
            containVisualDrop(s);
        }
        // Mixed profiles may contain eight seals plus six native gifts.
        // Leave the common case unchanged; only a jammed larger pack gets extra passes.
        final boolean mixedCrowd = satellites.size() > 8;
        final int maxPasses = mixedCrowd ? 128 : 64;
        final double clearance = mixedCrowd ? 1.0 : .4;
        for (int pass = 0; pass < maxPasses; pass++) {
            double maximum = 0;
            for (int i = 0; i < satellites.size(); i++) {
                Satellite a = satellites.get(i);
                if (a.collisionRadius < .05) continue;
                for (int j = i + 1; j < satellites.size(); j++) {
                    Satellite b = satellites.get(j);
                    if (b.collisionRadius < .05) continue;
                    double dx = b.x - a.x, dy = b.y - a.y;
                    double distance = Math.hypot(dx, dy);
                    double overlap = a.collisionRadius + b.collisionRadius + clearance - distance;
                    if (overlap <= .005) continue;
                    maximum = Math.max(maximum, overlap);
                    double nx = distance > .001 ? dx / distance : Math.cos(a.angle);
                    double ny = distance > .001 ? dy / distance : Math.sin(a.angle);
                    double impulseShare = a.held ? 0 : b.held ? 1 : .5;
                    // The finger has absolute priority in the normal case.
                    // Give a little positional slack only if a packed chain
                    // against the wall cannot resolve after several passes.
                    double aShare = pass < 8 ? impulseShare : a.held ? .25 : b.held ? .75 : .5;
                    double aRoom = roomAlong(a, -nx, -ny);
                    double bRoom = roomAlong(b, nx, ny);
                    double aMove = Math.min(aRoom, Math.max(overlap * aShare, overlap - bRoom));
                    double bMove = Math.min(bRoom, overlap - aMove);
                    moveDrop(a, -nx * aMove, -ny * aMove);
                    moveDrop(b, nx * bMove, ny * bMove);
                    containVisualDrop(a);
                    containVisualDrop(b);
                    // A chain trapped against a corner can have no solution along its
                    // current normal. Nudge one member sideways into available card
                    // space instead of endlessly pushing the stack into the wall.
                    if (pass >= 8 && pass % 4 == 0 && overlap > .12) {
                        unjam(a, b, -ny, nx, Math.min(5, Math.sqrt(overlap * (a.collisionRadius + b.collisionRadius))));
                    }
                    if (pass < 4 && dt > 0 && !reduceMotion) {
                        // Use the real screen velocity of both bodies, including
                        // their moving home slots. The native 65% restitution
                        // sends momentum through a chain instead of absorbing it.
                        double closing = (a.ovx + a.homeVX - b.ovx - b.homeVX) * nx
                                + (a.ovy + a.homeVY - b.ovy - b.homeVY) * ny;
                        if (closing > 0) {
                            double impulse = ProfileGiftOrbit.collisionImpulse((float) closing);
                            a.ovx -= nx * impulse * impulseShare;
                            a.ovy -= ny * impulse * impulseShare;
                            b.ovx += nx * impulse * (1 - impulseShare);
                            b.ovy += ny * impulse * (1 - impulseShare);
                        }
                        if (pass == 0 || closing > 0) {
                            // Carry actual collisions into the existing ETG glass shader.
                            double dent = Math.min(.25, overlap / Math.max(1, Math.min(a.restRadius, b.restRadius))
                                    + Math.max(0, closing) * .00018);
                            addDent(a, nx * dent, ny * dent);
                            addDent(b, -nx * dent, -ny * dent);
                        }
                    }
                }
            }
            if (maximum < .01) break;
        }
    }

    private void unjam(Satellite a, Satellite b, double tx, double ty, double amount) {
        Satellite best = null;
        double bestX = 0, bestY = 0, bestScore = -Double.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            Satellite s = i < 2 ? a : b;
            double sign = (i & 1) == 0 ? 1 : -1;
            double nx = tx * sign, ny = ty * sign;
            double move = Math.min(amount, roomAlong(s, nx, ny));
            if (move <= .01) continue;
            double x = s.x + nx * move, y = s.y + ny * move;
            double score = move - (s.held ? amount : 0);
            for (Satellite other : satellites) {
                if (other == a || other == b || other.collisionRadius < .05) continue;
                double before = Math.hypot(s.x - other.x, s.y - other.y);
                double after = Math.hypot(x - other.x, y - other.y);
                double gap = s.collisionRadius + other.collisionRadius;
                score -= 2 * Math.max(0, Math.min(gap, before) - after);
            }
            if (score > bestScore) {
                best = s; bestX = nx * move; bestY = ny * move; bestScore = score;
            }
        }
        if (best != null) moveDrop(best, bestX, bestY);
    }

    private double roomAlong(Satellite s, double nx, double ny) {
        double r = s.collisionRadius;
        double max = Double.POSITIVE_INFINITY;
        if (nx > .001) max = Math.min(max, (maxX - r - s.x) / nx);
        if (nx < -.001) max = Math.min(max, (minX + r - s.x) / nx);
        if (ny > .001) max = Math.min(max, (maxY - r - s.y) / ny);
        if (ny < -.001) max = Math.min(max, (minY + r - s.y) / ny);
        return Math.max(0, max);
    }

    private void containVisualDrop(Satellite s) {
        double r = s.collisionRadius;
        double x = Math.max(minX + r, Math.min(Math.max(minX + r, maxX - r), s.x));
        double y = Math.max(minY + r, Math.min(Math.max(minY + r, maxY - r), s.y));
        if (!s.held) {
            if (x != s.x) {
                double v = s.ovx + s.homeVX;
                if (x > s.x && v < 0 || x < s.x && v > 0) {
                    s.ovx = ProfileGiftOrbit.wallVelocity((float) v, x > s.x) - s.homeVX;
                }
            }
            if (y != s.y) {
                double v = s.ovy + s.homeVY;
                if (y > s.y && v < 0 || y < s.y && v > 0) {
                    s.ovy = ProfileGiftOrbit.wallVelocity((float) v, y > s.y) - s.homeVY;
                }
            }
        }
        moveDrop(s, x - s.x, y - s.y);
    }

    private static void moveDrop(Satellite s, double dx, double dy) {
        s.x += dx;
        s.y += dy;
        s.ox += dx;
        s.oy += dy;
    }

    /** A coordinate softly held at [lo, hi]: no more than about 16 dp past them. */
    private static double soften(double v, double lo, double hi) {
        if (v < lo) {
            return lo - 16 * Math.tanh((lo - v) / 16);
        }
        if (v > hi) {
            return hi + 16 * Math.tanh((v - hi) / 16);
        }
        return v;
    }

    private static double wrap(double a) {
        double x = a % (2 * Math.PI);
        if (x > Math.PI) x -= 2 * Math.PI;
        if (x <= -Math.PI) x += 2 * Math.PI;
        return x;
    }

    /** How far each drop is from its place in the formation, radians, > 0 ahead along the motion. */
    private void formation() {
        lag.clear();
        order.clear();
        for (Satellite s : satellites) {
            if (!s.leaving) order.add(s);
        }
        final int n = order.size();
        if (n <= 1) {
            return;
        }
        final double share = 2 * Math.PI / n;
        Collections.sort(order, (a, b) -> Double.compare(wrap(a.angle), wrap(b.angle)));
        double sx = 0, sy = 0;
        for (int k = 0; k < n; ++k) {
            sx += Math.cos(order.get(k).angle - share * k);
            sy += Math.sin(order.get(k).angle - share * k);
        }
        final double phase = Math.atan2(sy, sx);
        for (int k = 0; k < n; ++k) {
            final Satellite s = order.get(k);
            lag.put(s, wrap(s.angle - phase - share * k) * direction);
        }
    }

    /** A thrown drop knocks others on its depth with a damped spring, and goes round the avatar. */
    /** The visual shell rebounds on the same underdamped compression used
     * by the native bubbles; the next substep measures its actual footprint. */
    private void advanceMaterialDents(double dt, boolean reduceMotion) {
        if (dt <= 0) return;
        for (Satellite s : satellites) {
            double[] target = dents.get(s);
            double x = target == null || reduceMotion ? 0 : target[0];
            double y = target == null || reduceMotion ? 0 : target[1];
            double magnitude = Math.hypot(x, y);
            if (magnitude > .25) { x *= .25 / magnitude; y *= .25 / magnitude; }
            double c = reduceMotion ? damping(324) : 14;
            s.squashVX += (324 * (x - s.squashX) - c * s.squashVX) * dt;
            s.squashVY += (324 * (y - s.squashY) - c * s.squashVY) * dt;
            s.squashX += s.squashVX * dt;
            s.squashY += s.squashVY * dt;
            double actual = Math.hypot(s.squashX, s.squashY);
            if (actual > .25) {
                s.squashX *= .25 / actual;
                s.squashY *= .25 / actual;
                s.squashVX = s.squashVY = 0;
            }
        }
        dents.clear();
    }

    private void strike(double dt) {
        if (dt <= 0) {
            return;
        }
        dents.clear();
        for (int i = 0; i < satellites.size(); ++i) {
            final Satellite a = satellites.get(i);
            if (!a.launched || a.held) continue;
            for (int j = 0; j < satellites.size(); ++j) {
                final Satellite b = satellites.get(j);
                if (b == a || b.held) continue;
                final double gap = a.restRadius + b.restRadius + 4;
                final double depth = 1 - Math.min(Math.abs(a.z - b.z) / (gap * 1.5), 1);
                if (depth <= 0) continue;
                double dx = b.x - a.x, dy = b.y - a.y;
                double distance = Math.hypot(dx, dy);
                if (distance < 0.01) {
                    dx = 1;
                    dy = 0;
                    distance = 0.01;
                }
                final double overlap = gap - distance;
                if (overlap <= 0) continue;
                final double nx = dx / distance, ny = dy / distance;
                final double closing = (b.ovx - a.ovx) * nx + (b.ovy - a.ovy) * ny;
                final double force = (260 * overlap - 40 * Math.min(closing, 0)) * depth;
                push(a, -nx * force * 0.5, -ny * force * 0.5, dt);
                push(b, nx * force * 0.5, ny * force * 0.5, dt);
                final double dent = Math.min(overlap / Math.max(Math.min(a.restRadius, b.restRadius), 1), 0.3);
                addDent(a, nx * dent, ny * dent);
                addDent(b, -nx * dent, -ny * dent);
            }
            if (materialPath != null || Math.abs(a.z) >= avatarRadius) continue;
            final double dx = a.x - portraitX(), dy = a.y - portraitY();
            final double distance = Math.max(Math.hypot(dx, dy), 0.01);
            final double overlap = avatarRadius + a.restRadius * 0.7 - distance;
            if (overlap > 0) {
                final double nx = dx / distance, ny = dy / distance;
                final double closing = a.ovx * nx + a.ovy * ny;
                final double force = 260 * overlap - 40 * Math.min(closing, 0);
                push(a, nx * force, ny * force, dt);
            }
        }
        // the dent springs, so it does not flicker at the touching point
        final double k = 1 - Math.exp(-dt / 0.08);
        for (Satellite s : satellites) {
            final double[] target = dents.get(s);
            s.squashX += ((target == null ? 0 : target[0]) - s.squashX) * k;
            s.squashY += ((target == null ? 0 : target[1]) - s.squashY) * k;
        }
    }

    private void addDent(Satellite s, double x, double y) {
        double[] d = dents.get(s);
        if (d == null) {
            dents.put(s, d = new double[2]);
        }
        d[0] += x;
        d[1] += y;
    }

    private final double[] rate = new double[2];

    /** A knock (dp/s²): half of its part along the ring goes into the drop's speed, the rest into its offset. */
    private void push(Satellite s, double fx, double fy, double dt) {
        tangent(s.ring, s.angle, rate);
        final double length = Math.max(Math.hypot(rate[0], rate[1]), 1);
        final double tx = rate[0] / length, ty = rate[1] / length;
        final double along = fx * tx + fy * ty;
        if (materialPath != null) {
            s.ovx += fx * dt;
            s.ovy += fy * dt;
        } else {
            s.speed += along / length * 0.5 * dt;
            s.ovx += (fx - tx * along * 0.5) * dt;
            s.ovy += (fy - ty * along * 0.5) * dt;
        }
    }

    /** The drop a touch at (x, y) takes: within reach, the nearest; the avatar covers the ones behind it. */
    public Satellite hit(double x, double y) {
        final boolean onAvatar = Math.hypot(x - portraitX(), y - portraitY()) < avatarRadius;
        Satellite best = null;
        for (Satellite s : satellites) {
            if (s.leaving || s.presence <= 0.5 || onAvatar && s.z < 0 || Math.hypot(x - s.x, y - s.y) >= s.restRadius * REACH) continue;
            if (best == null || s.z > best.z) {
                best = s;
            }
        }
        return best;
    }

    public void grab(Satellite s, double now) {
        touch = TOUCH_HOLD;
        holding = s;
        holdSince = now;
        s.speed = 0;
        holdAnchorX = heldX = lastHeldTargetX = s.x;
        holdAnchorY = heldY = lastHeldTargetY = s.y;
        heldVX = heldVY = 0;
        s.launched = false;
        translationX = translationY = lastTranslationX = 0;
    }

    public void startSpin() {
        touch = TOUCH_SPIN;
        holding = null;
        materialSpeed = 0;
        for (Satellite s : satellites) {
            s.speed = 0;
        }
        translationX = translationY = lastTranslationX = 0;
    }

    /** The finger moved by (tx, ty) from where it went down: the held drop follows, or the near side of the rings. */
    public void drag(double tx, double ty) {
        translationX = tx;
        translationY = ty;
        if (touch == TOUCH_SPIN) {
            final double turn = (tx - lastTranslationX) / (REFERENCE * scale);
            if (materialPath != null) materialPhase = wrap(materialPhase - turn);
            for (Satellite s : satellites) {
                s.angle -= turn;
            }
        }
        lastTranslationX = tx;
    }

    /** The finger lifted, with its velocity (dp/s): a tap, a throw, or a spin's speed. */
    public int release(double tx, double ty, double vx, double vy, double now, boolean reduceMotion) {
        final int was = touch;
        final Satellite s = holding;
        touch = TOUCH_NONE;
        holding = null;
        if (was == TOUCH_HOLD && s != null) {
            final boolean tapSized = Math.hypot(tx, ty) < 8;
            // Native three-ring mode picks a nearby return point. Materialless
            // keeps the phase it reserved while held; rebase without a jump.
            if (materialPath == null) s.angle = nearestFront(s.ring, s.x, s.y);
            ringPoint(s.ring, s.angle, point);
            s.ox = s.x - point[0];
            s.oy = s.y - point[1];
            s.oz = s.z - point[2];
            // Native mode converts tangential fling velocity to ring speed.
            // Materialless removes only its shared slot velocity instead.
            tangent(s.ring, s.angle, rate);
            final double along = (vx * rate[0] + vy * rate[1]) / Math.max(rate[0] * rate[0] + rate[1] * rate[1], 1);
            s.speed = materialPath != null ? materialSpeed : Math.min(Math.max(along, -MAX_SPEED), MAX_SPEED);
            final double homeSpeed = materialPath != null ? materialSpeed : along;
            double restX = vx - rate[0] * homeSpeed, restY = vy - rate[1] * homeSpeed;
            final double restSpeed = Math.hypot(restX, restY);
            if (restSpeed > 1500) {
                restX *= 1500 / restSpeed;
                restY *= 1500 / restSpeed;
            }
            final boolean tap = now - holdSince < TAP_DURATION && tapSized;
            s.ovx = materialPath != null && (reduceMotion || tap) ? 0 : restX;
            s.ovy = materialPath != null && (reduceMotion || tap) ? 0 : restY;
            s.ovz = 0;
            s.launched = !tap || materialPath == null;
            if (tap) {
                if (!reduceMotion) {
                    s.pop = now;
                }
                return EVENT_TAPPED;
            }
            return EVENT_RELEASED;
        }
        if (was == TOUCH_SPIN) {
            final double speed = Math.min(Math.max(-vx / (REFERENCE * scale), -MAX_SPEED), MAX_SPEED);
            materialSpeed = speed;
            for (Satellite o : satellites) {
                o.speed = speed;
            }
            if (Math.abs(speed) > 0.25) {
                direction = speed > 0 ? 1 : -1;
            }
        }
        return EVENT_NONE;
    }

    /** Cancellation returns to the reserved materialless slot (or the native near ring); a spin keeps its angle. */
    public void cancelTouch() {
        if (touch == TOUCH_HOLD && holding != null) {
            final Satellite s = holding;
            if (materialPath == null) s.angle = nearestFront(s.ring, s.x, s.y);
            ringPoint(s.ring, s.angle, point);
            s.ox = s.x - point[0];
            s.oy = s.y - point[1];
            s.oz = s.z - point[2];
            s.ovx = s.ovy = s.ovz = 0;
            s.speed = 0;
        }
        holding = null;
        touch = TOUCH_NONE;
    }

    /** The drop the finger holds, if any. */
    public Satellite holding() {
        return holding;
    }

    public boolean hasTouch() {
        return touch != TOUCH_NONE;
    }

    public boolean isSpinning() {
        return touch == TOUCH_SPIN;
    }

    /** Whether anything still moves: a touch, a speed, a spring off its rest. With a cruise, always. */
    public boolean isMoving() {
        if (touch != TOUCH_NONE) {
            return true;
        }
        if (cruise != 0) {
            return !satellites.isEmpty();
        }
        for (Satellite s : satellites) {
            if (Math.abs(s.speed) > 1e-3 || Math.abs(s.ox) + Math.abs(s.oy) + Math.abs(s.oz) > 0.05 || Math.abs(s.ovx) + Math.abs(s.ovy) + Math.abs(s.ovz) > 0.5
                    || Math.abs(s.grow) > 1e-3 || Math.abs(s.growVelocity) > 1e-2 || Math.abs(s.presence - (s.leaving ? 0 : 1)) > 1e-3 || Math.abs(s.presenceVelocity) > 1e-2
                    || Math.hypot(s.pullX, s.pullY) > 0.05 || Math.hypot(s.pullVX, s.pullVY) > 0.5 || !Double.isNaN(s.pop) || Math.hypot(s.squashX, s.squashY) > 1e-3 || Math.abs(s.jelly) > 1e-3) {
                return true;
            }
        }
        return false;
    }
}
