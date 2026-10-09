package net.solarspire.draconicnext.common.client.machine;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.ui.Paint;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import java.util.Random;

/**
 * The classic fusion crafting look shared by the core screen and the recipe viewer: purple ingredient columns either
 * side of a cyan catalyst/result column, white sparks drawn from the ingredients to the centre, cyan sparks running
 * from the catalyst down into the result, and the blue charge bolts rising in the columns.
 * <p>
 * The sparks are stateless: every spark is derived from a seed, its spawn tick and the current (fractional) tick, so a
 * screen and any number of recipe entries animate smoothly without keeping particle lists.
 */
public final class FusionArt {
    private FusionArt() {}
    public static final int CYAN = 0xFF00FFFF, PURPLE = 0xFFAA00FF, SHADE = 0x40FFFFFF;
    /** Ingredient column frame size (1px edge included); items sit in the 98px inside. */
    public static final int COLUMN_W = 20, COLUMN_H = 100;
    private static final int INSIDE = COLUMN_H - 2, ROWS = 6, MAX_SIDE = 2, PITCH = 19;
    private static final Identifier SPARKS = DraconicNext.id("textures/particle/particles.png");
    private static final int GATHER_LIFE = 12, GATHER_SPEED = 5, FUSE_LIFE = 21, FUSE_SPEED = 3;
    private static final int BOLT = 0x59A6E6;

    // region layout

    /**
     * Left edges of the ingredient columns, left to right, in a panel {@code width} wide: one column each side at
     * {@code single} from the edge for up to twelve ingredients, otherwise two each side packed from
     * {@code outer}; beyond 24 ingredients the icons overlap.
     */
    public static int[] columns(int count, int width, int single, int outer) {
        int perSide = (count + 1) / 2;
        int each = Math.clamp((perSide + ROWS - 1) / ROWS, 1, MAX_SIDE);
        int[] xs = new int[each * 2];
        for (int k = 0; k < each; k++) {
            int left = each == 1 ? single : outer + k * PITCH;
            xs[k] = left;
            xs[each * 2 - 1 - k] = width - left - COLUMN_W;
        }
        return xs;
    }
    /**
     * Item top-left corners, one per ingredient, for columns whose frames start at {@code top}. Ingredients are dealt
     * across the columns in turn and spread evenly down each; crowded columns overlap their icons.
     */
    public static int[][] spots(int count, int[] columns, int top) {
        int n = columns.length;
        int[][] spots = new int[count][];
        for (int j = 0; j < count; j++) {
            int column = j % n, rows = (count - column + n - 1) / n;
            spots[j] = new int[]{columns[column] + 2, top + 1 + row(j / n, rows)};
        }
        return spots;
    }
    private static int row(int row, int rows) {
        if (rows * 16 <= INSIDE) return Math.round((INSIDE - rows * 16) / (rows + 1F) * (row + 1) + 16 * row);
        return Math.round(row * (INSIDE - 16) / (float) (rows - 1));
    }
    /** One ingredient column frame. */
    public static void column(GuiGraphicsExtractor g, int x, int y, int fill) { Paint.box(g, x, y, COLUMN_W, COLUMN_H, fill, PURPLE); }

    // endregion
    // region sparks

