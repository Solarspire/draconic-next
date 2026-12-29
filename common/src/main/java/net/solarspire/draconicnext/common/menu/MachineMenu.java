package net.solarspire.draconicnext.common.menu;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;

/**
 * Native slot synchronization and button validation for the machine menus. Slot positions match the machine GUI
 * textures (machine slots first, then the player's 27 + 9 slots, placed from one origin); the flow gates have no
 * slots. The fusion core adds 65 inactive
 * display slots after the player slots carrying the server-side recipe preview (output + ingredients).
 * <p>
 * Synced values are signed longs, each split over four 16-bit data slots. Common meaning: {@link #energy()} (L0),
 * {@link #capacity()} (L1), {@link #progress()} (L2), {@link #active()} (L3); see {@link #value(int)} for the rest.
 */
public final class MachineMenu extends AbstractContainerMenu {
    public enum Kind {
        GENERATOR("generator", 1), GRINDER("grinder", 1), FLUX_GATE("flux_gate", 0), FLUID_GATE("fluid_gate", 0), INFUSER("energy_infuser", 1), FUSION("fusion_crafting_core", 2), ENERGY_CORE("energy_storage_core", 0), DISENCHANTER("diss_enchanter", 3);
        public final String id;
        public final int slots;
        Kind(String id, int slots) { this.id = id; this.slots = slots; }
        /** GUI positions of the machine slots. */
        int[][] slotPositions() {
            return switch (this) {
                case GENERATOR -> new int[][]{{64, 35}};
                case GRINDER -> new int[][]{{97, 36}};
                case INFUSER -> new int[][]{{80, 22}};
                case FUSION -> new int[][]{{82, 26}, {82, 70}};
                case DISENCHANTER -> new int[][]{{27, 23}, {76, 23}, {134, 23}};
                default -> new int[0][];
            };
        }
        /** Player inventory origin (main inventory; hotbar 58px lower), or null without player slots. */
        int[] playerSlots() {
            return switch (this) {
                case GENERATOR, GRINDER -> new int[]{8, 80};
                case INFUSER -> new int[]{8, 58};
                case FUSION -> new int[]{10, 116};
                case DISENCHANTER -> new int[]{8, 60};
                case ENERGY_CORE -> new int[]{10, 126};
                case FLUX_GATE, FLUID_GATE -> null;
            };
        }
    }
    public static final int LONGS = 8, DATA_COUNT = LONGS * 4;
    /** Fusion display slots: one output preview and up to 64 ingredients. */
    public static final int FUSION_DISPLAY = 65;
    // Long indices (see value()).
    public static final int L_ENERGY = 0, L_CAPACITY = 1, L_PROGRESS = 2, L_ACTIVE = 3, L_EXTRA = 4, L_EXTRA2 = 5, L_EXTRA3 = 6, L_EXTRA4 = 7;
    private final Kind kind;
    private final Container container;
    private final ContainerData data;
    private final SimpleContainer display;
    private final int playerEnd;
    // Server-side cached state, refreshed in broadcastChanges.
    private FusionCoreBlockEntity.Preview preview = FusionCoreBlockEntity.Preview.NONE;
    private boolean stabilizersValid;
    private java.util.Map.Entry<net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState> invalidBlock;
    private int refresh;

