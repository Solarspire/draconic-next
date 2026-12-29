package net.solarspire.draconicnext.api.contract;

import net.solarspire.draconicnext.api.CoreFactory;
import net.solarspire.draconicnext.api.CoreFactories;
import net.solarspire.draconicnext.api.energy.*;
import net.solarspire.draconicnext.api.fusion.*;
import java.math.BigInteger;
import java.util.Random;
import net.solarspire.draconicnext.api.crystal.*;
import java.util.List;
import net.solarspire.draconicnext.api.reactor.*;
import net.solarspire.draconicnext.api.machines.MachineRules;
import net.solarspire.draconicnext.api.guardian.GuardianTimeline;

/** Dependency-free executable checks. Run with :core:contractTest. */
public final class CoreContractTest {
    private static int checks;

    public static void main(String[] args) {
        CoreFactory factory = CoreFactories.load();
        require(factory != null, "Packaged core must be discoverable through stable API");
        checkWorldgen(factory);
        checkTools(factory);
        checkArmor(factory);
        checkFlowGate(factory);
        checkTransport(factory);
        checkMachines(factory);
        System.setProperty(CoreFactories.CORE_PROPERTY, "missing.Core");
        fails(IllegalStateException.class, CoreFactories::load);
        System.clearProperty(CoreFactories.CORE_PROPERTY);
        var particleDefaults = net.solarspire.draconicnext.api.machine.ParticleSettings.DEFAULT;
        var particleRules = factory.particleRules();
        require(particleRules.enabled(false, true) && !particleRules.enabled(false, false)
                && particleRules.enabled(true, false) && !particleRules.enabled(true, true), "Particle generator normal and inverted redstone rules");
        var particleLow = particleRules.sample(particleDefaults, () -> 0);
        equal(0, particleLow.argb()); equal(20, particleLow.life());
        require(particleLow.x() == -1 && particleLow.motionX() == -.1 && particleLow.scale() == 0, "Particle sampling lower bounds");
        var particleHigh = particleRules.sample(particleDefaults, () -> Math.nextDown(1d));
        equal(-1, particleHigh.argb()); equal(40, particleHigh.life());
        require(particleHigh.x() <= 1 && particleHigh.motionX() <= .1 && particleHigh.scale() <= 10, "Particle sampling upper bounds");
        fails(IllegalArgumentException.class, () -> particleRules.sample(particleDefaults, () -> Double.NaN));
        fails(IllegalArgumentException.class, () -> particleRules.sample(particleDefaults, () -> 1));
        fails(IllegalArgumentException.class, () -> new net.solarspire.draconicnext.api.machine.ParticleSettings(particleDefaults.ranges(), 0, 0, false));
        fails(IllegalArgumentException.class, () -> new net.solarspire.draconicnext.api.machine.ParticleSettings(particleDefaults.ranges(), 1, 5, false));
        fails(IllegalArgumentException.class, () -> new net.solarspire.draconicnext.api.machine.ParticleSettings.Range(0, -1));
        checkEnergyCore(factory);
        checkCapacitors(factory);
        checkOreRules(factory);
        for (int power = 0; power < 15; power++) {
            equal(power, factory.redstoneRules().adjustPotentiometer(factory.redstoneRules().adjustPotentiometer(power, false), true));
        }
        equal(15, factory.redstoneRules().adjustPotentiometer(15, false));
        equal(0, factory.redstoneRules().adjustPotentiometer(0, true));
        require(factory.redstoneRules().rainSensor(true, true) && !factory.redstoneRules().rainSensor(false, true)
                && !factory.redstoneRules().rainSensor(true, false), "Rain sensor needs rain actually falling on it");
        fails(IllegalArgumentException.class, () -> factory.redstoneRules().adjustPotentiometer(16, false));
        EnergyStore source = factory.createEnergyStore(new EnergyLimits(Long.MAX_VALUE));
        EnergyStore target = factory.createEnergyStore(new EnergyLimits(Long.MAX_VALUE));
        equal(Long.MAX_VALUE, source.insert(Long.MAX_VALUE, false));
        equal(0, source.insert(1, false));
        equal(Long.MAX_VALUE, source.extract(Long.MAX_VALUE, true));
        equal(Long.MAX_VALUE, source.amount());
        equal(Long.MAX_VALUE, factory.transferEnergy(source, target, Long.MAX_VALUE, true));
        equal(0, target.amount());
        equal(Long.MAX_VALUE, factory.transferEnergy(source, target, Long.MAX_VALUE, false));
        equal(0, source.amount());
        equal(Long.MAX_VALUE, target.amount());
        equal(0, factory.transferEnergy(target, target, Long.MAX_VALUE, false));
        EnergyState saved = target.snapshot();
        target.configure(new EnergyLimits(7, 2, 3));
        equal(7, target.amount());
        equal(3, target.extract(5, false));
        target.restore(saved);
        equal(Long.MAX_VALUE, target.amount());
        fails(IllegalArgumentException.class, () -> target.insert(-1, false));
        fails(IllegalArgumentException.class, () -> new EnergyState(2, 0, new EnergyLimits(1)));
        fails(IllegalArgumentException.class, () -> new EnergyState(2, new EnergyLimits(1)));

        Random random = new Random(262);
        for (int i = 0; i < 2000; i++) {
            source.configure(new EnergyLimits(Long.MAX_VALUE, random.nextLong(Long.MAX_VALUE), random.nextLong(Long.MAX_VALUE)));
            target.configure(new EnergyLimits(Long.MAX_VALUE, random.nextLong(Long.MAX_VALUE), random.nextLong(Long.MAX_VALUE)));
            BigInteger before = total(source, target);
            factory.transferEnergy(target, source, random.nextLong(Long.MAX_VALUE), false);
            require(before.equals(total(source, target)), "Transfers must conserve energy near long bounds");
            require(source.amount() >= 0 && target.amount() >= 0, "Energy must remain non-negative");
        }
        long[] forwardedUsage = {0};
        EnergyStore inconsistent = new EnergyStore() {
            long amount;
            public long amount() { return amount; }
            public EnergyLimits limits() { return new EnergyLimits(Long.MAX_VALUE); }
            public long insert(long request, boolean simulate) { if (!simulate) { amount += request / 2; forwardedUsage[0] += request / 2; return request / 2; } return request; }
            public long extract(long request, boolean simulate) { return 0; }
            public EnergyState snapshot() { return new EnergyState(amount, limits()); }
            public void restore(EnergyState state) { amount = state.amount(); }
            public Runnable rollbackPoint() {
                var point = EnergyStore.super.rollbackPoint(); long usage = forwardedUsage[0];
                return () -> { point.run(); forwardedUsage[0] = usage; };
            }
            public void configure(EnergyLimits limits) { throw new UnsupportedOperationException(); }
        };
        source.configure(new EnergyLimits(Long.MAX_VALUE));
        source.insert(100, false);
        EnergyState before = source.snapshot();
        fails(IllegalStateException.class, () -> factory.transferEnergy(source, inconsistent, 100, false));
        require(before.equals(source.snapshot()), "Failed transfer must restore source");
        equal(0, inconsistent.amount());
        equal(0, forwardedUsage[0]);

        checkGenerator(factory);
        int[] matching = factory.matchFusionIngredients(new boolean[][]{{true, true}, {true, false}});
        require(matching != null && matching[0] == 1 && matching[1] == 0, "Overlapping ingredients must not fail through greedy allocation");
        require(factory.matchFusionIngredients(new boolean[][]{{true, false}, {true, false}}) == null, "One injector cannot satisfy two ingredients");
        fails(IllegalArgumentException.class, () -> factory.matchFusionIngredients(new boolean[][]{{true, false}}));
        checkFusionRules(factory);
        checkFusionLifecycle(factory);
        checkFusionAbortAndPersistence(factory);
        checkCrystalNetwork(factory);
        checkWirelessCrystal(factory);
        checkReactor(factory);
        checkReactorBlast(factory);
        checkGuardian(factory);
        System.out.println("Core contract checks passed: " + checks);
    }

    // region Energy core and crystal network (Draconic Next model, docs/next/energy-core.md, docs/next/energy-network.md)
    private static long count(EnergyCoreController core, EnergyCoreController.Material material) {
        return core.structure().stream().filter(r -> r.material() == material).count();
    }
    private static EnergyCoreState coreState(EnergyCoreController core, EnergyCoreController.Phase phase, long amount) {
        return new EnergyCoreState(EnergyCoreState.SCHEMA, core.tier(), phase, phase == EnergyCoreController.Phase.ONLINE ? EnergyCoreController.FORMING_TICKS : 0,
                new EnergyState(amount, core.energy().limits()));
    }
    private static void checkEnergyCore(CoreFactory factory) {
        long[] capacities = {30_000_000L, 240_000_000L, 1_800_000_000L, 12_000_000_000L, 90_000_000_000L, 640_000_000_000L, 4_800_000_000_000L, Long.MAX_VALUE};
        long[] draconium = {0, 6, 26, 54, 90, 150, 210, 786}, redstone = {0, 0, 0, 26, 80, 178, 328, 0};
        int[] extents = {0, 1, 1, 2, 3, 4, 5, 6}, stabilizers = {4, 4, 4, 4, 4, 4, 4, 4};
        for (int tier = 1; tier <= 8; tier++) {
            var core = factory.createEnergyCore(tier, false);
            equal(capacities[tier - 1], core.energy().limits().capacity());
            equal(capacities[tier - 1] / 200, core.bandwidth());
            equal(draconium[tier - 1], count(core, EnergyCoreController.Material.DRACONIUM));
            equal(redstone[tier - 1], count(core, EnergyCoreController.Material.REDSTONE));
            equal(tier == 8 ? 378 : 0, count(core, EnergyCoreController.Material.AWAKENED));
            equal(extents[tier - 1], core.extent());
            equal(core.structure().size(), core.structure().stream().map(EnergyCoreController.Requirement::offset).distinct().count());
            require(core.structure().stream().noneMatch(r -> r.offset().equals(new GridPosition(0, 0, 0))), "Core position cannot require a material block");
            for (int i = 1; i < core.structure().size(); i++) {
                var a = core.structure().get(i - 1).offset(); var b = core.structure().get(i).offset();
                require(a.x() * a.x() + a.y() * a.y() + a.z() * a.z() <= b.x() * b.x() + b.y() * b.y() + b.z() * b.z(), "Shell is ordered inside out");
            }
            var rule = core.stabilizerRule();
            require(rule.count() == stabilizers[tier - 1] && rule.large() == tier >= 6 && rule.minDistance() == extents[tier - 1] + 2
                    && rule.maxDistance() == rule.minDistance() + 8, "Stabilizer rule for tier " + tier);
            require(!core.activate(false) && core.phase() == EnergyCoreController.Phase.IDLE, "Activation requires a validated structure");
            require(core.activate(true) && core.phase() == EnergyCoreController.Phase.FORMING && !core.active(), "Activation starts forming");
            require(!core.selectTier(1) && !core.activate(true), "Forming core cannot change tier or restart");
            for (int t = 1; t < EnergyCoreController.FORMING_TICKS; t++) require(core.tick(true) == EnergyCoreController.Event.NONE, "Forming takes two seconds");
            require(core.tick(true) == EnergyCoreController.Event.FORMED && core.active() && core.formingProgress() == 1, "Forming completes once");
            require(core.tick(true) == EnergyCoreController.Event.NONE, "Online core reports formation once");
            long bandwidth = core.bandwidth();
            Runnable beforeInsert = core.energy().rollbackPoint();
            equal(bandwidth, core.energy().insert(Long.MAX_VALUE, false));
            equal(0, core.energy().insert(1, true));
            beforeInsert.run();
            equal(0, core.energy().amount());
            equal(bandwidth, core.energy().insert(Long.MAX_VALUE, true));
            core.energy().insert(Long.MAX_VALUE, false);
            core.tick(true);
            equal(Math.min(bandwidth, capacities[tier - 1] - bandwidth), core.energy().insert(Long.MAX_VALUE, false));
            core.restore(coreState(core, EnergyCoreController.Phase.ONLINE, capacities[tier - 1]));
            equal(15, core.signal());
            core.restore(coreState(core, EnergyCoreController.Phase.ONLINE, capacities[tier - 1] - 1));
            equal(14, core.signal());
            core.restore(coreState(core, EnergyCoreController.Phase.ONLINE, capacities[tier - 1] / 2));
            equal(8, core.signal());
            core.restore(coreState(core, EnergyCoreController.Phase.ONLINE, 1));
            equal(1, core.signal());
            core.restore(coreState(core, EnergyCoreController.Phase.ONLINE, capacities[tier - 1]));
            var saved = core.snapshot();
            var reloaded = factory.createEnergyCore(1, false); reloaded.restore(saved);
            require(reloaded.active() && reloaded.tier() == tier && reloaded.structure().equals(core.structure()), "Energy core survives snapshot reload");
            equal(capacities[tier - 1], reloaded.energy().amount());
            core.deactivate();
            require(core.phase() == EnergyCoreController.Phase.IDLE, "Deactivation returns to idle");
            if (tier > 1) require(!core.selectTier(1), "Tier reduction cannot discard charge");
            core.restore(coreState(core, EnergyCoreController.Phase.IDLE, 0));
            require(core.selectTier(1) && core.tier() == 1, "Empty idle core can change tier");
        }
        var forming = factory.createEnergyCore(3, false);
        forming.activate(true); forming.tick(true);
        require(forming.tick(false) == EnergyCoreController.Event.NONE && forming.phase() == EnergyCoreController.Phase.IDLE, "Failed check aborts forming");
        var hardCore = factory.createEnergyCore(8, true);
        equal(0, count(hardCore, EnergyCoreController.Material.REDSTONE));
        equal(492, count(hardCore, EnergyCoreController.Material.DRACONIUM));
        equal(672, count(hardCore, EnergyCoreController.Material.AWAKENED));
        equal(21, hardCore.pylonReach());
        fails(IllegalArgumentException.class, () -> factory.createEnergyCore(9, false));
        var custom = factory.createEnergyCore(2, false, new long[]{1_000, 2_000, 3_000, 4_000, 5_000, 6_000, 7_000, 8_000});
        equal(2_000, custom.energy().limits().capacity());
        equal(10, custom.bandwidth());
        require(custom.selectTier(8), "An empty custom core changes tier");
        equal(8_000, custom.energy().limits().capacity());
        fails(IllegalArgumentException.class, () -> factory.createEnergyCore(1, false, new long[]{1_000}));
        fails(IllegalArgumentException.class, () -> hardCore.restore(new EnergyCoreState(EnergyCoreState.SCHEMA, 8, EnergyCoreController.Phase.ONLINE,
                EnergyCoreController.FORMING_TICKS, new EnergyState(0, new EnergyLimits(1)))));
        fails(IllegalArgumentException.class, () -> new EnergyCoreState(1, 1, EnergyCoreController.Phase.IDLE, 0, new EnergyState(0, new EnergyLimits(1))));
        // Stabilizer search: equal distances along the axes, window from the shell; single blocks up to tier 5, formed
        // large stabilizers (rings lying across the line to the core) from tier 6.
        var small = factory.createEnergyCore(1, false);
        var single = EnergyCoreController.StabilizerKind.SINGLE;
        var world = new java.util.HashMap<GridPosition, EnergyCoreController.StabilizerKind>();
        EnergyCoreController.StabilizerProbe probe = offset -> world.getOrDefault(offset, EnergyCoreController.StabilizerKind.NONE);
        world.put(new GridPosition(5, 0, 0), single); world.put(new GridPosition(-5, 0, 0), single);
        require(small.locateStabilizers(probe).isEmpty(), "One axis is not enough: every tier takes four stabilizers");
        world.put(new GridPosition(0, 0, 5), single); world.put(new GridPosition(0, 0, -5), single);
        equal(4, small.locateStabilizers(probe).size());
        require(small.locateStabilizers(probe).getFirst().axis() == EnergyCoreController.Axis.X, "Four stabilizers around the X/Z plane");
        world.put(new GridPosition(5, 0, 0), EnergyCoreController.StabilizerKind.LARGE_X);
        require(small.locateStabilizers(probe).isEmpty(), "Tiers 1-5 reject formed large stabilizers");
        world.put(new GridPosition(5, 0, 0), single);
        world.remove(new GridPosition(-5, 0, 0)); world.put(new GridPosition(-6, 0, 0), single);
        require(small.locateStabilizers(probe).isEmpty(), "Stabilizers must be symmetric");
        world.clear(); world.put(new GridPosition(0, 1, 0), single); world.put(new GridPosition(0, -1, 0), single);
        require(small.locateStabilizers(probe).isEmpty(), "Stabilizers inside the gap do not count");
        var four = factory.createEnergyCore(3, false);
        world.clear();
        for (GridPosition p : List.of(new GridPosition(4, 0, 0), new GridPosition(-4, 0, 0), new GridPosition(0, 0, 4), new GridPosition(0, 0, -4))) world.put(p, single);
        equal(4, four.locateStabilizers(probe).size());
        var eight = factory.createEnergyCore(8, false);
        world.clear();
        for (var axis : List.of(EnergyCoreController.Axis.X, EnergyCoreController.Axis.Z)) for (int sign : new int[]{1, -1}) {
            var centre = axis == EnergyCoreController.Axis.X ? new GridPosition(8 * sign, 0, 0) : new GridPosition(0, 0, 8 * sign);
            world.put(centre, EnergyCoreController.StabilizerKind.large(axis));
        }
        equal(4, eight.locateStabilizers(probe).size());
        world.put(new GridPosition(8, 0, 0), single);
        require(eight.locateStabilizers(probe).isEmpty(), "Tiers 6-8 reject single stabilizers");
        world.put(new GridPosition(8, 0, 0), EnergyCoreController.StabilizerKind.LARGE_Y);
        require(eight.locateStabilizers(probe).isEmpty(), "A large stabilizer must face the core");
        world.put(new GridPosition(8, 0, 0), EnergyCoreController.StabilizerKind.MEMBER);
        require(eight.locateStabilizers(probe).isEmpty(), "A ring member on the axis spoils the ray");
        world.remove(new GridPosition(8, 0, 0)); world.put(new GridPosition(10, 0, 0), EnergyCoreController.StabilizerKind.LARGE_X);
        require(eight.locateStabilizers(probe).isEmpty(), "Large stabilizers must be symmetric too");
        // Ring forming: the centre and all eight ring blocks free, across any axis.
        var free = new java.util.HashSet<GridPosition>();
        var ringCentre = new GridPosition(3, 7, -2);
        free.add(ringCentre); free.addAll(EnergyCoreController.ring(ringCentre, EnergyCoreController.Axis.Y));
        require(EnergyCoreController.completeRings(ringCentre, free::contains).equals(List.of(EnergyCoreController.Axis.Y)), "A flat 3x3 forms across Y");
        free.addAll(EnergyCoreController.ring(ringCentre, EnergyCoreController.Axis.X));
        require(EnergyCoreController.completeRings(ringCentre, free::contains).equals(List.of(EnergyCoreController.Axis.X, EnergyCoreController.Axis.Y)), "Every complete orientation is offered");
        free.remove(new GridPosition(4, 7, -1));
        require(EnergyCoreController.completeRings(ringCentre, free::contains).equals(List.of(EnergyCoreController.Axis.X)), "A missing block breaks only its ring");
        free.remove(ringCentre);
        require(EnergyCoreController.completeRings(ringCentre, free::contains).isEmpty(), "A ring needs its centre");
    }
    private static void checkCrystalNetwork(CoreFactory factory) {
        CrystalController basic = factory.createRelay(new GridPosition(0, 64, 0), 0);
        CrystalController chaotic = factory.createRelay(new GridPosition(100, 64, 0), 3);
        equal(5_000_000, basic.energy().limits().capacity()); equal(50_000, basic.energy().limits().receive());
        equal(1_000_000_000, chaotic.energy().limits().capacity()); equal(24_000_000, chaotic.linkRate());
        require(factory.linkRelays(basic, chaotic), "The stronger crystal carries a long link");
        require(basic.links().contains(chaotic.position()) && chaotic.links().contains(basic.position()), "Links are reciprocal");
        int[] ranges = {32, 64, 128, 256}, machines = {16, 32, 64, 128}, reach = {128, 128, 128, 256};
        for (int tier = 0; tier < 4; tier++) {
            CrystalController near = factory.createRelay(new GridPosition(0, 0, 0), tier);
            require(!factory.linkRelays(near, factory.createRelay(new GridPosition(ranges[tier] + 1, 0, 0), tier)), "Link range ends at " + ranges[tier]);
            require(factory.linkRelays(near, factory.createRelay(new GridPosition(ranges[tier], 0, 0), tier)), "Links reach " + ranges[tier] + " blocks");
            var hub = factory.createWirelessCrystal(new GridPosition(0, 0, 0), tier, 1_000, 100);
            require(hub.maxReceivers() == machines[tier] && hub.receiverReach() == reach[tier], "Wireless limits of tier " + tier);
        }
        require(!factory.linkRelays(basic, basic), "Self-links are rejected");
        for (int i = 0; i < 100; i++) basic.energy().insert(50_000, false);
        equal(5_000_000, basic.energy().amount());
        CrystalState before = basic.snapshot();
        equal(0, basic.tick(position -> null));
        require(before.equals(basic.snapshot()), "Unloaded links retain state");
        long[] reported = {0};
        BigInteger sum = total(basic.energy(), chaotic.energy());
        equal(50_000, basic.tick(position -> chaotic, (target, moved) -> { require(target.equals(chaotic.position()), "Flow names the link"); reported[0] += moved; }));
        equal(50_000, reported[0]);
        require(sum.equals(total(basic.energy(), chaotic.energy())), "Pouring conserves energy");
        equal(0, chaotic.tick(position -> basic));
        require(factory.linkRelays(basic, chaotic) && basic.links().isEmpty() && chaotic.links().isEmpty(), "Second binder action unlinks both ends");
        // Pour model: half the surplus over the common level, split by need.
        CrystalController a = factory.createRelay(new GridPosition(0, 0, 0), 3), b = factory.createRelay(new GridPosition(5, 0, 0), 3), c = factory.createRelay(new GridPosition(0, 0, 5), 3);
        require(factory.linkRelays(a, b) && factory.linkRelays(a, c), "Pour test links");
        a.energy().restore(new EnergyState(1_000_000_000, a.energy().limits()));
        b.energy().restore(new EnergyState(900_000_000, b.energy().limits()));
        c.energy().restore(new EnergyState(920_000_000, c.energy().limits()));
        java.util.function.Function<GridPosition, CrystalController> resolve = p -> p.equals(b.position()) ? b : p.equals(c.position()) ? c : p.equals(a.position()) ? a : null;
        // Common level (1 + 0.9 + 0.92) / 3 = 0.94: surplus 60 M, half of it poured, split by need (b capped at the 24 M link rate).
        long moved = a.tick(resolve);
        require(moved > 29_900_000 && moved <= 30_000_000, "Half the surplus is poured: " + moved);
        require(b.energy().amount() - 900_000_000 > c.energy().amount() - 920_000_000, "The lower vessel receives more");
        CrystalController d = factory.createRelay(new GridPosition(0, 5, 0), 3);
        require(factory.linkRelays(a, d), "Pour test link");
        d.energy().restore(new EnergyState(990_000_000, d.energy().limits()));
        long before4 = d.energy().amount();
        a.tick(p -> p.equals(d.position()) ? d : resolve.apply(p));
        require(d.energy().amount() == before4, "Vessels above the common level receive nothing");
        CrystalController equalA = factory.createRelay(new GridPosition(0, 0, 0), 0), equalB = factory.createRelay(new GridPosition(3, 0, 0), 0);
        factory.linkRelays(equalA, equalB);
        equalA.energy().restore(new EnergyState(2_500_000, equalA.energy().limits()));
        equalB.energy().restore(new EnergyState(2_500_000, equalB.energy().limits()));
        java.util.function.Function<GridPosition, CrystalController> pair = p -> p.equals(equalB.position()) ? equalB : p.equals(equalA.position()) ? equalA : null;
        equal(0, equalA.tick(pair));
        equalB.setRole(CrystalController.Role.SINK);
        require(equalB.pressure() == 0.25 && equalA.tick(pair) > 0, "Sinks pull energy toward themselves");
        equalB.setRole(CrystalController.Role.RELAY);
        equalA.setRole(CrystalController.Role.SOURCE);
        equalB.energy().restore(new EnergyState(3_500_000, equalB.energy().limits()));
        require(equalA.tick(pair) > 0, "Sources shed charge into fuller relays");
        // Link limits and persistence.
        CrystalController relay = factory.createRelay(new GridPosition(0, 64, 0), 0);
        for (int i = 1; i <= 6; i++) require(relay.addLink(new GridPosition(i, 64, 0)), "Basic relay supports six links");
        require(!relay.addLink(new GridPosition(7, 64, 0)), "Relay link limit enforced");
        CrystalController direct = factory.createDirectCrystal(new GridPosition(0, 70, 0), 0);
        require(direct.addLink(new GridPosition(1, 70, 0)) && !direct.addLink(new GridPosition(2, 70, 0)), "Basic direct crystal supports one link");
        CrystalState full = relay.snapshot();
        fails(IllegalArgumentException.class, () -> relay.restore(new CrystalState(CrystalState.SCHEMA, relay.position(), 0,
                new EnergyState(0, relay.energy().limits()), List.of(relay.position()))));
        require(full.equals(relay.snapshot()), "Malformed persistence must not partly restore state");
        fails(IllegalArgumentException.class, () -> new CrystalState(1, relay.position(), 0, new EnergyState(0, new EnergyLimits(1)), List.of()));
        equal(0, CrystalController.flowLevel(0.5, 50_000));
        equal(15, CrystalController.flowLevel(50_000, 50_000));
        require(CrystalController.flowLevel(1, 50_000) == 1 && CrystalController.flowLevel(500, 50_000) < CrystalController.flowLevel(5_000, 50_000), "Flow level is a rising log scale");
    }
    private static void checkWirelessCrystal(CoreFactory factory) {
        var wireless = factory.createWirelessCrystal(new GridPosition(0, 64, 0), 0, 1_000, 100);
        require(wireless.role() == CrystalController.Role.SINK && wireless.maxLinks() == 2 && wireless.maxReceivers() == 16, "Basic wireless crystal limits");
        wireless.setInputMode(true);
        require(wireless.role() == CrystalController.Role.SOURCE, "Input mode makes the crystal a source");
        wireless.setInputMode(false);
        require(wireless.toggleReceiver(new GridPosition(129, 64, 0), 1) == WirelessCrystalController.ReceiverLink.OUT_OF_RANGE, "Receiver reach is 128 blocks");
        require(wireless.toggleReceiver(new GridPosition(128, 64, 0), 1) == WirelessCrystalController.ReceiverLink.LINKED
                && wireless.toggleReceiver(new GridPosition(128, 64, 0), 1) == WirelessCrystalController.ReceiverLink.UNLINKED, "A receiver at full reach links");
        for (int i = 1; i <= 16; i++) require(wireless.toggleReceiver(new GridPosition(i, 64, 0), 1) == WirelessCrystalController.ReceiverLink.LINKED, "Receiver links");
        require(wireless.toggleReceiver(new GridPosition(17, 64, 0), 1) == WirelessCrystalController.ReceiverLink.LIMIT_REACHED, "Receiver limit");
        require(!wireless.canLink(new GridPosition(1, 64, 0)), "A receiver cannot also be a crystal link");
        require(wireless.toggleReceiver(new GridPosition(16, 64, 0), 1) == WirelessCrystalController.ReceiverLink.UNLINKED, "Second bind unlinks the receiver");
        equal(84, wireless.share(250, 3)); equal(100, wireless.share(1_000, 2)); equal(0, wireless.share(0, 1)); equal(1, wireless.share(1, 5));
        var order0 = wireless.due(0); var order1 = wireless.due(1);
        require(order0.size() == 15 && order1.getFirst().equals(order0.get(1)), "Service order rotates every tick");
        var device = new GridPosition(1, 64, 0);
        wireless.reportTransfer(device, 10, 0);
        require(wireless.due(11).stream().noneMatch(r -> r.position().equals(device)) && wireless.due(12).stream().anyMatch(r -> r.position().equals(device)), "Idle devices back off");
        wireless.reportTransfer(device, 12, 0);
        require(wireless.due(15).stream().noneMatch(r -> r.position().equals(device)) && wireless.due(16).stream().anyMatch(r -> r.position().equals(device)), "Back-off doubles");
        wireless.reportTransfer(device, 16, 40);
        require(wireless.due(17).stream().anyMatch(r -> r.position().equals(device)), "A transfer resets the back-off");
        var far = new GridPosition(2, 64, 0);
        wireless.reportUnloaded(far, 20);
        require(wireless.due(83).stream().noneMatch(r -> r.position().equals(far)) && wireless.due(84).stream().anyMatch(r -> r.position().equals(far)), "Unloaded devices wait 64 ticks");
        var broken = new GridPosition(3, 64, 0);
        require(!wireless.reportInvalid(broken, 100) && !wireless.reportInvalid(broken, 699) && wireless.reportInvalid(broken, 700), "Invalid devices drop after 30 seconds");
        for (int t = 0; t < 200; t++) wireless.reportTransfer(device, 100 + t, 100);
        require(wireless.averageTransfer(device) >= 99 && wireless.flowLevel(device) == 15, "Moving average and flow level follow transfers");
        var saved = wireless.wirelessSnapshot();
        var copy = factory.createWirelessCrystal(new GridPosition(0, 64, 0), 0, 1_000, 100);
        copy.restoreWireless(saved);
        require(copy.receivers().equals(wireless.receivers()) && !copy.inputMode(), "Wireless state survives reload");
        fails(IllegalArgumentException.class, () -> copy.restoreWireless(new WirelessState(WirelessState.SCHEMA,
                new CrystalState(CrystalState.SCHEMA, copy.position(), 0, copy.energy().snapshot(), List.of(device)), copy.receivers(), false)));
        require(copy.receivers().equals(wireless.receivers()), "Rejected wireless restore leaves state unchanged");
    }
    // endregion