    /**
     * White sparks leaving the ingredients (item corners {@code spots}, offset by {@code ox, oy}) for the centre at
     * {@code cx}, landing within 20px above or below {@code cy}. Each ingredient sends one about every ten ticks.
     */
    public static void gather(GuiGraphicsExtractor g, long seed, double time, int[][] spots, int ox, int oy, float cx, float cy) {
        long now = (long) Math.floor(time);
        for (int i = 0; i < spots.length; i++) {
            for (long born = now - GATHER_LIFE + 1; born <= now; born++) {
                long hash = mix(seed, i, born);
                if (Math.floorMod(hash, 10) != 0) continue;
                Random random = new Random(hash);
                float sx = ox + spots[i][0] + random.nextFloat() * 16, sy = oy + spots[i][1] + random.nextFloat() * 16;
                float ty = cy - 20 + random.nextFloat() * 40;
                spark(g, hash, (float) (time - born), GATHER_LIFE, GATHER_SPEED, sx, sy, cx, ty, 0xFFFFFFFF, false);
            }
        }
    }
    /** Cyan sparks, one per tick, falling from around {@code fromY} into {@code toY}, where each flares as it lands. */
    public static void fuse(GuiGraphicsExtractor g, long seed, double time, float cx, float fromY, float toY) {
        long now = (long) Math.floor(time);
        for (long born = now - FUSE_LIFE + 1; born <= now; born++) {
            long hash = mix(seed, -1, born);
            Random random = new Random(hash);
            float sx = cx - 8 + random.nextFloat() * 16, sy = fromY - 8 + random.nextFloat() * 16;
            spark(g, hash, (float) (time - born), FUSE_LIFE, FUSE_SPEED, sx, sy, cx, toY, 0xFF00CCFF, true);
        }
    }
    /** One spark {@code age} ticks old: flies straight at its target, shrinks over its last ten ticks. */
    private static void spark(GuiGraphicsExtractor g, long hash, float age, int life, int speed, float sx, float sy, float tx, float ty, int colour, boolean flare) {
        if (age < 0 || age >= life) return;
        float dx = tx - sx, dy = ty - sy, distance = (float) Math.sqrt(dx * dx + dy * dy);
        float travel = distance < 0.01F ? 0 : Math.min(speed * age, distance) / distance;
        float left = life - age, scale = left < 10 ? left / 10F : 1F;
        if (flare && left < 2) scale = 3F;
        int frame = (int) Math.floorMod(mix(hash, 7, (long) age), 5L);
        float half = 8F * scale;
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(sx + dx * travel - half, sy + dy * travel - half);
        pose.scale(half * 2 / 32F, half * 2 / 32F);
        g.blit(RenderPipelines.GUI_TEXTURED, SPARKS, 0, 0, frame * 32, 32, 32, 32, 256, 256, colour);
        pose.popMatrix();
    }

    // endregion
    // region bolts

    /**
     * A jagged blue charge bolt from (x0, y0) up to (x1, y1) with a few short side sparks at its foot. {@code charge}
     * (0..1) sets how far it whips sideways; {@code seed} picks its shape (change it every tick to make it crackle).
     */
    public static void bolt(GuiGraphicsExtractor g, long seed, float x0, float y0, float x1, float y1, float charge) {
        Random random = new Random(seed);
        float deflection = charge * 10F, length = Math.abs(y1 - y0);
        if (length < 2) return;
        int points = 5 + random.nextInt(5);
        float lastX = x0, lastY = y0;
        float width = 0.5F + random.nextFloat() * 0.5F;
        for (int i = 1; i < points; i++) {
            float t = i / (float) (points - 1);
            float x = i == points - 1 ? x1 : x0 + (x1 - x0) * t + (random.nextFloat() - 0.5F) * deflection;
            float y = y0 + (y1 - y0) * t;
            segment(g, lastX, lastY, x, y, width);
            lastX = x;
            lastY = y;
        }
        int corona = 2 + random.nextInt(4);
        for (int c = 0; c < corona; c++) {
            float reach = length / (2 + random.nextFloat() * 2), cx = x0, cy = y0;
            int steps = 1 + random.nextInt(3);
            float thin = 0.1F + random.nextFloat() * 0.5F;
            for (int s = 1; s <= steps; s++) {
                float t = s / (float) steps;
                float x = x0 + (random.nextFloat() - 0.5F) * deflection * 0.5F, y = y0 + (y1 - y0) / Math.abs(y1 - y0) * reach * t;
                segment(g, cx, cy, x, y, thin);
                cx = x;
                cy = y;
            }
        }
    }
    private static void segment(GuiGraphicsExtractor g, float x0, float y0, float x1, float y1, float width) {
        Paint.line(g, x0, y0, x1, y1, Paint.alpha(BOLT, 0.35F + 0.5F * width));
        if (width > 0.6F) {
            Paint.line(g, x0 - 1, y0, x1 - 1, y1, Paint.alpha(BOLT, 0.2F));
            Paint.line(g, x0 + 1, y0, x1 + 1, y1, Paint.alpha(BOLT, 0.2F));
        }
    }

    // endregion

    /** A well-mixed 64-bit hash of three values (SplitMix64 finaliser). */
    public static long mix(long a, long b, long c) {
        long z = a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL + c * 0x165667B19E3779F9L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
