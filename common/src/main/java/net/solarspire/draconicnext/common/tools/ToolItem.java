package net.solarspire.draconicnext.common.tools;

import net.solarspire.draconicnext.api.energy.EnergyLimits;
import net.solarspire.draconicnext.api.energy.EnergyStore;
import net.solarspire.draconicnext.api.tools.ToolRules;
import net.solarspire.draconicnext.api.tools.ToolStats;
import net.solarspire.draconicnext.api.tools.ToolType;
import net.solarspire.draconicnext.api.tools.ToolUpgrade;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.armor.EquipmentEnergy;
import net.solarspire.draconicnext.common.item.EnergyItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import java.util.*;
import java.util.function.Consumer;

/**
 * Wyvern and draconic tools and the Staff of Power (docs/next/gear.md section 3). Behaviour follows {@link ToolType};
 * numbers come from {@link ToolRules} and the {@code toolStats} configuration.
 */
public class ToolItem extends Item implements EnergyItem, UpgradableItem, ConfigurableItem, ReaperItem {
    public static final TagKey<Block> PICKAXE_BLOCKS = TagKey.create(Registries.BLOCK, DraconicNext.id("tools/pickaxe_effective"));
    public static final TagKey<Block> SHOVEL_BLOCKS = TagKey.create(Registries.BLOCK, DraconicNext.id("tools/shovel_effective"));
    public static final TagKey<Block> AXE_BLOCKS = TagKey.create(Registries.BLOCK, DraconicNext.id("tools/axe_effective"));
    public static final TagKey<Block> SWORD_BLOCKS = TagKey.create(Registries.BLOCK, DraconicNext.id("tools/sword_effective"));
    public static final TagKey<Block> HOE_BLOCKS = TagKey.create(Registries.BLOCK, DraconicNext.id("tools/hoe_effective"));
    /** What the player's game mode is breaking on the tool's behalf; mining hooks charge by this. Server thread only. */
    enum Breaking { NONE, AREA, FELLING }
    private static Breaking breaking = Breaking.NONE;
    private final String name;

    public ToolItem(Properties properties, String name) { super(properties); this.name = name; }
    public String toolName() { return name; }
    public ToolStats stats() { return DraconicNext.config().toolStats().stats(name); }
    public ToolType type() { return stats().type(); }
    public int tier() { return stats().tier(); }
    static ToolRules rules() { return DraconicNext.core().toolRules(); }
    static void breaking(Breaking mode) { breaking = mode; }
    /** Energy of every action (a block broken, a hit, tilling, a path, a felled log); also the "powered" threshold. */
    public long operationCost() { return stats().operationCost(); }

    //region Energy
    public long capacity(ItemStack stack) { return rules().capacity(stats().baseCapacity(), UpgradableItem.level(stack, ToolUpgrade.RF_CAPACITY)); }
    public long stored(ItemStack stack) { return EquipmentEnergy.stored(stack, capacity(stack)); }
    public boolean powered(ItemStack stack) { return stored(stack) >= operationCost(); }
    public void setStored(ItemStack stack, long energy) {
        EquipmentEnergy.set(stack, Math.clamp(energy, 0, capacity(stack)));
        refreshAttributes(stack);
    }
    /** Spends up to {@code amount}; an action is never refused for the last bit of charge. */
    public void spend(ItemStack stack, long amount) {
        long stored = stored(stack);
        if (amount > 0 && stored > 0) setStored(stack, stored - Math.min(stored, amount));
    }
    public EnergyLimits limits(ItemStack stack) { return new EnergyLimits(capacity(stack), stats().maxReceive(), 0); }
    @Override public EnergyStore detachedEnergy(ItemStack stack) { return EquipmentEnergy.detached(stack, limits(stack)); }
    @Override public EnergyStore energy(ItemStack stack) { return EquipmentEnergy.live(stack, this::limits, this::refreshAttributes); }
    @Override public boolean isBarVisible(ItemStack stack) { return EquipmentEnergy.barVisible(stack, capacity(stack)); }
    @Override public int getBarWidth(ItemStack stack) { return EquipmentEnergy.barWidth(stack, capacity(stack)); }
    @Override public int getBarColor(ItemStack stack) { return EquipmentEnergy.barColor(stack, capacity(stack)); }
    //endregion

