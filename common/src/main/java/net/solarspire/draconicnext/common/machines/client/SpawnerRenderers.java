package net.solarspire.draconicnext.common.machines.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.machines.MachinesContent;
import net.solarspire.draconicnext.common.machines.MobSoulItem;
import net.solarspire.draconicnext.common.machines.StabilizedSpawnerBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.SpawnerRenderer;
import net.minecraft.client.renderer.blockentity.TrialSpawnerRenderer;
import net.minecraft.client.renderer.blockentity.state.SpawnerRenderState;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Stabilized spawner block/item and mob soul item renderers: the soul's mob spins inside the
 * cage and the tier core lies flat (glinting) on the top and bottom plates; mob soul items show their spinning mob.
 */
public final class SpawnerRenderers {
    private static final String[] CORES = {"draconic_core", "wyvern_core", "awakened_core", "chaotic_core"};
    private SpawnerRenderers() {}

    static ItemStack coreStack(int tier) {
        var item = DraconicNext.content().items.get(CORES[Math.clamp(tier, 0, 3)]);
        if (item == null) return ItemStack.EMPTY;
        ItemStack stack = new ItemStack(item.get());
        stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }
    /** Both core plates: top plate, then the same transform 1.9 lower. */
    static void submitCores(PoseStack pose, SubmitNodeCollector collector, ItemStackRenderState core, int light) {
        if (core.isEmpty()) return;
        for (double y : new double[]{.975, .025}) {
            pose.pushPose();
            pose.translate(.5, y, .5);
            pose.mulPose(Axis.XP.rotationDegrees(90));
            pose.scale(.5F, .5F, .5F);
            core.submit(pose, collector, DEEffectsLight.FULL, OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }
    }
    /** Full bright keeps the cores readable inside the cage. */
    static final class DEEffectsLight { static final int FULL = 0xF000F0; }

    // ---- Block entity ----

    public static final class State extends SpawnerRenderState {
        final ItemStackRenderState core = new ItemStackRenderState();
    }
    public static final class Block implements BlockEntityRenderer<StabilizedSpawnerBlockEntity, State> {
        private final EntityRenderDispatcher entities;
        private final ItemModelResolver items;
        public Block(BlockEntityRendererProvider.Context context) { entities = context.entityRenderer(); items = context.itemModelResolver(); }
        @Override public State createRenderState() { return new State(); }
        @Override public void extractRenderState(StabilizedSpawnerBlockEntity spawner, State state, float partialTick, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
            BlockEntityRenderer.super.extractRenderState(spawner, state, partialTick, camera, overlay);
            state.displayEntity = null;
            if (spawner.getLevel() != null) TrialSpawnerRenderer.extractSpawnerData(state, partialTick, spawner.displayEntity(), entities, spawner.oSpin, spawner.spin);
            items.updateForTopItem(state.core, coreStack(spawner.tier()), ItemDisplayContext.NONE, spawner.getLevel(), null, spawner.getBlockPos().hashCode());
        }
        @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
            if (state.displayEntity != null) SpawnerRenderer.submitEntityInSpawner(pose, collector, state.displayEntity, entities, state.spin, state.scale, camera);
            submitCores(pose, collector, state.core, state.lightCoords);
        }
    }

    // ---- Items ----

    private static final Map<EntityType<?>, Entity> DISPLAY = new HashMap<>();
    /** Cached display mob per type for item rendering, recreated when the client level changes. */
    static Entity displayEntity(EntityType<?> type) {
        var level = Minecraft.getInstance().level;
        if (level == null || type == null) return null;
        Entity cached = DISPLAY.get(type);
        if (cached != null && cached.level() == level) return cached;
        try { cached = type.create(level, EntitySpawnReason.LOAD); }
        catch (RuntimeException broken) { cached = null; }
        if (cached == null) return null;
        // Display-only mobs are never added to a level; like vanilla spawner displays they need an ID for render-state extraction.
        cached.setId(-1);
        DISPLAY.put(type, cached);
        return cached;
    }
    /** Cached mobs hold their level: drop the ones of a level the client has left. */
    static void forgetOldLevels() {
        var level = Minecraft.getInstance().level;
        DISPLAY.values().removeIf(entity -> entity.level() != level);
    }
    static float time() {
        var minecraft = Minecraft.getInstance();
        return minecraft.level == null ? 0 : (minecraft.level.getGameTime() % 72000) + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
    }
    static void submitEntity(PoseStack pose, SubmitNodeCollector collector, Entity entity, int light) {
        var dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        var state = dispatcher.extractEntity(entity, 0);
        state.lightCoords = light;
        dispatcher.submit(state, new CameraRenderState(), 0, 0, 0, pose, collector);
    }

