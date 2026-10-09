package net.solarspire.draconicnext.common.menu;

import net.solarspire.draconicnext.api.machine.ParticleSettings;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.ParticleGeneratorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;

public final class ParticleMenu extends AbstractContainerMenu {
    private static final int DATA_COUNT = 66;
    private final ParticleGeneratorBlockEntity machine;
    private final ContainerData data;
    public ParticleMenu(int id, Inventory inventory) { this(id, null, new SimpleContainerData(DATA_COUNT)); }
    private ParticleMenu(int id, ParticleGeneratorBlockEntity machine, ContainerData data) {
        super(DraconicNext.content().particleMenu.get(), id); this.machine = machine; this.data = data;
        addDataSlots(data);
    }
    public ParticleGeneratorBlockEntity machine() { return machine; }
    public boolean ready() { return data.get(65) == 1; }
    private int integer(int offset) { return (data.get(offset) & 0xffff) | (data.get(offset + 1) << 16); }
    public BlockPos position() { return new BlockPos(integer(59), integer(61), integer(63)); }
    public ParticleSettings settings() {
        if (machine != null) return machine.settings();
        var ranges = new ArrayList<ParticleSettings.Range>();
        for (int i = 0; i < 14; i++) ranges.add(new ParticleSettings.Range(integer(i * 4) / 10000d, integer(i * 4 + 2) / 10000d));
        return new ParticleSettings(ranges, data.get(56), data.get(57), data.get(58) == 1);
    }
    @Override public boolean stillValid(Player player) { return machine == null || machine.stillValid(player); }
    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
    public static ParticleMenu forMachine(int id, ParticleGeneratorBlockEntity machine) {
        return new ParticleMenu(id, machine, new ContainerData() {
            @Override public int get(int index) {
                var settings = machine.settings();
                if (index < 56) {
                    var range = settings.ranges().get(index / 4);
                    int value = (int) Math.round((index % 4 < 2 ? range.base() : range.random()) * 10000);
                    return (value >>> ((index % 2) * 16)) & 0xffff;
                }
                if (index == 56) return settings.delay(); if (index == 57) return settings.type(); if (index == 58) return settings.collision() ? 1 : 0;
                if (index == 65) return 1;
                var pos = machine.getBlockPos();
                int value = index < 61 ? pos.getX() : index < 63 ? pos.getY() : pos.getZ();
                return (value >>> (((index - 59) % 2) * 16)) & 0xffff;
            }
            @Override public void set(int index, int value) {}
            @Override public int getCount() { return DATA_COUNT; }
        });
    }
    public static void open(ServerPlayer player, ParticleGeneratorBlockEntity machine) {
        player.openMenu(new MenuProvider() {
            @Override public Component getDisplayName() { return Component.translatable("block.draconicnext.particle_generator"); }
            @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) { return forMachine(id, machine); }
        });
    }
}
