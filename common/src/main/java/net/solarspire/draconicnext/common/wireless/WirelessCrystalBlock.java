package net.solarspire.draconicnext.common.wireless;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class WirelessCrystalBlock extends BaseEntityBlock {
    public static final MapCodec<WirelessCrystalBlock> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            propertiesCodec(), Codec.intRange(0, 3).fieldOf("tier").forGetter(WirelessCrystalBlock::tier)
    ).apply(instance, WirelessCrystalBlock::new));
    /** Standing crystal shape. */
    private static final VoxelShape SHAPE = Block.box(6, 2, 6, 10, 14, 10);
    private final int tier;

    public WirelessCrystalBlock(Properties properties, int tier) {
        super(properties);
        if (tier < 0 || tier > 3) throw new IllegalArgumentException("Invalid crystal tier");
        this.tier = tier;
    }
    public int tier() { return tier; }
    @Override protected MapCodec<WirelessCrystalBlock> codec() { return CODEC; }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new WirelessCrystalBlockEntity(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        BlockEntityTicker<WirelessCrystalBlockEntity> ticker = level.isClientSide()
                ? WirelessCrystalBlockEntity::clientTick : WirelessCrystalBlockEntity::serverTick;
        return createTickerHelper(type, WirelessContent.get().entity.get(), ticker);
    }

    /** Binder clicks go to the binder rather than the block. */
    @Override protected InteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
            net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        return stack.getItem() instanceof net.solarspire.draconicnext.common.item.CrystalBinderItem ? InteractionResult.PASS : InteractionResult.TRY_WITH_EMPTY_HAND;
    }
    /** Sneak-use toggles input/output, otherwise the crystal screen opens. */
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof WirelessCrystalBlockEntity crystal)) return InteractionResult.PASS;
        if (player.getOffhandItem().getItem() instanceof net.solarspire.draconicnext.common.item.CrystalBinderItem) return InteractionResult.PASS;
        var controller = crystal.controller();
        if (player.isShiftKeyDown()) {
            if (!level.mayInteract(player, pos) || !player.mayBuild()) return InteractionResult.FAIL;
            if (!level.isClientSide()) {
                controller.setInputMode(!controller.inputMode());
                crystal.linksChanged();
                if (player instanceof ServerPlayer serverPlayer) serverPlayer.sendSystemMessage(modeText(controller.inputMode()), true);
            }
            return InteractionResult.SUCCESS;
        }
        if (!level.mayInteract(player, pos) || !player.mayBuild()) return InteractionResult.FAIL;
        if (player instanceof ServerPlayer serverPlayer) CrystalMenu.open(serverPlayer, pos, CrystalMenu.title("wireless", tier));
        return InteractionResult.SUCCESS;
    }
    static Component modeText(boolean input) {
        // The mode keys take a colour code argument; components carry no inline formatting codes.
        return Component.translatable("eNet.de.IOOutput_" + !input + ".info", "");
    }
}
