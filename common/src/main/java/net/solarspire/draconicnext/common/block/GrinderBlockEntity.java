package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.api.energy.*;
import net.solarspire.draconicnext.api.machine.GrinderController;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.machines.mixin.ExperienceOrbCountAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Mob grinder adapter (docs/next/machines.md section 2): finds candidates in the work area, delivers the controller's
 * planned strikes as player attacks from the grinder's fake player and gathers XP that lands in the area.
 */
public final class GrinderBlockEntity extends MachineInventory implements EnergyOwner {
    public static final com.mojang.authlib.GameProfile PROFILE = new com.mojang.authlib.GameProfile(
            java.util.UUID.fromString("e9bf9a46-041c-406e-b0df-010152a874ef"), "[Draconic-Next]");
    private static final TagKey<EntityType<?>> BLACKLIST = TagKey.create(Registries.ENTITY_TYPE, DraconicNext.id("grinder_blacklist"));
    /** Work area: from {@link #NEAR} to {@link #FAR} blocks ahead, {@link #SIDE} to either side, {@link #BELOW} down to {@link #ABOVE} up. */
    public static final int NEAR = 1, FAR = 8, SIDE = 4, BELOW = 1, ABOVE = 3;
    private final GrinderController controller = DraconicNext.core().createGrinder(Math.max(1, DraconicNext.config().tweaks().grinderEnergyPerHeart()));
    private int lastKills;
    public GrinderBlockEntity(BlockPos pos, BlockState state) {
        super(DraconicNext.content().grinderEntity.get(), pos, state, 1);
    }
    public EnergyStore energy() { return controller.energy(); }
    public EnergyStore inputEnergy() { return controller.inputEnergy(); }
    public GrinderController controller() { return controller; }
    /** Kills made by the last sweep. */
    public int lastKills() { return lastKills; }
    public AABB killBox() {
        var facing = getBlockState().getValue(GrinderBlock.FACING);
        var side = facing.getClockWise();
        BlockPos near = worldPosition.relative(facing, NEAR).relative(side, -SIDE).below(BELOW);
        BlockPos far = worldPosition.relative(facing, FAR).relative(side, SIDE).above(ABOVE);
        return AABB.encapsulatingFullBlocks(near, far);
    }
    public boolean active() { return level != null && controller.active(level.hasNeighborSignal(worldPosition)); }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) { return DraconicNext.platform().canExtractItemEnergy(stack); }
    public static void tick(Level level, BlockPos pos, BlockState state, GrinderBlockEntity owner) {
        if (!(level instanceof ServerLevel server)) return;
        long before = owner.energy().amount();
        boolean powered = level.hasNeighborSignal(pos);
        boolean active = owner.controller.active(powered);
        if (state.getValue(GrinderBlock.ACTIVE) != active) level.setBlock(pos, state.setValue(GrinderBlock.ACTIVE, active), 2);
        if (owner.controller.sweepDue(powered)) owner.sweep(server);
        DraconicNext.platform().pullItemEnergy(owner, 0, owner.inputEnergy(), owner.inputEnergy().limits().receive());
        if (before != owner.energy().amount()) owner.setChanged();
    }
    private void sweep(ServerLevel server) {
        AABB box = killBox();
        gatherExperience(server, box);
        var fake = DraconicNext.platform().grinderPlayer(server);
        fake.getAbilities().instabuild = false;
        fake.setPos(worldPosition.getX() + .5, worldPosition.getY() + .5, worldPosition.getZ() + .5);
        var source = server.damageSources().playerAttack(fake);
        var targets = server.getEntitiesOfClass(LivingEntity.class, box, target ->
                // Mobs only: an armor stand never dies and would take a strike and its energy every sweep.
                target instanceof net.minecraft.world.entity.Mob && target.isAlive() && !target.getType().builtInRegistryHolder().is(BLACKLIST) && !target.isInvulnerableTo(server, source));
        int kills = 0;
        if (!targets.isEmpty()) {
            float[] health = new float[targets.size()], absorption = new float[targets.size()];
            for (int i = 0; i < targets.size(); i++) {
                health[i] = Math.max(Float.MIN_NORMAL, targets.get(i).getHealth());
                absorption[i] = Math.max(0, targets.get(i).getAbsorptionAmount());
            }
            for (var strike : controller.planSweep(health, absorption)) {
                var target = targets.get(strike.target());
                if (!target.isAlive() || !target.hurtServer(server, source, strike.damage())) continue;
                controller.commit(strike);
                if (!target.isAlive()) kills++;
            }
        }
        lastKills = kills;
        controller.endSweep(kills);
    }
    /** Experience dropped in the work area is merged into orbs on top of the grinder. */
    private void gatherExperience(ServerLevel server, AABB box) {
        long total = 0;
        for (var orb : server.getEntitiesOfClass(ExperienceOrb.class, box, ExperienceOrb::isAlive)) {
            total += (long) orb.getValue() * Math.max(1, ((ExperienceOrbCountAccessor) (Object) orb).de$getCount());
            orb.discard();
        }
        if (total > 0) ExperienceOrb.award(server, Vec3.atCenterOf(worldPosition).add(0, .75, 0), (int) Math.min(Integer.MAX_VALUE, total));
    }
    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output); output.putLong("energy", energy().amount());
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        energy().restore(new EnergyState(Math.clamp(input.getLongOr("energy", 0), 0, energy().limits().capacity()), energy().limits()));
    }
}
