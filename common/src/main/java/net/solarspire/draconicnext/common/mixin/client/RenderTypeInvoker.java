package net.solarspire.draconicnext.common.mixin.client;

import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** {@code RenderType.create} is package private in vanilla; used for the DE shader render types ({@code DEShaders}). */
@Mixin(RenderType.class)
public interface RenderTypeInvoker {
    @Invoker("create")
    static RenderType draconicnext$create(String name, RenderSetup setup) {
        throw new AssertionError("RenderTypeInvoker was not applied");
    }
}