    //region Upgrades, configuration
    @Override public Set<ToolUpgrade> validUpgrades(ItemStack stack) { return rules().validUpgrades(type()); }
    @Override public int maxUpgradeLevel(ItemStack stack, ToolUpgrade upgrade) {
        return validUpgrades(stack).contains(upgrade) ? Math.min(upgrade.maxLevel(), rules().maxUpgradeLevel(tier())) : 0;
    }
    @Override public int upgradeBudget(ItemStack stack) { return rules().upgradeBudget(tier()); }
    public int maxDigRadius(ItemStack stack) { return rules().maxDigRadius(tier(), UpgradableItem.level(stack, ToolUpgrade.DIG_AOE)); }
    public int maxDigDepth(ItemStack stack) { return rules().maxDigDepth(tier(), UpgradableItem.level(stack, ToolUpgrade.DIG_AOE)); }
    public double maxAttackRadius(ItemStack stack) { return rules().maxAttackRadius(type(), tier(), UpgradableItem.level(stack, ToolUpgrade.ATTACK_AOE)); }
    public int junkFilterSlots() { return 9 * (tier() + 1); }
    public boolean hasJunkFilter() { return type().mining() && type() != ToolType.AXE; }
    @Override public List<ToolField> fields(ItemStack stack) {
        ToolType type = type();
        List<ToolField> fields = new ArrayList<>();
        if (type == ToolType.AXE) fields.add(ToolField.bool("showHarvestIndicator", true));
        if (type.sweeps()) {
            double max = maxAttackRadius(stack);
            fields.add(ToolField.decimal("attackAOE", 0, max, max, 0.25));
        }
        if (type.mining()) {
            fields.add(ToolField.integer("digSpeed", 1, 100, 100));
            fields.add(ToolField.bool("aoeSafeMode", false));
            fields.add(ToolField.bool("showDigAOE", false));
            fields.add(ToolField.aoe("digAOE", maxDigRadius(stack)));
            int depth = maxDigDepth(stack);
            if (depth > 1) fields.add(ToolField.integer("digDepth", 1, depth, 1));
            if (hasJunkFilter()) {
                fields.add(ToolField.bool("enableJunkFilter", true));
                fields.add(ToolField.bool("junkNbtSens", true));
            }
        }
        if (type == ToolType.HOE) {
            fields.add(ToolField.aoe("digAOE", maxDigRadius(stack)));
            fields.add(ToolField.bool("landFill", false));
        }
        return fields;
    }
    @Override public int reaperLevel(ItemStack stack) { return rules().reaperLevel(type(), tier(), UpgradableItem.level(stack, ToolUpgrade.ATTACK_DAMAGE)); }
    //endregion

