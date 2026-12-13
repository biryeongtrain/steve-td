import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.util.Arrays;
import javax.imageio.ImageIO;

/**
 * Offline orthographic texture baker for the LOD generator. Input is a PNG atlas, then
 * textured quads in normalized joint space. All six views share the same bind pose.
 */
final class YsmFaceBaker {
    private static final int TILE = 64;
    private static final int PAD = 2;
    private static final int SIDE = TILE - 2 * PAD;
    private static final int GRID = 32;
    private static final BufferedImage atlas = new BufferedImage(TILE * GRID, TILE * GRID, BufferedImage.TYPE_INT_ARGB);
    private static final double[][] depths = new double[6][SIDE * SIDE];

    private record Point(double u, double v, double z) {
        Point project(int side) {
            return switch (side) {
                case 0 -> new Point(1 - u, 1 - v, -z); // north
                case 1 -> new Point(1 - z, 1 - v, u);  // east
                case 2 -> new Point(u, 1 - v, z);      // south
                case 3 -> new Point(z, 1 - v, -u);     // west
                case 4 -> new Point(u, z, v);           // up
                case 5 -> new Point(u, 1 - z, -v);      // down
                default -> throw new IllegalArgumentException();
            };
        }
    }

    private static int coord(double position, int size) {
        return Math.clamp((int) (position * size), 0, size - 1);
    }

    private static void draw(BufferedImage texture, int tile, Point origin, Point right, Point down,
                             double u1, double v1, double u2, double v2) {
        double dx = right.u - origin.u, dy = right.v - origin.v;
        double ex = down.u - origin.u, ey = down.v - origin.v;
        double det = dx * ey - dy * ex;
        if (det <= 1e-10) {
            return;
        }
        double[] depth = depths[tile % 6];
        int minX = coord(origin.u + Math.min(0, dx) + Math.min(0, ex), SIDE);
        int maxX = coord(origin.u + Math.max(0, dx) + Math.max(0, ex), SIDE);
        int minY = coord(origin.v + Math.min(0, dy) + Math.min(0, ey), SIDE);
        int maxY = coord(origin.v + Math.max(0, dy) + Math.max(0, ey), SIDE);
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                double px = (x + .5) / SIDE - origin.u, py = (y + .5) / SIDE - origin.v;
                double s = (px * ey - py * ex) / det, t = (py * dx - px * dy) / det;
                if (s < 0 || s > 1 || t < 0 || t > 1) {
                    continue;
                }
                double z = origin.z + s * (right.z - origin.z) + t * (down.z - origin.z);
                int i = y * SIDE + x;
                if (z < depth[i]) {
                    continue;
                }
                int color = texture.getRGB(coord(u1 + s * (u2 - u1), texture.getWidth()),
                        coord(v1 + t * (v2 - v1), texture.getHeight()));
                if ((color >>> 24) >= 32) {
                    depth[i] = z;
                    atlas.setRGB(tile % GRID * TILE + x + PAD, tile / GRID * TILE + y + PAD, color);
                }
            }
        }
    }

    public static void main(String[] args) throws Exception {
        var in = new DataInputStream(System.in);
        var texture = ImageIO.read(new ByteArrayInputStream(in.readNBytes(in.readInt())));
        int count = in.readInt();
        if (count * 6 > GRID * GRID) {
            throw new IllegalArgumentException("Too many joints for the atlas");
        }
        for (int group = 0; group < count; group++) {
            for (double[] buffer : depths) {
                Arrays.fill(buffer, Double.NEGATIVE_INFINITY);
            }
            int faces = in.readInt();
            for (int face = 0; face < faces; face++) {
                var a = new Point(in.readDouble(), in.readDouble(), in.readDouble());
                var b = new Point(in.readDouble(), in.readDouble(), in.readDouble());
                var c = new Point(in.readDouble(), in.readDouble(), in.readDouble());
                double u1 = in.readDouble(), v1 = in.readDouble(), u2 = in.readDouble(), v2 = in.readDouble();
                for (int side = 0; side < 6; side++) {
                    draw(texture, group * 6 + side, a.project(side), b.project(side), c.project(side), u1, v1, u2, v2);
                }
            }
        }
        ImageIO.write(atlas, "PNG", System.out);
    }
}