    // region Reactor (Draconic Next model, docs/next/reactor.md)
    private static ReactorController reactor(CoreFactory factory, ReactorPhase phase, double fuel, double chaos, double temperature,
            double stress, double field, double fill) {
        var reactor = factory.createReactor(1, 1);
        boolean buffers = phase != ReactorPhase.COLD && phase != ReactorPhase.INVALID;
        double maxField = buffers ? 1_000_000 : 0;
        long maxReservoir = buffers ? 1_000_000 : 0;
        reactor.restore(new ReactorState(ReactorState.SCHEMA, phase, phase != ReactorPhase.INVALID, false, fuel, chaos, temperature,
                phase == ReactorPhase.RUNNING ? 1 : 0, 1, stress, maxField * field, maxField, (long) (maxReservoir * fill), maxReservoir));
        return reactor;
    }
    private static ReactorController.Tick feed(ReactorController reactor, boolean inject, boolean extract) {
        if (inject) reactor.inject(Long.MAX_VALUE, false);
        if (extract) reactor.extract(Long.MAX_VALUE, false);
        return reactor.tick();
    }
    /** Primes and ignites a formed reactor with an unlimited power supply. */
    private static ReactorController online(CoreFactory factory, double fuel, double drive, boolean failSafe) {
        var reactor = factory.createReactor(1, 1);
        reactor.setStructureValid(true);
        reactor.setFuel(fuel, 0);
        reactor.setDrive(drive);
        reactor.setFailSafe(failSafe);
        require(reactor.charge(), "Fuelled reactor primes");
        for (int tick = 0; tick < 20 * 120 && !reactor.canActivate(); tick++) feed(reactor, true, true);
        require(reactor.activate(), "Primed reactor ignites");
        return reactor;
    }
    /** Runs until containment fails or the limit; returns the failure tick or -1. */
    private static int runUntilFailure(ReactorController reactor, int ticks, boolean inject, boolean extract) {
        for (int tick = 0; tick < ticks; tick++) if (feed(reactor, inject, extract).containmentFailed()) return tick;
        return -1;
    }
    private static void checkFusionRules(CoreFactory factory) {
        FusionRules rules = factory.fusionRules();
        equal(16, rules.maxReach());
        equal(6, rules.reach(0)); equal(16, rules.reach(3));
        require(rules.inFocus(0, 2, 1, -1), "Basic injector reaches a core two blocks ahead with one block of offset");
        require(!rules.inFocus(0, 1, 0, 0), "A core directly against the injector is out of focus");
        require(!rules.inFocus(0, 7, 0, 0) && rules.inFocus(1, 7, 0, 0), "Reach grows with injector tier");
        require(rules.inFocus(3, 16, 5, -5) && !rules.inFocus(3, 16, 6, 0), "Focus cone widens with distance");
        require(!rules.inFocus(3, 3, 2, 0) && rules.inFocus(3, 4, 2, 0), "Focus cone is narrow close to the injector");
        require(!rules.inFocus(3, -4, 0, 0), "A core behind the injector is out of focus");
        equal(4_000, rules.intakeRate(0)); equal(864_000, rules.intakeRate(3));
        long total = 0;
        for (int i = 0; i < 7; i++) total += rules.share(100, 7, i);
        equal(100, total); equal(15, rules.share(100, 7, 0)); equal(14, rules.share(100, 7, 6));
        long big = 0;
        for (int i = 0; i < 3; i++) big = Math.addExact(big, rules.share(Long.MAX_VALUE, 3, i));
        equal(Long.MAX_VALUE, big);
        equal(60, rules.fusingTicks(0, 0)); equal(160, rules.fusingTicks(3, 3));
        equal(96, rules.fusingTicks(2, 3)); equal(40, rules.fusingTicks(0, 3));
        fails(IllegalArgumentException.class, () -> rules.fusingTicks(2, 1));
        equal(0, rules.comparator(FusionController.Phase.IDLE, 0, false, false));
        equal(1, rules.comparator(FusionController.Phase.IDLE, 0, false, true));
        equal(15, rules.comparator(FusionController.Phase.IDLE, 0, true, true));
        equal(2, rules.comparator(FusionController.Phase.CHARGING, 0, true, false));
        equal(8, rules.comparator(FusionController.Phase.CHARGING, 1, false, false));
        equal(9, rules.comparator(FusionController.Phase.FUSING, 0, false, false));
        equal(14, rules.comparator(FusionController.Phase.FUSING, 1, false, false));
    }
    private static void checkFusionLifecycle(CoreFactory factory) {
        FusionController fusion = factory.createFusionController();
        require(fusion.tick(new long[0]).phase() == FusionController.Phase.IDLE, "Idle fusion stays idle");
        fails(IllegalArgumentException.class, () -> new FusionPlan("draconicnext:test", 100, 2, 2, 1));
        fusion.start(new FusionPlan("draconicnext:test", 1_000, 3, 0, 0));
        fails(IllegalStateException.class, () -> fusion.start(new FusionPlan("draconicnext:test", 1_000, 3, 0, 0)));
        equal(334, fusion.share(0)); equal(333, fusion.share(2));
        fails(IllegalArgumentException.class, () -> fusion.tick(new long[]{1, 2}));
        require(fusion.tick(new long[]{334, 333, 100}).phase() == FusionController.Phase.CHARGING, "Fusing waits for every share");
        require(Math.abs(fusion.progress(new long[]{334, 333, 100}) - 0.767) < 1e-9, "Charging progress is the charged fraction");
        require(Math.abs(fusion.progress(new long[]{9_999, 0, 0}) - 0.334) < 1e-9, "Surplus charge does not count twice");
        var start = fusion.tick(new long[]{334, 333, 333});
        require(start.phase() == FusionController.Phase.FUSING && start.drain()[0] == 0, "Full shares begin fusing without drain");
        equal(60, fusion.fusingTicks());
        long[] charges = {334, 333, 333};
        int ticks = 0;
        FusionController.Step step;
        do {
            step = fusion.tick(charges.clone());
            for (int i = 0; i < 3; i++) charges[i] -= step.drain()[i];
            ticks++;
        } while (step.phase() == FusionController.Phase.FUSING);
        equal(60, ticks);
        require(step.phase() == FusionController.Phase.READY, "Fusing ends ready");
        require(charges[0] == 0 && charges[1] == 0 && charges[2] == 0, "Fusing drains exactly each share");
        equal(1, Math.round(fusion.progress(charges)));
        fusion.complete();
        require(fusion.phase() == FusionController.Phase.IDLE && fusion.plan() == null, "Fusion commits once");
        fails(IllegalStateException.class, fusion::complete);
        FusionController huge = factory.createFusionController();
        huge.start(new FusionPlan("draconicnext:test", Long.MAX_VALUE, 2, 3, 3));
        long[] full = {huge.share(0), huge.share(1)};
        huge.tick(full);
        long drained = 0;
        while (huge.phase() == FusionController.Phase.FUSING) {
            var s = huge.tick(full.clone());
            for (int i = 0; i < 2; i++) { full[i] -= s.drain()[i]; drained = Math.addExact(drained, s.drain()[i]); }
        }
        equal(Long.MAX_VALUE, drained);
    }
    private static void checkFusionAbortAndPersistence(CoreFactory factory) {
        FusionController fusion = factory.createFusionController();
        fusion.start(new FusionPlan("draconicnext:test", 4_000, 2, 1, 2));
        equal(72, fusion.fusingTicks());
        long[] charges = {2_000, 2_000};
        fusion.tick(charges);
        long spent = 0;
        for (int i = 0; i < 36; i++) {
            var step = fusion.tick(charges.clone());
            for (int j = 0; j < 2; j++) { charges[j] -= step.drain()[j]; spent += step.drain()[j]; }
        }
        equal(2_000, spent);
        FusionState saved = fusion.snapshot();
        require(saved.phase() == FusionController.Phase.FUSING && saved.ticks() == 36, "Snapshot captures fusing time");
        fusion.abort();
        require(fusion.phase() == FusionController.Phase.IDLE && fusion.snapshot().equals(FusionState.IDLE), "Abort returns to idle");
        fusion.restore(saved);
        require(fusion.snapshot().equals(saved), "Restore reproduces the snapshot");
        fails(IllegalArgumentException.class, () -> fusion.restore(new FusionState(saved.plan(), FusionController.Phase.FUSING, 73)));
        fails(IllegalArgumentException.class, () -> new FusionState(1, null, FusionController.Phase.IDLE, 0));
        fails(IllegalArgumentException.class, () -> new FusionState(saved.plan(), FusionController.Phase.CHARGING, 3));
        fails(IllegalArgumentException.class, () -> new FusionState(null, FusionController.Phase.CHARGING, 0));
        fails(IllegalStateException.class, fusion::complete);
    }
    private static void checkGenerator(CoreFactory factory) {
        var generator = factory.createGenerator();
        equal(200_000, generator.energy().limits().capacity()); equal(4_000, generator.energy().limits().extract());
        require(generator.needsFuel(false) && !generator.needsFuel(true), "Redstone prevents generator refuelling");
        generator.refuel(7);
        fails(IllegalStateException.class, () -> generator.refuel(5));
        equal(60, generator.tick(false));
        equal(25, generator.heat());
        equal(24, generator.tick(false));
        equal(0, generator.tick(false));
        equal(84, generator.energy().amount()); equal(42, generator.heat());
        equal(0, generator.energy().insert(1, false));
        generator.refuel(100);
        equal(0, generator.tick(true));
        equal(100, generator.snapshot().fuelRemaining()); equal(34, generator.heat());
        var generatorSaved = generator.snapshot();
        generator.energy().extract(84, false); generator.restore(generatorSaved);
        equal(84, generator.energy().amount()); equal(34, generator.heat());
        var throttled = factory.createGenerator();
        var limits = throttled.energy().limits();
        throttled.restore(new net.solarspire.draconicnext.api.machine.GeneratorState(
                net.solarspire.draconicnext.api.machine.GeneratorState.SCHEMA, 10, 10, 1000, new EnergyState(190_000, limits)));
        require(!throttled.needsFuel(false), "Generator keeps fuel in the slot above 90 % charge");
        equal(24, throttled.tick(false));
        equal(9, throttled.snapshot().fuelRemaining());
        fails(IllegalArgumentException.class, () -> generator.refuel(0));
        fails(IllegalArgumentException.class, () -> new net.solarspire.draconicnext.api.machine.GeneratorState(
                net.solarspire.draconicnext.api.machine.GeneratorState.SCHEMA, 0, 0, 1001, new EnergyState(0, limits)));
    }
    private static void checkMachines(CoreFactory factory) {
        var grinder = factory.createGrinder(150);
        equal(400_000, grinder.energy().limits().capacity()); equal(25_000, grinder.inputEnergy().limits().receive());
        require(!grinder.sweepDue(false) && !grinder.active(false), "Empty grinder cannot sweep");
        equal(25_000, grinder.inputEnergy().insert(50_000, false));
        equal(0, grinder.inputEnergy().extract(4_000, false));
        require(!grinder.sweepDue(true) && !grinder.active(true) && grinder.sweepDue(false), "Redstone disables grinding");
        equal(950, grinder.strikeCost(10)); equal(350, grinder.strikeCost(1)); equal(350, grinder.strikeCost(.5f));
        var sweep = grinder.planSweep(new float[]{20, 4, 10, 1000, 6, 8}, new float[]{0, 0, 0, 0, 2, 0});
        equal(4, sweep.size());
        equal(1, sweep.get(0).target()); equal(4, sweep.get(1).target()); equal(5, sweep.get(2).target()); equal(2, sweep.get(3).target());
        equal(500, sweep.get(0).energy()); equal(650, sweep.get(1).energy());
        require(sweep.get(1).damage() == 52, "Strike damage covers health and absorption");
        equal(25_000, grinder.energy().amount());
        grinder.energy().restore(new EnergyState(1_000, grinder.energy().limits()));
        var poor = grinder.planSweep(new float[]{10, 4}, new float[]{0, 0});
        require(poor.size() == 1 && poor.getFirst().target() == 1, "Unaffordable strikes are skipped, not weakened");
        grinder.commit(poor.getFirst()); equal(500, grinder.energy().amount());
        grinder.endSweep(1);
        for (int tick = 0; tick < 30; tick++) require(!grinder.sweepDue(false), "Grinder rests after a kill");
        require(grinder.sweepDue(false), "Grinder sweeps again after resting");
        grinder.endSweep(0);
        for (int tick = 0; tick < 80; tick++) require(!grinder.sweepDue(false), "Empty sweeps wait longer");
        require(grinder.sweepDue(false), "Grinder resumes after an empty wait");
        grinder.energy().restore(new EnergyState(100, grinder.energy().limits()));
        require(grinder.planSweep(new float[]{1}, new float[]{0}).isEmpty(), "No strike without its full cost");
        fails(IllegalArgumentException.class, () -> grinder.planSweep(new float[]{1}, new float[0]));
        fails(IllegalArgumentException.class, () -> grinder.strikeCost(Float.NaN));
        fails(IllegalArgumentException.class, () -> factory.createGrinder(0));

        var rules = factory.machineRules();
        // Infuser spin-up.
        equal(100_000, rules.infuserRate(0)); equal(550_000, rules.infuserRate(20)); equal(1_000_000, rules.infuserRate(rules.infuserMaxSpin()));
        equal(1, rules.infuserSpin(0, true)); equal(40, rules.infuserSpin(40, true)); equal(6, rules.infuserSpin(10, false)); equal(0, rules.infuserSpin(2, false));
        // Disenchanter.
        equal(7, rules.disenchantCost(3, 1, 1)); equal(8, rules.disenchantCost(3, 2, 1)); equal(5, rules.disenchantCost(1, 4, 1));
        equal(11, rules.disenchantCost(3, 4, 1)); equal(7, rules.disenchantCost(1, 1, 2)); equal(0, rules.disenchantCost(1, 1, 0));
        equal(17, rules.strippedRepairCost(17, 1)); equal(0, rules.strippedRepairCost(17, 0));
        fails(IllegalArgumentException.class, () -> rules.disenchantCost(0, 1, 1));
        fails(IllegalArgumentException.class, () -> rules.disenchantCost(1, 1, Double.NaN));
        // Smelter.
        equal(120, rules.smelterProfile(0).cycleTicks()); equal(6, rules.smelterProfile(3).cycleTicks()); equal(6, rules.smelterProfile(9).cycleTicks());
        equal(6_000, rules.smelterProfile(3).energyPerItem()); equal(40, rules.smelterProfile(1).upkeepPerTick());
        equal(50, rules.smelterHeat(0, true, 50)); equal(1000, rules.smelterHeat(990, true, 50)); equal(0, rules.smelterHeat(5, false, 50));
        require(rules.smelterSpeed(0) == .25 && rules.smelterSpeed(1000) == 1, "Cold smelter runs at a quarter speed");
        equal(1, rules.oreYield(0, 1, bound -> 0)); equal(2, rules.oreYield(1, 1, bound -> 0));
        equal(3, rules.oreYield(2, 1, bound -> 0)); equal(2, rules.oreYield(2, 1, bound -> 1)); equal(6, rules.oreYield(3, 2, bound -> 0));
        // Spawner.
        var basic = rules.spawnerTier(0);
        require(basic.batch() == 2 && basic.requiresPlayer() && basic.playerRange() == 16 && !basic.ignoreSpawnRules(), "Basic spawner tier");
        require(!rules.spawnerTier(3).requiresPlayer() && rules.spawnerTier(3).ignoreSpawnRules(), "Chaotic spawner tier");
        equal(240, rules.spawnDelay(0, List.of(), bound -> 0)); equal(360, rules.spawnDelay(0, List.of(), bound -> bound - 1));
        equal(100, rules.spawnDelay(2, List.of(100, 100, 100, 100), bound -> 20)); equal(18, rules.spawnAttempts(3));
        // Souls.
        require(rules.soulChance(false, 0, 600, 900) == 0, "No reaper, no soul");
        require(Math.abs(rules.soulChance(false, 1, 600, 900) - 1 / 600D) < 1e-12, "One roll per reaper level");
        require(rules.soulChance(false, 3, 600, 900) > rules.soulChance(false, 1, 600, 900)
                && rules.soulChance(true, 1, 600, 900) < rules.soulChance(false, 1, 600, 900), "Soul chance scales with reaper and type");
        require(rules.dropSoul(false, 1, 600, 900, () -> 0) && !rules.dropSoul(false, 1, 600, 900, () -> .99), "Soul roll compares against the chance");
        fails(IllegalArgumentException.class, () -> rules.soulChance(false, 1, 0, 1));
        // Entity detector.
        var detector = MachineRules.DetectorConfig.DEFAULT;
        require(rules.validateDetector(detector, false).equals(detector), "Default detector settings are valid");
        var wide = rules.validateDetector(new MachineRules.DetectorConfig(1, 99, 9, 3, true), false);
        require(wide.scanInterval() == 20 && wide.range() == 12 && wide.threshold() == 3 && wide.fullAt() == 3, "Basic detector limits clamp settings");
        equal(48, rules.validateDetector(new MachineRules.DetectorConfig(1, 99, 0, 0, false), true).range());
        equal(13, rules.adjustDetector(wide, true, MachineRules.DetectorAdjustment.RANGE_UP, false).range());
        equal(3, rules.adjustDetector(wide, false, MachineRules.DetectorAdjustment.THRESHOLD_UP, true).threshold());
        equal(0, rules.detectorSignal(0, 1, 4)); equal(1, rules.detectorSignal(1, 1, 4)); equal(5, rules.detectorSignal(2, 1, 4));
        equal(15, rules.detectorSignal(4, 1, 4)); equal(15, rules.detectorSignal(100, 1, 4)); equal(15, rules.detectorSignal(3, 3, 3)); equal(1, rules.detectorSignal(0, 0, 4));
        equal(360, rules.detectorScanCost(8, 1)); equal(11_560, rules.detectorScanCost(48, 1)); equal(0, rules.detectorScanCost(10, 0));
        // Celestial manipulator.
        equal(500_000, rules.weatherCost(MachineRules.CelestialAction.START_STORM)); equal(0, rules.weatherCost(MachineRules.CelestialAction.MID_DAY));
        equal(6_000, rules.celestialTarget(MachineRules.CelestialAction.MID_DAY, 0)); equal(30_000, rules.celestialTarget(MachineRules.CelestialAction.MID_DAY, 6_000));
        equal(5 * 24_000L + 23_600 + 23_900, rules.celestialTarget(MachineRules.CelestialAction.SUN_RISE, 5 * 24_000L + 23_600));
        equal(24_005, rules.celestialTarget(MachineRules.CelestialAction.SKIP_24, 5));
        equal(10, rules.warpStep(0, 100_000)); equal(120, rules.warpStep(100, 100_000)); equal(10, rules.warpStep(500, 80));
        equal(5, rules.warpStep(500, 5)); equal(0, rules.warpStep(0, 0));
        equal(14_400, rules.weatherDuration(MachineRules.CelestialAction.STOP_RAIN, bound -> 0));
        equal(9_600, rules.weatherDuration(MachineRules.CelestialAction.START_STORM, bound -> bound - 1));
        fails(IllegalArgumentException.class, () -> rules.weatherDuration(MachineRules.CelestialAction.MID_DAY, bound -> 0));
        fails(IllegalArgumentException.class, () -> rules.celestialTarget(MachineRules.CelestialAction.START_RAIN, 0));
    }
    private static void checkReactor(CoreFactory factory) {
        fails(IllegalArgumentException.class, () -> factory.createReactor(Double.NaN, 1));
        fails(IllegalArgumentException.class, () -> factory.createReactor(1, -1));
        checkReactorLifecycle(factory);
        checkReactorFailure(factory);
        checkReactorFailSafe(factory);
        checkReactorPersistence(factory);
        checkReactorReadouts(factory);
        checkReactorStructureLoss(factory);
        checkReactorDrainedCore(factory);
    }
    /** Piping the last chaos out of a burnt-out core mid shutdown leaves a legal, massless reactor that cools down. */
    private static void checkReactorDrainedCore(CoreFactory factory) {
        for (ReactorPhase phase : new ReactorPhase[]{ReactorPhase.RUNNING, ReactorPhase.STOPPING}) {
            var reactor = reactor(factory, phase, 0, 1296, 6000, 0, 1, 0.5);
            require(reactor.exchange(0, 1296) && reactor.snapshot().fuel() + reactor.snapshot().chaos() == 0, "The last chaos can be taken out");
            for (int tick = 0; tick < 20_000 && reactor.snapshot().phase() != ReactorPhase.COLD; tick++) {
                require(!feed(reactor, true, false).containmentFailed(), "A massless core never fails");
                ReactorState state = reactor.snapshot();
                require(Double.isFinite(state.temperature()) && Double.isFinite(state.flux()) && Double.isFinite(state.containment())
                        && state.fuel() == 0 && state.chaos() == 0, "A massless core keeps finite values");
                require(Double.isFinite(reactor.coreDiameter()) && reactor.signal(net.solarspire.draconicnext.api.reactor.ReactorSignal.FUEL) == 0,
                        "A massless core keeps its readouts");
            }
            require(reactor.snapshot().phase() == ReactorPhase.COLD, "A drained " + phase + " reactor cools down to offline");
        }
    }
    private static void checkReactorLifecycle(CoreFactory factory) {
        ReactorController reactor = factory.createReactor(1, 1);
        require(!reactor.charge() && reactor.snapshot().phase() == ReactorPhase.INVALID, "Invalid reactor cannot prime");
        reactor.setStructureValid(true);
        require(reactor.snapshot().phase() == ReactorPhase.COLD, "Formed structure is offline");
        reactor.setFuel(600, 0);
        require(!reactor.canCharge(), "Priming needs half a block of fresh fuel");
        reactor.setFuel(ReactorController.FUEL_CAPACITY, 0);
        equal(0, reactor.inject(1_000, false));
        require(reactor.charge() && reactor.snapshot().phase() == ReactorPhase.WARMING_UP, "Fuelled reactor primes");
        // Injection bounds: simulation is side-effect free and the field never overfills.
        ReactorState primed = reactor.snapshot();
        long room = reactor.inject(Long.MAX_VALUE, true);
        require(room > 0 && room == (long) primed.maxContainment() && reactor.snapshot().equals(primed), "Simulated injection cannot mutate state");
        equal(0, reactor.inject(0, false)); equal(0, reactor.inject(-5, false));
        equal(room, reactor.inject(Long.MAX_VALUE, false));
        equal(0, reactor.inject(Long.MAX_VALUE, false));
        require(!reactor.canActivate(), "A cold core cannot ignite");
        int priming = 0;
        while (!reactor.canActivate() && priming < 20 * 120) { feed(reactor, true, true); priming++; }
        require(reactor.snapshot().temperature() >= 2000 && priming > 20 * 5 && priming < 20 * 60, "Field compression heats the core to ignition");
        fails(IllegalStateException.class, () -> reactor.setFuel(100, 0));
        require(reactor.activate() && reactor.snapshot().phase() == ReactorPhase.RUNNING, "Primed reactor ignites");
        reactor.setDrive(1);
        // Startup -> run -> steady state at 100 % drive.
        ReactorController.Tick last = null;
        for (int tick = 0; tick < 20 * 60 * 8; tick++) {
            last = feed(reactor, true, true);
            require(!last.containmentFailed(), "Nominal operation never fails");
        }
        var steady = reactor.snapshot();
        require(steady.phase() == ReactorPhase.RUNNING && Math.abs(steady.flux() - 1) < 0.01, "Reaction settles at the drive setting");
        require(steady.temperature() > 4300 && steady.temperature() < 4700, "100 % drive settles near 4500 C: " + steady.temperature());
        require(last.rates().generation() > 600_000 && last.rates().generation() < 760_000, "Nominal generation: " + last.rates().generation());
        require(last.rates().containmentUpkeep() > 90_000 && last.rates().containmentUpkeep() < 170_000, "Nominal upkeep: " + last.rates().containmentUpkeep());
        require(last.rates().fuelBurn() > 0 && steady.chaos() > 0 && steady.stress() == 0, "Fuel burns into chaos without stress");
        require(Math.abs(steady.fuel() + steady.chaos() - ReactorController.FUEL_CAPACITY) < 1e-6, "Burning conserves core mass");
        // Stabilizer automation exchanges material while running, within the installed limit.
        require(!reactor.exchange(1, 0), "A full core takes no more fuel");
        require(!reactor.exchange(0, steady.chaos() + 1) && !reactor.exchange(-1, 0) && !reactor.exchange(Double.NaN, 0), "Exchange stays in bounds");
        require(reactor.snapshot().equals(steady), "Refused exchanges change nothing");
        require(reactor.exchange(0, 144) && Math.abs(reactor.snapshot().chaos() - (steady.chaos() - 144)) < 1e-9, "Chaos comes out while running");
        require(reactor.exchange(0, -128) && reactor.exchange(16, 0), "Taken chaos goes back; fresh fuel goes in while running");
        require(!reactor.exchange(16, 0) && reactor.exchange(0, -16) && reactor.exchange(0, 16), "Chaos goes back even into a full core");
        require(Math.abs(reactor.snapshot().fuel() - (steady.fuel() + 16)) < 1e-9 && Math.abs(reactor.snapshot().chaos() - (steady.chaos() - 16)) < 1e-9,
                "Exchange moves exactly the requested material");
        require(reactor.stability() == ReactorController.Stability.STABLE, "Nominal operation is stable");
        // Higher drive: more power, more heat, much more upkeep.
        reactor.setDrive(1.5);
        for (int tick = 0; tick < 20 * 60 * 8; tick++) require(!feed(reactor, true, true).containmentFailed(), "150 % drive is sustainable");
        var hard = reactor.tick();
        require(hard.rates().generation() > last.rates().generation() * 1.3 && hard.rates().containmentUpkeep() > last.rates().containmentUpkeep() * 2
                && reactor.snapshot().temperature() > 6000, "Running harder yields more power at more risk");
        // Extraction bounds.
        long stored = reactor.snapshot().reservoir();
        require(stored > 0, "Generation fills the reservoir");
        ReactorState beforeExtract = reactor.snapshot();
        equal(stored, reactor.extract(Long.MAX_VALUE, true));
        require(reactor.snapshot().equals(beforeExtract), "Simulated extraction cannot mutate state");
        equal(0, reactor.extract(-1, false));
        equal(1, reactor.extract(1, false));
        equal(stored - 1, reactor.extract(Long.MAX_VALUE, false));
        equal(0, reactor.snapshot().reservoir());
        // Shutdown and cool-down with the field powered.
        require(reactor.canStop() && !reactor.canActivate() && reactor.shutdown(), "Running reactor scrams");
        require(reactor.snapshot().phase() == ReactorPhase.STOPPING && !reactor.canStop(), "Scram enters the stopping phase");
        boolean cooled = false;
        int tick = 0;
        for (; tick < 20 * 60 * 15 && reactor.snapshot().phase() != ReactorPhase.COLD; tick++) {
            require(!feed(reactor, true, true).containmentFailed(), "Powered cool-down is safe");
            cooled |= reactor.snapshot().phase() == ReactorPhase.COOLING;
        }
        var cold = reactor.snapshot();
        require(cooled && cold.phase() == ReactorPhase.COLD && cold.temperature() <= 100 && cold.containment() == 0 && cold.flux() == 0,
                "Shutdown passes through cooling to offline");
        require(tick > 20 * 60, "Decay heat keeps the core hot for minutes: " + tick);
        require(reactor.canCharge(), "Cooled reactor can prime again");
        reactor.setFuel(cold.fuel(), 0);
        // A too-low drive flames out.
        var idle = online(factory, ReactorController.FUEL_CAPACITY, 0.2, false);
        for (int i = 0; i < 20 * 60 * 3 && idle.snapshot().phase() == ReactorPhase.RUNNING; i++) feed(idle, true, true);
        require(idle.snapshot().phase() != ReactorPhase.RUNNING, "A starved reaction flames out");
        // Priming can be abandoned.
        var aborted = factory.createReactor(1, 1);
        aborted.setStructureValid(true); aborted.setFuel(1296, 0);
        require(aborted.charge() && aborted.canStop() && aborted.shutdown() && aborted.snapshot().phase() == ReactorPhase.COOLING, "Priming can be aborted");
        aborted.tick();
        require(aborted.snapshot().phase() == ReactorPhase.COLD, "An unheated aborted core is offline at once");
    }
    private static void checkReactorFailure(CoreFactory factory) {
        // Overdrive -> runaway -> overheat stress -> failure, with warning stages on the way.
        var reactor = online(factory, ReactorController.FUEL_CAPACITY, 1.9, false);
        var seen = java.util.EnumSet.noneOf(ReactorController.Stability.class);
        int failedAt = -1;
        for (int tick = 0; tick < 20 * 60 * 20 && failedAt < 0; tick++) {
            if (feed(reactor, true, true).containmentFailed()) failedAt = tick;
            seen.add(reactor.stability());
        }
        require(failedAt > 20 * 30, "Runaway takes time to develop: " + failedAt);
        require(seen.containsAll(java.util.EnumSet.allOf(ReactorController.Stability.class)), "All warning stages are shown before failure: " + seen);
        var failed = reactor.snapshot();
        require(failed.phase() == ReactorPhase.BEYOND_HOPE && failed.stress() == 1, "Failure is irreversible containment loss");
        require(!reactor.canCharge() && !reactor.canActivate() && !reactor.canStop() && !reactor.shutdown() && !reactor.activate(), "Failed reactors accept no controls");
        equal(0, reactor.inject(Long.MAX_VALUE, false)); equal(0, reactor.extract(Long.MAX_VALUE, false));
        require(!reactor.exchange(0, 0) && !reactor.exchange(0, 16), "A failed core exchanges no material");
        reactor.setDrive(0);
        require(reactor.snapshot().drive() == failed.drive(), "Drive is locked once containment failed");
        double field = failed.containment();
        for (int tick = 0; tick < 400; tick++) {
            require(!reactor.tick().containmentFailed(), "Failure is reported exactly once");
            var state = reactor.snapshot();
            require(state.containment() <= field && Double.isFinite(state.temperature()) && state.temperature() <= Math.max(failed.temperature(), 12_000) + 1e-6,
                    "Failing core stays bounded");
            field = state.containment();
        }
        // Losing all containment power at full drive is fatal without intervention, but not instantly.
        var unpowered = online(factory, ReactorController.FUEL_CAPACITY, 1, false);
        runUntilFailure(unpowered, 20 * 60 * 5, true, true);
        int lost = runUntilFailure(unpowered, 20 * 60 * 5, false, true);
        require(lost > 20 * 30 && lost < 20 * 120, "Unpowered containment fails after a grace period: " + lost);
        // A blocked output above nominal drive overheats from back-pressure.
        var blocked = online(factory, ReactorController.FUEL_CAPACITY, 1.5, false);
        require(runUntilFailure(blocked, 20 * 60 * 20, true, false) > 0, "Back-pressure from a full reservoir can melt the core down");
    }
    private static void checkReactorFailSafe(CoreFactory factory) {
        // Load following keeps a blocked reactor alive.
        var blocked = online(factory, ReactorController.FUEL_CAPACITY, 1.5, true);
        require(runUntilFailure(blocked, 20 * 60 * 20, true, false) < 0 && blocked.snapshot().phase() == ReactorPhase.RUNNING,
                "Fail-safe load following prevents back-pressure meltdown");
        require(blocked.snapshot().flux() < 0.6, "Load following throttles the reaction");
        // Automatic scram on field loss gives time to restore power.
        var unpowered = online(factory, ReactorController.FUEL_CAPACITY, 1, true);
        runUntilFailure(unpowered, 20 * 60 * 5, true, true);
        require(runUntilFailure(unpowered, 20 * 45, false, true) < 0, "Fail-safe outlasts 45 s without containment power");
        require(unpowered.snapshot().phase() == ReactorPhase.STOPPING || unpowered.snapshot().phase() == ReactorPhase.COOLING, "Fail-safe scrammed the reactor");
        require(runUntilFailure(unpowered, 20 * 60 * 10, true, true) < 0 && unpowered.snapshot().phase() == ReactorPhase.COLD, "Restored power lets it cool safely");
        // Scram triggers: stress, heat and spent fuel.
        var stressed = reactor(factory, ReactorPhase.RUNNING, 1296, 0, 4000, 0.3, 1, 0);
        stressed.setFailSafe(true); stressed.tick();
        require(stressed.snapshot().phase() == ReactorPhase.STOPPING, "Fail-safe scrams on stress");
        var hot = reactor(factory, ReactorPhase.RUNNING, 1296, 0, 8800, 0, 1, 0);
        hot.setFailSafe(true); hot.tick();
        require(hot.snapshot().phase() == ReactorPhase.STOPPING, "Fail-safe scrams on overheat");
        var spent = reactor(factory, ReactorPhase.RUNNING, 20, 1276, 4000, 0, 1, 0);
        spent.setFailSafe(true); spent.tick();
        require(spent.snapshot().phase() == ReactorPhase.STOPPING, "Fail-safe scrams on spent fuel");
        var unguarded = reactor(factory, ReactorPhase.RUNNING, 20, 1276, 4000, 0, 1, 0);
        unguarded.tick();
        require(unguarded.snapshot().phase() == ReactorPhase.RUNNING, "Without fail-safe the reactor keeps running");
    }
    private static void checkReactorPersistence(CoreFactory factory) {
        var reactor = online(factory, ReactorController.FUEL_CAPACITY, 1.2, true);
        for (int tick = 0; tick < 20 * 60; tick++) feed(reactor, true, true);
        ReactorState saved = reactor.snapshot();
        ReactorController copy = factory.createReactor(1, 1);
        copy.restore(saved);
        require(saved.equals(copy.snapshot()), "Restoration preserves state independently of engine internals");
        for (int tick = 0; tick < 200; tick++) { feed(reactor, true, true); feed(copy, true, true); }
        require(reactor.snapshot().equals(copy.snapshot()), "Restored reactors evolve identically");
        fails(IllegalArgumentException.class, () -> new ReactorState(ReactorState.LEGACY_SCHEMA, ReactorPhase.COLD, true, false, 0, 0, 20, 0, 0.6, 0, 0, 0, 0, 0));
        fails(IllegalArgumentException.class, () -> new ReactorState(ReactorState.SCHEMA + 1, ReactorPhase.COLD, true, false, 0, 0, 20, 0, 0.6, 0, 0, 0, 0, 0));
        fails(IllegalArgumentException.class, () -> new ReactorState(ReactorState.SCHEMA, ReactorPhase.RUNNING, true, false, 100, 0, 20, 0, 1, 0, 0, 0, 0, 0));
        fails(IllegalArgumentException.class, () -> new ReactorState(ReactorState.SCHEMA, ReactorPhase.COLD, true, false, 100, 0, 20, 0, 2.5, 0, 0, 0, 0, 0));
        fails(IllegalArgumentException.class, () -> new ReactorState(ReactorState.SCHEMA, ReactorPhase.COLD, true, false, Double.NaN, 0, 20, 0, 1, 0, 0, 0, 0, 0));
        fails(IllegalArgumentException.class, () -> new ReactorState(ReactorState.SCHEMA, ReactorPhase.COLD, true, false, 100, 0, 20, 0, 1, 0, 5, 1, 0, 0));
        // Schema 1 saves come back cold with their fuel.
        ReactorState legacy = ReactorState.migrateLegacy(true, true, 5000, 1200);
        require(legacy.schema() == ReactorState.SCHEMA && legacy.phase() == ReactorPhase.COLD && legacy.fuel() == 5000 && legacy.chaos() == 1200
                && legacy.failSafe() && legacy.temperature() == ReactorState.AMBIENT && legacy.containment() == 0 && legacy.reservoir() == 0
                && legacy.drive() == ReactorState.DEFAULT_DRIVE, "Schema 1 migrates to an offline reactor keeping fuel");
        require(ReactorState.migrateLegacy(false, false, 10, 0).phase() == ReactorPhase.INVALID, "Unformed legacy reactors stay invalid");
        ReactorState corrupt = ReactorState.migrateLegacy(true, false, Double.NaN, -4);
        require(corrupt.fuel() == 0 && corrupt.chaos() == 0, "Unreadable legacy fuel is dropped instead of failing the load");
        var migrated = factory.createReactor(1, 1);
        migrated.restore(legacy);
        migrated.tick();
        require(migrated.snapshot().phase() == ReactorPhase.COLD && migrated.snapshot().fuel() == 5000 && migrated.canCharge(), "Migrated reactor is usable");
    }
    private static void checkReactorReadouts(CoreFactory factory) {
        var signals = reactor(factory, ReactorPhase.RUNNING, 3000, 1000, 6000, 0.2, 0.5, 0);
        equal(8, signals.signal(ReactorSignal.HEAT)); equal(7, signals.signal(ReactorSignal.HEAT_INV));
        equal(8, signals.signal(ReactorSignal.CONTAINMENT)); equal(7, signals.signal(ReactorSignal.CONTAINMENT_INV));
        equal(0, signals.signal(ReactorSignal.RESERVOIR)); equal(15, signals.signal(ReactorSignal.RESERVOIR_INV));
        equal(4, signals.signal(ReactorSignal.FUEL)); equal(11, signals.signal(ReactorSignal.FUEL_INV));
        equal(3, signals.signal(ReactorSignal.STRESS)); equal(12, signals.signal(ReactorSignal.STRESS_INV));
        equal(15, reactor(factory, ReactorPhase.RUNNING, 1000, 0, 20_000, 0, 1, 1).signal(ReactorSignal.HEAT));
        var empty = factory.createReactor(1, 1);
        for (ReactorSignal signal : ReactorSignal.values()) {
            int value = empty.signal(signal);
            require(value >= 0 && value <= 15, "Uninitialized reactor signals stay within redstone bounds");
        }
        require(ReactorSignal.parse("TEMP") == ReactorSignal.HEAT && ReactorSignal.parse("FIELD_INV") == ReactorSignal.CONTAINMENT_INV
                && ReactorSignal.parse("SAT") == ReactorSignal.RESERVOIR && ReactorSignal.parse("stress") == ReactorSignal.STRESS
                && ReactorSignal.parse("bogus") == ReactorSignal.HEAT && ReactorSignal.parse(null) == ReactorSignal.HEAT, "Saved signal names map forward");
        require(signals.stability() == ReactorController.Stability.STRAINED, "Some stress reads as strained");
        require(reactor(factory, ReactorPhase.RUNNING, 1000, 0, 4000, 0.5, 1, 0).stability() == ReactorController.Stability.UNSTABLE, "Unstable stage");
        require(reactor(factory, ReactorPhase.RUNNING, 1000, 0, 4000, 0.8, 1, 0).stability() == ReactorController.Stability.CRITICAL, "Critical stage");
        require(reactor(factory, ReactorPhase.COLD, 1000, 0, 20, 0, 0, 0).stability() == ReactorController.Stability.STABLE, "Offline reactors are stable");
        // Size and blast follow core mass; spent fuel is more volatile.
        double small = reactor(factory, ReactorPhase.COLD, 1296, 0, 20, 0, 0, 0).coreDiameter();
        double full = reactor(factory, ReactorPhase.COLD, ReactorController.FUEL_CAPACITY, 0, 20, 0, 0, 0).coreDiameter();
        double hot = reactor(factory, ReactorPhase.RUNNING, ReactorController.FUEL_CAPACITY, 0, 9000, 0, 1, 0).coreDiameter();
        require(small > 0.75 && small < full && Math.abs(full - 4) < 1e-9 && hot > full && hot < 5, "Core diameter grows with mass and heat");
        int fresh = reactor(factory, ReactorPhase.COLD, ReactorController.FUEL_CAPACITY, 0, 20, 0, 0, 0).explosionRadius(1);
        int burnt = reactor(factory, ReactorPhase.COLD, 0, ReactorController.FUEL_CAPACITY, 20, 0, 0, 0).explosionRadius(1);
        int minimal = reactor(factory, ReactorPhase.COLD, 648, 0, 20, 0, 0, 0).explosionRadius(1);
        equal(294, fresh); equal(354, burnt);
        require(minimal > 50 && minimal < 80, "A minimal core still makes a large blast: " + minimal);
        equal(147, reactor(factory, ReactorPhase.COLD, ReactorController.FUEL_CAPACITY, 0, 20, 0, 0, 0).explosionRadius(0.5));
        equal(0, reactor(factory, ReactorPhase.COLD, ReactorController.FUEL_CAPACITY, 0, 20, 0, 0, 0).explosionRadius(0));
        fails(IllegalArgumentException.class, () -> factory.createReactor(1, 1).explosionRadius(-1));
        // Drive is clamped; controls match the menu buttons.
        var drive = factory.createReactor(1, 1);
        drive.setDrive(5); require(drive.snapshot().drive() == ReactorState.MAX_DRIVE, "Drive clamps to its maximum");
        drive.setDrive(-1); require(drive.snapshot().drive() == 0, "Drive clamps to zero");
        fails(IllegalArgumentException.class, () -> drive.setDrive(Double.NaN));
        var stopping = reactor(factory, ReactorPhase.STOPPING, 1296, 0, 2500, 0, 0.5, 0);
        require(stopping.canActivate() && !stopping.canStop() && !stopping.canCharge(), "Hot stopping reactors may re-ignite");
        require(!reactor(factory, ReactorPhase.STOPPING, 1296, 0, 1500, 0, 0.5, 0).canActivate(), "Re-ignition needs ignition heat");
        var running = reactor(factory, ReactorPhase.RUNNING, 1296, 0, 4000, 0, 1, 0);
        require(running.canStop() && !running.canActivate() && !running.canCharge(), "Running reactors can only stop");
    }
    private static void checkReactorStructureLoss(CoreFactory factory) {
        var cold = reactor(factory, ReactorPhase.COLD, 1296, 0, 20, 0, 0, 0);
        require(cold.componentLost() == ReactorController.StructureLoss.SAFE && cold.snapshot().phase() == ReactorPhase.INVALID
                && !cold.snapshot().structureValid(), "Cold stabilizer loss safely invalidates the structure");
        require(reactor(factory, ReactorPhase.COOLING, 1296, 0, 700, 0, 0.5, 0).componentLost() == ReactorController.StructureLoss.SAFE,
                "Cool idle cores lose structure safely");
        var warm = reactor(factory, ReactorPhase.COOLING, 1296, 0, 900, 0, 0.5, 0);
        require(warm.componentLost() == ReactorController.StructureLoss.MINOR_EXPLOSION && warm.snapshot().phase() == ReactorPhase.INVALID,
                "Hot idle cores burst");
        require(reactor(factory, ReactorPhase.RUNNING, 1296, 0, 2000, 0, 1, 0).componentLost() == ReactorController.StructureLoss.MINOR_EXPLOSION,
                "A barely lit reaction bursts");
        var hot = reactor(factory, ReactorPhase.RUNNING, 1296, 0, 3000, 0, 1, 0);
        require(hot.componentLost() == ReactorController.StructureLoss.CONTAINMENT_FAILURE && hot.snapshot().phase() == ReactorPhase.BEYOND_HOPE,
                "A hot reaction loses containment");
        require(hot.tick().containmentFailed() && !hot.tick().containmentFailed(), "Structural failure is reported once by the next tick");
        fails(IllegalStateException.class, hot::componentLost);
        var reformed = reactor(factory, ReactorPhase.COOLING, 1296, 0, 700, 0, 0.5, 0);
        reformed.componentLost();
        reformed.setStructureValid(true);
        require(reformed.snapshot().phase() == ReactorPhase.COOLING, "A reformed warm core resumes cooling");
    }
    // endregion

