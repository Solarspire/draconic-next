package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.common.DraconicNext;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import java.util.List;

public final class EnergyStructureBlock extends BaseEntityBlock {
    public enum Kind { CORE, STABILIZER, PYLON, PART, CREATIVE }
    public static final BooleanProperty OUTPUT = BooleanProperty.create("output");
    /** Pylons only: the side their lens is on, which shows the active face texture. */
    public enum LensSide implements net.minecraft.util.StringRepresentable {
        NONE, UP, DOWN;
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
        public static LensSide of(int lens) { return lens > 0 ? UP : lens < 0 ? DOWN : NONE; }
    }
    public static final net.minecraft.world.level.block.state.properties.EnumProperty<LensSide> LENS =
            net.minecraft.world.level.block.state.properties.EnumProperty.create("lens", LensSide.class);
    /**
     * Stabilizers: part of a formed large stabilizer (the centre draws the ring, the other eight hide). Cores: forming
     * or online, so the block hides behind the core sphere drawn by the core renderer.
     */
    public static final BooleanProperty FORMED = BooleanProperty.create("formed");
    public static final MapCodec<EnergyStructureBlock> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            propertiesCodec(), Codec.STRING.xmap(Kind::valueOf, Kind::name).fieldOf("kind").forGetter(block -> block.kind)
    ).apply(instance, EnergyStructureBlock::new));
    private final Kind kind;
    public EnergyStructureBlock(Properties properties, Kind kind) {
        super(lit(properties, kind)); this.kind = kind;
        registerDefaultState(stateDefinition.any().setValue(OUTPUT, false).setValue(FORMED, false).setValue(LENS, LensSide.NONE));
    }
    /** Stabilizers and pylons glow faintly. */
    private static Properties lit(Properties properties, Kind kind) {
        return kind == Kind.STABILIZER ? properties.lightLevel(state -> 9) : kind == Kind.PYLON ? properties.lightLevel(state -> 5) : properties;
    }
    public Kind kind() { return kind; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(OUTPUT, FORMED, LENS); }
    @Override protected MapCodec<EnergyStructureBlock> codec() { return CODEC; }
    @Override public RenderShape getRenderShape(BlockState state) {
        return kind == Kind.PART || (kind == Kind.STABILIZER || kind == Kind.CORE) && state.getValue(FORMED) ? RenderShape.INVISIBLE : RenderShape.MODEL;
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return switch (kind) {
            case CORE -> new EnergyCoreBlockEntity(pos, state);
            case STABILIZER -> new EnergyStabilizerBlockEntity(pos, state);
            case PYLON -> new EnergyPylonBlockEntity(pos, state);
            case PART -> new EnergyCorePartBlockEntity(pos, state);
            case CREATIVE -> new CreativeEnergyBlockEntity(pos, state);
        };
    }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide()) return kind == Kind.CORE
                ? createTickerHelper(type, DraconicNext.content().energyCoreEntity.get(), EnergyCoreBlockEntity::clientTick) : null;
        return switch (kind) {
            case CORE -> createTickerHelper(type, DraconicNext.content().energyCoreEntity.get(), EnergyCoreBlockEntity::tick);
            case STABILIZER -> null;
            case PYLON -> createTickerHelper(type, DraconicNext.content().pylonEntity.get(), EnergyPylonBlockEntity::tick);
            case PART -> createTickerHelper(type, DraconicNext.content().energyPartEntity.get(), EnergyCorePartBlockEntity::tick);
            case CREATIVE -> createTickerHelper(type, DraconicNext.content().creativeEnergyEntity.get(), CreativeEnergyBlockEntity::tick);
        };
    }
    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return kind == Kind.PYLON || kind == Kind.CORE; }
    /** docs/next/energy-core.md section 6: 0 empty, 15 full, otherwise 1 + floor(14 * fill); 0 while not connected or online. */
    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, net.minecraft.core.Direction direction) {
        var entity = level.getBlockEntity(pos);
        if (entity instanceof EnergyPylonBlockEntity pylon) {
            var core = pylon.connectedCore();
            return core == null ? 0 : core.controller().signal();
        }
        if (entity instanceof EnergyCoreBlockEntity core) return core.controller().active() ? core.controller().signal() : 0;
        return 0;
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.mayBuild() || !level.mayInteract(player, pos)) return InteractionResult.FAIL;
        if (player instanceof ServerPlayer serverPlayer) {
            var entity = level.getBlockEntity(pos);
            if (entity instanceof EnergyCoreBlockEntity core) {
                // Sneaking or not, using the core opens its screen; the tier is only chosen there.
                net.solarspire.draconicnext.common.menu.MachineMenu.open(serverPlayer, core,
                        net.solarspire.draconicnext.common.menu.MachineMenu.Kind.ENERGY_CORE);
            } else if (entity instanceof EnergyPylonBlockEntity pylon) {
                // Using the pylon traces (and cycles) its core link; the sphere, or sneak-use here, switches input/output.
                if (player.isShiftKeyDown()) level.setBlock(pos, state.cycle(OUTPUT), 3);
                else pylon.selectNextCore();
            } else if (entity instanceof EnergyCorePartBlockEntity part) {
                // The formed shell is part of the core sphere: using it opens the core.
                if (part.core() != null && level.getBlockEntity(part.core()) instanceof EnergyCoreBlockEntity core) {
                    net.solarspire.draconicnext.common.menu.MachineMenu.open(serverPlayer, core,
                            net.solarspire.draconicnext.common.menu.MachineMenu.Kind.ENERGY_CORE);
                }
            } else if (entity instanceof EnergyStabilizerBlockEntity stabilizer) {
                var core = stabilizerCore(level, stabilizer);
                if (core != null) net.solarspire.draconicnext.common.menu.MachineMenu.open(serverPlayer, core,
                        net.solarspire.draconicnext.common.menu.MachineMenu.Kind.ENERGY_CORE);
                else serverPlayer.sendSystemMessage(Component.translatable("message.draconicnext.energy_stabilizer.no_core").withStyle(ChatFormatting.RED), true);
            }
        }
        return InteractionResult.SUCCESS;
    }
    /** Holding a block, using a stabilizer places it (rings are built against stabilizers) instead of opening the core. */
    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
            net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        if (kind == Kind.STABILIZER && stack.getItem() instanceof net.minecraft.world.item.BlockItem) return InteractionResult.PASS;
        return super.useItemOn(stack, state, level, pos, player, hand, hit);
    }
    /**
     * The core a used stabilizer leads to: repairs an orphaned ring member, forms a ring the block completes, then asks
     * the ring centre (or the single block) for the core it serves or the nearest one along its axes.
     */
    public static EnergyCoreBlockEntity stabilizerCore(Level level, EnergyStabilizerBlockEntity stabilizer) {
        stabilizer.checkOrphan();
        if (!stabilizer.member() && stabilizer.ringAxis() == null) EnergyStabilizerBlockEntity.tryForm(level, stabilizer.getBlockPos());
        BlockPos controller = stabilizer.controllerPos();
        return (level.getBlockEntity(controller) instanceof EnergyStabilizerBlockEntity centre ? centre : stabilizer).findCore();
    }
    // Stabilizers form large stabilizers by themselves: at once when a neighbour changes (placing the ninth block
    // updates its neighbours, which are ring blocks), and one tick after placement for placements without updates.
    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (kind == Kind.STABILIZER && !old.is(this) && level instanceof ServerLevel server) server.scheduleTick(pos, this, 1);
    }
    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (kind == Kind.STABILIZER && !state.getValue(FORMED)) EnergyStabilizerBlockEntity.tryForm(level, pos);
    }
    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, Orientation orientation, boolean moving) {
        super.neighborChanged(state, level, pos, neighbor, orientation, moving);
        if (kind != Kind.STABILIZER || level.isClientSide() || !(level.getBlockEntity(pos) instanceof EnergyStabilizerBlockEntity stabilizer)) return;
        stabilizer.checkOrphan();
        if (!level.getBlockState(pos).getValue(FORMED)) EnergyStabilizerBlockEntity.tryForm(level, pos);
    }
    @Override protected List<ItemStack> getDrops(BlockState state, LootParams.Builder parameters) {
        if (kind == Kind.PART) {
            var entity = parameters.getOptionalParameter(LootContextParams.BLOCK_ENTITY);
            return entity instanceof EnergyCorePartBlockEntity part ? List.of(new ItemStack(part.original().getBlock())) : List.of();
        }
        return super.getDrops(state, parameters);
    }
}
