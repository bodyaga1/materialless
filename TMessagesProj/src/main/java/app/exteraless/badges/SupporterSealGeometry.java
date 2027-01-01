package app.exteraless.badges;

/** Perspective geometry of the extruded silhouette, sampled from the original artwork. */
final class SupporterSealGeometry {
    static final float[] OUTLINE = {
0.89250f, 0.00000f, 0.91413f, 0.03991f, 0.92646f, 0.08105f, 0.92948f, 0.12237f, 0.92080f, 0.16236f, 0.90063f, 0.19967f,
        0.87175f, 0.23358f, 0.83927f, 0.26462f, 0.80579f, 0.29328f, 0.77375f, 0.32050f, 0.74997f, 0.34972f, 0.73622f, 0.38325f,
        0.72530f, 0.41875f, 0.72321f, 0.46073f, 0.72085f, 0.50475f, 0.71600f, 0.54941f, 0.70859f, 0.59458f, 0.69120f, 0.63337f,
        0.66291f, 0.66291f, 0.62830f, 0.68567f, 0.58815f, 0.70093f, 0.54332f, 0.70807f, 0.49758f, 0.71061f, 0.45402f, 0.71267f,
        0.41625f, 0.72097f, 0.38325f, 0.73622f, 0.35183f, 0.75450f, 0.32528f, 0.78530f, 0.29756f, 0.81753f, 0.26913f, 0.85358f,
        0.23747f, 0.88624f, 0.20183f, 0.91040f, 0.16323f, 0.92572f, 0.12237f, 0.92948f, 0.08040f, 0.91899f, 0.03948f, 0.90414f,
        0.00000f, 0.88250f, -0.03751f, 0.85918f, -0.07321f, 0.83680f, -0.10866f, 0.82538f, -0.14456f, 0.81985f, -0.18289f, 0.82497f,
        -0.22388f, 0.83553f, -0.26763f, 0.84881f, -0.31124f, 0.85512f, -0.35494f, 0.85690f, -0.39726f, 0.85193f, -0.43520f, 0.83601f,
        -0.46750f, 0.80973f, -0.49163f, 0.77170f, -0.51192f, 0.73109f, -0.52962f, 0.69022f, -0.54637f, 0.65114f, -0.56581f, 0.61747f,
        -0.59043f, 0.59043f, -0.62116f, 0.56918f, -0.65688f, 0.55119f, -0.69815f, 0.53571f, -0.74133f, 0.51909f, -0.78225f, 0.49835f,
        -0.81623f, 0.47125f, -0.84044f, 0.43751f, -0.85193f, 0.39726f, -0.85459f, 0.35398f, -0.85042f, 0.30953f, -0.83927f, 0.26462f,
        -0.82828f, 0.22194f, -0.82253f, 0.18235f, -0.82478f, 0.14543f, -0.83281f, 0.10964f, -0.85175f, 0.07452f, -0.87417f, 0.03817f,
        -0.89750f, 0.00000f, -0.91912f, -0.04013f, -0.93393f, -0.08171f, -0.93692f, -0.12335f, -0.93064f, -0.16410f, -0.91040f, -0.20183f,
        -0.87899f, -0.23553f, -0.84881f, -0.26763f, -0.81518f, -0.29670f, -0.78530f, -0.32528f, -0.76130f, -0.35500f, -0.74287f, -0.38671f,
        -0.73612f, -0.42500f, -0.73375f, -0.46745f, -0.73109f, -0.51192f, -0.72790f, -0.55854f, -0.71625f, -0.60101f, -0.69857f, -0.64012f,
        -0.67175f, -0.67175f, -0.63337f, -0.69120f, -0.58976f, -0.70285f, -0.54484f, -0.71005f, -0.49901f, -0.71266f, -0.45805f, -0.71899f,
        -0.41875f, -0.72530f, -0.38671f, -0.74287f, -0.35711f, -0.76583f, -0.32911f, -0.79454f, -0.30098f, -0.82693f, -0.27289f, -0.86550f,
        -0.24005f, -0.89590f, -0.20345f, -0.91772f, -0.16410f, -0.93064f, -0.12237f, -0.92948f, -0.08040f, -0.91899f, -0.03937f, -0.90164f,
        -0.00000f, -0.87750f, 0.03740f, -0.85668f, 0.07321f, -0.83680f, 0.10866f, -0.82538f, 0.14543f, -0.82478f, 0.18397f, -0.82985f,
        0.22582f, -0.84277f, 0.26913f, -0.85358f, 0.31295f, -0.85982f, 0.35685f, -0.86152f, 0.39726f, -0.85193f, 0.43404f, -0.83379f,
        0.46500f, -0.80540f, 0.48760f, -0.76538f, 0.50618f, -0.72290f, 0.52353f, -0.68228f, 0.54155f, -0.64539f, 0.56074f, -0.61194f,
        0.58690f, -0.58690f, 0.62116f, -0.56918f, 0.65688f, -0.55119f, 0.69815f, -0.53571f, 0.74133f, -0.51909f, 0.78014f, -0.49700f,
        0.80973f, -0.46750f, 0.83379f, -0.43404f, 0.84287f, -0.39303f, 0.84535f, -0.35016f, 0.84102f, -0.30611f, 0.82973f, -0.26161f,
        0.81862f, -0.21935f, 0.81277f, -0.18019f, 0.81493f, -0.14369f, 0.82538f, -0.10866f, 0.84178f, -0.07365f, 0.86667f, -0.03784f
    };
    static final int COUNT = OUTLINE.length / 2;
    static final float HALF_DEPTH = .115f;
    private static final float CAMERA = 4.5f;

