package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.api.machine.ParticleSettings;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.particle.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public final class ParticleGeneratorBlockEntity extends MachineInventory {
    private ParticleSettings settings = ParticleSettings.DEFAULT;
    private int ticks;
    public ParticleGeneratorBlockEntity(BlockPos pos, BlockState state) { super(DraconicNext.content().particleGeneratorEntity.get(), pos, state, 0); }
    public ParticleSettings settings() { return settings; }
    public void configure(ParticleSettings settings) { this.settings = settings; ticks = 0; inventoryChanged(); }
    public static void tick(Level level, BlockPos pos, BlockState state, ParticleGeneratorBlockEntity owner) {
        if (!level.isClientSide() || !DraconicNext.core().particleRules().enabled(state.getValue(ParticleGeneratorBlock.INVERTED), level.hasNeighborSignal(pos))) return;
        if (++owner.ticks < owner.settings.delay()) return;
        owner.ticks = 0;
        var sample = DraconicNext.core().particleRules().sample(owner.settings, level.getRandom()::nextDouble);
        level.addParticle(new CustomParticleOptions(sample.argb(), sample.scale(), sample.life(), sample.gravity(), sample.fade(), sample.type(), sample.collision()),
                pos.getX() + .5 + sample.x(), pos.getY() + .5 + sample.y(), pos.getZ() + .5 + sample.z(), sample.motionX(), sample.motionY(), sample.motionZ());
    }
    @Override protected void saveAdditional(ValueOutput output) { super.saveAdditional(output); output.store("particle_settings", ParticleSettingsCodec.CODEC, settings); }
    @Override protected void loadAdditional(ValueInput input) { super.loadAdditional(input); settings = input.read("particle_settings", ParticleSettingsCodec.CODEC).orElse(ParticleSettings.DEFAULT); }
    @Override protected void collectImplicitComponents(net.minecraft.core.component.DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder); builder.set(DraconicNext.content().particleSettings.get(), settings);
    }
    @Override protected void applyImplicitComponents(net.minecraft.core.component.DataComponentGetter components) {
        super.applyImplicitComponents(components); settings = components.getOrDefault(DraconicNext.content().particleSettings.get(), settings);
    }
}