    /** Spawner contents for the item model ({@code draconicnext:stabilized_spawner}); the cage comes from a composite model. */
    public record SpawnerData(int tier, Identifier soul) {}
    public static final class SpawnerItem implements SpecialModelRenderer<SpawnerData> {
        public static final Identifier TYPE = DraconicNext.id("stabilized_spawner");
        private final ItemStackRenderState core = new ItemStackRenderState();
        @Override public void submit(SpawnerData data, PoseStack pose, SubmitNodeCollector collector, int light, int overlay, boolean foil, int outline) {
            if (data == null) return;
            var type = data.soul() == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(data.soul()).orElse(null);
            Entity entity = displayEntity(type);
            if (entity != null) {
                float scale = .53125F / Math.max(1, Math.max(entity.getBbWidth(), entity.getBbHeight()));
                pose.pushPose();
                pose.translate(.5, .4, .5);
                pose.mulPose(Axis.YP.rotationDegrees(time() * 10));
                pose.translate(0, -.2, 0);
                pose.mulPose(Axis.XP.rotationDegrees(-30));
                pose.scale(scale, scale, scale);
                submitEntity(pose, collector, entity, light);
                pose.popPose();
            }
            Minecraft.getInstance().getItemModelResolver().updateForTopItem(core, coreStack(data.tier()), ItemDisplayContext.NONE, null, null, 0);
            submitCores(pose, collector, core, light);
        }
        @Override public void getExtents(Consumer<Vector3fc> output) { output.accept(new Vector3f(0, 0, 0)); output.accept(new Vector3f(1, 1, 1)); }
        @Override public SpawnerData extractArgument(ItemStack stack) {
            var content = MachinesContent.get();
            return new SpawnerData(stack.getOrDefault(content.spawnerTier.get(), 0), stack.get(content.mobSoul.get()));
        }
        public record Unbaked() implements SpecialModelRenderer.Unbaked<SpawnerData> {
            public static final MapCodec<Unbaked> MAP_CODEC = MapCodec.unit(new Unbaked());
            @Override public MapCodec<Unbaked> type() { return MAP_CODEC; }
            @Override public SpecialModelRenderer<SpawnerData> bake(SpecialModelRenderer.BakingContext context) { return new SpawnerItem(); }
        }
    }

    /** Item model type {@code draconicnext:mob_soul}: the mob scaled to fit, swaying and spinning. */
    public static final class SoulItem implements SpecialModelRenderer<EntityType<?>> {
        public static final Identifier TYPE = DraconicNext.id("mob_soul");
        @Override public void submit(EntityType<?> type, PoseStack pose, SubmitNodeCollector collector, int light, int overlay, boolean foil, int outline) {
            Entity entity = displayEntity(type);
            if (entity == null) return;
            float scale = .6F / Math.max(.1F, Math.max(entity.getBbWidth(), entity.getBbHeight())), time = time();
            pose.pushPose();
            pose.translate(.5, .175, .5);
            pose.scale(scale, scale, scale);
            pose.mulPose(Axis.of(new Vector3f(1, 0, -.5F).normalize()).rotationDegrees((float) Math.sin(time / 50F) * 15F));
            pose.mulPose(Axis.YP.rotationDegrees(time * 3));
            submitEntity(pose, collector, entity, light);
            pose.popPose();
        }
        @Override public void getExtents(Consumer<Vector3fc> output) { output.accept(new Vector3f(0, 0, 0)); output.accept(new Vector3f(1, 1, 1)); }
        @Override public EntityType<?> extractArgument(ItemStack stack) { return MobSoulItem.entityType(stack); }
        public record Unbaked() implements SpecialModelRenderer.Unbaked<EntityType<?>> {
            public static final MapCodec<Unbaked> MAP_CODEC = MapCodec.unit(new Unbaked());
            @Override public MapCodec<Unbaked> type() { return MAP_CODEC; }
            @Override public SpecialModelRenderer<EntityType<?>> bake(SpecialModelRenderer.BakingContext context) { return new SoulItem(); }
        }
    }
}