    private float cy, sy, cx, sx;

    void rotate(float yaw, float pitch) {
        double y = Math.toRadians(yaw), x = Math.toRadians(pitch);
        cy = (float) Math.cos(y);
        sy = (float) Math.sin(y);
        cx = (float) Math.cos(x);
        sx = (float) Math.sin(x);
    }

    // x/y/z are model coordinates, with the camera looking towards positive z.
    // The projected z is retained for painter ordering of the side faces.
    void project(float x, float y, float z, float[] out, int i) {
        float tx = cy * x + sy * z;
        float tz = -sy * x + cy * z;
        float ty = cx * y - sx * tz;
        tz = sx * y + cx * tz;
        float perspective = CAMERA / (CAMERA - tz);
        out[i] = tx * perspective;
        out[i + 1] = ty * perspective;
        out[i + 2] = tz;
    }

    float frontFacing() { return cy * cx; }

    static float wrap(float angle) {
        return angle % 360f;
    }

    /** Eased half-turn, short hold at the reverse face, eased return. */
    static float showcaseProgress(float t) {
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        if (t >= .42f && t <= .58f) return .5f;
        boolean second = t > .58f;
        float leg = second ? (t - .58f) / .42f : t / .42f;
        return (second ? .5f : 0f) + .25f * (1f - (float) Math.cos(Math.PI * leg));
    }

    static final int TURN = 0, BACKTRACK = 1, ROCK = 2, SWEEP = 3, DOUBLE_TURN = 4;
    static final int FLIP = 5, FEINT = 6, PENDULUM = 7, WALTZ = 8, TUMBLE = 9;
    static final int CLASSIC_SHOWCASE_COUNT = 5, SHOWCASE_COUNT = 10;

    /** Distinct motions return to the same front-facing orientation with eased ends. */
    static float showcaseYaw(int style, float t, float direction) {
        float progress = showcaseProgress(t);
        if (style == ROCK) return direction * 54f * rocking(t);
        if (style == BACKTRACK) return direction * 360f * (progress > .5f ? 1f - progress : progress);
        if (style == DOUBLE_TURN) return direction * 720f * smooth(t);
        if (style == FLIP) return direction * 45f * rocking(t);
        if (style == FEINT) return direction * (t < .38f
                ? 105f * (float) Math.pow(Math.sin(Math.PI * t / .38f), 2)
                : -360f * smooth((t - .38f) / .62f));
        if (style == PENDULUM) return direction * 89f * oscillation(t, 2);
        if (style == WALTZ || style == TUMBLE) return direction * 360f * smooth(t);
        return direction * 360f * progress;
    }

