package net.solarspire.draconicnext.common;

import net.solarspire.draconicnext.api.CoreFactory;
import net.solarspire.draconicnext.common.platform.Platform;
import net.minecraft.resources.Identifier;
import java.util.Objects;

public final class DraconicNext {
    public static final String MOD_ID = "draconicnext";
    private static CoreFactory core;
    private static DEContent content;
    private static Platform platform;
    private static net.solarspire.draconicnext.common.config.DEConfig config;
    private DraconicNext() {}

    public static void initialize(CoreFactory factory, Platform platform) {
        if (core != null) throw new IllegalStateException("Draconic Next was initialized twice");
        core = Objects.requireNonNull(factory);
        DraconicNext.platform = Objects.requireNonNull(platform);
        config = net.solarspire.draconicnext.common.config.DEConfig.load(platform.configDirectory());
        content = new DEContent(platform);
    }
    public static CoreFactory core() { return Objects.requireNonNull(core, "DE is not initialized"); }
    public static DEContent content() { return Objects.requireNonNull(content, "DE content is not initialized"); }
    public static net.solarspire.draconicnext.common.config.DEConfig config() { return Objects.requireNonNull(config, "DE is not initialized"); }
    public static Platform platform() { return Objects.requireNonNull(platform, "DE is not initialized"); }
    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(MOD_ID, path); }
}
