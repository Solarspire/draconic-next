package net.solarspire.draconicnext.verification;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.armor.ArmorPlayer;
import net.solarspire.draconicnext.common.armor.DraconicArmorItem;
import net.solarspire.draconicnext.common.armor.EquipmentEnergy;
import net.solarspire.draconicnext.common.armor.ShieldData;
import net.solarspire.draconicnext.common.tools.ConfigurableItem;
import net.solarspire.draconicnext.common.tools.DraconicMaceItem;
import net.solarspire.draconicnext.common.tools.ToolActionPayload;
import net.solarspire.draconicnext.common.tools.ToolItem;
import net.solarspire.draconicnext.common.tools.ToolsContent;
import net.solarspire.draconicnext.common.world.WorldTasks;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import java.util.UUID;

/** Regression checks for tool, armor and mace bugs; excluded from both production jars. */
public final class GearAuditChecks {
    private final ServerLevel level;
    private final BlastScarChecks.Require require;

    private GearAuditChecks(ServerLevel level, BlastScarChecks.Require require) {
        this.level = level;
        this.require = require;
    }

    static void run(ServerLevel level, BlastScarChecks.Require require) {
        var checks = new GearAuditChecks(level, require);
        checks.flatten();
        checks.areaDrops();
        checks.felling();
        checks.enchantToggle();
        checks.shieldBreak();
        checks.autoFeed();
        checks.maceLatency();
        landFill(level, require::check, false);
    }

    /** Item entities are only visible in loaded chunks. */
    private void load(BlockPos pos) {
        var chunk = net.minecraft.world.level.ChunkPos.containing(pos);
        var loaded = level.getChunkSource().addTicketAndLoadWithRadius(net.minecraft.server.level.TicketType.FORCED, chunk, 2);
        level.getServer().managedBlock(loaded::isDone);
        loaded.join();
        level.waitForEntities(chunk, 2);
    }

    private ServerPlayer player(String name, double x, double y, double z) {
        var server = level.getServer();
        var profile = new GameProfile(UUID.randomUUID(), name);
        var player = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
        // Nothing reaches a client: packets are dropped before the loader checks the connection for them.
        new ServerGamePacketListenerImpl(server, new Connection(PacketFlow.SERVERBOUND), player, CommonListenerCookie.createInitial(profile, false)) {
            @Override public void send(Packet<?> packet) {}
        }.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(x, y, z);
        return player;
    }

    private ItemStack charged(String name) {
        var stack = new ItemStack(DraconicNext.content().items.get(name).get());
        var tool = (ToolItem) stack.getItem();
        tool.setStored(stack, tool.capacity(stack));
        return stack;
    }

