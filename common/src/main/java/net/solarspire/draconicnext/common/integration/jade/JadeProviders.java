package net.solarspire.draconicnext.common.integration.jade;

import net.solarspire.draconicnext.api.energy.EnergyCoreController;
import net.solarspire.draconicnext.api.fusion.FusionController;
import net.solarspire.draconicnext.api.machine.GeneratorController;
import net.solarspire.draconicnext.api.machines.MachineRules;
import net.solarspire.draconicnext.api.reactor.ReactorPhase;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.CrystalBlockEntity;
import net.solarspire.draconicnext.common.block.CrystalRelayBlock;
import net.solarspire.draconicnext.common.block.EnergyCoreBlockEntity;
import net.solarspire.draconicnext.common.block.EnergyInfuserBlock;
import net.solarspire.draconicnext.common.block.EnergyInfuserBlockEntity;
import net.solarspire.draconicnext.common.block.EnergyPylonBlockEntity;
import net.solarspire.draconicnext.common.block.EnergyStabilizerBlockEntity;
import net.solarspire.draconicnext.common.block.EnergyStructureBlock;
import net.solarspire.draconicnext.common.block.FlowGateBlock;
import net.solarspire.draconicnext.common.block.FlowGateBlockEntity;
import net.solarspire.draconicnext.common.block.FusionBlock;
import net.solarspire.draconicnext.common.block.FusionCoreBlockEntity;
import net.solarspire.draconicnext.common.block.FusionInjectorBlockEntity;
import net.solarspire.draconicnext.common.block.GeneratorBlock;
import net.solarspire.draconicnext.common.block.GeneratorBlockEntity;
import net.solarspire.draconicnext.common.block.GrinderBlock;
import net.solarspire.draconicnext.common.block.GrinderBlockEntity;
import net.solarspire.draconicnext.common.item.EnergyItem;
import net.solarspire.draconicnext.common.machines.CelestialManipulatorBlock;
import net.solarspire.draconicnext.common.machines.CelestialManipulatorBlockEntity;
import net.solarspire.draconicnext.common.machines.DraconiumChestBlock;
import net.solarspire.draconicnext.common.machines.DraconiumChestBlockEntity;
import net.solarspire.draconicnext.common.machines.EntityDetectorBlock;
import net.solarspire.draconicnext.common.machines.EntityDetectorBlockEntity;
import net.solarspire.draconicnext.common.machines.StabilizedSpawnerBlock;
import net.solarspire.draconicnext.common.machines.StabilizedSpawnerBlockEntity;
import net.solarspire.draconicnext.common.reactor.ReactorComponentBlock;
import net.solarspire.draconicnext.common.reactor.ReactorComponentBlockEntity;
import net.solarspire.draconicnext.common.reactor.ReactorCoreBlock;
import net.solarspire.draconicnext.common.reactor.ReactorCoreBlockEntity;
import net.solarspire.draconicnext.common.tools.ToolTooltips;
import net.solarspire.draconicnext.common.transport.DislocatorReceptacleBlock;
import net.solarspire.draconicnext.common.transport.DislocatorReceptacleBlockEntity;
import net.solarspire.draconicnext.common.wireless.WirelessCrystalBlock;
import net.solarspire.draconicnext.common.wireless.WirelessCrystalBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Jade tooltips for Draconic Next blocks. Each provider reads its block entity into a small tag on the server (Jade
 * syncs it to the client) and turns that tag into tooltip lines. Without Jade on the server the client reads its own,
 * possibly stale, copy of the block entity instead. Lang keys: {@code jade.draconicnext.*}; toggles:
 * {@code config.jade.plugin_draconicnext.<provider>}.
 */
final class JadeProviders {
    private JadeProviders() {}

    /**
     * One tooltip provider: a block entity type, the block classes it shows on and the tag it syncs. {@link #read}
     * returns the block entity the values come from (the block's own, or for multiblock parts the controller), or null.
     */
    abstract static class Provider implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
        private final Identifier uid;
        private final List<Class<?>> serverTargets;
        private final List<Class<? extends Block>> blocks;
        Provider(String name, List<Class<?>> serverTargets, List<Class<? extends Block>> blocks) {
            uid = DraconicNext.id(name);
            this.serverTargets = serverTargets;
            this.blocks = blocks;
        }
        @Override public final Identifier getUid() { return uid; }
        final List<Class<?>> serverTargets() { return serverTargets; }
        final List<Class<? extends Block>> blocks() { return blocks; }

