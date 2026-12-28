package net.solarspire.draconicnext.common.guardian;

import net.solarspire.draconicnext.common.DEContent;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.network.DEPayloads;
import net.solarspire.draconicnext.common.platform.Platform;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * Phase based chaos guardian fight: guardian, crystals, projectiles, withers, chaos crystal, sounds, chunk ticket type
 * and music payload. Construct once from {@code DEContent}; loaders must additionally register
 * {@link #registerAttributes}. Fights tick through the world family's {@code WorldTasks} level tick (installed lazily)
 * and may additionally be ticked from a loader level-tick event via {@link GuardianFights#tick}; double ticks are ignored.
 * The island destruction after the crystal breaks is the world family's {@code ChaosIslandImplosion}.
 */
public final class GuardianContent {
    private static GuardianContent instance;

    public final Supplier<EntityType<DraconicGuardian>> guardian;
    public final Supplier<EntityType<GuardianCrystal>> crystal;
    public final Supplier<EntityType<GuardianProjectile>> projectile;
    public final Supplier<EntityType<GuardianWither>> wither;
    /** Visual-only island implosion vortex (never saved). */
    public final Supplier<EntityType<ChaosImplosionEffect>> implosion;
    /** The chaos crystal bursting at the end of the Devourer hand-off . */
    public final Supplier<EntityType<ChaosCrystalShatter>> shatter;
    public final Supplier<Block> chaosCrystal;
    public final Supplier<BlockEntityType<ChaosCrystalBlockEntity>> chaosCrystalEntity;
    public final Supplier<TicketType> ticket;
    private final Map<String, Supplier<SoundEvent>> sounds = new LinkedHashMap<>();

    public GuardianContent(Platform platform, DEContent content) {
        instance = this;
        guardian = entity(platform, "draconic_guardian", () -> EntityType.Builder.of(DraconicGuardian::new, MobCategory.MONSTER)
                .fireImmune().sized(16.0F, 8.0F).clientTrackingRange(20).updateInterval(1));
        crystal = entity(platform, "guardian_crystal", () -> EntityType.Builder.<GuardianCrystal>of(GuardianCrystal::new, MobCategory.MISC)
                .noLootTable().fireImmune().sized(2.0F, 2.0F).clientTrackingRange(16).updateInterval(Integer.MAX_VALUE));
        projectile = entity(platform, "guardian_projectile", () -> EntityType.Builder.<GuardianProjectile>of(GuardianProjectile::new, MobCategory.MISC)
                .noLootTable().fireImmune().sized(1.0F, 1.0F).clientTrackingRange(16).updateInterval(1));
        wither = entity(platform, "guardian_wither", () -> EntityType.Builder.of(GuardianWither::new, MobCategory.MONSTER)
                .noLootTable().fireImmune().immuneTo(BlockTags.WITHER_IMMUNE_TO).sized(0.9F, 3.5F).clientTrackingRange(16));

        implosion = entity(platform, "chaos_implosion", () -> EntityType.Builder.<ChaosImplosionEffect>of(ChaosImplosionEffect::new, MobCategory.MISC)
                .noLootTable().noSave().noSummon().fireImmune().sized(0.1F, 0.1F).clientTrackingRange(32).updateInterval(Integer.MAX_VALUE));

        shatter = entity(platform, "chaos_crystal_shatter", () -> EntityType.Builder.<ChaosCrystalShatter>of(ChaosCrystalShatter::new, MobCategory.MISC)
                .noLootTable().noSummon().fireImmune().sized(1.0F, 1.0F).clientTrackingRange(32).updateInterval(Integer.MAX_VALUE));

        chaosCrystal = platform.register(Registries.BLOCK, DraconicNext.id("chaos_crystal"), () -> new ChaosCrystalBlock(
                BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, DraconicNext.id("chaos_crystal")))
                        .strength(100F, 6000000F).noOcclusion().pushReaction(PushReaction.IMMOVEABLE)));
        content.blocks.put("chaos_crystal", chaosCrystal);
        chaosCrystalEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("chaos_crystal"),
                () -> new BlockEntityType<>(ChaosCrystalBlockEntity::new, Set.of(chaosCrystal.get())));

        // Loading + simulation, never persisted: the fight re-acquires it while players are present.
        ticket = platform.register(Registries.TICKET_TYPE, DraconicNext.id("guardian_fight"),
                () -> new TicketType(TicketType.NO_TIMEOUT, TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION));

        for (String name : new String[]{"guardian_crystal_beam", "guardian_crystal_destabilize", "guardian_crystal_restore",
                "guardian_crystal_unstable", "guardian_shield_strike", "guardian_electric_buzz", "guardian_discharge",
                "guardian_explosion", "guardian_boom", "guardian_beam", "chaos_chamber_ambient"}) {
            sounds.put(name, platform.register(Registries.SOUND_EVENT, DraconicNext.id(name),
                    () -> SoundEvent.createVariableRangeEvent(DraconicNext.id(name))));
        }

        DEPayloads.clientbound(GuardianMusicPayload.TYPE, GuardianMusicPayload.STREAM_CODEC,
                payload -> GuardianClientHooks.get().setMusic(payload.stage()));
        DEPayloads.clientbound(GuardianBarPayload.TYPE, GuardianBarPayload.STREAM_CODEC, payload -> GuardianClientHooks.get().updateBossBar(payload));
        DEPayloads.clientbound(GuardianTitlePayload.TYPE, GuardianTitlePayload.STREAM_CODEC, payload -> GuardianClientHooks.get().showTitle(payload));
        // Chaos island generation arms a fight at every island crystal (idempotent per island).
        net.solarspire.draconicnext.common.world.ChaosIslandHooks.setIslandGenerated(GuardianFights::start);
    }

    public static GuardianContent get() {
        return Objects.requireNonNull(instance, "Guardian content is not initialized");
    }

    /** Null before the content has been constructed. */
    static GuardianContent getOrNull() { return instance; }

    public SoundEvent sound(String name) {
        return Objects.requireNonNull(sounds.get(name), name).get();
    }

    /**
     * Default attributes for the living guardian entities. NeoForge: {@code EntityAttributeCreationEvent::put};
     * Fabric: {@code FabricDefaultAttributeRegistry::register}.
     */
    public void registerAttributes(BiConsumer<EntityType<? extends LivingEntity>, AttributeSupplier> sink) {
        sink.accept(guardian.get(), DraconicGuardian.createAttributes().build());
        sink.accept(wither.get(), GuardianWither.createGuardianWitherAttributes().build());
    }

    private static <T extends net.minecraft.world.entity.Entity> Supplier<EntityType<T>> entity(Platform platform, String name,
            Supplier<EntityType.Builder<T>> builder) {
        var key = ResourceKey.create(Registries.ENTITY_TYPE, DraconicNext.id(name));
        return platform.register(Registries.ENTITY_TYPE, DraconicNext.id(name), () -> builder.get().build(key));
    }
}
