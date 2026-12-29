package app.exteraless.badges;

/** Rounded edge of the thin, lacquered guitars. The face is still the exact
 * approved outline; the side offsets along the local outward normal instead
 * of stretching the entire outline away from the screen centre. */
final class GuitarEdgeGeometry {
    static final float[] Z = {.064f, .054f, -.054f, -.064f};
    private static final float[] OFFSET = {0f, .005f, .005f, 0f};
    private static final float[] NORMAL_Z = {.78f, .18f, -.18f, -.78f};
    private final float[] outline;
    private final float[] normals;
    private final int count;

    GuitarEdgeGeometry(float[] outline) {
        this.outline = outline;
        count = outline.length / 2;
        normals = new float[outline.length];
        // Symmetric tangent on a smoothed, uniformly sampled closed contour.
        // Averaging unit tangents removes lighting steps without blunting the
        // physical tuner, horn and cutaway shapes.
        float[] local = new float[outline.length];
        for (int i = 0; i < count; i++) {
            int before = ((i + count - 1) % count) * 2;
            int after = ((i + 1) % count) * 2;
            unitNormal(outline[after] - outline[before], outline[after + 1] - outline[before + 1], local, i * 2);
        }
        for (int i = 0; i < count; i++) {
            int p = i * 2, before = ((i + count - 1) % count) * 2, after = ((i + 1) % count) * 2;
            float nx = local[p] * .6f + (local[before] + local[after]) * .2f;
            float ny = local[p + 1] * .6f + (local[before + 1] + local[after + 1]) * .2f;
            float length = (float) Math.hypot(nx, ny);
            normals[p] = length > 1e-5f ? nx / length : local[p];
            normals[p + 1] = length > 1e-5f ? ny / length : local[p + 1];
        }
    }

    private static void unitNormal(float dx, float dy, float[] target, int p) {
        float length = (float) Math.hypot(dx, dy);
        target[p] = length > 1e-5f ? dy / length : 0f;
        target[p + 1] = length > 1e-5f ? -dx / length : -1f;
    }

    float x(int ring, int i) { return outline[i * 2] + OFFSET[ring] * normals[i * 2]; }
    float y(int ring, int i) { return outline[i * 2 + 1] + OFFSET[ring] * normals[i * 2 + 1]; }

    /** Per-vertex lighting shared by both adjoining quads and bevel rings. */
    float light(SupporterSealGeometry geometry, int ring, int i) {
        float z = NORMAL_Z[ring];
        float radial = (float) Math.sqrt(1f - z * z);
        float nx = normals[i * 2] * radial, ny = normals[i * 2 + 1] * radial;
        return Math.min(1f, geometry.normalLight(nx, ny, z)
                + .06f * geometry.normalSpecular(nx, ny, z, 22f));
    }

    /** Two contiguous triangles use the same projected vertex indices as the
     * surrounding facets; no stroke on each individual quad (visible seams). */
    static void quad(short[] triangles, int offset, int ring, int i, int count) {
        int next = (i + 1) % count;
        short a = (short) (ring * count + i);
        short b = (short) ((ring + 1) * count + i);
        short c = (short) ((ring + 1) * count + next);
        short d = (short) (ring * count + next);
        triangles[offset] = a;
        triangles[offset + 1] = b;
        triangles[offset + 2] = c;
        triangles[offset + 3] = a;
        triangles[offset + 4] = c;
        triangles[offset + 5] = d;
    }
}
