package net.solarspire.draconicnext.common.client.shader;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.armor.client.HudSettings;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The client shader toggles in {@code config/draconicnext-client.json}, next to the HUD settings: {@code useShaders}
 * (every effect shader), {@code useCrystalShaders} (energy crystals only) and {@code useReactorBeamShaders} (reactor beams
 * only). With a toggle off, or while an Iris shader pack is in use ({@link ShaderPacks}), the effect falls back to its plain
 * non-shader look. {@code reactorCameraShake} and
 * {@code reactorFlashes} are accessibility switches for the reactor collapse (docs/next/explosion.md): the first turns the
 * camera shake off, the second softens every reactor flash (the detonation white-out, the white sky, the flickering sky
 * glitches) to slow fades. Read when resources reload (F3+T applies an edited file); missing keys are written back with
 * their defaults.
 */
public final class ShaderSettings {
    private static final String[] KEYS = {"useShaders", "useCrystalShaders", "useReactorBeamShaders", "reactorCameraShake", "reactorFlashes"};
    private static final String COMMENT = "useShaders: false replaces every Draconic Next shader effect with its plain non-shader fallback. "
            + "useCrystalShaders / useReactorBeamShaders: disable only the energy crystal or reactor beam shaders. "
            + "reactorCameraShake: false stops the camera shake of a collapsing reactor. reactorFlashes: false softens the reactor detonation flash, the white sky "
            + "and the flickering sky glitches into slow fades. Reload resources (F3+T) to apply.";
    private static boolean[] values;

    private ShaderSettings() {}

    /** Effect shaders in the world. Off under a shader pack, which cannot draw them. */
    public static boolean useShaders() { return get()[0] && !ShaderPacks.inUse(); }
    /** Effect shaders on items: as in the world, but icons on screens keep them under a shader pack. Ask while submitting. */
    public static boolean useItemShaders() { return get()[0] && !ShaderPacks.drawing(); }
    /** Effect shaders on screens, the HUD and the finished level image, where shader packs do not interfere. */
    public static boolean useScreenShaders() { return get()[0]; }
    public static boolean useCrystalShaders() { return useShaders() && get()[1]; }
    public static boolean useReactorBeamShaders() { return useShaders() && get()[2]; }
    /** Camera shake of a collapsing reactor (also scaled by vanilla's Distortion Effects). */
    public static boolean reactorCameraShake() { return get()[3]; }
    /** Full-strength reactor flashes and sky flicker (also off with vanilla's Hide Lightning Flashes). */
    public static boolean reactorFlashes() { return get()[4]; }

    private static boolean[] get() {
        if (values == null) values = load();
        return values;
    }

    static void reload() { values = null; }

    private static boolean[] load() {
        boolean[] loaded = {true, true, true, true, true};
        Path file = DraconicNext.platform().configDirectory().resolve(HudSettings.FILE_NAME);
        try {
            JsonObject json = Files.exists(file) ? JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject() : new JsonObject();
            boolean missing = false;
            for (int i = 0; i < KEYS.length; i++) {
                if (json.has(KEYS[i])) loaded[i] = json.get(KEYS[i]).getAsBoolean();
                else {
                    json.addProperty(KEYS[i], loaded[i]);
                    missing = true;
                }
            }
            if (missing) {
                json.addProperty("_shaderComment", COMMENT);
                Files.createDirectories(file.getParent());
                Files.writeString(file, new GsonBuilder().setPrettyPrinting().create().toJson(json) + System.lineSeparator(), StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            LogUtils.getLogger().warn("Invalid Draconic Next shader settings in {}, using defaults: {}", file, e.toString());
        }
        return loaded;
    }
}
