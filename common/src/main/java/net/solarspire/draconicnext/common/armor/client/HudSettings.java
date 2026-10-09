package net.solarspire.draconicnext.common.armor.client;

import net.solarspire.draconicnext.common.DraconicNext;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Layout of the two HUD elements, kept in {@code config/draconicnext-client.json} under {@code hudSettings} (twelve
 * numbers: info x, info y, armor x, armor y in thousandths of the screen; info and armor scale in percent; info and armor
 * fade mode 0-4; armor rotated, armor numbers, info shown, armor shown as 0/1). Other keys in the file are preserved.
 * A missing, short or unreadable array means defaults.
 */
public final class HudSettings {
    public static final String FILE_NAME = "draconicnext-client.json";
    private static final String KEY = "hudSettings";
    public static final int MIN_SCALE = 30, MAX_SCALE = 300, FADE_MODES = 5;
    private static HudSettings current;

    /** Anchor of the info box and of the armor gauges, thousandths of the screen width/height. */
    public int infoX = 996, infoY = 825, armorX = 69, armorY = 907;
    public int infoScale = 90, armorScale = 100;
    /** 0 never fades; 1-4 settle at 75 %, 50 %, 25 %, 0 % opacity. */
    public int infoFade = 3, armorFade = 0;
    public boolean armorRotated = true, armorNumbers = true, infoShown = true, armorShown = true;

    private HudSettings() {}
    public static HudSettings get() {
        if (current == null) current = load();
        return current;
    }
    /** Resting opacity of a fade mode. */
    public static float restingOpacity(int mode) { return 1F - Math.clamp(mode, 0, FADE_MODES - 1) * 0.25F; }

    private int[] pack() {
        return new int[]{infoX, infoY, armorX, armorY, infoScale, armorScale, infoFade, armorFade,
                armorRotated ? 1 : 0, armorNumbers ? 1 : 0, infoShown ? 1 : 0, armorShown ? 1 : 0};
    }
    private void unpack(int[] values) {
        infoX = Math.clamp(values[0], 0, 1000); infoY = Math.clamp(values[1], 0, 1000);
        armorX = Math.clamp(values[2], 0, 1000); armorY = Math.clamp(values[3], 0, 1000);
        infoScale = Math.clamp(values[4], MIN_SCALE, MAX_SCALE); armorScale = Math.clamp(values[5], MIN_SCALE, MAX_SCALE);
        infoFade = Math.clamp(values[6], 0, FADE_MODES - 1); armorFade = Math.clamp(values[7], 0, FADE_MODES - 1);
        armorRotated = values[8] != 0; armorNumbers = values[9] != 0; infoShown = values[10] != 0; armorShown = values[11] != 0;
    }

    private static Path file() { return DraconicNext.platform().configDirectory().resolve(FILE_NAME); }
    private static JsonObject readFile() {
        try {
            Path file = file();
            if (Files.exists(file)) {
                JsonElement root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
                if (root.isJsonObject()) return root.getAsJsonObject();
            }
        } catch (Exception unreadable) {
            LogUtils.getLogger().warn("Unreadable Draconic Next client settings, using defaults: {}", unreadable.toString());
        }
        return new JsonObject();
    }
    private static HudSettings load() {
        HudSettings settings = new HudSettings();
        try {
            if (readFile().get(KEY) instanceof JsonArray array) {
                int[] values = settings.pack();
                if (array.size() < values.length) throw new IllegalArgumentException(KEY + " needs " + values.length + " numbers");
                for (int i = 0; i < values.length; i++) values[i] = array.get(i).getAsInt();
                settings.unpack(values);
            }
        } catch (Exception invalid) {
            LogUtils.getLogger().warn("Invalid HUD layout, using defaults: {}", invalid.toString());
            return new HudSettings();
        }
        return settings;
    }
    public static void save() {
        JsonObject json = readFile();
        JsonArray array = new JsonArray();
        for (int value : get().pack()) array.add(value);
        json.addProperty("_comment", "Position (thousandths of the screen), scale (%), fade mode, rotation, text and visibility of the tool and armor HUDs. Edit in game: tool config GUI > HUD.");
        json.add(KEY, array);
        try {
            Path file = file();
            Files.createDirectories(file.getParent());
            Files.writeString(file, new GsonBuilder().setPrettyPrinting().create().toJson(json) + System.lineSeparator(), StandardCharsets.UTF_8);
        } catch (Exception failed) {
            LogUtils.getLogger().error("Could not save Draconic Next client settings: {}", failed.toString());
        }
    }
}
