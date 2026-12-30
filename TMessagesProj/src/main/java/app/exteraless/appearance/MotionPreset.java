package app.exteraless.appearance;

/** Short, bounded motion tokens. No changes to gesture progress or input timing. */
public enum MotionPreset {
    SPRING(1f, 1f, 1f),
    SMOOTH(1.15f, .8f, 0f),
    FAST(.65f, .75f, .35f),
    MINIMAL(.45f, .25f, 0f);

    private final float speed;
    private final float depth;
    private final float bounce;

    MotionPreset(float speed, float depth, float bounce) {
        this.speed = speed;
        this.depth = depth;
        this.bounce = bounce;
    }

    public static MotionPreset fromId(int id) {
        return id >= 0 && id < values().length ? values()[id] : SPRING;
    }

    public int duration(int original) {
        return Math.max(0, Math.round(original * speed));
    }

    public float pressDepth(float original) {
        return original * depth;
    }

    public float tension(float original) {
        return original * bounce;
    }
}
