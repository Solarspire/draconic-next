package net.solarspire.draconicnext.api;

import net.solarspire.draconicnext.api.energy.EnergyLimits;
import net.solarspire.draconicnext.api.energy.EnergyStore;
import net.solarspire.draconicnext.api.energy.CapacitorRules;
import net.solarspire.draconicnext.api.energy.EnergyCoreController;
import net.solarspire.draconicnext.api.fusion.FusionController;
import net.solarspire.draconicnext.api.crystal.CrystalController;
import net.solarspire.draconicnext.api.crystal.GridPosition;
import net.solarspire.draconicnext.api.reactor.ReactorController;
import net.solarspire.draconicnext.api.machine.GeneratorController;
import net.solarspire.draconicnext.api.world.OreRules;
import net.solarspire.draconicnext.api.machine.RedstoneRules;

/** The replaceable gameplay engine. Select an implementation during loader bootstrap. */
public interface CoreFactory {
    EnergyStore createEnergyStore(EnergyLimits limits);
    CapacitorRules capacitorRules();
    EnergyCoreController createEnergyCore(int tier, boolean hardMode);
    /** An energy core whose tiers hold {@code capacities} (one entry per tier, all positive) instead of the default amounts. */
    EnergyCoreController createEnergyCore(int tier, boolean hardMode, long[] capacities);
    long transferEnergy(EnergyStore source, EnergyStore target, long limit, boolean simulate);
    default long transferEnergy(EnergyStore source, EnergyStore target, long limit) { return transferEnergy(source, target, limit, false); }
    /** Fusion craft state machine for one crafting core (docs/next/fusion.md). */
    FusionController createFusionController();
    /** Fusion placement, charging, timing and comparator rules. */
    net.solarspire.draconicnext.api.fusion.FusionRules fusionRules();
    GeneratorController createGenerator();
    net.solarspire.draconicnext.api.machine.GrinderController createGrinder(int energyPerHealth);
    net.solarspire.draconicnext.api.machine.FlowGateController createFlowGate();
    OreRules oreRules();
    RedstoneRules redstoneRules();
    net.solarspire.draconicnext.api.machine.ParticleRules particleRules();
    CrystalController createRelay(GridPosition position, int tier);
    /** Direct (I/O) crystal: relay balancing with the direct crystal link limits. */
    CrystalController createDirectCrystal(GridPosition position, int tier);
    /** Toggles a reciprocal crystal link; the link may span the larger range of the two ends. */
    boolean linkRelays(CrystalController first, CrystalController second);
    ReactorController createReactor(double outputMultiplier, double fuelUsageMultiplier);
    /** Plans the large reactor detonation incrementally through a read-only world probe (docs/next/explosion.md). */
    net.solarspire.draconicnext.api.reactor.ExplosionPlan planReactorExplosion(net.solarspire.draconicnext.api.reactor.ExplosionPlan.Spec spec,
            net.solarspire.draconicnext.api.reactor.ExplosionPlan.BlockProbe probe);
    /** Maps recipe ingredients to distinct slots, or returns null when no complete matching exists. */
    int[] matchFusionIngredients(boolean[][] compatible);
    /** Chaos island, ender comet, guardian obelisk and island collapse shape math. */
    net.solarspire.draconicnext.api.world.WorldgenRules worldgenRules();
    /** Wireless energy crystal; capacity and per-device transfer come from configuration. */
    net.solarspire.draconicnext.api.crystal.WirelessCrystalController createWirelessCrystal(GridPosition position, int tier, long capacity, long maxTransfer);
    /** Wyvern/draconic tool formulas and the shared upgrade-key rules. */
    net.solarspire.draconicnext.api.tools.ToolRules toolRules();
    /** Draconium chest furnace, stabilized spawner, soul drop, entity detector and celestial manipulator rules. */
    net.solarspire.draconicnext.api.machines.MachineRules machineRules();
    /** Dislocator trip costs, destination lists, receptacle portals, pedestals, magnets and the manipulator ritual. */
    net.solarspire.draconicnext.api.transport.TransportRules transportRules();
    /** Stateless chaos guardian fight rules (arena geometry, music, crystal wards, bolt, laser and attack sizing). */
    net.solarspire.draconicnext.api.guardian.GuardianRules guardianRules();
    /** Per-guardian tempo planner and aegis (shield/health) damage pipeline. */
    net.solarspire.draconicnext.api.guardian.GuardianController createGuardianController(
            net.solarspire.draconicnext.api.guardian.GuardianSettings settings, long seed);
    /** Summoning sequence state machine for one fight. */
    net.solarspire.draconicnext.api.guardian.GuardianSpawnSequence createGuardianSpawnSequence();
    /** Wyvern/Draconic armor shields, movement boosts and bow formulas. */
    net.solarspire.draconicnext.api.armor.ArmorRules armorRules();
}