    static float showcasePitch(int style, float t, float tilt) {
        if (t <= 0f || t >= 1f) return 0f;
        if (style == ROCK) return tilt * (float) Math.pow(Math.sin(Math.PI * t), 2);
        if (style == SWEEP) return tilt * 2.2f * rocking(t);
        if (style == DOUBLE_TURN) return tilt * (float) Math.sin(2 * Math.PI * smooth(t));
        if (style == FLIP) return Math.copySign(360f, tilt) * showcaseProgress(t);
        if (style == FEINT) return tilt * 1.4f * (float) Math.pow(Math.sin(Math.PI * t), 2);
        if (style == PENDULUM) return tilt * 2.0f * rocking(t);
        if (style == WALTZ) return tilt * 2.2f * oscillation(t, 2);
        if (style == TUMBLE) return Math.copySign(360f, tilt) * smooth(t);
        return tilt * (float) Math.sin(Math.PI * showcaseProgress(t));
    }

    // Claude is a character rather than a coin: no stop on the back, double
    // spins or sudden reversals. The whole turn takes nearly five seconds.
    static final long CLAUDE_SHOWCASE_MS = 4800;
    static float claudeShowcaseYaw(int style, float t, float direction) {
        if (style == ROCK) return direction * 34f * rocking(t);
        if (style == BACKTRACK) return direction * 105f * (float) Math.pow(Math.sin(Math.PI * t), 2);
        return direction * 360f * smooth(t);
    }

    static float claudeShowcasePitch(float t, float tilt) {
        if (t <= 0f || t >= 1f) return 0f;
        return tilt * .55f * (float) Math.pow(Math.sin(Math.PI * t), 2);
    }

    static float claudeFlingDelta(float delta) {
        return Math.max(-54f, Math.min(54f, delta * .55f));
    }

    private static float oscillation(float t, int cycles) {
        if (t <= 0f || t >= 1f) return 0f;
        double envelope = Math.sin(Math.PI * t);
        return (float) (Math.sin(2 * Math.PI * cycles * t) * envelope * envelope);
    }

    private static float smooth(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return .5f - .5f * (float) Math.cos(Math.PI * t);
    }

    private static float rocking(float t) {
        return oscillation(t, 1);
    }

    // A fixed soft key above and to the left of the viewer, independent of the model.
    // Transform unit normals (not perspective positions) before evaluating diffuse light.
    float normalLight(float x, float y, float z) {
        float tx = cy * x + sy * z;
        float tz = -sy * x + cy * z;
        float ty = cx * y - sx * tz;
        tz = sx * y + cx * tz;
        float diffuse = Math.max(0f, -.40f * tx - .52f * ty + .755f * tz);
        float fill = Math.max(0f, .82f * tx + .30f * ty + .486f * tz);
        return .28f + .61f * diffuse + .11f * fill;
    }

    /** Blinn half-vector for the fixed key and camera, with material-dependent falloff. */
    float normalSpecular(float x, float y, float z, float exponent) {
        float tx = cy * x + sy * z;
        float tz = -sy * x + cy * z;
        float ty = cx * y - sx * tz;
        tz = sx * y + cx * tz;
        return (float) Math.pow(Math.max(0f, -.214f * tx - .278f * ty + .936f * tz), exponent);
    }

    /** Moving reflection of a broad upper-left softbox on the clear coat.
     * Mirror the rear's texture axes; do not make a screen-fixed shine. */
    float reflectionPosition(float direction, float phase) {
        float normalX = sy * direction;
        return .43f - normalX * .70f * direction
                + .19f * (float) Math.sin(phase * 2f * Math.PI);
    }

    float reflectionTilt(float direction) {
        return -31f + 24f * sx * direction + 11f * sy * direction;
    }

    float reflectionIntensity(float direction) {
        float facing = Math.max(0f, frontFacing() * direction);
        float specular = normalSpecular(0f, 0f, direction, 7f);
        return facing * (.48f + .52f * specular);
    }

    /** Light an extruded edge/bevel using its true model-space normal. */
    float edgeLight(float dx, float dy, float radialChange, float zChange, float x, float y) {
        float nx = dy * -zChange, ny = dx * zChange;
        float nz = radialChange * (dy * x - dx * y);
        float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        return length > 0f ? normalLight(nx / length, ny / length, nz / length) : .5f;
    }

    /** Rotate back through the shorter arc, not a nearly complete revolution. */
    static float nearestRest(float angle) {
        angle = wrap(angle);
        return angle > 180f ? 360f : angle < -180f ? -360f : 0f;
    }

