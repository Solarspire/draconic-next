package net.solarspire.draconicnext.common.armor.client.pose;

import com.mojang.logging.LogUtils;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Mo' Bends draws a bent copy of the wearer and leaves the vanilla model in its vanilla pose. This reads the bent bones
 * from the code it poses GeckoLib armor with. Reflection keeps Mo' Bends optional, at build time as well.
 */
final class MoBendsPoses implements ArmorPoseSource {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String LAYERS = "goblinbob.mobends.core.client.BendsLayers";
    /** Per {@link Limb}: the name the bone is looked up by, and the bone used when a model definition does not map that name. */
    private static final String[][] BONES = {{"bipedHead", "head"}, {"bipedBody", "body"}, {"bipedRightArm", "rightArm"},
            {"bipedLeftArm", "leftArm"}, {"bipedRightLeg", "rightLeg"}, {"bipedLeftLeg", "leftLeg"}};
    private final Method frameForSubmit, wornPiece;
    private final Field frames, cuts, axis;

    private MoBendsPoses(Class<?> layers) throws ReflectiveOperationException {
        frameForSubmit = layers.getMethod("armourFrameForSubmit", ItemStack.class);
        wornPiece = layers.getMethod("wornPiece", frameForSubmit.getReturnType(), String.class, String.class);
        Class<?> piece = wornPiece.getReturnType();
        frames = field(piece, "frames", Matrix4f[].class);
        cuts = field(piece, "cuts", float[].class);
        axis = field(piece, "axis", int.class);
    }
    private static Field field(Class<?> owner, String name, Class<?> type) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        if (field.getType() != type) throw new NoSuchFieldException(owner.getName() + "." + name + " is a " + field.getType().getName());
        field.setAccessible(true);
        return field;
    }

    /** The source, or null when Mo' Bends is not installed or is a version this does not know. */
    @Nullable
    static ArmorPoseSource find() {
        Class<?> layers;
        try { layers = Class.forName(LAYERS, false, MoBendsPoses.class.getClassLoader()); }
        catch (ClassNotFoundException e) { return null; }
        try {
            ArmorPoseSource source = new MoBendsPoses(layers);
            LOGGER.info("Worn armor follows Mo' Bends");
            return source;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            LOGGER.warn("Unsupported Mo' Bends version, worn armor does not follow its animations", e);
            return null;
        }
    }

    @Override
    @Nullable
    public ArmorPose capture(HumanoidRenderState wearer, HumanoidModel<?> model, ItemStack piece, EquipmentSlot slot) {
        Object frame = invoke(frameForSubmit, piece);
        return frame == null ? null : limb -> part(frame, limb);
    }
    @Nullable
    private PartPose part(Object frame, Limb limb) {
        String[] bone = BONES[limb.ordinal()];
        Object piece = invoke(wornPiece, frame, bone[0], bone[1]);
        if (piece == null) return null;
        try {
            Matrix4f[] segments = (Matrix4f[]) frames.get(piece);
            float[] starts = (float[]) cuts.get(piece);
            if (starts == null) return PartPose.rigid(segments[0]);
            List<Float> joints = new ArrayList<>(starts.length);
            for (float start : starts) joints.add(start);
            return new PartPose(List.<Matrix4fc>of(segments), joints, axis.getInt(piece));
        } catch (IllegalAccessException e) { throw new IllegalStateException(e); }
    }
    @Nullable
    private static Object invoke(Method method, Object... arguments) {
        try { return method.invoke(null, arguments); }
        catch (IllegalAccessException e) { throw new IllegalStateException(e); }
        catch (InvocationTargetException e) { throw new IllegalStateException(e.getCause()); }
    }
}