    public MachineMenu(Kind kind, int id, Inventory player) {
        this(kind, id, player, new SimpleContainer(kind.slots), new SimpleContainerData(DATA_COUNT));
    }
    private MachineMenu(Kind kind, int id, Inventory player, Container container, ContainerData data) {
        super(DraconicNext.content().menus.get(kind).get(), id);
        this.kind = kind; this.container = container; this.data = data;
        checkContainerSize(container, kind.slots); checkContainerDataCount(data, DATA_COUNT);
        int[][] positions = kind.slotPositions();
        for (int slot = 0; slot < kind.slots; slot++) {
            int index = slot;
            addSlot(new Slot(container, slot, positions[slot][0], positions[slot][1], Slot.Section.CONTAINER) {
                @Override public boolean mayPlace(ItemStack stack) {
                    return !(kind == Kind.FUSION && index == 1 || kind == Kind.DISENCHANTER && index == 2) && container.canPlaceItem(index, stack);
                }
                @Override public boolean mayPickup(Player player) {
                    return !(container instanceof FusionCoreBlockEntity core && index == 0 && core.sealed()) && super.mayPickup(player);
                }
            });
        }
        int[] origin = kind.playerSlots();
        if (origin != null) {
            for (int row = 0; row < 3; row++) for (int column = 0; column < 9; column++) {
                addSlot(new Slot(player, column + row * 9 + 9, origin[0] + column * 18, origin[1] + row * 18, Slot.Section.INVENTORY));
            }
            for (int slot = 0; slot < 9; slot++) addSlot(new Slot(player, slot, origin[0] + slot * 18, origin[1] + 58, Slot.Section.HOTBAR));
        }
        playerEnd = slots.size();
        display = new SimpleContainer(kind == Kind.FUSION ? FUSION_DISPLAY : 0);
        for (int slot = 0; slot < display.getContainerSize(); slot++) {
            addSlot(new Slot(display, slot, -10_000, -10_000, Slot.Section.CONTAINER) {
                @Override public boolean mayPlace(ItemStack stack) { return false; }
                @Override public boolean mayPickup(Player player) { return false; }
                @Override public boolean isActive() { return false; }
            });
        }
        addDataSlots(data);
    }
    public Kind kind() { return kind; }
    /** Synced long value {@code index} (0 to {@link #LONGS} - 1). */
    public long value(int index) {
        long value = 0;
        for (int part = 0; part < 4; part++) value |= ((long) data.get(index * 4 + part) & 0xffff) << (part * 16);
        return value;
    }
    /** Stored energy; the low flow for flow gates. */
    public long energy() { return value(L_ENERGY); }
    /** Capacity; the high flow for flow gates. */
    public long capacity() { return value(L_CAPACITY); }
    /** Generator fuel left (per mille), fusion phase progress (per mille), core tier, flow gate redstone signal. */
    public int progress() { return (int) value(L_PROGRESS); }
    public boolean active() { return value(L_ACTIVE) != 0; }
    /** Server configuration in thousandths, so client cost previews match server charges. */
    public double disenchanterCostMultiplier() { return value(L_EXTRA) / 1000D; }
    /** Generator: combustion heat (per mille) and energy generated last tick. */
    public int generatorHeat() { return (int) value(L_EXTRA); }
    public long generatorOutput() { return value(L_EXTRA2); }
    /** Grinder: cost of killing a one-heart mob and kills made by the last sweep. */
    public long grinderStrikeCost() { return value(L_EXTRA); }
    public int grinderLastKills() { return (int) value(L_EXTRA2); }
    /** Infuser: energy moved into the item last tick and the spin-up progress. */
    public long infuserRate() { return value(L_EXTRA); }
    public int infuserSpin() { return (int) value(L_EXTRA2); }
    /** Flow gate: the current flow ({@code getFlow}). */
    public long flow() { return value(L_EXTRA); }
    /** Energy core: average transfer per tick. */
    public long transferRate() { return value(L_EXTRA); }
    /** Energy core flags: 1 stabilizers valid, 2 structure valid, 4 build guide. */
    public int coreFlags() { return (int) value(L_EXTRA2) & 0xFF; }
    /** Energy core colour (0xRRGGBB), or -1 for the charge colour. */
    public int coreColour() { return (int) (value(L_EXTRA2) >>> 8 & 0x1FFFFFF) - 1; }
    /** Energy core buttons: reset to the charge colour, and {@code CORE_COLOUR_FLAG | rgb} to set a colour. */
    public static final int CORE_COLOUR_DEFAULT = 5, CORE_COLOUR_FLAG = 0x1000000;
    /** Energy core: first invalid structure position ({@code BlockPos.asLong}) and the expected block's raw registry id. */
    public long invalidPos() { return value(L_EXTRA3); }
    public int expectedBlock() { return (int) value(L_EXTRA4); }
    /**
     * Fusion: {@link #energy()} is the charged energy, {@link #capacity()} the craft energy, {@link #progress()} the phase
     * progress in permille and {@link #fusionPhase()} the {@code FusionController.Phase} ordinal.
     */
    public int fusionPhase() { return (int) value(L_ACTIVE); }
    /** Fusion preview status ({@link FusionCoreBlockEntity#NO_RECIPE} ... {@link FusionCoreBlockEntity#ACTIVE}). */
    public int fusionStatus() { return (int) value(L_EXTRA); }
    /** Fusion recipe tier, or -1. */
    public int fusionRecipeTier() { return (int) (value(L_EXTRA2) & 0xF) - 1; }
    /** Lowest participating injector tier, or -1. */
    public int fusionInjectorTier() { return (int) (value(L_EXTRA2) >> 4 & 0xF) - 1; }
    public int fusionIngredients() { return (int) value(L_EXTRA3); }
    /** Fusion display stacks: 0 = recipe output, 1.. = ingredients. */
    public ItemStack displayStack(int index) { return display.getItem(index); }
    public boolean flowGate() { return kind == Kind.FLUX_GATE || kind == Kind.FLUID_GATE; }
    public boolean configureFlow(ServerPlayer player, long low, long high) {
        return container instanceof FlowGateBlockEntity gate && configureFlow(player, low, high, gate.controller().response());
    }
    public boolean configureFlow(ServerPlayer player, long low, long high, net.solarspire.draconicnext.api.machine.FlowGateController.Response response) {
        return player.containerMenu == this && stillValid(player) && player.mayBuild() && container instanceof FlowGateBlockEntity gate
                && !gate.overridden() && gate.getLevel() == player.level() && player.level().mayInteract(player, gate.getBlockPos()) && gate.configure(low, high, response);
    }
    /** A computer holds this gate at a fixed rate. Server only. */
    public boolean flowOverridden() { return container instanceof FlowGateBlockEntity gate && gate.overridden(); }
    /** Flow gate: response curve ordinal. */
    public int flowResponse() { return (int) value(L_EXTRA2); }
    @Override public boolean stillValid(Player player) { return container.stillValid(player); }
    @Override public void broadcastChanges() {
        if (refresh-- <= 0) {
            refresh = 5;
            if (container instanceof FusionCoreBlockEntity core) {
                preview = core.preview();
                display.setItem(0, preview.output());
                for (int i = 1; i < FUSION_DISPLAY; i++) display.setItem(i, i - 1 < preview.ingredients().size() ? preview.ingredients().get(i - 1) : ItemStack.EMPTY);
            }
            if (container instanceof EnergyCoreBlockEntity core) {
                stabilizersValid = core.stabilizersValid();
                invalidBlock = core.firstInvalidBlock();
            }
        }
        super.broadcastChanges();
    }
    @Override public boolean clickMenuButton(Player player, int button) {
        if (!(player instanceof ServerPlayer) || !stillValid(player) || !player.mayBuild()) return false;
        if (container instanceof MachineInventory machine && !machine.getLevel().mayInteract(player, machine.getBlockPos())) return false;
        if (container instanceof DisenchanterBlockEntity disenchanter) return disenchanter.extract((ServerPlayer) player, button);
        if (container instanceof EnergyCoreBlockEntity core) {
            refresh = 0;
            if (button == 0) {
                if (core.controller().phase() != net.solarspire.draconicnext.api.energy.EnergyCoreController.Phase.IDLE) { core.deactivate(null); return true; }
                return core.activate();
            }
            if (button == 1 && core.controller().tier() > 1) return core.selectTier(core.controller().tier() - 1);
            if (button == 2 && core.controller().tier() < net.solarspire.draconicnext.api.energy.EnergyCoreController.MAX_TIER) return core.selectTier(core.controller().tier() + 1);
            if (button == 3) return core.startAssembly((ServerPlayer) player);
            if (button == 4) return core.toggleBuildGuide();
            if (button == CORE_COLOUR_DEFAULT) return core.setColour(-1);
            if ((button & ~0xFFFFFF) == CORE_COLOUR_FLAG) return core.setColour(button & 0xFFFFFF);
            return false;
        }
        return button == 0 && container instanceof FusionCoreBlockEntity core && core.startCrafting();
    }
    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= playerEnd) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack original = slot.getItem(), copy = original.copy();
        if (index < kind.slots) {
            if (!moveItemStackTo(original, kind.slots, playerEnd, true)) return ItemStack.EMPTY;
        } else {
            int inputEnd = kind == Kind.FUSION ? 1 : kind == Kind.DISENCHANTER ? 2 : kind.slots;
            if (!moveItemStackTo(original, 0, inputEnd, false)) return ItemStack.EMPTY;
        }
        if (original.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, original);
        return copy;
    }
    public static void open(ServerPlayer player, MachineInventory machine, Kind kind) {
        player.openMenu(new MenuProvider() {
            @Override public Component getDisplayName() { return Component.translatable("block.draconicnext." + kind.id); }
            @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
                return forMachine(kind, id, inventory, machine);
            }
        });
    }
    public static MachineMenu forMachine(Kind kind, int id, Inventory inventory, MachineInventory machine) {
        MachineMenu[] menu = new MachineMenu[1];
        menu[0] = new MachineMenu(kind, id, inventory, machine, new ContainerData() {
            @Override public int get(int index) { return (int) (menu[0] == null ? 0 : menu[0].serverValue(machine, index / 4) >>> ((index % 4) * 16)) & 0xffff; }
            @Override public void set(int index, int value) { /* Server values come only from the machine. */ }
            @Override public int getCount() { return DATA_COUNT; }
        });
        if (machine instanceof EnergyCoreBlockEntity core) { menu[0].stabilizersValid = core.stabilizersValid(); menu[0].invalidBlock = core.firstInvalidBlock(); }
        return menu[0];
    }
    private long serverValue(MachineInventory machine, int index) {
        if (machine instanceof FlowGateBlockEntity gate) {
            return switch (index) {
                case L_ENERGY -> gate.controller().low();
                case L_CAPACITY -> gate.controller().high();
                case L_PROGRESS -> gate.signal();
                case L_EXTRA -> gate.currentLimit();
                case L_EXTRA2 -> gate.controller().response().ordinal();
                default -> 0;
            };
        }
        if (machine instanceof FusionCoreBlockEntity core) {
            return switch (index) {
                case L_ENERGY -> preview.charged();
                case L_CAPACITY -> preview.energy();
                case L_PROGRESS -> core.progressPermille();
                case L_ACTIVE -> core.phase().ordinal();
                case L_EXTRA -> preview.status();
                case L_EXTRA2 -> (preview.recipeTier() + 1) | (preview.injectorTier() + 1) << 4;
                case L_EXTRA3 -> preview.ingredients().size();
                default -> 0;
            };
        }
        if (index == L_ENERGY) return machine instanceof EnergyOwner owner ? owner.energy().amount() : 0;
        if (index == L_CAPACITY) return machine instanceof EnergyOwner owner ? owner.energy().limits().capacity() : 0;
        if (machine instanceof DisenchanterBlockEntity) {
            return index == L_EXTRA ? Math.round(DraconicNext.config().tweaks().disenchanterCostMultiplier() * 1000) : 0;
        }
        if (machine instanceof GeneratorBlockEntity generator) {
            return switch (index) {
                case L_PROGRESS -> generator.fuelProgress();
                case L_ACTIVE -> generator.getBlockState().getValue(GeneratorBlock.ACTIVE) ? 1 : 0;
                case L_EXTRA -> generator.heat();
                case L_EXTRA2 -> generator.lastOutput();
                default -> 0;
            };
        }
        if (machine instanceof GrinderBlockEntity grinder) {
            return switch (index) {
                case L_ACTIVE -> grinder.active() ? 1 : 0;
                case L_EXTRA -> grinder.controller().strikeCost(2);
                case L_EXTRA2 -> grinder.lastKills();
                default -> 0;
            };
        }
        if (machine instanceof EnergyInfuserBlockEntity infuser) {
            return switch (index) {
                case L_ACTIVE -> infuser.charging() ? 1 : 0;
                case L_EXTRA -> infuser.lastRate();
                case L_EXTRA2 -> infuser.spin();
                default -> 0;
            };
        }
        if (machine instanceof EnergyCoreBlockEntity core) {
            return switch (index) {
                case L_PROGRESS -> core.controller().tier();
                case L_ACTIVE -> core.controller().active() ? 1 : 0;
                case L_EXTRA -> core.transferRate();
                case L_EXTRA2 -> (stabilizersValid ? 1 : 0) | (invalidBlock == null ? 2 : 0) | (core.buildGuide() ? 4 : 0)
                        | (core.controller().phase() == net.solarspire.draconicnext.api.energy.EnergyCoreController.Phase.FORMING ? 8 : 0)
                        | (long) (core.colour() + 1) << 8;
                case L_EXTRA3 -> invalidBlock == null ? 0 : invalidBlock.getKey().asLong();
                case L_EXTRA4 -> invalidBlock == null ? 0 : net.minecraft.core.registries.BuiltInRegistries.BLOCK.getId(invalidBlock.getValue().getBlock());
                default -> 0;
            };
        }
        return 0;
    }
}
