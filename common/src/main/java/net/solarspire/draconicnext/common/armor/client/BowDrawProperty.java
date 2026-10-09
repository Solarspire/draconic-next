package net.solarspire.draconicnext.common.armor.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.armor.DraconicBowItem;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * {@code draconicnext:bow_draw}: how far a DE bow is drawn, 0 to 1, measured against that bow's own draw time
 * (draw speed upgrades included) rather than a fixed tick count. Every auto-fire shot is a fresh use, so it restarts
 * from 0. The bow item models switch pull frames at a third, two thirds and a full draw, as the original bow did.
 */
public record BowDrawProperty() implements RangeSelectItemModelProperty {
    public static final Identifier ID = DraconicNext.id("bow_draw");
    public static final MapCodec<BowDrawProperty> MAP_CODEC = MapCodec.unit(new BowDrawProperty());

    @Override
    public float get(ItemStack stack, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
        LivingEntity entity = owner == null ? null : owner.asLivingEntity();
        if (entity == null || entity.getUseItem() != stack) return 0F;
        // The small bias keeps exact thirds of the draw on the later frame despite float rounding.
        return Math.clamp((entity.getTicksUsingItem() + 1.0E-3F) / DraconicBowItem.drawTicks(stack), 0F, 1F);
    }

    @Override
    public MapCodec<BowDrawProperty> type() { return MAP_CODEC; }
}
