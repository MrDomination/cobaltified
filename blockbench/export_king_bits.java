// Dev tool, not part of the mod. Re-run after changing the King model (needs the client runtime classpath):
// java -Dmerge=9999 -Dgap=0.8 -cp <classpath> Bits <cobalt_king.png> <cobalt_sword.png> - x <king_bits.txt> <preview.png>
import com.mrdomination80.cobaltified.client.model.CobaltKingModel;
import com.mrdomination80.cobaltified.client.render.CobaltKingRenderState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.lang.Math;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;

/** Splits the King's real model into coloured bits. args: kingTexture swordTexture cobaltBlockDir vanillaBlockDir outTxt outPng */
public class Bits {
    interface Col { int at(Vector3f local, int axis, boolean pos); }              // local 0..1 inside the box; 0 = see-through
    static class Box { Matrix4f toWorld, inv; float[] n = new float[3]; Vector3f size = new Vector3f(); Quaternionf rot; Vector3f center; Col col; int[] grid; boolean sword; }
    static final Matrix4f F = new Matrix4f().translate(0, 24, 0).scale(1, -1, -1);  // model px (y down, front -z) -> King space (y up, front +z)

    /** m maps the unit cube to King-space pixels */
    static Box box(Matrix4f m, Col c, int[] grid) {
        Box b = new Box(); b.toWorld = m; b.inv = new Matrix4f(m).invert(); b.col = c; b.grid = grid;
        b.size = m.getScale(new Vector3f()); b.rot = m.getUnnormalizedRotation(new Quaternionf()).normalize(); b.center = m.transformPosition(new Vector3f(.5f, .5f, .5f)); return b;
    }
    public static void main(String[] a) throws Exception {
        BufferedImage tex = ImageIO.read(new File(a[0])), sw = ImageIO.read(new File(a[1]));
        CobaltKingModel model = new CobaltKingModel(CobaltKingModel.createBodyLayer().bakeRoot());
        CobaltKingRenderState s = new CobaltKingRenderState();
        model.setupAnim(s);
        List<Box> boxes = new ArrayList<>();
        PoseStack ps = new PoseStack();
        model.root().visit(ps, (pose, path, idx, cube) -> {
            float[] lo = {1e9f, 1e9f, 1e9f}, hi = {-1e9f, -1e9f, -1e9f};
            for (var p : cube.polygons) for (var v : p.vertices()) { float[] c = {v.x(), v.y(), v.z()}; for (int i = 0; i < 3; i++) { lo[i] = Math.min(lo[i], c[i]); hi[i] = Math.max(hi[i], c[i]); } }
            Matrix4f m = new Matrix4f(F).scale(16).mul(pose.pose()).scale(1 / 16f).translate(lo[0], lo[1], lo[2]).scale(hi[0] - lo[0], hi[1] - lo[1], hi[2] - lo[2]);
            // pose() works in blocks: cubes are px/16
            Col col = (l, axis, pos) -> {
                for (var p : cube.polygons) {
                    Vector3f n = new Vector3f(p.normal()); float d = n.get(axis);
                    if (Math.abs(d) < .9f || d > 0 != pos) continue;
                    var v = p.vertices();
                    // affine uv from three corners
                    Vector3f o = norm(v[0], lo, hi), u = norm(v[1], lo, hi).sub(o), w = norm(v[3], lo, hi).sub(o), q = new Vector3f(l).sub(o);
                    float tu = q.dot(u) / u.lengthSquared(), tw = q.dot(w) / w.lengthSquared();
                    float U = v[0].u() + (v[1].u() - v[0].u()) * tu + (v[3].u() - v[0].u()) * tw, V = v[0].v() + (v[1].v() - v[0].v()) * tu + (v[3].v() - v[0].v()) * tw;
                    int x = Math.clamp((int) Math.floor(U * tex.getWidth()), 0, tex.getWidth() - 1), y = Math.clamp((int) Math.floor(V * tex.getHeight()), 0, tex.getHeight() - 1);
                    int c = tex.getRGB(x, y); return (c >>> 24) < 128 ? 0 : c | 0xFF000000;
                }
                return 0;
            };
            boxes.add(box(m, col, new int[]{Math.round(cube.maxX - cube.minX), Math.round(cube.maxY - cube.minY), Math.round(cube.maxZ - cube.minZ)}));
        });
        // the cobalt sword in his right hand (ItemInHandLayer + handheld third-person transform)
        PoseStack hp = new PoseStack(); model.translateToHand(s, HumanoidArm.RIGHT, hp);
        hp.rotateDegrees(Axis.XP, -90); hp.rotateDegrees(Axis.YP, 180); hp.translate(1 / 16f, 2 / 16f, -10 / 16f);
        Matrix4f hm = new Matrix4f(F).scale(16).mul(hp.last().pose()).translate(0, 4 / 16f, .5f / 16f).rotateXYZ(0, (float) Math.toRadians(-90), (float) Math.toRadians(55)).scale(.85f).translate(-.5f, -.5f, -.5f);
        int W = sw.getWidth(); boolean[][] used = new boolean[W][W];
        for (int y = 0; y < W; y++) for (int x = 0; x < W; x++) { int c = sw.getRGB(x, y); if ((c >>> 24) < 128) continue;
            Box b = box(new Matrix4f(hm).translate(x / (float) W, (W - 1 - y) / (float) W, 7.5f / 16).scale(1f / W, 1f / W, 1 / 16f), (l, ax, p) -> c | 0xFF000000, new int[]{1, 1, 1}); b.sword = true; boxes.add(b); }

        List<float[]> all = new ArrayList<>();
        for (Box b : boxes) eachCell(b, boxes, (x, y, z, c) -> all.add(new float[]{c >> 16 & 255, c >> 8 & 255, c & 255}));
        List<float[]> cols = new ArrayList<>(); cols.add(all.get(0));          // farthest-point start, then k-means
        while (cols.size() < 24) { float[] far = null; float fd = -1; for (float[] c : all) { float d = 1e9f; for (float[] q : cols) d = Math.min(d, dist(c, q)); if (d > fd) { fd = d; far = c; } } cols.add(far.clone()); }
        for (int it = 0; it < 30; it++) { double[][] t = new double[24][4]; for (float[] c : all) { int k = nearest(rgb(c), cols); for (int q = 0; q < 3; q++) t[k][q] += c[q]; t[k][3]++; } for (int k = 0; k < 24; k++) if (t[k][3] > 0) cols.set(k, new float[]{(float) (t[k][0] / t[k][3]), (float) (t[k][1] / t[k][3]), (float) (t[k][2] / t[k][3])}); }
        // visible 1px cells -> merged into bits of up to 2x2x2 px where the colour is the same
        List<Box> bits = new ArrayList<>(); List<Integer> pal = new ArrayList<>(); int cells = 0;
        for (Box b : boxes) {
            int nx = b.grid[0], ny = b.grid[1], nz = b.grid[2]; int[][][] g = new int[nx][ny][nz]; int[] cc0 = {0};
            eachCell(b, boxes, (x, y, z, c) -> { g[x][y][z] = nearest(c, cols) + 1; cc0[0]++; }); cells += cc0[0];
            for (int[] st : new int[][]{{2, 2, 2}, {2, 2, 1}, {2, 1, 2}, {1, 2, 2}, {2, 1, 1}, {1, 2, 1}, {1, 1, 2}, {1, 1, 1}})
                for (int x = 0; x < nx; x += st[0]) for (int y = 0; y < ny; y += st[1]) for (int z = 0; z < nz; z += st[2]) {
                    int x1 = Math.min(nx, x + st[0]), y1 = Math.min(ny, y + st[1]), z1 = Math.min(nz, z + st[2]), c = 0; boolean same = true;
                    for (int i = x; i < x1; i++) for (int j = y; j < y1; j++) for (int k = z; k < z1; k++) { int v = g[i][j][k]; if (v == 0) continue; if (c == 0) c = v; else if (c != v && dist(cols.get(c - 1), cols.get(v - 1)) > MERGE) same = false; }
                    if (c == 0 || !same) continue;
                    for (int i = x; i < x1; i++) for (int j = y; j < y1; j++) for (int k = z; k < z1; k++) g[i][j][k] = 0;
                    int cc = c; int rgb = rgb(cols.get(c - 1));
                    Box n = box(new Matrix4f(b.toWorld).scale(1f / nx, 1f / ny, 1f / nz).translate(x, y, z).scale(x1 - x, y1 - y, z1 - z), (l, ax, p) -> rgb, null);
                    int[] ritual = {0xFFF6D03D, 0xFF62EDE4, 0xFF423D3F, 0xFF2ACB58, 0xFFDCDCDC}; int rc = ritual[RND.nextInt(5)];
                    n = box(new Matrix4f().translate(n.center).rotate(n.rot).scale(new Vector3f(n.size).mul(GAP)).translate(-.5f, -.5f, -.5f), (l, ax, p) -> rc, null); // exactly what the game will draw
                    bits.add(n); pal.add(cc - 1);
                }
        }
        TreeMap<Integer, Integer> use = new TreeMap<>(); for (int p : pal) use.merge(p, 1, Integer::sum);
        System.out.println("boxes " + boxes.size() + " cells " + cells + " bits " + bits.size());
        try (PrintWriter w = new PrintWriter(a[4])) {
            w.println("# generated from the King's real model by blockbench/export_king_bits.java");
            w.println("# per bit: (unused), centre xyz and size xyz in model pixels (y up, z = the way he faces), rotation xyzw");
            for (int i = 0; i < bits.size(); i++) { Box b = bits.get(i); w.printf(Locale.ROOT, "%d %.3f %.3f %.3f %.3f %.3f %.3f %.4f %.4f %.4f %.4f%n", 0, b.center.x, b.center.y, b.center.z, b.size.x, b.size.y, b.size.z, b.rot.x, b.rot.y, b.rot.z, b.rot.w); }
        }
        int vw = 260, vh = 420; float[] yaws = {0, 35, 180, 215}; BufferedImage out = new BufferedImage(vw * 4, vh * 2, 1);
        for (int r = 0; r < 2; r++) for (int v = 0; v < 4; v++) draw(r == 0 ? boxes : bits, yaws[v], out, v * vw, r * vh, vw, vh);
        ImageIO.write(out, "png", new File(a[5]));
    }
    interface Cell { void put(int x, int y, int z, int rgb); }
    /** Every 1px cell of a box that can be seen from outside, with the colour it shows. */
    static void eachCell(Box b, List<Box> boxes, Cell out0) {
        int nx = b.grid[0], ny = b.grid[1], nz = b.grid[2];
        boolean backFirst = nz == 1 && !b.sword && b.center.z < 0; // the cape shows its outside
        int[][] order = backFirst ? new int[][]{{2, 1}, {2, 0}, {0, 0}, {0, 1}, {1, 0}, {1, 1}} : new int[][]{{2, 0}, {0, 0}, {0, 1}, {2, 1}, {1, 0}, {1, 1}};
        for (int x = 0; x < nx; x++) for (int y = 0; y < ny; y++) for (int z = 0; z < nz; z++) {
            int[] ci = {x, y, z};
            for (int[] o : order) {
                if (ci[o[0]] != (o[1] == 1 ? b.grid[o[0]] - 1 : 0)) continue;
                Vector3f l = new Vector3f((x + .5f) / nx, (y + .5f) / ny, (z + .5f) / nz); l.setComponent(o[0], o[1]);
                int c = b.col.at(l, o[0], o[1] == 1); if (c == 0) continue;
                Vector3f out = new Vector3f(l); out.setComponent(o[0], o[1] == 1 ? 1 + .04f / b.size.get(o[0]) : -.04f / b.size.get(o[0]));
                Vector3f wp = b.toWorld.transformPosition(out); boolean hidden = false;
                for (Box q : boxes) { if (q == b) continue; Vector3f t = q.inv.transformPosition(new Vector3f(wp)); if (t.x > 0 && t.x < 1 && t.y > 0 && t.y < 1 && t.z > 0 && t.z < 1) { hidden = true; break; } }
                if (hidden) continue;
                out0.put(x, y, z, c); break;
            }
        }
    }
    static final java.util.Random RND = new java.util.Random(1); static final float GAP = Float.parseFloat(System.getProperty("gap", "0.8"));
    static final float MERGE = Float.parseFloat(System.getProperty("merge", "0"));
    static Vector3f norm(ModelPart.Vertex v, float[] lo, float[] hi) { return new Vector3f((v.x() - lo[0]) / (hi[0] - lo[0]), (v.y() - lo[1]) / (hi[1] - lo[1]), (v.z() - lo[2]) / (hi[2] - lo[2])); }
    static int rgb(float[] c) { return 0xFF000000 | (int) c[0] << 16 | (int) c[1] << 8 | (int) c[2]; }
    static float dist(float[] a, float[] b) { float r = a[0] - b[0], g = a[1] - b[1], l = a[2] - b[2]; return (float) Math.sqrt(2 * r * r + 4 * g * g + 3 * l * l); }
    static int nearest(int c, List<float[]> cols) { float[] f = {c >> 16 & 255, c >> 8 & 255, c & 255}; int b = 0; float bd = 1e9f; for (int i = 0; i < cols.size(); i++) { float d = dist(f, cols.get(i)); if (d < bd) { bd = d; b = i; } } return b; }
    static void draw(List<Box> l, float yaw, BufferedImage im, int ox, int oy, int w, int h) {
        Matrix4f view = new Matrix4f().rotateX(.15f).rotateY((float) Math.toRadians(yaw)); Matrix4f iv = new Matrix4f(view).invert();
        float sc = 10f; Vector3f dir = iv.transformDirection(new Vector3f(0, 0, -1));
        for (int py = 0; py < h; py++) for (int px = 0; px < w; px++) {
            Vector3f o = iv.transformPosition(new Vector3f((px - w / 2f) / sc, (h / 2f - py) / sc, 60)).add(0, 19, 0);
            float bt = 1e9f; int col = 0xFF303030;
            for (Box b : l) {
                Vector3f lo = b.inv.transformPosition(new Vector3f(o)), ld = b.inv.transformDirection(new Vector3f(dir)); float t0 = -1e9f, t1 = 1e9f; int ax = 0;
                for (int i = 0; i < 3 && t0 <= t1; i++) { float d = ld.get(i), p = lo.get(i); if (Math.abs(d) < 1e-7) { if (p < 0 || p > 1) t0 = 1e9f; continue; } float u = -p / d, v = (1 - p) / d; if (u > v) { float q = u; u = v; v = q; } if (u > t0) { t0 = u; ax = i; } t1 = Math.min(t1, v); }
                if (t0 > t1 || t0 >= bt) continue;
                Vector3f hit = new Vector3f(ld).mul(t0).add(lo); boolean pos = ld.get(ax) < 0; int c = b.col.at(hit, ax, pos); if (c == 0) continue;
                Vector3f n = new Vector3f(); n.setComponent(ax, pos ? 1 : -1); b.rot.transform(n); float sh = .72f + .28f * Math.max(0, n.dot(new Vector3f(.3f, .8f, .5f).normalize().rotateY((float) -Math.toRadians(yaw))));
                bt = t0; col = 0xFF000000 | (int) ((c >> 16 & 255) * sh) << 16 | (int) ((c >> 8 & 255) * sh) << 8 | (int) ((c & 255) * sh);
            }
            im.setRGB(ox + px, oy + py, col);
        }
    }
}
