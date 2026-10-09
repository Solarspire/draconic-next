package net.solarspire.draconicnext.api.tools;

import java.util.Locale;

/**
 * Upgrade keys shared by tools, bows, armor and capacitors. {@link #id()} is the persisted name and item suffix
 * ({@code tool_upgrade_<id>}); {@link #langKey()} names the upgrade in translations ({@code upgrade.de.<langKey>.name}).
 * {@link #maxLevel()} is the highest level a key can install; items cap lower by tier.
 */
public enum ToolUpgrade {
    RF_CAPACITY("rf_cap", "rfCap", 4),
    DIG_SPEED("dig_speed", "digSpeed", 4),
    DIG_AOE("dig_aoe", "digAOE", 4),
    ATTACK_DAMAGE("attack_dmg", "attackDmg", 4),
    ATTACK_AOE("attack_aoe", "attackAOE", 4),
    ARROW_DAMAGE("arrow_dmg", "arrowDmg", 4),
    DRAW_SPEED("draw_speed", "drawSpeed", 3),
    ARROW_SPEED("arrow_speed", "arrowSpeed", 4),
    SHIELD_CAPACITY("shield_cap", "shieldCap", 4),
    SHIELD_RECOVERY("shield_rec", "shieldRec", 4),
    MOVE_SPEED("move_speed", "moveSpeed", 4),
    JUMP_BOOST("jump_boost", "jumpBoost", 4);

    private final String id, langKey;
    private final int maxLevel;
    ToolUpgrade(String id, String langKey, int maxLevel) { this.id = id; this.langKey = langKey; this.maxLevel = maxLevel; }
    public String id() { return id; }
    public String langKey() { return langKey; }
    public int maxLevel() { return maxLevel; }
    /** Accepts the id or the translation name (older component data used the latter). */
    public static ToolUpgrade byId(String id) {
        for (ToolUpgrade upgrade : values()) if (upgrade.id.equals(id) || upgrade.langKey.equals(id)) return upgrade;
        throw new IllegalArgumentException("Unknown upgrade: " + id.toLowerCase(Locale.ROOT));
    }
}