        /** Writes the values shown for {@code entity}; returns false when there is nothing to show. */
        abstract boolean write(BlockEntity entity, CompoundTag out);
        abstract void show(CompoundTag data, Consumer<Component> lines);

        @Override public final void appendServerData(CompoundTag data, BlockAccessor accessor) {
            var tag = collect(accessor.getBlockEntity());
            if (tag != null) data.put(uid.toString(), tag);
        }
        @Override public final void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            CompoundTag tag = accessor.getServerData().getCompound(uid.toString()).orElse(null);
            if (tag == null && !accessor.isServerConnected()) tag = collect(accessor.getBlockEntity());
            if (tag != null) show(tag, tooltip::add);
        }
        private CompoundTag collect(BlockEntity entity) {
            if (entity == null || entity.getLevel() == null) return null;
            var tag = new CompoundTag();
            return write(entity, tag) ? tag : null;
        }
    }

    // ---- Formatting ----

    static MutableComponent line(String key, Object... args) {
        return Component.translatable("jade.draconicnext." + key, args).withStyle(ChatFormatting.GRAY);
    }
    static String energy(long value) { return ToolTooltips.formatNumber(Math.max(0, value)); }
    static String percent(double fraction) {
        double value = Math.clamp(fraction, 0, 1) * 100;
        return String.format(Locale.ROOT, value > 0 && value < 10 ? "%.1f%%" : "%.0f%%", value);
    }
    static String percent(long amount, long capacity) { return capacity <= 0 ? "0%" : percent((double) amount / capacity); }
    static Component value(Object value, ChatFormatting colour) { return Component.literal(String.valueOf(value)).withStyle(colour); }
    private static <T extends BlockEntity> BlockEntity at(Level level, BlockPos pos, Class<T> type) {
        return pos != null && level.hasChunkAt(pos) && type.isInstance(level.getBlockEntity(pos)) ? level.getBlockEntity(pos) : null;
    }

    // ---- Machines ----

    static final Provider GENERATOR = new Provider("generator", List.of(GeneratorBlockEntity.class), List.of(GeneratorBlock.class)) {
        @Override boolean write(BlockEntity entity, CompoundTag out) {
            if (!(entity instanceof GeneratorBlockEntity generator)) return false;
            out.putLong("output", generator.lastOutput());
            out.putInt("fuel", generator.fuelProgress());
            out.putInt("heat", generator.heat());
            out.putBoolean("paused", generator.getLevel().hasNeighborSignal(generator.getBlockPos()));
            return true;
        }
        @Override void show(CompoundTag data, Consumer<Component> lines) {
            if (data.getBooleanOr("paused", false)) lines.accept(line("paused").withStyle(ChatFormatting.RED));
            lines.accept(line("generator.output", value(energy(data.getLongOr("output", 0)), ChatFormatting.WHITE)));
            int fuel = data.getIntOr("fuel", 0);
            if (fuel > 0) lines.accept(line("generator.fuel", value(percent(fuel / 1000D), ChatFormatting.WHITE)));
            lines.accept(line("generator.heat", value(percent(data.getIntOr("heat", 0) / (double) GeneratorController.MAX_HEAT), ChatFormatting.GOLD)));
        }
    };

    static final Provider GRINDER = new Provider("grinder", List.of(GrinderBlockEntity.class), List.of(GrinderBlock.class)) {
        @Override boolean write(BlockEntity entity, CompoundTag out) {
            if (!(entity instanceof GrinderBlockEntity grinder)) return false;
            out.putBoolean("paused", grinder.getLevel().hasNeighborSignal(grinder.getBlockPos()));
            out.putBoolean("active", grinder.active());
            out.putInt("kills", grinder.lastKills());
            return true;
        }
        @Override void show(CompoundTag data, Consumer<Component> lines) {
            if (data.getBooleanOr("paused", false)) lines.accept(line("paused").withStyle(ChatFormatting.RED));
            else if (!data.getBooleanOr("active", false)) lines.accept(line("grinder.idle").withStyle(ChatFormatting.YELLOW));
            lines.accept(line("grinder.kills", value(data.getIntOr("kills", 0), ChatFormatting.WHITE)));
        }
    };

    static final Provider INFUSER = new Provider("energy_infuser", List.of(EnergyInfuserBlockEntity.class), List.of(EnergyInfuserBlock.class)) {
        @Override boolean write(BlockEntity entity, CompoundTag out) {
            if (!(entity instanceof EnergyInfuserBlockEntity infuser)) return false;
            out.putBoolean("charging", infuser.charging());
            out.putLong("rate", infuser.lastRate());
            ItemStack stack = infuser.getItem(0);
            if (stack.getItem() instanceof EnergyItem item) {
                var energy = item.detachedEnergy(stack);
                out.putLong("item", energy.amount());
                out.putLong("item_capacity", energy.limits().capacity());
            }
            return true;
        }
        @Override void show(CompoundTag data, Consumer<Component> lines) {
            if (data.getBooleanOr("charging", false)) lines.accept(line("infuser.charging", value(energy(data.getLongOr("rate", 0)), ChatFormatting.WHITE)));
            else lines.accept(line("idle"));
            long capacity = data.getLongOr("item_capacity", 0), stored = data.getLongOr("item", 0);
            if (capacity > 0) lines.accept(line("infuser.item", value(percent(stored, capacity), ChatFormatting.AQUA), energy(stored), energy(capacity)));
        }
    };

    static final Provider FUSION = new Provider("fusion_core", List.of(FusionCoreBlockEntity.class), List.of(FusionBlock.class)) {
        @Override boolean write(BlockEntity entity, CompoundTag out) {
            if (!(entity instanceof FusionCoreBlockEntity core)) return false;
            boolean client = core.getLevel().isClientSide();
            FusionController.Phase phase = client ? core.clientPhase() : core.phase();
            out.putString("phase", phase.name());
            out.putInt("progress", core.progressPermille());
            if (phase != FusionController.Phase.IDLE) {
                out.putInt("injectors", core.participants().size());
                out.putInt("charged", core.chargedInjectors());
                if (core.plan() != null) out.putInt("tier", core.plan().recipeTier());
            }
            if (client) return phase != FusionController.Phase.IDLE;
            // The preview walks the injectors in reach; only running crafts and cores holding a catalyst ask for it.
            if (phase == FusionController.Phase.IDLE && core.getItem(0).isEmpty()) return true;
            var preview = core.preview();
            out.putInt("status", preview.status());
            if (preview.status() == FusionCoreBlockEntity.NO_RECIPE) return true;
            out.putLong("energy", preview.energy());
            out.putLong("charged_energy", preview.charged());
            if (!preview.output().isEmpty()) out.putString("output", BuiltInRegistries.ITEM.getKey(preview.output().getItem()).toString());
            return true;
        }
        @Override void show(CompoundTag data, Consumer<Component> lines) {
            FusionController.Phase phase;
            try { phase = FusionController.Phase.valueOf(data.getStringOr("phase", "IDLE")); } catch (IllegalArgumentException unknown) { phase = FusionController.Phase.IDLE; }
            String progress = percent(data.getIntOr("progress", 0) / 1000D);
            switch (phase) {
                case IDLE -> {
                    int status = data.getIntOr("status", -1);
                    if (status == FusionCoreBlockEntity.CAN_CRAFT) lines.accept(line("fusion.can_craft").withStyle(ChatFormatting.GREEN));
                    else if (status == FusionCoreBlockEntity.NO_RECIPE) lines.accept(line("fusion.no_recipe"));
                    else if (status == FusionCoreBlockEntity.TIER_LOW) lines.accept(line("fusion.tier_low").withStyle(ChatFormatting.RED));
                    else if (status == FusionCoreBlockEntity.OUTPUT_OBSTRUCTED) lines.accept(line("fusion.output_obstructed").withStyle(ChatFormatting.RED));
                }
                case CHARGING -> {
                    lines.accept(line("fusion.charging", value(progress, ChatFormatting.GOLD)));
                    int injectors = data.getIntOr("injectors", 0);
                    if (injectors > 0) lines.accept(line("fusion.injectors_charged", value(data.getIntOr("charged", 0), ChatFormatting.WHITE), injectors));
                }
                case FUSING, READY -> {
                    // The same stages the animation shows: lift-off, orbit, convergence.
                    int stage = phase == FusionController.Phase.READY ? FusionCoreBlockEntity.STAGE_CONVERGE
                            : FusionCoreBlockEntity.fusingStage(data.getIntOr("progress", 0) / 1000F);
                    lines.accept(line("fusion.fusing_stage", Component.translatable("jade.draconicnext.fusion.stage." + STAGES[stage]).withStyle(ChatFormatting.LIGHT_PURPLE),
                            value(progress, ChatFormatting.GOLD)));
                }
            }
            if (phase != FusionController.Phase.IDLE && data.contains("tier")) {
                lines.accept(line("fusion.recipe_tier", tier(data.getIntOr("tier", 0))));
            }
            var output = data.getString("output").map(Identifier::tryParse).flatMap(BuiltInRegistries.ITEM::getOptional);
            output.ifPresent(item -> lines.accept(line("fusion.output", new ItemStack(item).getHoverName().copy().withStyle(ChatFormatting.WHITE))));
            long required = data.getLongOr("energy", 0);
            if (required > 0) {
                long charged = data.getLongOr("charged_energy", 0);
                lines.accept(line("fusion.energy", value(energy(charged), ChatFormatting.WHITE), energy(required), percent(charged, required)));
            }
        }
    };

    static final String[] STAGES = {"lift", "orbit", "converge"};
    static final String[] TIERS = {"basic", "wyvern", "draconic", "chaotic"};
    static Component tier(int tier) {
        return Component.translatable("jade.draconicnext.fusion.tier." + TIERS[Math.clamp(tier, 0, 3)]).withStyle(ChatFormatting.WHITE);
    }

    /** Fusion injectors: tier, single item mode and the part they play in a craft (charge of their share, fusing). */
    static final Provider INJECTOR = new Provider("fusion_injector", List.of(FusionInjectorBlockEntity.class), List.of(FusionBlock.class)) {
        @Override boolean write(BlockEntity entity, CompoundTag out) {
            if (!(entity instanceof FusionInjectorBlockEntity injector)) return false;
            boolean client = injector.getLevel().isClientSide();
            out.putInt("tier", injector.tier());
            out.putBoolean("single", injector.singleItem());
            // Clients do not know the owning core; they only see the synced charge.
            FusionController.Phase phase = client ? FusionController.Phase.IDLE : injector.ownerPhase();
            out.putString("phase", phase.name());
            out.putInt("charge", Math.round((client ? injector.clientCharge() : injector.chargeFraction()) * 1000));
            return true;
        }
        @Override void show(CompoundTag data, Consumer<Component> lines) {
            lines.accept(line("injector.tier", tier(data.getIntOr("tier", 0))));
            boolean single = data.getBooleanOr("single", false);
            lines.accept(line("injector.single_item", Component.translatable(single ? "jade.draconicnext.injector.active" : "jade.draconicnext.injector.inactive")
                    .withStyle(single ? ChatFormatting.GREEN : ChatFormatting.WHITE)));
            String phase = data.getStringOr("phase", "IDLE");
            int charge = data.getIntOr("charge", 0);
            if (phase.equals(FusionController.Phase.CHARGING.name())) {
                lines.accept(charge >= 1000 ? line("injector.charged").withStyle(ChatFormatting.GREEN)
                        : line("injector.charging", value(percent(charge / 1000D), ChatFormatting.GOLD)));
            } else if (phase.equals(FusionController.Phase.FUSING.name()) || phase.equals(FusionController.Phase.READY.name())) {
                lines.accept(line("injector.fusing").withStyle(ChatFormatting.LIGHT_PURPLE));
            }
        }
    };

    // ---- Energy storage ----

    /**
     * Energy core readouts on the core and on the stabilizers and pylons of its structure. The shell blocks show nothing:
     * {@link DEJadePlugin} hides them from Jade.
     */
    static final Provider ENERGY_CORE = new Provider("energy_core", List.of(EnergyCoreBlockEntity.class, EnergyStabilizerBlockEntity.class,
            EnergyPylonBlockEntity.class), List.of(EnergyStructureBlock.class)) {
        @Override boolean write(BlockEntity entity, CompoundTag out) {
            Level level = entity.getLevel();
            BlockEntity found = switch (entity) {
                case EnergyCoreBlockEntity core -> core;
                case EnergyStabilizerBlockEntity stabilizer -> {
                    var controller = stabilizer.member() ? at(level, stabilizer.controllerPos(), EnergyStabilizerBlockEntity.class) : stabilizer;
                    yield controller instanceof EnergyStabilizerBlockEntity centre ? at(level, centre.claimant(), EnergyCoreBlockEntity.class) : null;
                }
                case EnergyPylonBlockEntity pylon -> {
                    out.putBoolean("pylon", true);
                    out.putBoolean("output", pylon.getBlockState().getValue(EnergyStructureBlock.OUTPUT));
                    out.putBoolean("lens", pylon.lens() != 0);
                    yield pylon.connectedCore();
                }
                default -> null;
            };
            if (!(found instanceof EnergyCoreBlockEntity core)) return out.contains("pylon");
            var controller = core.controller();
            out.putBoolean("remote", core != entity);
            out.putInt("tier", controller.tier());
            out.putString("phase", controller.phase().name());
            out.putDouble("forming", controller.formingProgress());
            out.putLong("stored", controller.energy().amount());
            out.putLong("capacity", controller.energy().limits().capacity());
            out.putLong("rate", core.transferRate());
            return true;
        }
        @Override void show(CompoundTag data, Consumer<Component> lines) {
            if (data.getBooleanOr("pylon", false)) {
                lines.accept(line("pylon.mode", Component.translatable(data.getBooleanOr("output", false) ? "jade.draconicnext.output" : "jade.draconicnext.input")
                        .withStyle(ChatFormatting.WHITE)));
                if (!data.getBooleanOr("lens", false)) lines.accept(line("pylon.no_lens").withStyle(ChatFormatting.RED));
                else if (!data.contains("tier")) lines.accept(line("pylon.no_core").withStyle(ChatFormatting.RED));
            }
            if (!data.contains("tier")) return;
            boolean remote = data.getBooleanOr("remote", false);
            lines.accept(line("energy_core.tier", value(data.getIntOr("tier", 1), ChatFormatting.WHITE)));
            String phase = data.getStringOr("phase", "IDLE");
            if (phase.equals(EnergyCoreController.Phase.FORMING.name())) {
                lines.accept(line("energy_core.forming", value(percent(data.getDoubleOr("forming", 0)), ChatFormatting.GOLD)));
            } else {
                boolean online = phase.equals(EnergyCoreController.Phase.ONLINE.name());
                lines.accept(line(online ? "energy_core.online" : "energy_core.offline").withStyle(online ? ChatFormatting.GREEN : ChatFormatting.RED));
            }
            long stored = data.getLongOr("stored", 0), capacity = data.getLongOr("capacity", 0);
            // The core and pylons show the stored energy as Jade's energy bar; stabilizers get it as text.
            if (remote && !data.getBooleanOr("pylon", false)) {
                lines.accept(line("stored", value(energy(stored), ChatFormatting.WHITE), energy(capacity), percent(stored, capacity)));
            }
            long rate = data.getLongOr("rate", 0);
            if (rate != 0) lines.accept(line("energy_core.rate", value((rate > 0 ? "+" : "-") + energy(Math.abs(rate)), rate > 0 ? ChatFormatting.GREEN : ChatFormatting.RED)));
        }
    };

    // ---- Reactor ----

    static final Provider REACTOR = new Provider("reactor", List.of(ReactorCoreBlockEntity.class, ReactorComponentBlockEntity.class),
            List.of(ReactorCoreBlock.class, ReactorComponentBlock.class)) {
        @Override boolean write(BlockEntity entity, CompoundTag out) {
            ReactorCoreBlockEntity core;
            if (entity instanceof ReactorComponentBlockEntity component) {
                out.putString("signal", component.signal().name().toLowerCase(Locale.ROOT));
                core = component.core();
                if (core == null) { out.putBoolean("unlinked", true); return true; }
            } else if (entity instanceof ReactorCoreBlockEntity self) {
                core = self;
            } else {
                return false;
            }
            var state = core.controller().snapshot();
            out.putString("phase", state.phase().name());
            out.putString("stability", core.controller().stability().name());
            out.putDouble("temperature", state.temperature());
            out.putDouble("containment", state.maxContainment() <= 0 ? 0 : state.containment() / state.maxContainment());
            out.putLong("reservoir", state.reservoir());
            out.putLong("max_reservoir", state.maxReservoir());
            double fuel = state.fuel() + state.chaos();
            out.putDouble("fuel", fuel);
            out.putDouble("burn_up", fuel <= 0 ? 0 : state.chaos() / fuel);
            out.putDouble("generation", core.rates().generation());
            out.putBoolean("fail_safe", state.failSafe());
            if (state.phase() == ReactorPhase.BEYOND_HOPE) out.putInt("countdown", core.explosionCountdown());
            return true;
        }
        @Override void show(CompoundTag data, Consumer<Component> lines) {
            if (data.getBooleanOr("unlinked", false)) {
                lines.accept(line("reactor.unlinked").withStyle(ChatFormatting.RED));
            } else if (data.contains("phase")) {
                String phase = data.getStringOr("phase", "INVALID").toLowerCase(Locale.ROOT);
                boolean online = phase.equals("running") || phase.equals("warming_up") || phase.equals("stopping");
                MutableComponent status = Component.translatable("gui.draconicnext.reactor.status." + phase)
                        .withStyle(phase.equals("beyond_hope") ? ChatFormatting.DARK_RED : online ? ChatFormatting.GREEN : ChatFormatting.WHITE);
                if (online) {
                    String stability = data.getStringOr("stability", "STABLE").toLowerCase(Locale.ROOT);
                    status.append(Component.literal(" (").append(Component.translatable("gui.draconicnext.reactor.stability." + stability)).append(")")
                            .withStyle(stability.equals("stable") ? ChatFormatting.GREEN : stability.equals("strained") ? ChatFormatting.YELLOW : ChatFormatting.RED));
                }
                lines.accept(line("reactor.status", status));
                int countdown = data.getIntOr("countdown", -1);
                if (countdown >= 0) lines.accept(line("reactor.detonation", value(countdown / 20, ChatFormatting.DARK_RED)).withStyle(ChatFormatting.RED));
                double temperature = data.getDoubleOr("temperature", 20);
                lines.accept(line("reactor.temperature", value(String.format(Locale.ROOT, "%,.0f", temperature),
                        temperature > 8000 ? ChatFormatting.RED : temperature > 5000 ? ChatFormatting.GOLD : ChatFormatting.WHITE)));
                double field = data.getDoubleOr("containment", 0);
                if (!phase.equals("cold") && !phase.equals("invalid") || field > 0) {
                    lines.accept(line("reactor.containment", value(percent(field), field < .25 ? ChatFormatting.RED : field < .5 ? ChatFormatting.GOLD : ChatFormatting.AQUA)));
                }
                long reservoir = data.getLongOr("reservoir", 0), maxReservoir = data.getLongOr("max_reservoir", 0);
                if (maxReservoir > 0) lines.accept(line("reactor.reservoir", value(energy(reservoir), ChatFormatting.WHITE), energy(maxReservoir), percent(reservoir, maxReservoir)));
                double generation = data.getDoubleOr("generation", 0);
                if (generation > 0) lines.accept(line("reactor.generation", value(energy(Math.round(generation)), ChatFormatting.WHITE)));
                if (data.getDoubleOr("fuel", 0) > 0) lines.accept(line("reactor.burn_up", value(percent(data.getDoubleOr("burn_up", 0)), ChatFormatting.WHITE)));
                else lines.accept(line("reactor.no_fuel").withStyle(ChatFormatting.YELLOW));
                if (data.getBooleanOr("fail_safe", false)) lines.accept(line("reactor.fail_safe"));
            }
            data.getString("signal").ifPresent(signal -> lines.accept(line("reactor.signal",
                    Component.translatable("gui.draconicnext.reactor.signal." + signal + ".btn").withStyle(ChatFormatting.WHITE))));
        }
    };

    // ---- Energy transport ----

    static final Provider FLOW_GATE = new Provider("flow_gate", List.of(FlowGateBlockEntity.class), List.of(FlowGateBlock.class)) {
        @Override boolean write(BlockEntity entity, CompoundTag out) {
            if (!(entity instanceof FlowGateBlockEntity gate)) return false;
            out.putBoolean("fluid", gate.fluid());
            out.putLong("limit", gate.currentLimit());
            out.putLong("low", gate.controller().low());
            out.putLong("high", gate.controller().high());
            out.putString("response", gate.controller().response().name().toLowerCase(Locale.ROOT));
            out.putInt("signal", gate.signal());
            return true;
        }
        @Override void show(CompoundTag data, Consumer<Component> lines) {
            String unit = data.getBooleanOr("fluid", false) ? " mB/t" : " FE/t";
            lines.accept(line("flow_gate.limit", value(energy(data.getLongOr("limit", 0)) + unit, ChatFormatting.WHITE)));
            lines.accept(line("flow_gate.range", energy(data.getLongOr("low", 0)) + unit, energy(data.getLongOr("high", 0)) + unit));
            lines.accept(line("flow_gate.signal", value(data.getIntOr("signal", 0), ChatFormatting.RED),
                    Component.translatable("gui.draconicnext.flow_gate.response." + data.getStringOr("response", "smooth"))));
        }
    };

    static final Provider CRYSTAL = new Provider("crystal", List.of(CrystalBlockEntity.class, WirelessCrystalBlockEntity.class),
            List.of(CrystalRelayBlock.class, WirelessCrystalBlock.class)) {
        @Override boolean write(BlockEntity entity, CompoundTag out) {
            if (entity instanceof CrystalBlockEntity crystal) {
                out.putInt("links", crystal.controller().links().size());
                out.putInt("max_links", crystal.controller().maxLinks());
                if (crystal.direct()) out.putBoolean("output", crystal.getBlockState().getValue(CrystalRelayBlock.OUTPUT));
                return true;
            }
            if (entity instanceof WirelessCrystalBlockEntity wireless) {
                var controller = wireless.controller();
                out.putInt("links", controller.links().size());
                out.putInt("max_links", controller.maxLinks());
                out.putInt("receivers", controller.receivers().size());
                out.putInt("max_receivers", controller.maxReceivers());
                out.putBoolean("output", !controller.inputMode());
                return true;
            }
            return false;
        }
        @Override void show(CompoundTag data, Consumer<Component> lines) {
            lines.accept(line("crystal.links", value(data.getIntOr("links", 0), ChatFormatting.WHITE), data.getIntOr("max_links", 0)));
            if (data.contains("receivers")) lines.accept(line("crystal.receivers", value(data.getIntOr("receivers", 0), ChatFormatting.WHITE), data.getIntOr("max_receivers", 0)));
            data.getBoolean("output").ifPresent(output -> lines.accept(line("crystal.mode",
                    Component.translatable(output ? "jade.draconicnext.output" : "jade.draconicnext.input").withStyle(ChatFormatting.WHITE))));
        }
    };

    // ---- Other machines ----

    static final Provider CHEST = new Provider("draconium_chest", List.of(DraconiumChestBlockEntity.class), List.of(DraconiumChestBlock.class)) {
        @Override boolean write(BlockEntity entity, CompoundTag out) {
            if (!(entity instanceof DraconiumChestBlockEntity chest)) return false;
            out.putString("mode", chest.mode().name().toLowerCase(Locale.ROOT));
            out.putInt("heat", chest.heat());
            out.putDouble("progress", chest.smeltProgress());
            return true;
        }
        @Override void show(CompoundTag data, Consumer<Component> lines) {
            lines.accept(line("chest.mode", Component.translatable("jade.draconicnext.chest.mode." + data.getStringOr("mode", "off")).withStyle(ChatFormatting.WHITE)));
            int heat = data.getIntOr("heat", 0);
            if (heat > 0) lines.accept(line("chest.heat", value(percent(heat / 1000D), ChatFormatting.GOLD)));
            double progress = data.getDoubleOr("progress", 0);
            if (progress > 0) lines.accept(line("chest.progress", value(percent(progress), ChatFormatting.WHITE)));
        }
    };

    static final Provider CELESTIAL = new Provider("celestial_manipulator", List.of(CelestialManipulatorBlockEntity.class), List.of(CelestialManipulatorBlock.class)) {
        @Override boolean write(BlockEntity entity, CompoundTag out) {
            if (!(entity instanceof CelestialManipulatorBlockEntity manipulator)) return false;
            out.putString("phase", manipulator.phase().name().toLowerCase(Locale.ROOT));
            out.putInt("mode", manipulator.rsMode());
            return true;
        }
        @Override void show(CompoundTag data, Consumer<Component> lines) {
            String phase = data.getStringOr("phase", "idle");
            if (!phase.equals("idle")) lines.accept(line("celestial." + phase).withStyle(ChatFormatting.LIGHT_PURPLE));
            int mode = Math.clamp(data.getIntOr("mode", 0), 0, MachineRules.CelestialAction.values().length - 1);
            lines.accept(line("celestial.redstone", Component.translatable("gui.de.celMod.rs." + mode).withStyle(ChatFormatting.WHITE)));
        }
    };

    static final Provider DETECTOR = new Provider("entity_detector", List.of(EntityDetectorBlockEntity.class), List.of(EntityDetectorBlock.class)) {
        @Override boolean write(BlockEntity entity, CompoundTag out) {
            if (!(entity instanceof EntityDetectorBlockEntity detector)) return false;
            var config = detector.settings().config();
            out.putInt("output", detector.output());
            out.putInt("range", config.range());
            out.putInt("interval", config.scanInterval());
            if (detector.advanced()) out.putBoolean("pulse", config.pulseMode());
            out.putLong("cost", detector.scanCost());
            return true;
        }
        @Override void show(CompoundTag data, Consumer<Component> lines) {
            lines.accept(line("detector.output", value(data.getIntOr("output", 0), ChatFormatting.RED)));
            lines.accept(line("detector.range", value(data.getIntOr("range", 0), ChatFormatting.WHITE),
                    value(String.format(Locale.ROOT, "%.1f", data.getIntOr("interval", 0) / 20D), ChatFormatting.WHITE)));
            data.getBoolean("pulse").ifPresent(pulse -> lines.accept(line("detector.mode",
                    Component.translatable(pulse ? "jade.draconicnext.detector.pulse" : "jade.draconicnext.detector.level").withStyle(ChatFormatting.WHITE))));
            lines.accept(line("detector.cost", value(energy(data.getLongOr("cost", 0)), ChatFormatting.WHITE)));
        }
    };

    static final Provider SPAWNER = new Provider("stabilized_spawner", List.of(StabilizedSpawnerBlockEntity.class), List.of(StabilizedSpawnerBlock.class)) {
        @Override boolean write(BlockEntity entity, CompoundTag out) {
            if (!(entity instanceof StabilizedSpawnerBlockEntity spawner)) return false;
            out.putInt("tier", spawner.tier());
            spawner.entityType().ifPresent(type -> out.putString("mob", BuiltInRegistries.ENTITY_TYPE.getKey(type).toString()));
            out.putBoolean("active", spawner.active());
            out.putBoolean("powered", spawner.getLevel().hasNeighborSignal(spawner.getBlockPos()));
            return true;
        }
        @Override void show(CompoundTag data, Consumer<Component> lines) {
            var mob = data.getString("mob").map(Identifier::tryParse).flatMap(BuiltInRegistries.ENTITY_TYPE::getOptional);
            lines.accept(mob.<Component>map(type -> line("spawner.mob", type.getDescription().copy().withStyle(ChatFormatting.WHITE)))
                    .orElseGet(() -> line("spawner.empty").withStyle(ChatFormatting.YELLOW)));
            lines.accept(line("spawner.tier", Component.translatable("gui.draconicnext.spawner_tier." + Math.clamp(data.getIntOr("tier", 0), 0, 3))
                    .withStyle(ChatFormatting.WHITE)));
            if (data.getBooleanOr("powered", false)) lines.accept(line("paused").withStyle(ChatFormatting.RED));
            else if (mob.isPresent() && !data.getBooleanOr("active", false)) lines.accept(line("spawner.inactive").withStyle(ChatFormatting.YELLOW));
        }
    };

    static final Provider RECEPTACLE = new Provider("dislocator_receptacle", List.of(DislocatorReceptacleBlockEntity.class), List.of(DislocatorReceptacleBlock.class)) {
        @Override boolean write(BlockEntity entity, CompoundTag out) {
            if (!(entity instanceof DislocatorReceptacleBlockEntity receptacle)) return false;
            out.putBoolean("open", receptacle.active());
            return true;
        }
        @Override void show(CompoundTag data, Consumer<Component> lines) {
            boolean open = data.getBooleanOr("open", false);
            lines.accept(line(open ? "receptacle.open" : "receptacle.closed").withStyle(open ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY));
        }
    };

    static final List<Provider> ALL = List.of(GENERATOR, GRINDER, INFUSER, FUSION, INJECTOR, ENERGY_CORE, REACTOR, FLOW_GATE, CRYSTAL, CHEST, CELESTIAL,
            DETECTOR, SPAWNER, RECEPTACLE);
}
