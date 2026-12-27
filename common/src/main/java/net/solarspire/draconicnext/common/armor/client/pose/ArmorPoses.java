package net.solarspire.draconicnext.common.armor.client.pose;

import com.mojang.logging.LogUtils;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** The animation mods that pose worn armor. A source that throws is logged once and dropped; the armor then follows the vanilla model. */
public final class ArmorPoses {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final List<ArmorPoseSource> SOURCES = new CopyOnWriteArrayList<>();
    private static boolean builtIn;
    private ArmorPoses() {}

    /** Adds a source. The first one that returns a pose for a wearer is used, and registered sources go before the built-in ones. */
    public static void register(ArmorPoseSource source) { SOURCES.add(source); }

    @Nullable
    public static ArmorPose capture(HumanoidRenderState wearer, HumanoidModel<?> model, ItemStack piece, EquipmentSlot slot) {
        if (!builtIn) {
            builtIn = true;
            ArmorPoseSource moBends = MoBendsPoses.find();
            if (moBends != null) SOURCES.add(moBends);
        }
        for (ArmorPoseSource source : SOURCES) {
            try {
                ArmorPose pose = source.capture(wearer, model, piece, slot);
                if (pose != null) return limb -> part(source, pose, limb);
            } catch (RuntimeException | LinkageError e) { drop(source, e); }
        }
        return null;
    }
    @Nullable
    private static PartPose part(ArmorPoseSource source, ArmorPose pose, Limb limb) {
        try { return pose.part(limb); }
        catch (RuntimeException | LinkageError e) { drop(source, e); return null; }
    }
    private static void drop(ArmorPoseSource source, Throwable e) {
        if (SOURCES.remove(source)) LOGGER.error("Armor pose source {} failed, armor follows the vanilla model instead", source.getClass().getName(), e);
    }
}