    /** Small CPU star field; a bounded pool, independent of the model's automatic turns. */
    static final class StarField {
        static final int OUTWARD = 0, CLOCKWISE = 1, COUNTERCLOCKWISE = 2, SWAY = 3;
        static final float INTRO_MS = 1800f;
        final Star[] stars;
        final int steadyCount;
        private final java.util.Random random = new java.util.Random();
        private final float[] projected = new float[3];
        float elapsed;

        static final class Star {
            final int index;
            float age, lifetime, startAngle, originRadius, travel, twist, phase, size, alpha;
            int flow;
            boolean born, finished;

            Star(int index) { this.index = index; }

            float angle() {
                float angle = startAngle;
                switch (flow) {
                    case CLOCKWISE -> angle += twist * age;
                    case COUNTERCLOCKWISE -> angle -= twist * age;
                    case SWAY -> angle += twist * (float) Math.sin(age * Math.PI * 2);
                    default -> angle += twist * .12f * age;
                }
                return angle;
            }

            float radius() { return originRadius + travel * age; }
            float opacity() {
                if (!born || finished || age < 0f || age >= 1f) return 0f;
                float fade = Math.min(1f, age / .10f) * Math.min(1f, (1f - age) / .35f);
                return alpha * fade * (.80f + .20f * (float) Math.sin(age * 11f + phase));
            }
        }

        StarField(int steadyCount, int burstCount) {
            this.steadyCount = steadyCount;
            stars = new Star[steadyCount + burstCount];
            for (int i = 0; i < stars.length; i++) stars[i] = new Star(i);
            reset(0);
        }

        void reset(long seed) {
            random.setSeed(seed);
            elapsed = 0f;
            for (Star star : stars) {
                star.finished = false;
                star.born = false;
                // Seed the ordinary field at varied ages and launch most of
                // the burst on frame zero; the rest follow a fraction later.
                star.age = star.index < steadyCount ? .12f + .66f * random.nextFloat()
                        : star.index % 4 == 0 ? -.07f * random.nextFloat() : .10f + .21f * random.nextFloat();
                star.lifetime = star.index < steadyCount ? 3100f + 1500f * random.nextFloat()
                        : 2100f + 650f * random.nextFloat();
            }
        }

        private void birth(Star star, SupporterSealGeometry geometry, float[] outline) {
            int point = 2 * random.nextInt(outline.length / 2);
            geometry.project(outline[point] * .98f, outline[point + 1] * .98f,
                    geometry.frontFacing() > 0 ? HALF_DEPTH : -HALF_DEPTH, projected, 0);
            float x = projected[0], y = projected[1];
            // Near edge-on poses may project a contour point onto the axis.
            // Keep the new particle's direction varied, not fixed at x=0.
            star.startAngle = Math.abs(x) + Math.abs(y) < .05f
                    ? random.nextFloat() * (float) (Math.PI * 2) : (float) Math.atan2(y, x);
            star.originRadius = .020f + .37f * (float) Math.hypot(x, y);
            star.travel = .10f + .23f * random.nextFloat();
            star.flow = (star.index + random.nextInt(4)) % 4;
            star.twist = .38f + .95f * random.nextFloat();
            star.phase = random.nextFloat() * 6.283185f;
            star.size = 1.10f + 1.75f * random.nextFloat();
            star.alpha = .50f + .38f * random.nextFloat();
            star.born = true;
        }

        void advance(float dt, float speed, SupporterSealGeometry geometry, float[] outline) {
            elapsed += dt;
            float intro = Math.max(0f, 1f - elapsed / INTRO_MS);
            // Fast opening, then a soft deceleration. Dragging scales both
            // the burst and ordinary motion, without rotating live particles.
            float step = dt * speed * (1f + 3f * intro * intro);
            for (Star star : stars) {
                if (star.finished) continue;
                star.age += step / star.lifetime;
                if (star.age >= 1f) {
                    if (star.index >= steadyCount) {
                        star.finished = true; // one-shot extra density
                        continue;
                    }
                    star.age %= 1f;
                    star.born = false;
                    star.lifetime = 3100f + 1500f * random.nextFloat();
                }
                if (!star.born && star.age >= 0f) birth(star, geometry, outline);
            }
        }
    }

}