    // region Reactor detonation (docs/next/explosion.md)
    private record Material(ExplosionPlan.Kind kind, double resistance) {}
    private static final Material AIR = new Material(ExplosionPlan.Kind.AIR, 0), SOFT = new Material(ExplosionPlan.Kind.SOLID, 0.5),
            STONE = new Material(ExplosionPlan.Kind.SOLID, 6), OBSIDIAN = new Material(ExplosionPlan.Kind.SOLID, 1200),
            BEDROCK = new Material(ExplosionPlan.Kind.IMMUNE, 3_600_000), WATER = new Material(ExplosionPlan.Kind.LIQUID, 100);
    private interface Terrain { Material at(int x, int y, int z); }
    /** In-memory world: generated terrain plus the effects written so far; counts every probe read. */
    private static final class FakeWorld implements ExplosionPlan.BlockProbe {
        final Terrain terrain;
        final int minY, maxY;
        final java.util.Map<Long, Material> changes = new java.util.HashMap<>();
        long reads;
        FakeWorld(int minY, int maxY, Terrain terrain) { this.minY = minY; this.maxY = maxY; this.terrain = terrain; }
        static long key(int x, int y, int z) { return ((long) x & 0x1FFFFF) << 42 | ((long) y & 0x1FFFFF) << 21 | (long) z & 0x1FFFFF; }
        Material at(int x, int y, int z) {
            if (y < minY || y > maxY) return AIR;
            Material changed = changes.get(key(x, y, z));
            return changed != null ? changed : terrain.at(x, y, z);
        }
        @Override public ExplosionPlan.Kind kind(int x, int y, int z) { reads++; return at(x, y, z).kind(); }
        @Override public double resistance(int x, int y, int z) { reads++; return at(x, y, z).resistance(); }
        @Override public int minY() { return minY; }
        @Override public int maxY() { return maxY; }
        void write(int x, int y, int z, ExplosionPlan.Effect effect) {
            switch (effect) {
                case CLEAR -> changes.put(key(x, y, z), AIR);
                case MOLTEN -> changes.put(key(x, y, z), new Material(ExplosionPlan.Kind.LIQUID, 100));
                case MAGMA, SCORCH, EJECTA -> changes.put(key(x, y, z), STONE);
                case VITRIFY -> changes.put(key(x, y, z), OBSIDIAN);
                case SETTLE -> { }
            }
        }
    }
    /** Records effects, checks bounds and writes them into the fake world. */
    private static final class Recorder implements ExplosionPlan.Sink {
        final FakeWorld world;
        final ExplosionPlan.Spec spec;
        final int radius;
        final int[] counts = new int[ExplosionPlan.Effect.values().length];
        long writes, fingerprint = 17;
        Recorder(FakeWorld world, ExplosionPlan.Spec spec, int radius) { this.world = world; this.spec = spec; this.radius = radius; }
        @Override public void accept(int x, int y, int z, ExplosionPlan.Effect effect) {
            long dx = x - spec.x(), dy = y - spec.y(), dz = z - spec.z();
            require(dx * dx + dy * dy + dz * dz <= (long) radius * radius, "Blast effects stay within the radius");
            require(y >= world.minY && y <= world.maxY, "Blast effects stay within the world height");
            require(dx != 0 || dy != 0 || dz != 0, "The core block is never part of the blast");
            if (effect == ExplosionPlan.Effect.CLEAR) require(world.at(x, y, z).kind() != ExplosionPlan.Kind.IMMUNE, "Immune blocks are never cleared");
            counts[effect.ordinal()]++;
            writes++;
            fingerprint = fingerprint * 1_000_003L + FakeWorld.key(x, y, z) * 31 + effect.ordinal();
            world.write(x, y, z, effect);
        }
        int count(ExplosionPlan.Effect effect) { return counts[effect.ordinal()]; }
    }
    /** Plans and applies a blast with the given per-call budget and front speed, checking the budget bounds. */
    private static Recorder detonate(CoreFactory factory, FakeWorld world, ExplosionPlan.Spec spec, int budget, double frontSpeed) {
        var plan = factory.planReactorExplosion(spec, world);
        if (!plan.planned()) fails(IllegalStateException.class, () -> plan.apply(1, 1, (x, y, z, effect) -> { }));
        int steps = 0;
        while (!plan.planned()) {
            long before = world.reads;
            plan.plan(budget);
            require(world.reads - before <= budget + ExplosionPlan.MAX_STEP_OVERSHOOT, "Planning respects its per-step budget");
            require(++steps < 10_000_000, "Planning terminates");
        }
        var recorder = new Recorder(world, spec, plan.radius());
        double front = 0;
        steps = 0;
        while (!plan.applied()) {
            front += frontSpeed;
            long before = world.reads, writes = recorder.writes;
            int spent = plan.apply(front, budget, recorder);
            long used = world.reads - before + (recorder.writes - writes) * ExplosionPlan.WRITE_COST;
            require(used <= spent && spent <= budget + ExplosionPlan.MAX_STEP_OVERSHOOT, "Application respects its per-step budget");
            require(++steps < 10_000_000, "Application terminates");
        }
        return recorder;
    }
    private static void checkReactorBlast(CoreFactory factory) {
        fails(IllegalArgumentException.class, () -> new ExplosionPlan.Spec(0, 0, 0, -1, 0));
        // A zero radius (explosion scale 0) is an immediate no-op.
        var none = factory.planReactorExplosion(new ExplosionPlan.Spec(0, 64, 0, 0, 1), new FakeWorld(0, 127, (x, y, z) -> STONE));
        require(none.planned() && none.apply(1000, 1000, (x, y, z, effect) -> { throw new AssertionError("No effects"); }) >= 0 && none.applied(),
                "Zero radius blasts complete without effects");
        require(none.impact(0.5, 64.5, 0.5).damage() == 0, "Zero radius blasts do not hurt");

        // Shadowing: a five-block obsidian wall on +x protects soft ground behind it; the mirrored side is cleared.
        Terrain walled = (x, y, z) -> x >= 8 && x <= 12 && Math.abs(y - 64) <= 30 && Math.abs(z) <= 30 ? OBSIDIAN : SOFT;
        var shadowSpec = new ExplosionPlan.Spec(0, 64, 0, 60, 99);
        var shadowWorld = new FakeWorld(0, 127, walled);
        var shadowPlan = factory.planReactorExplosion(shadowSpec, shadowWorld);
        while (!shadowPlan.planned()) shadowPlan.plan(1 << 20);
        var behind = shadowPlan.impact(25.5, 64.5, 0.5);
        var open = shadowPlan.impact(-24.5, 64.5, 0.5);
        require(open.exposure() > 0.3 && open.damage() > 20 && open.push() > 0 && open.burnTicks() > 0, "Exposed entities are hurt, thrown and burnt");
        require(behind.exposure() < open.exposure() && behind.damage() < open.damage() / 4, "Hard terrain shields entities behind it");
        require(shadowPlan.impact(0.5, 64.5, 70.5).damage() == 0, "Entities beyond the radius are untouched");
        var near = shadowPlan.impact(-4.5, 64.5, 0.5);
        require(near.damage() > open.damage() && near.push() > open.push(), "Impact grows towards the core");
        var shadow = new Recorder(shadowWorld, shadowSpec, shadowPlan.radius());
        while (!shadowPlan.applied()) shadowPlan.apply(Double.MAX_VALUE, 1 << 20, shadow);
        require(shadowWorld.at(-25, 64, 0) == AIR && shadowWorld.at(-10, 64, 0) == AIR, "Exposed soft ground is cleared");
        require(shadowWorld.at(25, 64, 0) == SOFT && shadowWorld.at(20, 64, 0) == SOFT, "Ground in the blast shadow survives");
        require(shadowWorld.at(8, 64, 0) == AIR && shadowWorld.at(12, 64, 0).kind() == ExplosionPlan.Kind.SOLID, "The wall's face is torn off but its back holds");
        require(shadowWorld.at(-58, 64, 0) == SOFT, "The crater ends inside the radius");

        // Crater on layered terrain: bedrock floor, stone, dirt, grass, a pond, air above.
        Terrain layered = (x, y, z) -> y <= 2 ? BEDROCK : y > 64 ? AIR : x >= 30 && x <= 40 && y >= 62 && Math.abs(z) <= 6 ? WATER : y >= 61 ? SOFT : STONE;
        var craterSpec = new ExplosionPlan.Spec(0, 65, 0, 48, 1234);
        var crater = detonate(factory, new FakeWorld(0, 127, layered), craterSpec, 2048, 4);
        require(crater.count(ExplosionPlan.Effect.CLEAR) > 10_000, "The blast excavates a crater");
        require(crater.count(ExplosionPlan.Effect.EJECTA) > 0, "Ejecta forms a rim");
        require(crater.count(ExplosionPlan.Effect.MOLTEN) + crater.count(ExplosionPlan.Effect.MAGMA) + crater.count(ExplosionPlan.Effect.VITRIFY) > 0,
                "The crater floor is molten");
        require(crater.count(ExplosionPlan.Effect.SCORCH) > 0, "Crater surfaces are scorched");
        require(crater.world.at(0, 50, 0) == AIR && crater.world.at(25, 64, 0) == AIR && crater.world.at(0, 40, 0) != AIR
                && crater.world.at(0, 30, 0) == STONE, "Rock limits crater depth: the crater is wider than it is deep");

        // Determinism: identical for a seed regardless of how the work is split; another seed differs.
        var spec = new ExplosionPlan.Spec(5, 40, -3, 20, 42);
        long fine = detonate(factory, new FakeWorld(0, 127, layeredAt(40)), spec, 97, 1.5).fingerprint;
        long coarse = detonate(factory, new FakeWorld(0, 127, layeredAt(40)), spec, 1 << 20, 1000).fingerprint;
        require(fine == coarse, "Blasts are deterministic for a seed and independent of per-step budgets");
        long other = detonate(factory, new FakeWorld(0, 127, layeredAt(40)), new ExplosionPlan.Spec(5, 40, -3, 20, 43), 1 << 20, 1000).fingerprint;
        require(other != fine, "Different seeds shape different craters");

        // World height clamping near the top and bottom, and an origin entirely outside the world.
        detonate(factory, new FakeWorld(0, 63, (x, y, z) -> STONE), new ExplosionPlan.Spec(0, 61, 0, 30, 5), 4096, 8);
        detonate(factory, new FakeWorld(0, 63, (x, y, z) -> y < 20 ? STONE : AIR), new ExplosionPlan.Spec(0, 1, 0, 30, 5), 4096, 8);
        var outside = detonate(factory, new FakeWorld(0, 63, (x, y, z) -> STONE), new ExplosionPlan.Spec(0, 500, 0, 30, 5), 4096, 8);
        require(outside.writes == 0, "Blasts outside the world affect nothing");
        // Extreme configured radii are clamped.
        require(factory.planReactorExplosion(new ExplosionPlan.Spec(0, 0, 0, 1_000_000, 0), new FakeWorld(0, 0, (x, y, z) -> AIR)).radius() <= 1024,
                "Huge radii are clamped");
    }
    private static Terrain layeredAt(int surface) {
        return (x, y, z) -> y <= 2 ? BEDROCK : y > surface ? AIR : y > surface - 3 ? SOFT : (x * 7 + z * 3 + y) % 11 == 0 ? OBSIDIAN : STONE;
    }
    // endregion
    /** Draconic Next world generation: sites, island model, landmarks, comets, obelisk and collapse schedule. */
    private static void checkWorldgen(CoreFactory factory) {
        var rules = factory.worldgenRules();
        long seed = 0x5EED_1234L;
        int separation = 10000, size = 200;
        // Sites: exactly on the separation grid, never near the origin.
        var site = rules.nearestChaosIsland(seed, 3 * separation + 100, -2 * separation, separation, size).orElseThrow();
        require(site.equals(rules.nearestChaosIsland(seed, 3 * separation + 100, -2 * separation, separation, size).orElseThrow()), "Island sites are deterministic");
        require(site.x() == 3 * separation && site.z() == -2 * separation && site.x() == site.cellX() * separation && site.z() == site.cellZ() * separation,
                "Island sites sit on the grid");
        require(site.equals(rules.nearestChaosIsland(seed + 1, 3 * separation + 100, -2 * separation, separation, size).orElseThrow()), "Island sites do not depend on the world seed");
        for (int x = -3 * separation; x <= 3 * separation; x += 1700) for (int z = -3 * separation; z <= 3 * separation; z += 1900) {
            rules.nearestChaosIsland(seed, x, z, separation, size).ifPresent(found ->
                    require((long) found.x() * found.x() + (long) found.z() * found.z() >= 1536L * 1536, "No island near the world origin"));
        }
        require(rules.nearestChaosIsland(seed, 0, 0, 500, size).map(found -> Math.hypot(found.x(), found.z()) >= 1536).orElse(true),
                "Dense island grids still avoid the origin");

        // Island model.
        var reserved = new java.util.ArrayList<net.solarspire.draconicnext.api.world.WorldgenRules.Reserved>();
        for (var offset : factory.guardianRules().crystalOffsets()) reserved.add(new net.solarspire.draconicnext.api.world.WorldgenRules.Reserved(offset.x(), offset.z()));
        var island = rules.chaosIsland(seed, site.x(), site.z(), size, reserved);
        var again = rules.chaosIsland(seed, site.x(), site.z(), size, reserved);
        var other = rules.chaosIsland(seed + 1, site.x(), site.z(), size, reserved);
        require(island.landmarks().equals(again.landmarks()), "Island landmarks are deterministic");
        require(island.reach() <= rules.chaosIslandReach(size), "Cheap reach bounds the island");
        int height = island.maxDy() - island.minDy() + 1;
        var column = new net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial[height];
        var columnAgain = new net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial[height];
        var columnOther = new net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial[other.maxDy() - other.minDy() + 1];
        var counts = new java.util.EnumMap<net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial, Integer>(
                net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial.class);
        boolean differs = false;
        double farthest = 0;
        int reach = island.reach();
        for (int dx = -reach - 8; dx <= reach + 8; dx += 7) for (int dz = -reach - 8; dz <= reach + 8; dz += 7) {
            boolean any = island.column(dx, dz, column);
            again.column(dx, dz, columnAgain);
            require(java.util.Arrays.equals(column, columnAgain), "Island columns are deterministic");
            other.column(dx, dz, columnOther);
            if (!java.util.Arrays.equals(column, columnOther)) differs = true;
            double distance = Math.hypot(dx, dz);
            if (!any) continue;
            farthest = Math.max(farthest, distance);
            require(distance <= reach, "No island block beyond the island reach");
            int lowestSurface = Integer.MAX_VALUE, highestScar = Integer.MIN_VALUE;
            for (int i = 0; i < height; i++) {
                var material = column[i];
                counts.merge(material, 1, Integer::sum);
                if (material == net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial.SURFACE
                        || material == net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial.CRUST) lowestSurface = Math.min(lowestSurface, i);
                if (material == net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial.SCAR
                        || material == net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial.SCAR_GLOW) highestScar = Math.max(highestScar, i);
            }
            require(highestScar < lowestSurface, "Underside scar lies below the crust");
            if (distance < island.arenaRadius() * 0.8) {
                for (int i = 9 - island.minDy(); i < height; i++) require(!column[i].solid(), "The arena is open to the sky");
            }
        }
        require(differs, "Islands depend on the world seed");
        require(farthest > size * 1.15 && farthest <= size * 1.75 + 16, "Island silhouette with debris belt stays within its scale");
        for (var material : new net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial[]{
                net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial.SURFACE,
                net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial.CRUST,
                net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial.STONE,
                net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial.STRATA,
                net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial.SCAR,
                net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial.ARENA_FLOOR,
                net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial.DEBRIS}) {
            require(counts.getOrDefault(material, 0) > 0, "Island layering includes " + material);
        }
        // Land reaches at least 0.4R in every direction.
        for (int i = 0; i < 16; i++) {
            double angle = i * Math.PI / 8;
            require(island.surface((int) Math.round(Math.cos(angle) * size * 0.4), (int) Math.round(Math.sin(angle) * size * 0.4)) != Integer.MIN_VALUE,
                    "Island body is continuous around the arena");
        }
        // Heart: crystal seat on the plinth, an open column above it and the geode cavity below.
        island.column(0, 0, column);
        require(column[-1 - island.minDy()] == net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial.HEART_PLINTH, "The crystal sits on the heart plinth");
        require(!column[-island.minDy()].solid(), "The crystal seat is free");
        require(column[island.heartDy() - island.minDy()] == net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial.CAVITY, "The heart geode is hollow");
        boolean shell = false;
        for (int i = 0; i < island.heartDy() - island.minDy(); i++) {
            shell |= column[i] == net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial.GEODE_LINING
                    || column[i] == net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial.GEODE_SHELL
                    || column[i] == net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial.GEODE_ORE;
        }
        require(shell, "The heart geode has a shell");
        // Landmarks.
        var spires = island.landmarks().stream().filter(mark -> mark.kind() == net.solarspire.draconicnext.api.world.WorldgenRules.Landmark.Kind.SPIRE).toList();
        var debris = island.landmarks().stream().filter(mark -> mark.kind() == net.solarspire.draconicnext.api.world.WorldgenRules.Landmark.Kind.DEBRIS).toList();
        var sockets = island.landmarks().stream().filter(mark -> mark.kind() == net.solarspire.draconicnext.api.world.WorldgenRules.Landmark.Kind.SOCKET).toList();
        require(spires.size() >= 4 && spires.size() <= 64, "Spire count scales with island area");
        require(debris.size() == Math.max(6, Math.round(size / 6F)), "Debris belt count");
        require(!sockets.isEmpty() && sockets.size() <= reserved.size(), "Obelisk sockets mark guardian crystal columns");
        for (var socket : sockets) require(reserved.contains(new net.solarspire.draconicnext.api.world.WorldgenRules.Reserved(socket.dx(), socket.dz())), "Sockets sit under reserved columns");
        for (var spire : spires) {
            require(Math.hypot(spire.dx(), spire.dz()) >= island.arenaRadius() + 12, "Spires stay outside the arena rim");
            for (var point : reserved) require(Math.hypot(spire.dx() - point.dx(), spire.dz() - point.dz()) >= 14, "Spires keep clear of guardian crystal columns");
            for (var second : spires) if (second != spire) require(Math.hypot(spire.dx() - second.dx(), spire.dz() - second.dz()) >= 22, "Spires keep their spacing");
        }
        for (var chunk : debris) {
            double distance = Math.hypot(chunk.dx(), chunk.dz());
            require(distance >= size * 1.18 - 1 && distance <= size * 1.55 + 1, "Debris orbits beyond the shoreline");
        }
        for (int small : new int[]{40, 320}) {
            var sized = rules.chaosIsland(seed, 1000, 2000, small, reserved);
            var center = new net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial[sized.maxDy() - sized.minDy() + 1];
            sized.column(0, 0, center);
            require(center[-1 - sized.minDy()] == net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial.HEART_PLINTH, "Every island size has a heart plinth");
        }

        // Comets: deterministic, bounded, aimed at the island with a heat shield on the leading face.
        var plan = rules.planComet(42L, site.x() + 2000, 100, site.z() - 1500, java.util.Optional.of(site));
        require(plan.equals(rules.planComet(42L, site.x() + 2000, 100, site.z() - 1500, java.util.Optional.of(site))), "Comet plans are deterministic");
        var comet = rules.comet(plan);
        require(comet.minX() >= site.x() + 2000 - 64 && comet.maxX() <= site.x() + 2000 + 64 && comet.minZ() >= site.z() - 1500 - 64
                && comet.maxZ() <= site.z() - 1500 + 64 && comet.minY() >= 100 - 40 && comet.maxY() <= 100 + 40, "Comets stay near their start chunk");
        require(comet.material(plan.headX(), plan.headY(), plan.headZ()).solid(), "The comet nucleus is solid");
        require(Math.hypot(plan.headX() - site.x(), plan.headZ() - site.z()) < Math.hypot(plan.tailX() - site.x(), plan.tailZ() - site.z()), "Comets point at the island");
        int shield = 0, tail = 0;
        for (int x = comet.minX() - 1; x <= comet.maxX() + 1; x++) for (int y = comet.minY() - 1; y <= comet.maxY() + 1; y++) for (int z = comet.minZ() - 1; z <= comet.maxZ() + 1; z++) {
            var material = comet.material(x, y, z);
            boolean inside = x >= comet.minX() && x <= comet.maxX() && y >= comet.minY() && y <= comet.maxY() && z >= comet.minZ() && z <= comet.maxZ();
            require(inside || !material.solid(), "Comet blocks stay inside comet bounds");
            if (material == net.solarspire.draconicnext.api.world.WorldgenRules.CometMaterial.HEAT_SHIELD) shield++;
            if (material == net.solarspire.draconicnext.api.world.WorldgenRules.CometMaterial.TAIL) tail++;
        }
        require(shield > 0 && tail > 0, "Comets have a heat shield and a tail");
        require(!rules.cometAllowed(seed, 0, 0, separation, size), "No comets at the origin");
        require(!rules.cometAllowed(seed, site.x() - 8, site.z() - 8, separation, size), "No comets inside an island zone");
        require(rules.cometAllowed(seed, site.x() + separation / 2, site.z() + separation / 2, separation, size), "Comets fly between islands");

        // Guardian obelisk: both variants occur; cages are sealed on every side and on top.
        long caged = -1, open = -1;
        for (long s = 0; s < 64 && (caged < 0 || open < 0); s++) {
            if (rules.obeliskCaged(s)) caged = caged < 0 ? s : caged; else open = open < 0 ? s : open;
        }
        require(caged >= 0 && open >= 0, "Obelisks come in caged and open variants");
        var cage = new java.util.HashSet<java.util.List<Integer>>();
        for (var block : rules.guardianObelisk(caged)) {
            cage.add(java.util.List.of(block.dx(), block.dy(), block.dz()));
            require(!(Math.abs(block.dx()) <= 1 && Math.abs(block.dz()) <= 1 && block.dy() >= 1 && block.dy() <= 4), "The caged crystal has room");
        }
        for (int dy = 1; dy <= 4; dy++) for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            if (Math.abs(x) == 2 || Math.abs(z) == 2) require(cage.contains(java.util.List.of(x, dy, z)), "Cage walls are sealed");
        }
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) require(cage.contains(java.util.List.of(x, 5, z)), "Cage roof is sealed");
        require(rules.guardianObelisk(caged).stream().noneMatch(block -> block.dy() == 5 && block.material() == net.solarspire.draconicnext.api.world.WorldgenRules.ObeliskMaterial.CAGE_BARS), "Cage roof is solid, not upright bars");
        require(rules.guardianObelisk(open).stream().noneMatch(block -> block.material().name().startsWith("CAGE")), "Open obelisks have no cage");
        // Guardian obelisk: deterministic, no overlaps, open above the crystal seat.
        var obelisk = rules.guardianObelisk(7L);
        require(obelisk.equals(rules.guardianObelisk(7L)), "Obelisks are deterministic");
        var positions = new java.util.HashSet<java.util.List<Integer>>();
        int deepest = 0;
        for (var block : obelisk) {
            require(positions.add(java.util.List.of(block.dx(), block.dy(), block.dz())), "Obelisk blocks do not overlap");
            require(!(block.dx() == 0 && block.dz() == 0 && block.dy() >= 0 && block.dy() <= 4), "The crystal seat and the space above it stay open");
            deepest = Math.min(deepest, block.dy());
        }
        require(deepest <= -20, "Obelisks reach down toward their socket");

        // Collapse schedule: outside in, budgeted, covering every island column.
        var smallIsland = rules.chaosIsland(seed, site.x(), site.z(), 48, reserved);
        var schedule = rules.planImplosion(smallIsland);
        require(schedule.columns() > 0 && schedule.front(0) > 48 && schedule.front(schedule.columns() - 1) < 12, "Collapse runs from the rim to the heart");
        for (int i = 1; i < schedule.columns(); i++) require(schedule.front(i) <= schedule.front(i - 1), "Collapse front never moves outward");
        int index = 0, steps = 0;
        boolean heartErased = false;
        while (index < schedule.columns()) {
            int next = schedule.advance(index, 32_768);
            require(next > index, "Collapse always progresses");
            long spent = 0;
            for (int i = index; i < next; i++) {
                spent += Math.max(1, schedule.high(i) - schedule.low(i) + 1);
                if (schedule.dx(i) == 0 && schedule.dz(i) == 0) heartErased = schedule.low(i) <= smallIsland.heartDy() && schedule.high(i) >= 0;
            }
            require(next - index == 1 || spent <= 32_768, "Collapse respects the per-tick block budget");
            index = next;
            steps++;
        }
        require(heartErased && steps > 1, "Collapse erases the heart over several ticks");
    }
    private static void checkCapacitors(CoreFactory factory) {
        var rules = factory.capacitorRules();
        long[][] capacities = {{40_000_000, 80_000_000, 140_000_000}, {200_000_000, 400_000_000, 700_000_000, 1_100_000_000}};
        for (int tier = 0; tier < 2; tier++) {
            long transfer = tier == 0 ? 5_000_000 : 25_000_000;
            equal(capacities[tier].length - 1, rules.maxCapacityLevel(tier));
            for (int level = 0; level < capacities[tier].length; level++) {
                EnergyStore capacitor = rules.create(tier, level);
                equal(capacities[tier][level], capacitor.limits().capacity());
                equal(transfer, capacitor.insert(Long.MAX_VALUE, true));
                equal(0, capacitor.amount());
                equal(transfer, capacitor.insert(Long.MAX_VALUE, false));
                equal(transfer, capacitor.extract(Long.MAX_VALUE, false));
                equal(0, capacitor.amount());
            }
        }
        equal(3_000, rules.create(0, 0, 3_000).limits().capacity());
        equal(6_000, rules.create(0, 1, 3_000).limits().capacity());
        fails(IllegalArgumentException.class, () -> rules.create(1, 0, 0));
        equal(4, rules.modes());
        for (int mode = 0; mode < rules.modes(); mode++) {
            equal((mode + 1) % 4, rules.cycleMode(mode));
            require(rules.shouldCharge(mode, CapacitorRules.Slot.WORN) == mode >= 1 && rules.shouldCharge(mode, CapacitorRules.Slot.HELD) == mode >= 1,
                    "Worn and held items charge in every active mode");
            require(rules.shouldCharge(mode, CapacitorRules.Slot.HOTBAR) == mode >= 2, "Hotbar charging starts at mode 2");
            require(rules.shouldCharge(mode, CapacitorRules.Slot.INVENTORY) == (mode == 3), "Inventory charging only in mode 3");
        }
        int[] order = rules.chargeOrder(new double[]{0.5, -1, 1, 0.1, 0.5});
        require(java.util.Arrays.equals(order, new int[]{3, 0, 4, 1}), "Charge order is emptiest first, unknown last, full skipped");
        EnergyStore creativeCapacitor = rules.create(2, 0);
        equal(Long.MAX_VALUE, creativeCapacitor.insert(Long.MAX_VALUE, false));
        equal(Long.MAX_VALUE, creativeCapacitor.extract(Long.MAX_VALUE, false));
        equal(Long.MAX_VALUE / 2, creativeCapacitor.amount());
        creativeCapacitor.restore(creativeCapacitor.snapshot());
        fails(IllegalArgumentException.class, () -> rules.create(0, 3));
        fails(IllegalArgumentException.class, () -> rules.create(2, 1));
        fails(IllegalArgumentException.class, () -> rules.cycleMode(4));
        fails(IllegalArgumentException.class, () -> rules.chargeOrder(new double[]{Double.NaN}));
        fails(IllegalArgumentException.class, () -> creativeCapacitor.extract(-1, false));
    }
    private static void checkTools(CoreFactory factory) {
        var tools = factory.toolRules();
        var types = net.solarspire.draconicnext.api.tools.ToolType.values();
        var pick = net.solarspire.draconicnext.api.tools.ToolType.PICKAXE;
        var sword = net.solarspire.draconicnext.api.tools.ToolType.SWORD;
        var staff = net.solarspire.draconicnext.api.tools.ToolType.STAFF;
        var hoe = net.solarspire.draconicnext.api.tools.ToolType.HOE;
        equal(2, tools.maxUpgradeLevel(0)); equal(3, tools.maxUpgradeLevel(1)); equal(3, tools.maxUpgradeLevel(2));
        require(tools.upgradeBudget(0) < 0 && tools.upgradeBudget(1) < 0 && tools.upgradeBudget(2) < 0, "No upgrade budget, like the original gear");
        equal(0, tools.upgradePoints(0)); equal(3, tools.upgradePoints(2)); equal(10, tools.upgradePoints(4));
        require(tools.checkUpgrade(true, 3, 0, 1, 0, 12).name().equals("OK"), "First level fits an empty item");
        require(tools.checkUpgrade(true, 3, 0, 2, 0, 12).name().equals("PREVIOUS_REQUIRED"), "Levels apply in order");
        require(tools.checkUpgrade(true, 2, 2, 3, 3, 12).name().equals("LEVEL_TOO_HIGH"), "Tier cap");
        require(tools.checkUpgrade(true, 3, 2, 2, 3, 12).name().equals("ALREADY_APPLIED"), "Already applied");
        require(tools.checkUpgrade(false, 3, 0, 1, 0, 12).name().equals("NOT_APPLICABLE"), "Invalid upgrade");
        require(tools.checkUpgrade(true, 3, 2, 3, 9, 12).name().equals("OK"), "Budget counts the replaced level");
        require(tools.checkUpgrade(true, 3, 2, 3, 10, 12).name().equals("NO_CAPACITY"), "A positive budget is enforced");
        require(tools.checkUpgrade(true, 4, 3, 4, 100, -1).name().equals("OK"), "Negative budget is unlimited");
        equal(4_000_000, tools.capacity(4_000_000, 0)); equal(16_000_000, tools.capacity(4_000_000, 1));
        equal(32_000_000, tools.capacity(4_000_000, 2)); equal(256_000_000, tools.capacity(16_000_000, 3));
        equal(Long.MAX_VALUE, tools.capacity(Long.MAX_VALUE / 4 + 1, 1)); equal(Long.MAX_VALUE, tools.capacity(Long.MAX_VALUE, 4));
        fails(IllegalArgumentException.class, () -> tools.capacity(-1, 0));
        require(Math.abs(tools.miningSpeed(12, 0, 100, true) - 12F) < 1e-4 && Math.abs(tools.miningSpeed(60, 3, 100, true) - 240F) < 1e-4,
                "Dig speed is base * (level + 1)");
        require(Math.abs(tools.miningSpeed(18, 3, 50, true) - 36F) < 1e-4 && Math.abs(tools.miningSpeed(18, 0, 0, true) - 0.18F) < 1e-4, "Dig speed slider 1-100");
        require(tools.miningSpeed(60, 3, 100, false) == 1F, "Unpowered tools dig like a hand");
        equal(0, tools.maxDigRadius(0, 0)); equal(2, tools.maxDigRadius(0, 2));
        equal(1, tools.maxDigRadius(1, 0)); equal(4, tools.maxDigRadius(1, 3)); equal(5, tools.maxDigRadius(2, 3));
        equal(1, tools.maxDigDepth(0, 2)); equal(4, tools.maxDigDepth(1, 0)); equal(10, tools.maxDigDepth(1, 3)); equal(12, tools.maxDigDepth(2, 3));
        require(java.util.Arrays.equals(tools.miningArea(1, 1, 3), new int[]{-1, -2, -1, 1, 0, 1}), "Top face digs down");
        require(java.util.Arrays.equals(tools.miningArea(2, 2, 2), new int[]{-2, -1, 0, 2, 3, 1}), "Side faces reach one block below the target");
        require(java.util.Arrays.equals(tools.miningArea(5, 1, 1), new int[]{0, -1, -1, 0, 1, 1}), "A 3x3 side dig is centred");
        require(java.util.Arrays.equals(tools.miningArea(4, 0, 3), new int[]{0, 0, 0, 2, 0, 0}), "Depth without radius digs a tunnel");
        require(java.util.Arrays.equals(tools.miningArea(0, 0, 1), new int[]{0, 0, 0, 0, 0, 0}), "Single block");
        fails(IllegalArgumentException.class, () -> tools.miningArea(6, 1, 1));
        fails(IllegalArgumentException.class, () -> tools.miningArea(1, 1, 0));
        require(java.util.Arrays.equals(tools.affordableArea(Long.MAX_VALUE, 3, 4, 100), new int[]{3, 4}), "Affordable area unchanged");
        require(java.util.Arrays.equals(tools.affordableArea(2500, 3, 1, 100), new int[]{2, 1}), "Area shrinks radius first");
        require(java.util.Arrays.equals(tools.affordableArea(300, 3, 5, 100), new int[]{0, 3}), "Then depth");
        require(java.util.Arrays.equals(tools.affordableArea(50, 3, 5, 100), new int[]{0, 1}), "Nothing affordable");
        require(!tools.skipAreaBlock(1.5F, 15F) && tools.skipAreaBlock(1.5F, 15.5F) && tools.skipAreaBlock(50F, -1F)
                && tools.skipAreaBlock(0F, 0.5F) && !tools.skipAreaBlock(0F, 0F), "Area blocks over ten times harder than the target are skipped");
        require(Math.abs(tools.attackDamage(22, 0, true) - 22) < 1e-9 && Math.abs(tools.attackDamage(20, 4, true) - 40) < 1e-9
                && Math.abs(tools.attackDamage(20, 4, false) - 5) < 1e-9, "Attack damage curve");
        for (var type : types) require(tools.maxAttackRadius(type, 1, 2) == (type.sweeps() ? 4.0 : 0), "Sweep radius for sweeping weapons only");
        require(tools.maxAttackRadius(sword, 0, 0) == 1.0 && tools.maxAttackRadius(staff, 2, 4) == 7.5, "Sweep radius per tier");
        require(tools.sweepDamage(10, 0, 4) == 10 && tools.sweepDamage(10, 4, 4) == 5 && tools.sweepDamage(10, 9, 4) == 5 && tools.sweepDamage(10, 1, 0) == 0,
                "Sweep falloff");
        require(tools.cycleAttackRadius(0, 4, false) == 1 && tools.cycleAttackRadius(4, 4, false) == 0 && tools.cycleAttackRadius(0, 4, true) == 4
                && tools.cycleAttackRadius(3, 4, true) == 2 && tools.cycleAttackRadius(1, 0, false) == 0, "Sweep radius cycles in quarters");
        equal(2, tools.cycle(1, 1, 3)); equal(1, tools.cycle(3, 1, 3)); equal(0, tools.cycle(-4, 0, 3));
        equal(18, tools.enchantability(0)); equal(26, tools.enchantability(2));
        equal(256, tools.treeHarvestLimit(0)); equal(2048, tools.treeHarvestLimit(1)); equal(16, tools.treeFellRate(1)); equal(1, tools.treeConnectionRadius());
        equal(2, tools.reaperLevel(sword, 1, 0)); equal(4, tools.reaperLevel(staff, 2, 3)); equal(0, tools.reaperLevel(pick, 2, 4));
        require(tools.validUpgrades(staff).size() == 5 && tools.validUpgrades(hoe).size() == 2 && tools.validUpgrades(sword).size() == 3,
                "Valid upgrades per tool type");
        var spear = net.solarspire.draconicnext.api.tools.ToolType.SPEAR;
        var mace = net.solarspire.draconicnext.api.tools.ToolType.MACE;
        require(tools.validUpgrades(spear).size() == 2 && !tools.validUpgrades(spear).contains(net.solarspire.draconicnext.api.tools.ToolUpgrade.ATTACK_AOE)
                && tools.validUpgrades(mace).size() == 2, "Spears pierce and maces smash rather than sweep");
        equal(2, tools.reaperLevel(spear, 1, 0)); equal(2, tools.reaperLevel(mace, 1, 0));
        // Lunge.
        equal(1, tools.maxLungeLevel(0, false)); equal(1, tools.maxLungeLevel(0, true)); equal(3, tools.maxLungeLevel(1, false));
        equal(4, tools.maxLungeLevel(1, true)); equal(0, tools.maxLungeLevel(2, true));
        require(tools.lungeExhaustion(0, 1) == 4F && tools.lungeExhaustion(1, 4) == 16F, "Wyvern lunges and Lunge IV pay vanilla's full hunger");
        require(tools.lungeExhaustion(1, 3) < tools.lungeExhaustion(0, 1) / 2 && tools.lungeExhaustion(1, 1) > 0 && tools.lungeExhaustion(1, 0) == 0,
                "Draconic Lunge I-III cost far less hunger");
        equal(7, tools.lungeMinFood(0, 1)); equal(1, tools.lungeMinFood(1, 3)); equal(7, tools.lungeMinFood(1, 4));
        require(tools.lungeImpulse(0) == 0 && tools.lungeImpulse(1) < tools.lungeImpulse(2) && tools.lungeImpulse(2) < tools.lungeImpulse(3)
                && tools.lungeImpulse(4) > tools.lungeImpulse(3) * 1.5 && tools.lungeLift(3) == 0 && tools.lungeLift(4) > 0, "Lunge reach by level");
        // Mace.
        require(tools.smashDamage(1.5) == 0 && tools.smashDamage(2) == 10 && tools.smashDamage(4) == 20 && tools.smashDamage(12) == 40
                && tools.smashDamage(20) == 50 && tools.smashDamage(1000) == 160 && tools.smashDamage(Double.NaN) == 0, "Smash damage curve");
        for (double h : new double[]{1, 4, 8, 16}) {
            double v = tools.launchSpeed(h), y = 0;
            for (double s = v; s > 0; s = (s - 0.08) * 0.98) y += s;
            require(y >= h && y < h + v + 0.1, "Launch speed reaches the requested height " + h);
        }
        require(tools.launchSpeed(0) == 0, "No launch for no height");
        require(tools.meteorRadius(0) == 3 && tools.meteorRadius(20) == 7 && tools.meteorRadius(500) == 12, "Meteor radius");
        require(tools.meteorDamage(12, 0, 5) == 32 && Math.abs(tools.meteorDamage(12, 5, 5) - 12.8) < 1e-9 && tools.meteorDamage(12, 6, 5) == 0,
                "Meteor shock falls off to 40 % at the edge");
        equal(3, tools.meteorOrbs(0)); equal(8, tools.meteorOrbs(20)); equal(12, tools.meteorOrbs(400));
        require(tools.orbDamage(0) == 6 && tools.orbDamage(20) == 16 && tools.orbDamage(100) == 30, "Orb damage");
        fails(IllegalArgumentException.class, () -> tools.enchantability(3));
    }
    private static void checkArmor(CoreFactory factory) {
        var armor = factory.armorRules();
        float full = 0;
        for (int piece = 0; piece < 4; piece++) full += armor.pieceShieldCapacity(512, piece, 3);
        require(Math.abs(full - 2048) < 1e-2, "Maxed draconic set holds 2048 points");
        require(Math.abs(armor.pieceShieldCapacity(256, 2, 0) - 102.4F) < 1e-3 && Math.abs(armor.pieceShieldCapacity(256, 3, 2) - 115.2F) < 1e-3,
                "Chestplate carries 40 percent, helmet 15 percent, each level adds the base again");
        fails(IllegalArgumentException.class, () -> armor.pieceShieldCapacity(40, 4, 0));
        require(armor.recoveryRate(4, 3) == 16F, "Recovery rating");
        require(Math.abs(armor.rechargePoints(600, 0, 0, Long.MAX_VALUE, 1000) - 10) < 1e-4, "A sixtieth of the set per tick");
        require(Math.abs(armor.rechargePoints(600, 0, 0.5F, Long.MAX_VALUE, 1000) - 5) < 1e-4, "Entropy slows the recharge");
        require(Math.abs(armor.rechargePoints(600, 597, 0, Long.MAX_VALUE, 1000) - 3) < 1e-4, "Never past the maximum");
        require(Math.abs(armor.rechargePoints(600, 0, 0, 4_500, 1000) - 4) < 1e-4 && armor.rechargePoints(600, 0, 1, Long.MAX_VALUE, 1000) == 0,
                "Energy bounds the recharge; full entropy stops it");
        require(Math.abs(armor.entropyRecovery(4) - 0.0004F) < 1e-7, "Entropy recovery per tick");
        var hit = armor.absorb(new float[]{10, 30}, 0, 20, false);
        require(Math.abs(hit.points()[0] - 5) < 1e-4 && Math.abs(hit.points()[1] - 15) < 1e-4 && hit.absorbed() == 20 && hit.passed() == 0
                && Math.abs(hit.entropy() - 0.02F) < 1e-5, "Hit spread by points, entropy grows by 1 + damage / 20 percent");
        var overflow = armor.absorb(new float[]{4, 4}, 0.99F, 20, true);
        require(overflow.absorbed() == 8 && overflow.passed() == 32 && overflow.points()[0] == 0 && overflow.entropy() == 1,
                "Piercing player hits count double and overflow");
        fails(IllegalArgumentException.class, () -> armor.absorb(new float[]{1}, 0, Float.NaN, false));
        equal(4, armor.shieldHitCooldown());
        require(armor.deathPreventionPoints() == 500, "Death prevention threshold");
        equal(16_000_000, armor.energyCapacity(16_000_000, 0)); equal(256_000_000, armor.energyCapacity(16_000_000, 3));
        require(armor.fireProtection(1, 0) == 1F && armor.fireProtection(0, 2) == 0.4F && armor.fireProtection(0, 0) == 0.15F, "Fire immunity shares");
        equal(100, armor.maxSpeedPercent(0, 0)); equal(350, armor.maxSpeedPercent(0, 2));
        equal(200, armor.maxJumpPercent(1, 0)); equal(500, armor.maxJumpPercent(1, 2)); equal(800, armor.maxJumpPercent(1, 3));
        equal(600, armor.maxFlightPercent(-1)); equal(250, armor.maxFlightPercent(250)); equal(1200, armor.maxFlightPercent(5000));
        require(armor.speedModifier(150) == 1.5 && Math.abs(armor.jumpModifier(100) * 0.42 - 0.135) < 1e-9, "Movement modifiers");
        require(armor.negatesFall(9.9F, 200) && !armor.negatesFall(10F, 200) && !armor.negatesFall(1F, 0), "Jump boost cancels falls below 5 damage per 100 percent");
        require(armor.hillStepHeight() == 1.0625F, "Hill step");
        require(Math.abs(armor.flySpeed(100, 1) - 0.1F) < 1e-6 && armor.flySpeed(0, 1) == 0.05F && Math.abs(armor.flySpeed(600, 1) - 0.35F) < 1e-6, "Fly speed");
        long[] drain = armor.emergencyDrain(new long[]{3_000_000, 1_000_000, 1}, 4_000_000);
        require(drain != null && drain[0] + drain[1] + drain[2] == 4_000_000 && drain[0] <= 3_000_000 && drain[2] <= 1, "Last stand drain is proportional and exact");
        require(armor.emergencyDrain(new long[]{1_000_000}, 4_000_000) == null && armor.emergencyDrain(new long[]{0}, 0) == null, "Last stand needs the reserve");
        require(armor.emergencyDrain(new long[]{Long.MAX_VALUE, Long.MAX_VALUE}, Long.MAX_VALUE) != null, "Last stand drain near the long limit");
        equal(14, armor.bowDrawTicks(0, 0)); equal(11, armor.bowDrawTicks(0, 1)); equal(3, armor.bowDrawTicks(1, 2));
        equal(1, armor.bowDrawTicks(1, 3)); equal(1, armor.bowDrawTicks(1, 50)); equal(10, armor.bowDrawTicks(1, -1));
        var bow = new net.solarspire.draconicnext.api.armor.ArmorRules.BowStats(2, 1, 2);
        require(armor.bowMaxDamage(bow, 1, 3) == 9, "Bow damage slider maximum");
        equal(100, armor.bowMaxSpeed(0, 0)); equal(500, armor.bowMaxSpeed(1, 3));
        require(armor.bowInaccuracy(1) == armor.bowInaccuracy(0) && armor.bowInaccuracy(0) < 0.2F, "Both bows shoot nearly true");
        require(armor.arrowVelocity(100, 20, 20) == 6F && armor.arrowVelocity(100, 40, 20) == 6F && armor.arrowVelocity(0, 1, 20) == 0F
                && armor.arrowVelocity(0, 2, 20) == 0.3F && armor.arrowVelocity(0, 10, 20) == 1.5F, "Arrow velocity is linear in the draw");
        require(armor.arrowDamage(6, 2, false) == 12F && armor.arrowDamage(5.5, 2, false) == 11F && armor.arrowDamage(5.6, 2, false) == 12F
                && armor.arrowDamage(6, 2, true) == 13F && armor.arrowDamage(9, 3, true) == 29F, "Arrow damage; energy arrows add 10 percent, rounded down");
        equal(6_480, armor.bowEnergyCost(2, 100, 0, 0, false)); equal(1_920, armor.bowEnergyCost(2, 0, 0, 0, false));
        equal(633_600, armor.bowEnergyCost(2, 0, 0, 1, true)); equal(26_880, armor.bowEnergyCost(1, 0, 1, 0, false));
        require(armor.shockRadius(2) == 10.5 && armor.shockDamage(2, 0) == 80 && armor.shockDamage(2, 10.5) == 0 && armor.shockDamage(0, 0) == 0, "Shock wave");
        require(Math.abs(armor.zoomFov(1F, 0) - (1F - 10F / 605F)) < 1e-6 && Math.abs(armor.zoomFov(1F, 300) - (1F - 310F / 605F)) < 1e-6
                && armor.zoomFov(1F, 600) == 0.1F && armor.zoomFov(2F, 0) == armor.zoomFov(1.5F, 0), "Zoom");
        fails(IllegalArgumentException.class, () -> armor.bowDrawTicks(2, 0));
    }
    private static void checkFlowGate(CoreFactory factory) {
        var gate = factory.createFlowGate();
        var smooth = net.solarspire.draconicnext.api.machine.FlowGateController.Response.SMOOTH;
        for (long low : new long[]{0, 1, 9_000_000_000L, Long.MAX_VALUE}) for (long high : new long[]{0, 3, Long.MAX_VALUE}) {
            gate.configure(low, high, smooth);
            for (int signal = 0; signal <= 15; signal++) {
                BigInteger span = BigInteger.valueOf(high).subtract(BigInteger.valueOf(low));
                BigInteger step = span.abs().multiply(BigInteger.valueOf(signal * signal)).divide(BigInteger.valueOf(225));
                long expected = (span.signum() >= 0 ? BigInteger.valueOf(low).add(step) : BigInteger.valueOf(low).subtract(step)).longValueExact();
                equal(expected, gate.target(signal));
            }
        }
        gate.configure(100, 1000, smooth);
        equal(100, gate.target(0)); equal(356, gate.target(8)); equal(1000, gate.target(15));
        gate.configure(100, 1000, net.solarspire.draconicnext.api.machine.FlowGateController.Response.SWITCH);
        equal(100, gate.target(0)); equal(1000, gate.target(1)); equal(1000, gate.target(15));
        gate.configure(100, 1000, net.solarspire.draconicnext.api.machine.FlowGateController.Response.INVERTED);
        equal(1000, gate.target(0)); equal(100, gate.target(15)); equal(356, gate.target(7));
        gate.configure(100, 1000, smooth);
        equal(1000, gate.limit(5, 15)); // an idle gate starts at its target
        gate.consume(5, 15, 400, 1); equal(600, gate.available(5, 15, 1000, 1));
        equal(100, gate.available(6, 0, 1000, 1)); // hard stop
        gate.consume(6, 0, 100, 1); equal(0, gate.available(6, 0, 1, 1));
        equal(201, gate.available(7, 15, 5000, 1)); // soft start: target / 10 + 1 per tick
        gate.consume(7, 15, 0, 1);
        equal(201, gate.limit(7, 15)); equal(100, gate.limit(7, 0));
        equal(403, gate.limit(9, 15)); equal(1000, gate.limit(30, 15));
        equal(201L * 81, gate.available(7, 15, 100_000, 81));
        var before = gate.snapshotBudget();
        gate.consume(7, 15, 150, 1); equal(51, gate.available(7, 15, 1000, 1));
        gate.restoreBudget(before); equal(201, gate.available(7, 15, 1000, 1));
        fails(IllegalArgumentException.class, () -> gate.consume(7, 15, 202, 1));
        var wide = factory.createFlowGate();
        wide.configure(0, Long.MAX_VALUE, net.solarspire.draconicnext.api.machine.FlowGateController.Response.SWITCH);
        equal(Long.MAX_VALUE, wide.available(100, 15, Long.MAX_VALUE, 81));
        wide.consume(101, 0, 0, 1);
        equal(Long.MAX_VALUE / 10 + 1, wide.limit(102, 15)); equal(Long.MAX_VALUE, wide.limit(111, 15));
        fails(IllegalArgumentException.class, () -> gate.configure(-1, 0, smooth));
        fails(IllegalArgumentException.class, () -> gate.target(16));
        fails(IllegalArgumentException.class, () -> gate.available(2, 0, -1, 1));
        fails(IllegalArgumentException.class, () -> gate.available(2, 0, 1, 0));
    }
    private static void checkTransport(CoreFactory factory) {
        var rules = factory.transportRules();
        var self = net.solarspire.draconicnext.api.transport.TransportRules.Use.SELF;
        var pedestal = net.solarspire.draconicnext.api.transport.TransportRules.Use.PEDESTAL;
        var open = net.solarspire.draconicnext.api.transport.TransportRules.Cell.OPEN;
        var frame = net.solarspire.draconicnext.api.transport.TransportRules.Cell.FRAME;
        var blocked = net.solarspire.draconicnext.api.transport.TransportRules.Cell.BLOCKED;
        equal(32, rules.basicCharges());
        var near = rules.basicTrip(self, 255.9, false);
        var mid = rules.basicTrip(self, 256, false);
        var far = rules.basicTrip(self, 1e7, false);
        require(near.charges() == 1 && near.strain() == 1 && mid.strain() == 2 && far.strain() == 4, "Basic strain grows with distance up to four health");
        var cross = rules.basicTrip(self, 3, true);
        require(cross.charges() == 2 && cross.strain() == 4, "Crossing dimensions costs two charges and full strain");
        var send = rules.basicTrip(net.solarspire.draconicnext.api.transport.TransportRules.Use.SEND, 1e6, true);
        require(send.charges() == 2 && send.strain() == 0 && rules.basicTrip(pedestal, 9e6, true).strain() == 0, "Sending and pedestal travel cost no strain");
        require(rules.canBearStrain(8, 4) && !rules.canBearStrain(7.9f, 4) && rules.canBearStrain(1, 0), "Strain must leave two hearts");
        require(!rules.canSpendCharges(pedestal, 1, 1) && rules.canSpendCharges(pedestal, 2, 1) && rules.canSpendCharges(self, 1, 1), "Unattended use keeps the last charge");
        fails(IllegalArgumentException.class, () -> rules.basicTrip(self, Double.NaN, false));
        equal(512, rules.fuelCapacity());
        equal(1, rules.advancedTripFuel(0, false, false)); equal(2, rules.advancedTripFuel(1024, false, false));
        equal(4, rules.advancedTripFuel(1e9, false, false)); equal(5, rules.advancedTripFuel(1, true, false)); equal(10, rules.advancedTripFuel(1, true, true));
        equal(16, rules.pearlsToConsume(0, 16, 100, 4)); equal(3, rules.pearlsToConsume(500, 16, 100, 4));
        equal(0, rules.pearlsToConsume(512, 1, 5, 4)); equal(2, rules.pearlsToConsume(0, 16, 2, 4));
        equal(512, rules.fuelAfterRefuel(500, 3, 4)); equal(512, rules.fuelAfterRefuel(510, 1, 4)); equal(12, rules.fuelAfterRefuel(0, 3, 4));
        equal(1, rules.refuelRequest(false)); equal(16, rules.refuelRequest(true));
        fails(IllegalArgumentException.class, () -> rules.pearlsToConsume(0, 1, 1, 0));
        equal(60, rules.boundCooldown(false, false)); equal(120, rules.boundCooldown(false, true)); equal(200, rules.boundCooldown(true, true));
        equal(64, rules.maxDestinations()); equal(32, rules.maxNameLength());
        equal(0, rules.cycleSelection(63, 64, 1)); equal(63, rules.cycleSelection(0, 64, -1)); equal(0, rules.cycleSelection(5, 0, 1));
        equal(63, rules.clampSelection(70, 64)); equal(0, rules.clampSelection(-3, 64));
        equal(-1, rules.moveTarget(0, 5, true)); equal(1, rules.moveTarget(0, 5, false)); equal(-1, rules.moveTarget(4, 5, false)); equal(11, rules.moveTarget(12, 20, true));
        equal(3, rules.selectionAfterRemove(4, 4, 4)); equal(2, rules.selectionAfterRemove(2, 0, 4));
        // A 3 x 4 opening standing on the receptacle in the X-normal plane, then the same frame turned to the Z-normal plane.
        var origin = new GridPosition(0, 0, 0);
        var xFrame = rules.scanPortal(origin, (x, y, z) -> x == 0 && y >= 1 && y <= 4 && Math.abs(z) <= 1 ? open
                : x == 0 && y >= 0 && y <= 5 && Math.abs(z) <= 2 ? frame : blocked);
        require(xFrame != null && xFrame.plane() == net.solarspire.draconicnext.api.transport.TransportRules.PortalPlane.X && xFrame.cells().size() == 12, "Vertical X-normal frame must be found");
        var zFrame = rules.scanPortal(origin, (x, y, z) -> z == 0 && y >= 1 && y <= 4 && Math.abs(x) <= 1 ? open
                : z == 0 && y >= 0 && y <= 5 && Math.abs(x) <= 2 ? frame : blocked);
        require(zFrame != null && zFrame.plane() == net.solarspire.draconicnext.api.transport.TransportRules.PortalPlane.Z && zFrame.cells().size() == 12, "Vertical Z-normal frame must be found");
        require(rules.scanPortal(origin, (x, y, z) -> x == 0 && y >= 1 && y <= 2 && Math.abs(z) <= 15 ? open
                : x == 0 && y >= 0 && y <= 3 && Math.abs(z) <= 16 ? frame : blocked) == null, "Frames wider than 21 cells are rejected");
        require(rules.scanPortal(origin, (x, y, z) -> x == 0 && y >= 1 && y <= 4 && Math.abs(z) <= 1 ? open
                : x == 0 && y >= 0 && y <= 4 && Math.abs(z) <= 2 ? frame : blocked) == null, "Frames open at the top are rejected");
        var arrival = rules.portalArrival(xFrame.cells(), cell -> cell.y() < 4);
        require(arrival.y() == 1 && arrival.z() == 0, "Arrival is the lowest cell nearest the portal centroid");
        equal(-1, rules.portalArrival(xFrame.cells(), cell -> cell.z() != 0).z());
        require(rules.portalArrival(xFrame.cells(), cell -> false) == null, "No headroom means no arrival cell");
        var timing = rules.portalTiming();
        require(timing.reentryCooldown() == 40 && timing.arrivalGrace() == 20 && timing.travellersPerTick() == 4 && timing.ignitionRetry() == 40, "Portal timing");
        equal(600, rules.pedestalRechargeInterval());
        var basic = rules.magnet(false);
        var advanced = rules.magnet(true);
        require(basic.range() == 7 && advanced.range() == 15 && basic.capacity() == 80_000 && advanced.capacity() == 400_000
                && basic.filterSlots() == 4 && advanced.filterSlots() == 9 && basic.itemsPerPulse() < advanced.itemsPerPulse(), "Magnet profiles");
        checkRitual(rules);
    }
    private static void checkRitual(net.solarspire.draconicnext.api.transport.TransportRules rules) {
        var ritual = rules.createRitual(null);
        require(ritual.state().stage().name().equals("ASCEND"), "Ritual starts ascending");
        var calm = new net.solarspire.draconicnext.api.transport.ManipulatorRitual.Sight(true, 1, 2, 0, 5, false, 0);
        net.solarspire.draconicnext.api.transport.ManipulatorRitual.Orders orders = null;
        for (int i = 0; i < 60; i++) orders = ritual.tick(calm);
        require(orders.ascent() == 1 && ritual.state().stage().name().equals("BIND"), "Ascent takes three seconds");
        require(ritual.tick(calm).shieldCrystal() && !ritual.tick(calm).shieldCrystal(), "Crystals are bound one at a time");
        ritual.tick(new net.solarspire.draconicnext.api.transport.ManipulatorRitual.Sight(true, 0, 2, 0, 5, false, 0));
        require(ritual.state().stage().name().equals("HARVEST") && ritual.state().soulTarget() == 72, "Each missing crystal adds twelve souls");
        var first = ritual.tick(calm);
        require(first.spawnEndermen() == 3 && first.harvest() == 2, "Harvest summons endermen and takes two souls at a time");
        int ticks = 0;
        while (ritual.state().stage().name().equals("HARVEST") && ticks++ < 2000) {
            ritual.tick(new net.solarspire.draconicnext.api.transport.ManipulatorRitual.Sight(true, 0, 2, 12, 5, false, ticks % 10 == 1 ? 2 : 0));
        }
        require(ritual.state().stage().name().equals("SUMMON") && ritual.state().souls() >= 72, "Souls fill the quota");
        var saved = ritual.state();
        var resumed = rules.createRitual(saved);
        require(resumed.state().equals(saved), "Ritual state persists");
        int extracts = 0, summonTicks = 0;
        var close = new net.solarspire.draconicnext.api.transport.ManipulatorRitual.Sight(true, 0, 2, 0, 0, true, 0);
        while (!resumed.state().stage().name().equals("RELEASE") && summonTicks++ < 1000) {
            var step = resumed.tick(close);
            if (step.extract()) extracts++;
            else require(step.callDragon(), "The dragon is called until the drain completes");
        }
        require(summonTicks == 160 && extracts == 1, "A close dragon is drained in eight seconds: " + summonTicks);
        int release = 1;
        while (!resumed.tick(close).finished() && release < 100) release++;
        require(release == 39 && resumed.state().stage().name().equals("FINISHED"), "Release fades over two seconds: " + release);
        var doomed = rules.createRitual(new net.solarspire.draconicnext.api.transport.ManipulatorRitual.State(
                net.solarspire.draconicnext.api.transport.ManipulatorRitual.Stage.HARVEST, 5, 3, 48, 0));
        var abort = doomed.tick(new net.solarspire.draconicnext.api.transport.ManipulatorRitual.Sight(false, 0, 0, 0, 0, false, 0));
        require(abort.abort() && abort.finished() && doomed.state().stage().name().equals("FAILED"), "A dead dragon fails the ritual");
        var slow = rules.createRitual(new net.solarspire.draconicnext.api.transport.ManipulatorRitual.State(
                net.solarspire.draconicnext.api.transport.ManipulatorRitual.Stage.HARVEST, 0, 0, 48, 0));
        boolean timedOut = false;
        for (int i = 0; i <= 12_000 && !timedOut; i++) {
            timedOut = slow.tick(new net.solarspire.draconicnext.api.transport.ManipulatorRitual.Sight(true, 0, 0, 12, 0, false, 0)).abort();
        }
        require(timedOut, "Harvest gives up after ten minutes");
        require(rules.createRitual(doomed.state()).state().stage().name().equals("ASCEND"), "Terminal rituals restart when restored");
    }
    // region Guardian (Draconic Next fight, docs/next/guardian.md)
    private static void checkGuardian(CoreFactory factory) {
        checkGuardianRules(factory);
        checkGuardianSummoning(factory);
        checkGuardianAegis(factory);
        checkGuardianPlanner(factory);
    }
    private static void checkGuardianRules(CoreFactory factory) {
        var rules = factory.guardianRules();
        var crystals = rules.crystalOffsets();
        require(crystals.size() == 18 && new java.util.HashSet<>(crystals).size() == 18, "Eighteen distinct guardian crystals");
        double previous = -1;
        for (var offset : crystals) {
            double angle = Math.atan2(offset.z(), offset.x());
            if (angle < 0) angle += Math.PI * 2;
            require(angle >= previous - 1.0E-9, "Crystals are raised in angular order");
            previous = angle;
            require(offset.y() > 0 && Math.hypot(offset.x(), offset.z()) > 30, "Crystals float over the island away from the heart");
        }
        require(rules.inSummonTrigger(10, 5, 10) && !rules.inSummonTrigger(40, 0, 0) && !rules.inSummonTrigger(0, 40, 0), "Summon trigger is a cylinder");
        var point = rules.orbitPoint(1.0, 0.0, false);
        var bare = rules.orbitPoint(1.0, 0.0, true);
        require(Math.hypot(bare.x(), bare.z()) < Math.hypot(point.x(), point.z()) && bare.y() < point.y(), "Bare orbit is tighter and lower");
        require(rules.musicStage(false, false, false, net.solarspire.draconicnext.api.guardian.SpawnStage.DORMANT, false, 0, 0)
                == net.solarspire.draconicnext.api.guardian.MusicStage.NONE, "Dormant fights are silent");
        require(rules.musicStage(false, false, false, null, true, 0.1F, 2) == net.solarspire.draconicnext.api.guardian.MusicStage.SHIELDED,
                "Living crystals keep the shielded track");
        require(rules.musicStage(false, false, false, null, true, 0.1F, 0) == net.solarspire.draconicnext.api.guardian.MusicStage.UNSHIELDED,
                "No crystals and a weak aegis switch to the exposed track");
        require(rules.musicStage(false, true, true, null, true, 0, 0) == net.solarspire.draconicnext.api.guardian.MusicStage.DYING_DEVOURER, "Devourer death track");
        var settings = net.solarspire.draconicnext.api.guardian.GuardianSettings.DEFAULTS;
        var guardianHit = rules.crystalHit(settings, net.solarspire.draconicnext.api.guardian.CrystalHit.Source.GUARDIAN, false);
        var playerHit = rules.crystalHit(settings, net.solarspire.draconicnext.api.guardian.CrystalHit.Source.OTHER, false);
        var fracturedHit = rules.crystalHit(settings, net.solarspire.draconicnext.api.guardian.CrystalHit.Source.OTHER, true);
        require(guardianHit.fracture() && !playerHit.fracture() && playerHit.modifier() < 0.5F && fracturedHit.modifier() == 1F,
                "Guardian fire fractures crystals; players chip intact wards and break fractured ones");
        require(rules.regenerateCrystalWard(10, 400, 50, false) == 10 && rules.regenerateCrystalWard(10, 400, 200, true) == 10
                && rules.regenerateCrystalWard(10, 400, 200, false) > 10, "Crystal wards regenerate only when quiet and intact");
        require(rules.boltDamage(10, 9, 70, 1) == 0 && rules.boltDamage(0, 9, 70, 1) > rules.boltDamage(4, 9, 70, 1)
                && rules.boltDamage(2, 9, 70, 0) < rules.boltDamage(2, 9, 70, 1), "Bolt splash falls off with distance and cover");
        require(rules.laserHeat(0) == 0 && rules.laserHeat(30) == 1 && rules.laserDamage(1) > rules.laserDamage(0), "Laser reaches full heat in 1.5 seconds");
        require(rules.boltDamage(0, 15, 15, 1) == 91F && Math.abs(rules.boltDamage(5, 15, 15, 1) - 51F) <= 1F
                && Math.abs(rules.boltDamage(10, 15, 15, 1) - 21F) <= 1F, "Bolts burst with the 1.12.2 splash (91 at the burst)");
        require(rules.laserDamage(0) == 0F && rules.laserDamage(0.5F) == 25F && rules.laserDamage(1) == 50F,
                "The laser ramps to 50 a tick");
        require(rules.laserTrackSpeed(0) < rules.laserTrackSpeed(100) && rules.laserTrackSpeed(10000) <= 4.0, "Laser focus accelerates to a cap");
        require(rules.laserTrackSpeed(0) >= 1.5, "Laser focus keeps up with a sprinting or flying player from the start");
        require(rules.stormRecharge(0) > rules.stormRecharge(1) && rules.stormRecharge(0) <= 60 && rules.stormRecharge(30) >= 14, "Storm volleys quicken");
        require(rules.novaRingRadius(10) >= 15D && rules.novaDamage() >= 30F, "Nova rings are fast and hit hard");
        require(rules.conclaveWithers(1) == 4 && rules.conclaveWithers(8) == 12, "Conclave scales with the fight");
        checkGuardianDeathTimeline();
        require(net.solarspire.draconicnext.api.guardian.GuardianTimeline.shouldSummonDevourer(3)
                && !net.solarspire.draconicnext.api.guardian.GuardianTimeline.shouldSummonDevourer(4)
                && net.solarspire.draconicnext.api.guardian.GuardianTimeline.shouldSummonDevourer(12), "Devourer hand-off schedule");
    }
    /** The death follows the original mod's timeline (docs/next/guardian.md section 1.8). */
    private static void checkGuardianDeathTimeline() {
        int[] ends = {GuardianTimeline.SPIRAL_END, GuardianTimeline.REACTION_END, GuardianTimeline.SUSPENSION_END, GuardianTimeline.DISINTEGRATION_END,
                GuardianTimeline.BUILDUP_END, GuardianTimeline.SHOCKWAVE_TICK, GuardianTimeline.END_TICK};
        require(java.util.Arrays.equals(ends, new int[]{80, 120, 160, 220, 250, 256, 296}), "Death stages keep the original timing");
        GuardianTimeline.Stage[] stages = GuardianTimeline.Stage.values();
        for (int i = 0; i < stages.length; i++) {
            int start = i == 0 ? 0 : ends[i - 1];
            require(GuardianTimeline.stageAt(start) == stages[i] && GuardianTimeline.stageAt(ends[i] - 0.01F) == stages[i], "Death stage " + stages[i] + " spans its window");
        }
        int experience = 0, firstDrop = -1;
        for (int tick = 0; tick <= GuardianTimeline.END_TICK; tick++) {
            int drop = GuardianTimeline.experienceAt(tick);
            if (drop > 0 && firstDrop < 0) firstDrop = tick;
            experience += drop;
        }
        require(experience == GuardianTimeline.DEATH_EXPERIENCE && firstDrop == GuardianTimeline.END_TICK, "Death drops all its experience at the end");
        require(!GuardianTimeline.deathBeamAt(GuardianTimeline.SPIRAL_END - 1) && GuardianTimeline.deathBeamAt(GuardianTimeline.SPIRAL_END)
                && !GuardianTimeline.deathBeamAt(GuardianTimeline.SUSPENSION_END), "Death beam spans the reaction and suspension");
        require(!GuardianTimeline.crateringAt(GuardianTimeline.SPIRAL_END) && GuardianTimeline.crateringAt(GuardianTimeline.SUSPENSION_END)
                && GuardianTimeline.craterReach(GuardianTimeline.SUSPENSION_END) == GuardianTimeline.CRATER_RADIUS
                && GuardianTimeline.craterDepth(0) == GuardianTimeline.CRATER_DEPTH && GuardianTimeline.craterDepth(GuardianTimeline.CRATER_RADIUS) == 0,
                "Crater opens out to its radius as a bowl during the death beam");
        require(GuardianTimeline.devourerTransformAt(GuardianTimeline.SPIRAL_END - 1) == 0 && GuardianTimeline.devourerTransformAt(GuardianTimeline.SPIRAL_END) == 1
                && GuardianTimeline.devourerTransformAt(GuardianTimeline.BUILDUP_END) == GuardianTimeline.DEVOURER_TRANSFORM_DURATION
                && GuardianTimeline.devourerTransformAt(GuardianTimeline.END_TICK) == GuardianTimeline.DEVOURER_TRANSFORM_DURATION,
                "Devourer crystal rise runs from the reaction to the end of the buildup");
    }
    private static void checkGuardianSummoning(CoreFactory factory) {
        var spawn = factory.createGuardianSpawnSequence();
        for (int i = 0; i < 50; i++) require(spawn.tick(false, 18).isEmpty(), "Dormant without a player");
        require(spawn.stage() == net.solarspire.draconicnext.api.guardian.SpawnStage.DORMANT, "Still dormant");
        var raised = new java.util.ArrayList<Integer>();
        var raiseTicks = new java.util.ArrayList<Integer>();
        int growls = 0, tick = 0;
        boolean summoned = false, released = false;
        while (!spawn.finished() && tick < 2000) {
            for (var event : spawn.tick(true, 18)) {
                switch (event.type()) {
                    case RAISE_CRYSTAL -> { raised.add(event.crystalIndex()); raiseTicks.add(tick); }
                    case GROWL_SKY, GROWL_SUMMON -> growls++;
                    case SUMMON_GUARDIAN -> summoned = true;
                    case RELEASE_CRYSTALS -> released = true;
                }
            }
            tick++;
        }
        require(spawn.finished() && summoned && released && growls == 6, "Summoning runs to the guardian with its growls");
        require(raised.size() == 18, "Every crystal is raised");
        for (int i = 0; i < 18; i++) require(raised.get(i) == i, "Crystals are raised once each, in order");
        require(raiseTicks.get(1) - raiseTicks.get(0) > raiseTicks.get(17) - raiseTicks.get(16), "Raising accelerates");
        var restored = factory.createGuardianSpawnSequence();
        restored.restore(net.solarspire.draconicnext.api.guardian.SpawnStage.CONVERGING, 60);
        var events = restored.tick(false, 18);
        require(events.size() == 2 && restored.finished(), "Restored summoning resumes where it was");
    }
    private static net.solarspire.draconicnext.api.guardian.GuardianController brain(CoreFactory factory) {
        return factory.createGuardianController(net.solarspire.draconicnext.api.guardian.GuardianSettings.DEFAULTS, 42L);
    }
    private static void checkGuardianAegis(CoreFactory factory) {
        var brain = brain(factory);
        float max = brain.maxShield();
        require(max == 12000F, "One-player aegis");
        float floor = brain.wardFloor(18, 18);
        require(floor > 0.5F * max && floor < max && brain.wardFloor(9, 18) < floor && brain.wardFloor(0, 18) == 0, "Ward floor follows living crystals");
        // Chip the aegis down to the floor; it never goes below while crystals live and health is untouched.
        float shield = max;
        for (int i = 0; i < 2000; i++) {
            var hit = brain.absorb(5000, shield, 18, 18, true);
            require(hit.healthDamage() == 0 && hit.shield() >= floor - 0.01F, "Living crystals protect the floor and health");
            require(shield - hit.shield() <= max * 0.025F * 1.25F + 0.01F, "Per-hit aegis cap");
            shield = hit.shield();
            brain.observe(1);
        }
        require(Math.abs(shield - floor) < 1F, "Aegis can be chipped to the ward floor");
        require(!brain.absorb(100, shield, 18, 18, true).accepted(), "Hits on the floor are deflected");
        // Regeneration waits after the last hit and needs crystals.
        brain.absorb(100, max, 18, 18, true);
        require(brain.regenerate(shield, 18, 18) == shield, "No regeneration right after a hit");
        for (int i = 0; i < 80; i++) brain.observe(1);
        require(brain.regenerate(shield, 18, 18) > shield && brain.regenerate(shield, 0, 18) == shield, "Crystal-fed regeneration after the delay");
        require(brain.backlash(shield, 18) < shield, "Crystal backlash strips aegis");
        // Burst limiter: a flood of hits in one tick is cut off.
        var fresh = brain(factory);
        float s = fresh.maxShield(), before = s;
        int accepted = 0;
        for (int i = 0; i < 20; i++) {
            var hit = fresh.absorb(1000, s, 0, 18, true);
            if (hit.accepted()) accepted++;
            s = hit.shield();
        }
        require(accepted <= 5 && before - s <= fresh.maxShield() * 0.025F * 4 + 0.01F, "Burst limiter caps rapid fire");
        // Health only once the aegis is gone; body hits are weaker than head hits.
        var health = brain(factory);
        var head = health.absorb(80, 0, 0, 18, true);
        var other = brain(factory);
        var body = other.absorb(80, 0, 0, 18, false);
        require(head.outcome() == net.solarspire.draconicnext.api.guardian.ShieldHit.Outcome.HEALTH && body.healthDamage() < head.healthDamage(),
                "Weak spot hits harder");
        require(head.healthDamage() <= 2500 * 0.05F + 0.01F, "Per-hit health cap");
        // Fight size scales the aegis and decays slowly.
        var crowd = brain(factory);
        crowd.observe(4);
        require(crowd.fightSize() == 4 && crowd.maxShield() > max, "Aegis scales with engaged players");
        for (int i = 0; i < 1199; i++) crowd.observe(1);
        require(crowd.fightSize() == 4, "Fight size is held for a minute");
        crowd.observe(1);
        require(crowd.fightSize() == 3, "Fight size then drops one step");
    }
    private static void checkGuardianPlanner(CoreFactory factory) {
        var brain = brain(factory);
        var calm = new net.solarspire.draconicnext.api.guardian.PlanningContext(0, 0, 30, -1, true, 1F, 1F, 18, 18);
        var none = new net.solarspire.draconicnext.api.guardian.PlanningContext(0, 0, -1, -1, true, 1F, 1F, 18, 18);
        for (int i = 0; i < 400; i++) require(!brain.plan(none).attacks(), "No attacks without targets");
        net.solarspire.draconicnext.api.guardian.AttackDecision decision = net.solarspire.draconicnext.api.guardian.AttackDecision.NONE;
        int waited = 0;
        while (!decision.attacks() && waited < 400) { decision = brain.plan(calm); brain.observe(1); waited++; }
        require(decision.attacks() && decision.phase().attack(), "The planner attacks once idle runs out");
        require(decision.phase() != net.solarspire.draconicnext.api.guardian.GuardianPhase.NOVA
                && decision.phase() != net.solarspire.draconicnext.api.guardian.GuardianPhase.STRAFE
                && decision.phase() != net.solarspire.draconicnext.api.guardian.GuardianPhase.CONCLAVE, "Context-gated attacks need their context");
        // Tempo: after an attack the next one follows within about five seconds (fury shortens it further).
        var pace = brain(factory);
        pace.attackStarted(net.solarspire.draconicnext.api.guardian.GuardianPhase.BARRAGE);
        pace.attackFinished(net.solarspire.draconicnext.api.guardian.GuardianPhase.BARRAGE, true);
        int gap = 0;
        for (var plan = pace.plan(calm); !plan.attacks() && gap < 400; plan = pace.plan(calm)) { pace.observe(1); gap++; }
        require(gap <= 101, "Attacks follow each other at the 1.12.2 pace");
        // Milestones force a charged attack once and are remembered across a reload.
        var milestone = brain(factory);
        var third = new net.solarspire.draconicnext.api.guardian.PlanningContext(0, 0, 30, -1, true, 1F, 1F, 12, 18);
        var forced = milestone.plan(third);
        require(forced.attacks() && forced.phase().charged(), "Crystal milestone forces a charged attack");
        var memory = milestone.memory();
        var reloaded = brain(factory);
        reloaded.restore(memory);
        require(!reloaded.plan(third).attacks(), "Fired milestones survive a reload");
        var allGone = new net.solarspire.draconicnext.api.guardian.PlanningContext(0, 0, 30, -1, true, 0.5F, 1F, 0, 18);
        net.solarspire.draconicnext.api.guardian.AttackDecision conclave = reloaded.plan(allGone);
        for (int i = 0; i < 4 && conclave.phase() != net.solarspire.draconicnext.api.guardian.GuardianPhase.CONCLAVE; i++) conclave = reloaded.plan(allGone);
        require(conclave.phase() == net.solarspire.draconicnext.api.guardian.GuardianPhase.CONCLAVE, "Losing every crystal triggers the conclave");
        reloaded.restore(new net.solarspire.draconicnext.api.guardian.GuardianMemory(99, -1, Float.NaN, 99));
        require(reloaded.fightSize() == 8 && reloaded.fury() == 0F, "Malformed memory is clamped");
        // Vendetta: a destroyed crystal sends the guardian after the player.
        var vendetta = brain(factory);
        vendetta.crystalDestroyed(true);
        var close = new net.solarspire.draconicnext.api.guardian.PlanningContext(0, 0, 30, 20, true, 1F, 1F, 18, 18);
        net.solarspire.draconicnext.api.guardian.AttackDecision revenge = net.solarspire.draconicnext.api.guardian.AttackDecision.NONE;
        for (int i = 0; i < 25 && !revenge.attacks(); i++) { vendetta.observe(1); revenge = vendetta.plan(close); }
        require(revenge.phase() == net.solarspire.draconicnext.api.guardian.GuardianPhase.DIVE
                && revenge.target() == net.solarspire.draconicnext.api.guardian.AttackDecision.Target.VENDETTA, "Vendetta dive");
        // Cooldowns and failure handling.
        var tempo = brain(factory);
        tempo.attackStarted(net.solarspire.draconicnext.api.guardian.GuardianPhase.STORM);
        tempo.attackFinished(net.solarspire.draconicnext.api.guardian.GuardianPhase.STORM, true);
        require(tempo.exposed(), "Charged attacks leave the guardian exposed");
        for (int i = 0; i < 3; i++) {
            tempo.attackStarted(net.solarspire.draconicnext.api.guardian.GuardianPhase.DIVE);
            tempo.attackFinished(net.solarspire.draconicnext.api.guardian.GuardianPhase.DIVE, false);
        }
        for (int i = 0; i < 500; i++) tempo.observe(1);
        net.solarspire.draconicnext.api.guardian.AttackDecision next = net.solarspire.draconicnext.api.guardian.AttackDecision.NONE;
        for (int i = 0; i < 400 && !next.attacks(); i++) next = tempo.plan(calm);
        require(next.attacks() && next.phase().charged() && next.phase() != net.solarspire.draconicnext.api.guardian.GuardianPhase.STORM,
                "Repeated failures switch to charged attacks off cooldown");
    }
    // endregion
    private static BigInteger total(EnergyStore a, EnergyStore b) { return BigInteger.valueOf(a.amount()).add(BigInteger.valueOf(b.amount())); }
    private static void equal(long expected, long actual) { require(expected == actual, "Expected " + expected + ", got " + actual); }
    private static void require(boolean condition, String message) { checks++; if (!condition) throw new AssertionError(message); }
    private static void fails(Class<? extends Throwable> type, Runnable action) {
        checks++;
        try { action.run(); } catch (Throwable error) { if (type.isInstance(error)) return; throw new AssertionError(error); }
        throw new AssertionError("Expected " + type.getSimpleName());
    }

    /** Draconium ore: 3-4 base dust, 0-2 more per fortune level; 4-8 experience plus 2 per fortune level. */
    private static void checkOreRules(CoreFactory factory) {
        var ores = factory.oreRules();
        equal(3, ores.draconiumDust(0, bound -> 0));
        equal(4, ores.draconiumDust(0, bound -> bound - 1));
        equal(3, ores.draconiumDust(3, bound -> 0));
        equal(10, ores.draconiumDust(3, bound -> bound - 1));
        equal(4 + 2 * 64, ores.draconiumDust(Integer.MAX_VALUE, bound -> bound - 1));
        equal(4, ores.draconiumExperience(0, bound -> 0));
        equal(14, ores.draconiumExperience(3, bound -> bound - 1));
        equal(Integer.MAX_VALUE, ores.draconiumExperience(Integer.MAX_VALUE, bound -> 4));
        fails(IllegalArgumentException.class, () -> ores.draconiumDust(-1, bound -> 0));
        fails(IllegalArgumentException.class, () -> ores.draconiumExperience(-1, bound -> 0));
    }
}
