package net.solarspire.draconicnext.common.machines;

import net.solarspire.draconicnext.api.energy.EnergyLimits;
import net.solarspire.draconicnext.api.energy.EnergyState;
import net.solarspire.draconicnext.api.energy.EnergyStore;
import net.solarspire.draconicnext.api.machines.MachineRules;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.EnergyOwner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions.Kind;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Entity detector (docs/next/machines.md section 7): energy-paid scans set a redstone level from the matching entity count. */
public final class EntityDetectorBlockEntity extends BlockEntity implements EnergyOwner {
    private final EnergyStore energy = DraconicNext.core().createEnergyStore(new EnergyLimits(
            MachinesContent.rules().detectorCapacity(), MachinesContent.rules().detectorReceive(), MachinesContent.rules().detectorCapacity()));
    private final EnergyStore input = new ReceiveOnlyEnergy(energy);
    private DetectorSettings settings = DetectorSettings.DEFAULT;
    private int output, scanTimer = -1, pulseTimer;

    public EntityDetectorBlockEntity(BlockPos pos, BlockState state) { super(MachinesContent.get().detectorEntity.get(), pos, state); }

    @Override public EnergyStore energy() { return energy; }
    public EnergyStore inputEnergy() { return input; }
    public DetectorSettings settings() { return settings; }
    public int output() { return output; }
    public boolean advanced() { return getBlockState().getBlock() instanceof EntityDetectorBlock block && block.advanced(); }
    public long scanCost() {
        return MachinesContent.rules().detectorScanCost(settings.config().range(), MachinesContent.config().entityDetectorPowerModifier());
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, EntityDetectorBlockEntity detector) {
        if (!(level instanceof ServerLevel)) return;
        var rules = MachinesContent.rules();
        // A pulse-mode signal ends after its pulse length.
        if (detector.pulseTimer > 0 && --detector.pulseTimer == 0) detector.setOutput(0);
        if (detector.scanTimer < 0) detector.scanTimer = detector.settings.config().scanInterval();
        if (detector.scanTimer > 0) { detector.scanTimer--; return; }
        long cost = detector.scanCost();
        if (detector.energy.amount() < cost) {
            // Unpowered detectors go quiet and retry shortly.
            detector.setOutput(0);
            detector.scanTimer = rules.detectorRetryTicks();
            return;
        }
        detector.energy.extract(cost, false);
        detector.scanTimer = detector.settings.config().scanInterval();
        detector.scan();
    }
    /** Client head animation: yaw and pitch towards the nearest matching entity, idle sweep otherwise. */
    public float hRot, yRot = (float) Math.PI / 2, lastHRot, lastYRot;
    private void updateAnimation(Level level, BlockPos pos) {
        Entity closest = null;
        double closestDistance = -1;
        Vec3 center = Vec3.atCenterOf(pos);
        for (Entity entity : level.getEntities((Entity) null, new AABB(pos).inflate(settings.config().range()), this::matches)) {
            double distance = entity.distanceToSqr(center);
            if (closest == null || distance < closestDistance) { closest = entity; closestDistance = distance; }
        }
        lastHRot = hRot;
        lastYRot = yRot;
        if (closest != null) {
            double xDist = closest.getX() - center.x, zDist = closest.getZ() - center.z, yDist = closest.getEyeY() - center.y;
            double distance = Math.sqrt(closest.distanceToSqr(center));
            hRot = (float) Math.atan2(zDist, xDist);
            if (hRot < 0 && lastHRot > .5) hRot += (float) (Math.PI * 2);
            yRot = (float) Math.atan2(distance, yDist);
            hRot = Math.clamp(hRot, lastHRot - .5F, lastHRot + .5F);
            yRot = Math.clamp(yRot, lastYRot - .1F, lastYRot + .1F);
        } else {
            hRot = (hRot + .02F) % (float) (Math.PI * 2);
            if (hRot < 0 && lastHRot > .5) hRot += (float) (Math.PI * 2);
            if (yRot % Math.PI > Math.PI / 2) yRot -= .02F;
            if (yRot % Math.PI < Math.PI / 2) yRot += .02F;
        }
    }
    public static void clientTick(Level level, BlockPos pos, BlockState state, EntityDetectorBlockEntity detector) {
        detector.updateAnimation(level, pos);
        // A cyan star spark rising from the middle of the block and a tier-coloured one from a corner, every tick.
        var random = level.getRandom();
        double size = 0.4 * (random.nextFloat() + 0.1), speed = 0.02;
        level.addAlwaysVisibleParticle(CustomParticleOptions.effect(Kind.STAR_SPARK, 0xFF00FFFF, (float) size, 30 + random.nextInt(10), 0.0002F, 0.5, 0, 0, 20),
                pos.getX() + .5 + (-.5 + random.nextDouble()) * .1, pos.getY() + .5 + .005, pos.getZ() + .5 + (-.5 + random.nextDouble()) * .1,
                (-.5 + random.nextDouble()) * speed, 0, (-.5 + random.nextDouble()) * speed);
        int corner = random.nextInt(4);
        size = 0.3 * (random.nextFloat() + 0.2);
        speed = 0.002;
        int colour = detector.advanced() ? 0xFFFFB300 : 0xFF4D00FF;
        level.addAlwaysVisibleParticle(CustomParticleOptions.effect(Kind.STAR_SPARK, colour, (float) size, 10 + random.nextInt(10), 0.0002F, 0.15, 0, 0, 20),
                pos.getX() + .14 + (corner / 2) * .72, pos.getY() + .17, pos.getZ() + .14 + (corner % 2) * .72,
                (-.5 + random.nextDouble()) * speed, 0, (-.5 + random.nextDouble()) * speed);
    }