    //region Attack
    public double attackDamage(ItemStack stack) {
        return rules().attackDamage(stats().attackDamage(), UpgradableItem.level(stack, ToolUpgrade.ATTACK_DAMAGE), powered(stack));
    }
    public static ItemAttributeModifiers attributes(ToolStats stats, int damageLevel, boolean powered) {
        return attributes(DraconicNext.core().toolRules().attackDamage(stats.attackDamage(), damageLevel, powered), stats.attackSpeed());
    }
    /** Main-hand attack damage (the player's base 1 plus {@code damage - 1}) and attack speed modifier. */
    public static ItemAttributeModifiers attributes(double damage, double speed) {
        return ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_ID, damage - 1, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_ID, speed, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .build();
    }
    public static void setAttributes(ItemStack stack, ItemAttributeModifiers wanted) {
        if (!wanted.equals(stack.get(DataComponents.ATTRIBUTE_MODIFIERS))) stack.set(DataComponents.ATTRIBUTE_MODIFIERS, wanted);
    }
    /** Attribute components are static, so they follow charge and upgrade changes here (also before tooltips). */
    public void refreshAttributes(ItemStack stack) {
        setAttributes(stack, attributes(stats(), UpgradableItem.level(stack, ToolUpgrade.ATTACK_DAMAGE), powered(stack)));
    }
    @Override public void inventoryTick(ItemStack stack, ServerLevel level, Entity entity, EquipmentSlot slot) { refreshAttributes(stack); }
    /**
     * Pays for the hit and sweeps. Vanilla has already scaled {@code damage} by the attack charge ({@code 0.2 + 0.8 c^2}),
     * so the sweep requirement is checked against that scale.
     */
    @Override public float getAttackDamageBonus(Entity target, float damage, DamageSource source) {
        if (!(source.getEntity() instanceof Player player) || !(player.level() instanceof ServerLevel level)) return 0;
        ItemStack stack = player.getMainHandItem();
        if (stack.getItem() != this) return 0;
        boolean powered = powered(stack);
        double full = attackDamage(stack);
        float charge = rules().sweepCharge();
        double radius = type().sweeps() && powered ? ConfigurableItem.value(stack, "attackAOE") : 0;
        if (!player.getAbilities().instabuild) spend(stack, operationCost());
        if (radius > 0 && damage >= full * (0.2 + 0.8 * charge * charge) - 1.0E-4) sweep(stack, player, level, target, full, radius);
        return 0;
    }
    /** Hits every other attackable, non-allied living entity near the target with distance-scaled damage. */
    private void sweep(ItemStack stack, Player player, ServerLevel level, Entity target, double damage, double radius) {
        DamageSource source = player.damageSources().playerAttack(player);
        AABB around = target.getBoundingBox().inflate(radius);
        for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, around)) {
            if (other == player || other == target || !other.isAlive() || !other.attackable() || player.isAlliedTo(other)
                    || other instanceof ArmorStand stand && stand.isMarker()) continue;
            double distance = Math.sqrt(target.getBoundingBox().distanceToSqr(other.position()));
            if (distance > radius) continue;
            if (!player.getAbilities().instabuild) {
                if (!powered(stack)) break;
                spend(stack, operationCost());
            }
            double dx = other.getX() - player.getX(), dz = other.getZ() - player.getZ();
            other.knockback(0.3F, -dx, -dz, source, (float) damage);
            other.hurtServer(level, source, (float) rules().sweepDamage(damage, distance, radius));
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, player.getSoundSource(), 1, 0.8F);
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), target.getY(0.5), target.getZ(), 1, 0, 0, 0, 0);
    }
    //endregion

    //region Mining
    /** The block is one this tool type mines (independent of charge). */
    public boolean effective(BlockState state) { return matches(type(), state); }
    private static boolean matches(ToolType type, BlockState state) {
        return switch (type) {
            case PICKAXE -> state.is(PICKAXE_BLOCKS);
            case SHOVEL -> state.is(SHOVEL_BLOCKS);
            case AXE -> state.is(AXE_BLOCKS);
            case STAFF -> state.is(PICKAXE_BLOCKS) || state.is(SHOVEL_BLOCKS) || state.is(AXE_BLOCKS);
            case SWORD -> state.is(SWORD_BLOCKS);
            case HOE -> state.is(HOE_BLOCKS);
            case SPEAR, MACE -> false;
        };
    }
    @Override public float getDestroySpeed(ItemStack stack, BlockState state) {
        if (!effective(state)) return 1;
        // Swords and the hoe have no dig speed setting; like netherite swords, swords cut bamboo instantly.
        if (type() == ToolType.SWORD && state.is(BlockTags.SWORD_INSTANTLY_MINES)) return Float.MAX_VALUE;
        if (type() == ToolType.SWORD || type() == ToolType.HOE) return (float) Math.max(1, stats().miningSpeed());
        return rules().miningSpeed(stats().miningSpeed(), UpgradableItem.level(stack, ToolUpgrade.DIG_SPEED),
                ConfigurableItem.integer(stack, "digSpeed"), powered(stack));
    }
    /** An empty tool harvests nothing, like a bare hand on blocks that need a tool. */
    @Override public boolean isCorrectToolForDrops(ItemStack stack, BlockState state) { return effective(state) && powered(stack); }
    @Override public boolean canDestroyBlock(ItemStack stack, BlockState state, Level level, BlockPos pos, LivingEntity user) {
        if (type() == ToolType.SWORD || type() == ToolType.MACE) return !(user instanceof Player player && player.getAbilities().instabuild);
        if (breaking != Breaking.NONE || !type().mining() || !(user instanceof Player player) || !ConfigurableItem.flag(stack, "aoeSafeMode") || !effective(state)) return true;
        BlockPos[] area = plannedArea(stack, player, level, pos, state);
        if (area == null) return true;
        for (BlockPos check : BlockPos.betweenClosed(area[0], area[1])) {
            if (!level.isEmptyBlock(check) && level.getBlockEntity(check) != null) {
                if (player instanceof ServerPlayer server) server.sendSystemMessage(Component.translatable("msg.de.baseSafeAOW.txt"));
                return false;
            }
        }
        return true;
    }
    /** The configured area for a dig on {@code face}, or null for a single block. */
    public BlockPos[] miningArea(ItemStack stack, BlockPos pos, Direction face) {
        return area(pos, face, ConfigurableItem.integer(stack, "digAOE"), Math.max(1, ConfigurableItem.integer(stack, "digDepth")));
    }
    private static BlockPos[] area(BlockPos pos, Direction face, int radius, int depth) {
        if (radius == 0 && depth <= 1) return null;
        int[] o = rules().miningArea(face.get3DDataValue(), radius, depth);
        return new BlockPos[]{pos.offset(o[0], o[1], o[2]), pos.offset(o[3], o[4], o[5])};
    }
    /** The area actually dug: the configured one, shrunk to what the stored charge pays for; null for a single block. */
    private BlockPos[] plannedArea(ItemStack stack, Player player, Level level, BlockPos pos, BlockState state) {
        if (!powered(stack)) return null;
        Direction face = hitFace(level, player, pos);
        if (face == null) return null;
        int radius = ConfigurableItem.integer(stack, "digAOE"), depth = Math.max(1, ConfigurableItem.integer(stack, "digDepth"));
        if (radius == 0 && depth <= 1) return null;
        if (!player.getAbilities().instabuild) {
            int[] affordable = rules().affordableArea(stored(stack), radius, depth, operationCost());
            radius = affordable[0];
            depth = affordable[1];
        }
        return area(pos, face, radius, depth);
    }
    static Direction hitFace(Level level, Player player, BlockPos pos) {
        BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.NONE);
        return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos) ? hit.getDirection() : null;
    }
    @Override public boolean mineBlock(ItemStack stack, Level level, BlockState state, BlockPos pos, LivingEntity owner) {
        if (level.isClientSide() || !(type().mining() || type() == ToolType.SWORD)) return false;
        Breaking mode = breaking;
        if (mode == Breaking.NONE && type().mining() && owner instanceof ServerPlayer player && level instanceof ServerLevel server && effective(state)) {
            breakArea(stack, player, server, pos, state);
        }
        if (owner instanceof Player player && player.getAbilities().instabuild) return true;
        spend(stack, operationCost());
        return true;
    }
    private void breakArea(ItemStack stack, ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state) {
        BlockPos[] area = plannedArea(stack, player, level, pos, state);
        if (area == null) return;
        float targetHardness = state.getDestroySpeed(level, pos);
        breaking = Breaking.AREA;
        try {
            for (BlockPos cursor : BlockPos.betweenClosed(area[0], area[1])) {
                if (cursor.equals(pos)) continue;
                BlockPos target = cursor.immutable();
                BlockState targetState = level.getBlockState(target);
                if (targetState.isAir() || !effective(targetState) || !level.mayInteract(player, target)
                        || rules().skipAreaBlock(targetHardness, targetState.getDestroySpeed(level, target))) continue;
                if (player.getMainHandItem() != stack || !player.getAbilities().instabuild && !powered(stack)) break;
                if (level.getRandom().nextInt(8) == 0) level.levelEvent(2001, target, Block.getId(targetState));
                player.gameMode.destroyBlock(target);
            }
        } finally {
            breaking = Breaking.NONE;
        }
        AABB box = AABB.encapsulatingFullBlocks(area[0], area[1]).inflate(1);
        List<ItemStack> junk = junkFilter(stack);
        boolean componentSensitive = ConfigurableItem.flag(stack, "junkNbtSens");
        // The targeted block drops after this hook returns, so collection runs as a server task.
        level.getServer().schedule(level.getServer().wrapRunnable(() -> collectDrops(level, player, box, junk, componentSensitive)));
    }
    /** Enabled, non-empty junk filter contents, or an empty list. */
    public List<ItemStack> junkFilter(ItemStack stack) {
        if (!hasJunkFilter() || !ConfigurableItem.flag(stack, "enableJunkFilter")) return List.of();
        var contents = stack.get(ToolsContent.get().junkFilter.get());
        return contents == null ? List.of() : contents.nonEmptyItemCopyStream().toList();
    }
    /** Moves drops and experience in {@code box} to the player, voiding junk. */
    static void collectDrops(ServerLevel level, Player player, AABB box, List<ItemStack> junk, boolean componentSensitive) {
        if (!player.isAlive() || player.level() != level) return;
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, box)) {
            if (!item.isAlive()) continue;
            ItemStack drop = item.getItem();
            if (junk.stream().anyMatch(filter -> componentSensitive ? ItemStack.isSameItemSameComponents(filter, drop) : ItemStack.isSameItem(filter, drop))) {
                item.discard();
                continue;
            }
            item.setPos(player.getX(), player.getY(), player.getZ());
            item.setNoPickUpDelay();
        }
        for (ExperienceOrb orb : level.getEntitiesOfClass(ExperienceOrb.class, box)) orb.setPos(player.getX(), player.getY(), player.getZ());
    }
    //endregion

    //region Use
    @Override public InteractionResult useOn(UseOnContext context) {
        return switch (type()) {
            case SHOVEL -> ToolActions.flatten(this, context);
            case HOE -> ToolActions.till(this, context);
            case AXE -> TreeFeller.start(this, context);
            default -> InteractionResult.PASS;
        };
    }
    @Override public ItemUseAnimation getUseAnimation(ItemStack stack) { return type() == ToolType.AXE ? ItemUseAnimation.BOW : ItemUseAnimation.NONE; }
    @Override public int getUseDuration(ItemStack stack, LivingEntity entity) { return type() == ToolType.AXE ? 72000 : 0; }
    @Override public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remaining) {
        if (type() == ToolType.AXE && !level.isClientSide()) TreeFeller.tick(entity, stack);
    }
    @Override public boolean releaseUsing(ItemStack stack, Level level, LivingEntity entity, int remaining) {
        if (type() == ToolType.AXE && !level.isClientSide()) TreeFeller.finish(entity);
        return false;
    }
    @Override public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (type() == ToolType.AXE && !level.isClientSide()) TreeFeller.finish(entity);
        return stack;
    }
    //endregion

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        refreshAttributes(stack);
        ToolTooltips.append(stack, List.copyOf(validUpgrades(stack)), upgradeBudget(stack), stored(stack), capacity(stack), tooltip);
    }
}
