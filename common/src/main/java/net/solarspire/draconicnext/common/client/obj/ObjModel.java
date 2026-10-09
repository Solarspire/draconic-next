package net.solarspire.draconicnext.common.client.obj;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.*;

/**
 * Wavefront OBJ mesh as quads. Triangles become quads with a repeated vertex so every render type can use the quad
 * vertex mode. The mesh assets use two V conventions (block and effect meshes point V up; tool, bow, armor and arrow
 * meshes point it down), so callers choose whether V is flipped. Missing normals are computed per face. Groups
 * ({@code o}/{@code g}) are kept so models can render parts.
 */
public final class ObjModel {
    public record Vertex(float x, float y, float z, float u, float v, float nx, float ny, float nz) {}
    public record Quad(Vertex a, Vertex b, Vertex c, Vertex d) {}
    public static final ObjModel EMPTY = new ObjModel(new LinkedHashMap<>());
    private final Map<String, List<Quad>> groups;
    private final List<Quad> all;
    private ObjModel(Map<String, List<Quad>> groups) {
        this.groups = Collections.unmodifiableMap(groups);
        List<Quad> quads = new ArrayList<>();
        groups.values().forEach(quads::addAll);
        all = List.copyOf(quads);
    }
    public List<Quad> quads() { return all; }
    public List<Quad> quads(String group) { return groups.getOrDefault(group, List.of()); }
    public Set<String> groups() { return groups.keySet(); }
    public boolean isEmpty() { return all.isEmpty(); }
    /** Axis-aligned bounds {minX, minY, minZ, maxX, maxY, maxZ}; zero for an empty model. */
    public float[] bounds() {
        if (all.isEmpty()) return new float[6];
        float[] b = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (Quad quad : all) for (Vertex v : new Vertex[]{quad.a, quad.b, quad.c, quad.d}) {
            b[0] = Math.min(b[0], v.x); b[1] = Math.min(b[1], v.y); b[2] = Math.min(b[2], v.z);
            b[3] = Math.max(b[3], v.x); b[4] = Math.max(b[4], v.y); b[5] = Math.max(b[5], v.z);
        }
        return b;
    }

    public static ObjModel parse(BufferedReader reader) throws IOException { return parse(reader, true); }
    public static ObjModel parse(BufferedReader reader, boolean flipV) throws IOException {
        List<float[]> positions = new ArrayList<>(), uvs = new ArrayList<>(), normals = new ArrayList<>();
        Map<String, List<Quad>> groups = new LinkedHashMap<>();
        List<Quad> current = groups.computeIfAbsent("default", key -> new ArrayList<>());
        String line;
        while ((line = reader.readLine()) != null) {
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] parts = line.split("\\s+");
            switch (parts[0]) {
                case "v" -> positions.add(floats(parts, 3));
                case "vt" -> { float[] uv = floats(parts, 2); uvs.add(new float[]{uv[0], flipV ? 1 - uv[1] : uv[1]}); }
                case "vn" -> normals.add(floats(parts, 3));
                case "o", "g" -> current = groups.computeIfAbsent(parts.length > 1 ? parts[1] : "default", key -> new ArrayList<>());
                case "f" -> {
                    int count = parts.length - 1;
                    if (count < 3) continue;
                    int[][] corners = new int[count][];
                    for (int i = 0; i < count; i++) corners[i] = corner(parts[i + 1], positions.size(), uvs.size(), normals.size());
                    // Fan triangulation; each triangle or quad becomes one quad.
                    if (count == 4) current.add(quad(corners[0], corners[1], corners[2], corners[3], positions, uvs, normals));
                    else for (int i = 1; i + 1 < count; i++) current.add(quad(corners[0], corners[i], corners[i + 1], corners[i + 1], positions, uvs, normals));
                }
                default -> { /* mtllib, usemtl, s: materials are chosen by the renderer. */ }
            }
        }
        groups.values().removeIf(List::isEmpty);
        return new ObjModel(groups);
    }
    private static float[] floats(String[] parts, int count) {
        float[] values = new float[count];
        for (int i = 0; i < count && i + 1 < parts.length; i++) values[i] = Float.parseFloat(parts[i + 1]);
        return values;
    }
    private static int index(String value, int size) {
        if (value.isEmpty()) return -1;
        int index = Integer.parseInt(value);
        return index < 0 ? size + index : index - 1;
    }
    private static int[] corner(String token, int positions, int uvs, int normals) {
        String[] fields = token.split("/", -1);
        return new int[]{index(fields[0], positions), fields.length > 1 ? index(fields[1], uvs) : -1, fields.length > 2 ? index(fields[2], normals) : -1};
    }
    private static Quad quad(int[] a, int[] b, int[] c, int[] d, List<float[]> positions, List<float[]> uvs, List<float[]> normals) {
        float[] pa = positions.get(a[0]), pb = positions.get(b[0]), pc = positions.get(c[0]);
        float ex = pb[0] - pa[0], ey = pb[1] - pa[1], ez = pb[2] - pa[2], fx = pc[0] - pa[0], fy = pc[1] - pa[1], fz = pc[2] - pa[2];
        float nx = ey * fz - ez * fy, ny = ez * fx - ex * fz, nz = ex * fy - ey * fx;
        float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        float[] face = length == 0 ? new float[]{0, 1, 0} : new float[]{nx / length, ny / length, nz / length};
        return new Quad(vertex(a, positions, uvs, normals, face), vertex(b, positions, uvs, normals, face),
                vertex(c, positions, uvs, normals, face), vertex(d, positions, uvs, normals, face));
    }
    private static Vertex vertex(int[] corner, List<float[]> positions, List<float[]> uvs, List<float[]> normals, float[] face) {
        float[] p = positions.get(corner[0]);
        float[] uv = corner[1] >= 0 ? uvs.get(corner[1]) : new float[]{0, 0};
        float[] n = corner[2] >= 0 ? normals.get(corner[2]) : face;
        return new Vertex(p[0], p[1], p[2], uv[0], uv[1], n[0], n[1], n[2]);
    }
}
