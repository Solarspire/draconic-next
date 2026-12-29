package net.solarspire.draconicnext.core;

import net.solarspire.draconicnext.api.CoreFactory;
import net.solarspire.draconicnext.api.energy.EnergyLimits;
import net.solarspire.draconicnext.api.energy.EnergyStore;
import net.solarspire.draconicnext.api.energy.CapacitorRules;
import net.solarspire.draconicnext.core.energy.CapacitorEngine;
import net.solarspire.draconicnext.api.energy.EnergyCoreController;
import net.solarspire.draconicnext.core.energy.EnergyCoreEngine;
import net.solarspire.draconicnext.api.fusion.FusionController;
import net.solarspire.draconicnext.core.energy.LongEnergyStore;
import net.solarspire.draconicnext.core.energy.EnergyTransfer;
import net.solarspire.draconicnext.core.fusion.FusionEngine;
import net.solarspire.draconicnext.api.crystal.CrystalController;
import net.solarspire.draconicnext.api.crystal.GridPosition;
import net.solarspire.draconicnext.core.energy.RelayCrystal;
import net.solarspire.draconicnext.api.reactor.ReactorController;
import net.solarspire.draconicnext.core.reactor.ReactorSimulation;
import net.solarspire.draconicnext.core.fusion.IngredientMatcher;
import net.solarspire.draconicnext.api.machine.GeneratorController;
import net.solarspire.draconicnext.core.machine.GeneratorEngine;
import net.solarspire.draconicnext.api.world.OreRules;
import net.solarspire.draconicnext.core.world.DraconiumOreRules;
import net.solarspire.draconicnext.api.machine.RedstoneRules;
import net.solarspire.draconicnext.core.machine.RedstoneEngine;

public final class JavaCoreFactory implements CoreFactory {
    private final CapacitorRules capacitors = new CapacitorEngine();
    @Override public CapacitorRules capacitorRules() { return capacitors; }
    @Override public EnergyCoreController createEnergyCore(int tier, boolean hardMode) { return new EnergyCoreEngine(tier, hardMode, EnergyCoreEngine.CAPACITY); }
    @Override public EnergyCoreController createEnergyCore(int tier, boolean hardMode, long[] capacities) { return new EnergyCoreEngine(tier, hardMode, capacities); }
    private final OreRules ores = new DraconiumOreRules();
    private final RedstoneRules redstone = new RedstoneEngine();
    @Override public RedstoneRules redstoneRules() { return redstone; }
    private final net.solarspire.draconicnext.api.machine.ParticleRules particles = new net.solarspire.draconicnext.core.machine.ParticleEngine();
    @Override public net.solarspire.draconicnext.api.machine.ParticleRules particleRules() { return particles; }
    @Override public OreRules oreRules() { return ores; }
    @Override public EnergyStore createEnergyStore(EnergyLimits limits) { return new LongEnergyStore(limits); }
    @Override public long transferEnergy(EnergyStore source, EnergyStore target, long limit, boolean simulate) { return EnergyTransfer.move(source, target, limit, simulate); }
    private final net.solarspire.draconicnext.api.fusion.FusionRules fusionRules = new net.solarspire.draconicnext.core.fusion.FusionRulesEngine();
    @Override public net.solarspire.draconicnext.api.fusion.FusionRules fusionRules() { return fusionRules; }
    @Override public FusionController createFusionController() { return new FusionEngine(fusionRules); }
    @Override public GeneratorController createGenerator() { return new GeneratorEngine(); }
    @Override public net.solarspire.draconicnext.api.machine.GrinderController createGrinder(int energyPerHealth) {
        return new net.solarspire.draconicnext.core.machine.GrinderEngine(energyPerHealth);
    }
    @Override public net.solarspire.draconicnext.api.machine.FlowGateController createFlowGate() {
        return new net.solarspire.draconicnext.core.machine.FlowGateEngine();
    }
    @Override public CrystalController createRelay(GridPosition position, int tier) { return new RelayCrystal(position, tier, false); }
    @Override public CrystalController createDirectCrystal(GridPosition position, int tier) { return new RelayCrystal(position, tier, true); }
    @Override public ReactorController createReactor(double outputMultiplier, double fuelUsageMultiplier) {
        return new ReactorSimulation(outputMultiplier, fuelUsageMultiplier);
    }
    @Override public net.solarspire.draconicnext.api.reactor.ExplosionPlan planReactorExplosion(
            net.solarspire.draconicnext.api.reactor.ExplosionPlan.Spec spec, net.solarspire.draconicnext.api.reactor.ExplosionPlan.BlockProbe probe) {
        return new net.solarspire.draconicnext.core.reactor.BlastLattice(spec, probe);
    }
    @Override public int[] matchFusionIngredients(boolean[][] compatible) { return IngredientMatcher.match(compatible); }
    private final net.solarspire.draconicnext.api.guardian.GuardianRules guardianRules = new net.solarspire.draconicnext.core.guardian.GuardianRulesEngine();
    @Override public net.solarspire.draconicnext.api.guardian.GuardianRules guardianRules() { return guardianRules; }
    @Override public net.solarspire.draconicnext.api.guardian.GuardianController createGuardianController(
            net.solarspire.draconicnext.api.guardian.GuardianSettings settings, long seed) {
        return new net.solarspire.draconicnext.core.guardian.GuardianBrain(settings, seed);
    }
    @Override public net.solarspire.draconicnext.api.guardian.GuardianSpawnSequence createGuardianSpawnSequence() {
        return new net.solarspire.draconicnext.core.guardian.GuardianSpawnEngine();
    }
    private final net.solarspire.draconicnext.api.world.WorldgenRules worldgen = new net.solarspire.draconicnext.core.world.ChaosWorldgenEngine();
    @Override public net.solarspire.draconicnext.api.world.WorldgenRules worldgenRules() { return worldgen; }
    @Override public boolean linkRelays(CrystalController first, CrystalController second) {
        return net.solarspire.draconicnext.core.energy.CrystalNetwork.toggleLink(first, second);
    }
    @Override public net.solarspire.draconicnext.api.crystal.WirelessCrystalController createWirelessCrystal(GridPosition position, int tier, long capacity, long maxTransfer) {
        return new net.solarspire.draconicnext.core.energy.WirelessCrystal(position, tier, capacity, maxTransfer);
    }
    private final net.solarspire.draconicnext.api.tools.ToolRules toolRules = new net.solarspire.draconicnext.core.tools.ToolEngine();
    @Override public net.solarspire.draconicnext.api.tools.ToolRules toolRules() { return toolRules; }
    private final net.solarspire.draconicnext.api.machines.MachineRules machineRules = new net.solarspire.draconicnext.core.machines.MachineRulesEngine();
    @Override public net.solarspire.draconicnext.api.machines.MachineRules machineRules() { return machineRules; }
    private final net.solarspire.draconicnext.api.transport.TransportRules transportRules = new net.solarspire.draconicnext.core.transport.TransportEngine();
    @Override public net.solarspire.draconicnext.api.transport.TransportRules transportRules() { return transportRules; }
    private final net.solarspire.draconicnext.api.armor.ArmorRules armorRules = new net.solarspire.draconicnext.core.armor.ArmorEngine();
    @Override public net.solarspire.draconicnext.api.armor.ArmorRules armorRules() { return armorRules; }
}
