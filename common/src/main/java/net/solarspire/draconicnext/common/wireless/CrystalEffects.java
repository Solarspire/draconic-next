package net.solarspire.draconicnext.common.wireless;

import net.minecraft.util.RandomSource;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Client presentation state of a crystal: beam power eased toward the synced 0..15 flow levels, and the sparks that
 * travel between a wireless crystal and its devices. Holds plain values only; renderers read it during render-state
 * extraction. Server instances never tick it.
 */
public final class CrystalEffects {
    /** A spark travelling between a wireless crystal and one of its devices. */
    public static final class Spark {
        public final int receiver, travel;
        public final float offsetX, offsetY, offsetZ;
        public int age;
        Spark(int receiver, int travel, float offsetX, float offsetY, float offsetZ) {
            this.receiver = receiver; this.travel = travel; this.offsetX = offsetX; this.offsetY = offsetY; this.offsetZ = offsetZ;
        }
    }
    /** Fraction of the remaining distance to the target power covered per client tick. */
    private static final float EASING = 0.15F;
    private static final int MAX_SPARKS_PER_DEVICE = 24;
    /** Shared by all devices of one crystal, so a full chaotic crystal draws no more than 48 busy devices did. */
    private static final int MAX_SPARKS = 48 * MAX_SPARKS_PER_DEVICE;
    private float[] linkPower = new float[0];
    private float[] receiverPower = new float[0];
    private final List<Spark> sparks = new ArrayList<>();
    /** Per-crystal animation offset so neighbouring crystals do not animate in lockstep. */
    public final int phase;
    private int age;

    public CrystalEffects(long seed) { phase = (int) Math.floorMod(seed * 0x9E3779B97F4A7C15L >>> 40, 2048L); }

    public float linkPower(int index) { return index < linkPower.length ? linkPower[index] : 0; }
    public float receiverPower(int index) { return index < receiverPower.length ? receiverPower[index] : 0; }
    public List<Spark> sparks() { return sparks; }

    /** Advances one client tick. Flow levels are the synced 0..15 values. */
    public void tick(int[] linkFlows, int[] receiverFlows, RandomSource random) {
        age++;
        linkPower = ease(linkPower, linkFlows);
        receiverPower = ease(receiverPower, receiverFlows);
        sparks.removeIf(spark -> spark.receiver >= receiverPower.length || ++spark.age >= spark.travel);
        if (age % 2 != 0) return;
        int[] counts = new int[receiverPower.length];
        for (Spark spark : sparks) counts[spark.receiver]++;
        int perDevice = Math.min(MAX_SPARKS_PER_DEVICE, MAX_SPARKS / Math.max(1, receiverPower.length));
        for (int i = 0; i < receiverPower.length; i++) {
            float power = receiverPower[i];
            if (power <= random.nextFloat() || counts[i] >= perDevice) continue;
            // Stronger flows travel faster: 1.5 s when barely flowing, half a second at full power.
            int travel = 10 + (int) ((1 - power) * 20) + random.nextInt(10);
            sparks.add(new Spark(i, travel, 0.2F + random.nextFloat() * 0.6F, 0.2F + random.nextFloat() * 0.6F, 0.2F + random.nextFloat() * 0.6F));
        }
    }

    private static float[] ease(float[] current, int[] flows) {
        float[] next = current.length == flows.length ? current : Arrays.copyOf(current, flows.length);
        for (int i = 0; i < next.length; i++) next[i] += (Math.clamp(flows[i], 0, 15) / 15F - next[i]) * EASING;
        return next;
    }
}
