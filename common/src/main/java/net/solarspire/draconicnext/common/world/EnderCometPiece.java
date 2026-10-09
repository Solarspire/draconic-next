package net.solarspire.draconicnext.common.world;

import net.solarspire.draconicnext.api.world.WorldgenRules;
import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/**
 * The whole comet: nucleus with heat shield and core, plus the curved tail. Evaluates the core comet shape inside
 * each chunk's box; every block decision is a coordinate hash, so chunk order does not matter.
 */
public final class EnderCometPiece extends StructurePiece {
    private final WorldgenRules.CometPlan plan;
    private final WorldgenRules.CometShape shape;

    public EnderCometPiece(WorldgenRules.CometPlan plan) {
        this(plan, DraconicNext.core().worldgenRules().comet(plan));
    }

    private EnderCometPiece(WorldgenRules.CometPlan plan, WorldgenRules.CometShape shape) {
        super(WorldContent.ENDER_COMET_PIECE, 0, bounds(shape));
        this.plan = plan;
        this.shape = shape;
    }

    public EnderCometPiece(StructurePieceSerializationContext context, CompoundTag tag) {
        super(WorldContent.ENDER_COMET_PIECE, tag);
        plan = new WorldgenRules.CometPlan(tag.getLongOr("Seed", 0L),
                tag.getIntOr("HeadX", 0), tag.getIntOr("HeadY", 0), tag.getIntOr("HeadZ", 0),
                tag.getIntOr("ControlX", 0), tag.getIntOr("ControlY", 0), tag.getIntOr("ControlZ", 0),
                tag.getIntOr("TailX", 0), tag.getIntOr("TailY", 0), tag.getIntOr("TailZ", 0),
                Math.max(1, tag.getIntOr("Nucleus", 3)), Math.max(0, tag.getIntOr("TailRadius", 4)));
        shape = DraconicNext.core().worldgenRules().comet(plan);
    }

    private static BoundingBox bounds(WorldgenRules.CometShape shape) {
        return new BoundingBox(shape.minX(), shape.minY(), shape.minZ(), shape.maxX(), shape.maxY(), shape.maxZ());
    }

    @Override protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putLong("Seed", plan.seed());
        tag.putInt("HeadX", plan.headX());
        tag.putInt("HeadY", plan.headY());
        tag.putInt("HeadZ", plan.headZ());
        tag.putInt("ControlX", plan.controlX());
        tag.putInt("ControlY", plan.controlY());
        tag.putInt("ControlZ", plan.controlZ());
        tag.putInt("TailX", plan.tailX());
        tag.putInt("TailY", plan.tailY());
        tag.putInt("TailZ", plan.tailZ());
        tag.putInt("Nucleus", plan.nucleusRadius());
        tag.putInt("TailRadius", plan.tailRadius());
    }

    @Override public void postProcess(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator, RandomSource random,
            BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        var oreBlock = DraconicNext.content().blocks.get("end_draconium_ore");
        BlockState obsidian = Blocks.OBSIDIAN.defaultBlockState();
        BlockState ore = oreBlock == null || DraconicNext.config().world().disableOreSpawnEnd() ? obsidian : oreBlock.get().defaultBlockState();
        BlockState endStone = Blocks.END_STONE.defaultBlockState();
        BlockState crying = Blocks.CRYING_OBSIDIAN.defaultBlockState();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int minY = Math.max(shape.minY(), Math.max(chunkBox.minY(), level.getMinY()));
        int maxY = Math.min(shape.maxY(), Math.min(chunkBox.maxY(), level.getMaxY()));
        for (int x = Math.max(shape.minX(), chunkBox.minX()); x <= Math.min(shape.maxX(), chunkBox.maxX()); x++) {
            for (int z = Math.max(shape.minZ(), chunkBox.minZ()); z <= Math.min(shape.maxZ(), chunkBox.maxZ()); z++) {
                for (int y = minY; y <= maxY; y++) {
                    WorldgenRules.CometMaterial material = shape.material(x, y, z);
                    if (!material.solid()) continue;
                    pos.set(x, y, z);
                    BlockState state = switch (material) {
                        case HEAT_SHIELD, CORE -> obsidian;
                        case ORE -> ore;
                        case CRUST, TAIL -> endStone;
                        case TAIL_GLINT -> crying;
                        case AIR -> null;
                    };
                    boolean tail = material == WorldgenRules.CometMaterial.TAIL || material == WorldgenRules.CometMaterial.TAIL_GLINT;
                    // The nucleus is solid rock; the tail only settles into empty space.
                    if (state == null || (tail && !level.isEmptyBlock(pos))) continue;
                    level.setBlock(pos, state, Block.UPDATE_CLIENTS);
                }
            }
        }
    }
}