    private void set(BlockPos pos, Block block) { level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE); }

    private InteractionResult use(ServerPlayer player, ItemStack stack, BlockPos pos, Direction face) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        return stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), face, pos, false)));
    }

    /** Runs the server tasks queued so far. */
    private static void runTasks(ServerLevel level) {
        var server = level.getServer();
        boolean[] done = {false};
        server.schedule(server.wrapRunnable(() -> done[0] = true));
        server.managedBlock(() -> done[0]);
    }

    private ItemEntity drop(double x, double y, double z, ItemStack stack) {
        var item = new ItemEntity(level, x, y, z, stack, 0, 0, 0);
        level.addFreshEntity(item);
        return item;
    }

    private List<ItemEntity> items(BlockPos pos) { return level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(8)); }

    private void clear(BlockPos pos) {
        level.getEntitiesOfClass(Entity.class, new AABB(pos).inflate(8), e -> e instanceof ItemEntity || e instanceof ExperienceOrb).forEach(Entity::discard);
    }

    /** Right clicking the side of a grass block must not delete what stands on it. */
    private void flatten() {
        BlockPos pos = new BlockPos(-80, 236, 96), above = pos.above();
        load(pos);
        var player = player("DEFlatCheck", pos.getX() + .5, pos.getY(), pos.getZ() + 2.5);
        var shovel = charged("draconic_shovel");
        set(pos, Blocks.GRASS_BLOCK);
        for (Block block : List.of(Blocks.CHEST, Blocks.BEDROCK, Blocks.SPAWNER)) {
            set(above, block);
            use(player, shovel, pos, Direction.NORTH);
            require.check(level.getBlockState(above).is(block) && level.getBlockState(pos).is(Blocks.GRASS_BLOCK), "A shovel must leave " + block + " above grass alone");
        }
        set(above, Blocks.SHORT_GRASS);
        use(player, shovel, pos, Direction.NORTH);
        require.check(level.getBlockState(above).isAir() && level.getBlockState(pos).is(Blocks.DIRT_PATH), "Plants above a flattened block are still cleared");
        set(pos, Blocks.AIR);
        clear(pos);
    }

    /** An area dig moves and voids only what it produced, also when an older stack merges into a new one. */
    private void areaDrops() {
        BlockPos pos = new BlockPos(-112, 236, 96);
        load(pos);
        var player = player("DEDigCheck", pos.getX() + .5, pos.getY() + 3, pos.getZ() + .5);
        player.setXRot(90);
        for (int round = 0; round < 3; round++) {
            boolean junk = round == 0, merge = round == 2;
            clear(pos);
            for (BlockPos block : BlockPos.betweenClosed(pos.offset(-1, 0, -1), pos.offset(1, 0, 1))) set(block, Blocks.STONE);
            var pick = charged("draconic_pick");
            ConfigurableItem.set(pick, "digAOE", 1);
            if (junk) pick.set(ToolsContent.get().junkFilter.get(), ItemContainerContents.fromItems(List.of(new ItemStack(Items.COBBLESTONE))));
            player.setItemInHand(InteractionHand.MAIN_HAND, pick);
            var old = drop(pos.getX() + 1.5, pos.getY() + 1.2, pos.getZ() + .5, new ItemStack(Items.COBBLESTONE, 5));
            var orb = new ExperienceOrb(level, pos.getX() - .5, pos.getY() + 1.2, pos.getZ() + .5, 3);
            level.addFreshEntity(orb);
            Vec3 oldAt = old.position(), orbAt = orb.position();
            require.check(player.gameMode.destroyBlock(pos) && level.getBlockState(pos.offset(1, 0, 1)).isAir(), "The area dig must break a 3x3");
            ItemEntity merged = null;
            if (merge) {
                // What the game's item merging does when the smaller older stack joins a new one.
                merged = items(pos).stream().filter(item -> item != old).findFirst().orElseThrow();
                merged.setItem(merged.getItem().copyWithCount(merged.getItem().getCount() + old.getItem().getCount()));
                old.discard();
            }
            runTasks(level);
            require.check(orb.position().equals(orbAt), "Experience lying before the dig must stay");
            var lying = items(pos).stream().filter(item -> item.distanceTo(player) > 1).mapToInt(item -> item.getItem().getCount()).sum();
            var taken = items(pos).stream().filter(item -> item.distanceTo(player) <= 1).mapToInt(item -> item.getItem().getCount()).sum();
            if (junk) require.check(old.isAlive() && old.getItem().getCount() == 5 && old.position().equals(oldAt) && lying == 5 && taken == 0,
                    "The junk filter must void only this dig's drops (lying " + lying + ", taken " + taken + ")");
            else if (!merge) require.check(old.isAlive() && old.getItem().getCount() == 5 && old.position().equals(oldAt) && lying == 5 && taken == 9,
                    "Only this dig's drops move to the player (lying " + lying + ", taken " + taken + ")");
            else require.check(lying >= 5 && taken <= 9 && taken >= 8 && lying + taken == 14,
                    "Older items merged into a new stack must not be taken (lying " + lying + ", taken " + taken + ")");
        }
        for (BlockPos block : BlockPos.betweenClosed(pos.offset(-1, 0, -1), pos.offset(1, 0, 1))) set(block, Blocks.AIR);
        clear(pos);
    }

    /** Tree felling delivers its own logs only, and a logout drops the harvest. */
    private void felling() {
        BlockPos pos = new BlockPos(-144, 236, 96);
        load(pos);
        var player = player("DEFellCheck", pos.getX() + .5, pos.getY(), pos.getZ() + 4.5);
        for (int i = 0; i < 4; i++) set(pos.above(i), Blocks.OAK_LOG);
        clear(pos);
        var old = drop(pos.getX() + 1.5, pos.getY() + 1, pos.getZ() + .5, new ItemStack(Items.OAK_LOG, 3));
        Vec3 oldAt = old.position();
        var axe = charged("draconic_axe");
        use(player, axe, pos, Direction.SOUTH);
        for (int i = 0; i < 4; i++) axe.onUseTick(level, player, 72000 - i);
        axe.releaseUsing(level, player, 71990);
        int taken = items(pos).stream().filter(item -> item != old && item.distanceTo(player) <= 1).mapToInt(item -> item.getItem().getCount()).sum();
        require.check(level.getBlockState(pos.above(3)).isAir() && taken == 4 && old.position().equals(oldAt) && old.getItem().getCount() == 3,
                "Felling must move its own four logs and nothing older (taken " + taken + ")");
        for (int i = 0; i < 4; i++) set(pos.above(i), Blocks.OAK_LOG);
        use(player, axe, pos, Direction.SOUTH);
        player.disconnect();
        axe.onUseTick(level, player, 72000);
        require.check(level.getBlockState(pos).is(Blocks.OAK_LOG), "A logout must drop the tree harvest");
        for (int i = 0; i < 4; i++) set(pos.above(i), Blocks.AIR);
        clear(pos);
    }

    /** A disabled enchantment may not come back beside one it excludes. */
    private void enchantToggle() {
        var registry = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        var fortune = registry.getOrThrow(Enchantments.FORTUNE);
        var unbreaking = registry.getOrThrow(Enchantments.UNBREAKING);
        var player = player("DEEnchantCheck", .5, 230, .5);
        var pick = charged("draconic_pick");
        pick.enchant(registry.getOrThrow(Enchantments.SILK_TOUCH), 1);
        var disabled = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        disabled.set(fortune, 3);
        disabled.set(unbreaking, 2);
        var disabledType = ToolsContent.get().disabledEnchantments.get();
        pick.set(disabledType, disabled.toImmutable());
        player.setItemInHand(InteractionHand.MAIN_HAND, pick);
        new ToolActionPayload(ToolActionPayload.Action.TOGGLE_ENCHANT, "minecraft:fortune", 0).handle(player);
        require.check(pick.getEnchantments().getLevel(fortune) == 0 && pick.get(disabledType).getLevel(fortune) == 3, "Fortune must stay off beside Silk Touch");
        new ToolActionPayload(ToolActionPayload.Action.TOGGLE_ENCHANT, "minecraft:unbreaking", 0).handle(player);
        require.check(pick.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY).getLevel(unbreaking) == 2, "Compatible enchantments still return");
    }

    /** What exceeds a breaking shield lands once, even just after an older, harder hit. */
    private void shieldBreak() {
        var helm = (DraconicArmorItem) DraconicNext.content().items.get("draconic_helm").get();
        var player = player("DEShieldCheck", .5, 230, .5);
        var reference = player("DEShieldRef", .5, 230, .5);
        var piece = new ItemStack(helm);
        EquipmentEnergy.set(piece, helm.capacity(piece));
        player.setItemSlot(EquipmentSlot.HEAD, piece);
        var source = level.damageSources().generic();
        reference.hurtServer(level, source, 4);
        float expected = reference.getHealth();
        player.hurtServer(level, source, 8);
        player.setHealth(20);
        player.damageCooldownTime = 15;
        DraconicArmorItem.setShield(player.getItemBySlot(EquipmentSlot.HEAD), ShieldData.of(1));
        ArmorPlayer.of(player).de$setEntropy(0);
        player.hurtServer(level, source, 5);
        require.check(expected < 20 && player.getHealth() == expected, "The shield's overflow must land once: " + player.getHealth() + " instead of " + expected);
        player.hurtServer(level, source, 5);
        require.check(player.getHealth() == expected, "The same hit again must stay inside the invulnerability: " + player.getHealth());
    }

    /** The helm feeds plain food and leaves food with effects alone. */
    private void autoFeed() {
        var helm = (DraconicArmorItem) DraconicNext.content().items.get("draconic_helm").get();
        var player = player("DEFeedCheck", .5, 230, .5);
        var piece = new ItemStack(helm);
        EquipmentEnergy.set(piece, helm.capacity(piece));
        ConfigurableItem.set(piece, "armorAutoFeed", 1);
        player.setItemSlot(EquipmentSlot.HEAD, piece);
        var inventory = player.getInventory();
        var kept = List.of(Items.CHORUS_FRUIT, Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE, Items.ROTTEN_FLESH);
        for (int i = 0; i < kept.size(); i++) inventory.setItem(i, new ItemStack(kept.get(i), 2));
        inventory.setItem(kept.size(), new ItemStack(Items.BREAD, 2));
        player.getFoodData().setFoodLevel(5);
        helm.inventoryTick(piece, level, player, EquipmentSlot.HEAD);
        for (int i = 0; i < kept.size(); i++) require.check(inventory.getItem(i).getCount() == 2, "Auto feed must leave " + kept.get(i));
        require.check(inventory.getItem(kept.size()).getCount() == 1 && player.getFoodData().getFoodLevel() == 10, "Auto feed still eats bread");
    }

    /** A wielder whose client has not moved yet (latency) keeps rising or diving, with fall protection. */
    private void maceLatency() {
        var meteorist = player("DEMeteorCheck", -176.5, 250, 96.5);
        var mace = charged("draconic_mace");
        meteorist.setItemInHand(InteractionHand.MAIN_HAND, mace);
        require.check(mace.use(level, meteorist, InteractionHand.MAIN_HAND) instanceof InteractionResult.Success, "A Meteor Slam starts in mid-air");
        for (int i = 0; i < 10; i++) WorldTasks.tick(level);
        require.check(mace.use(level, meteorist, InteractionHand.MAIN_HAND) == InteractionResult.PASS, "A Meteor Slam must outlast the latency");
        // The server now sees the dive, then the wielder stops short.
        for (int i = 0; i < 5; i++) { meteorist.setPos(meteorist.position().add(0, -2.8, 0)); WorldTasks.tick(level); }
        WorldTasks.tick(level);
        require.check(mace.use(level, meteorist, InteractionHand.MAIN_HAND) instanceof InteractionResult.Success, "A blocked dive still ends");
        for (int i = 0; i < 40; i++) WorldTasks.tick(level);

        var striker = player("DESkyfallCheck", -176.5, 250, 112.5);
        var strikeMace = charged("draconic_mace");
        striker.setItemInHand(InteractionHand.MAIN_HAND, strikeMace);
        striker.setOnGround(true);
        var target = net.minecraft.world.entity.EntityTypes.COW.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        target.setPos(-176.5, 250, 114.5);
        var item = (DraconicMaceItem) strikeMace.getItem();
        item.getAttackDamageBonus(target, (float) item.attackDamage(strikeMace), striker.damageSources().playerAttack(striker));
        striker.setOnGround(false);
        for (int i = 0; i < 10; i++) WorldTasks.tick(level);
        require.check(striker.getDeltaMovement().y > 0, "Skyfall must wait for the rise to reach the server");
        for (int i = 0; i < 6; i++) { striker.setPos(striker.position().add(0, 1, 0)); WorldTasks.tick(level); }
        WorldTasks.tick(level);
        require.check(striker.getDeltaMovement().y < 0, "Skyfall dives once the rise stalls");
        for (int i = 0; i < 60; i++) WorldTasks.tick(level);
        target.discard();
    }

    /**
     * Land Fill returns the soil it clears above a tilled block, unless the placement was cancelled. The platform runs
     * this a second time with placements denied.
     */
    public static void landFill(ServerLevel level, java.util.function.BiConsumer<Boolean, String> require, boolean denied) {
        var checks = new GearAuditChecks(level, require::accept);
        BlockPos pos = new BlockPos(-208, 236, 96), soil = pos.east().above();
        checks.load(pos);
        for (BlockPos clear : BlockPos.betweenClosed(pos.offset(-2, -1, -2), pos.offset(2, 2, 2))) checks.set(clear, clear.getY() < pos.getY() ? Blocks.STONE : Blocks.AIR);
        for (BlockPos ground : BlockPos.betweenClosed(pos.offset(-1, 0, -1), pos.offset(1, 0, 1))) checks.set(ground, Blocks.DIRT);
        checks.set(soil, Blocks.DIRT);
        checks.clear(pos);
        var player = checks.player("DEHoeCheck", pos.getX() + .5, pos.getY() + 3, pos.getZ() + .5);
        var hoe = checks.charged("draconic_hoe");
        ConfigurableItem.set(hoe, "digAOE", 1);
        ConfigurableItem.set(hoe, "landFill", 1);
        checks.use(player, hoe, pos, Direction.UP);
        runTasks(level);
        int dirt = checks.items(pos).stream().filter(item -> item.getItem().is(Items.DIRT)).mapToInt(item -> item.getItem().getCount()).sum();
        if (denied) require.accept(level.getBlockState(soil).is(Blocks.DIRT) && dirt == 0, "A denied Land Fill must not leave dirt behind (" + dirt + ")");
        else require.accept(level.getBlockState(soil).isAir() && dirt == 1, "Land Fill returns the cleared soil once (" + dirt + ")");
        for (BlockPos clear : BlockPos.betweenClosed(pos.offset(-2, -1, -2), pos.offset(2, 2, 2))) checks.set(clear, Blocks.AIR);
        checks.clear(pos);
    }
}