    private void scan() {
        var config = settings.config();
        int count = level.getEntities((Entity) null, new AABB(worldPosition).inflate(config.range()), this::matches).size();
        int strength = MachinesContent.rules().detectorSignal(count, config.threshold(), config.fullAt());
        setOutput(strength);
        pulseTimer = config.pulseMode() && strength > 0 ? MachinesContent.rules().detectorPulseTicks() : 0;
        setChanged();
    }
    private void setOutput(int strength) {
        if (strength == output) return;
        output = strength;
        notifyNeighbours();
        setChanged();
    }
    private boolean matches(Entity entity) {
        if (!entity.isAlive() || entity.isSpectator()) return false;
        boolean advanced = advanced();
        boolean typed = entity instanceof Player ? settings.players() : entity instanceof Enemy ? settings.hostile()
                : entity instanceof LivingEntity ? settings.passive() : advanced && settings.other();
        if (!typed) return false;
        if (!advanced || settings.names().isEmpty()) return true;
        String id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
        // Player entries in the name list are "[player]:username".
        boolean listed = settings.names().stream().anyMatch(name -> name.regionMatches(true, 0, "[player]:", 0, 9)
                ? entity instanceof Player && name.substring(9).equalsIgnoreCase(entity.getScoreboardName())
                : name.equalsIgnoreCase(id) || name.equalsIgnoreCase(entity.getScoreboardName())
                || entity.hasCustomName() && name.equalsIgnoreCase(entity.getCustomName().getString()));
        return settings.whitelist() == listed;
    }
    private void notifyNeighbours() {
        level.updateNeighborsAt(worldPosition, getBlockState().getBlock());
        for (Direction direction : Direction.values()) level.updateNeighborsAt(worldPosition.relative(direction), getBlockState().getBlock());
    }

    public void adjust(MachineRules.DetectorAdjustment adjustment, boolean largeStep) {
        var config = MachinesContent.rules().adjustDetector(settings.config(), advanced(), adjustment, largeStep);
        if (config.scanInterval() != settings.config().scanInterval()) scanTimer = config.scanInterval();
        configure(settings.withConfig(config));
    }
    public void configure(DetectorSettings settings) {
        this.settings = settings.withConfig(MachinesContent.rules().validateDetector(settings.config(), advanced()));
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store("detector_settings", DetectorSettings.CODEC, settings);
        output.putLong("energy", energy.amount());
        output.putInt("output", this.output);
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        settings = input.read("detector_settings", DetectorSettings.CODEC).orElse(DetectorSettings.DEFAULT);
        energy.restore(new EnergyState(Math.clamp(input.getLongOr("energy", 0), 0, energy.limits().capacity()), energy.limits()));
        output = Math.clamp(input.getIntOr("output", 0), 0, 15);
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveWithoutMetadata(registries); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);
        builder.set(MachinesContent.get().detectorSettings.get(), settings);
    }
    @Override protected void applyImplicitComponents(DataComponentGetter components) {
        super.applyImplicitComponents(components);
        var stored = components.get(MachinesContent.get().detectorSettings.get());
        if (stored != null) settings = stored.withConfig(MachinesContent.rules().validateDetector(stored.config(), advanced()));
    }
}
