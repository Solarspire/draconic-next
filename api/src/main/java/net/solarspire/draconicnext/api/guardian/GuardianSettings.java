package net.solarspire.draconicnext.api.guardian;

/**
 * Fight-wide tuning (docs/next/guardian.md).
 *
 * @param health            maximum health.
 * @param shield            aegis for a one-player fight.
 * @param crystalWard       ward of each guardian crystal for a one-player fight.
 * @param fractureWindow    ticks a fractured crystal stays open to full player damage.
 * @param chaoticBypassCrystalShield chaotic-tier weapons pierce intact crystal wards partly.
 * @param playerScaling     aegis growth per extra engaged player (fraction of the base).
 */
public record GuardianSettings(int health, int shield, int crystalWard, int fractureWindow, boolean chaoticBypassCrystalShield, float playerScaling) {
    public static final GuardianSettings DEFAULTS = new GuardianSettings(2500, 12000, 400, 240, true, 0.35F);

    public GuardianSettings {
        if (health < 1) throw new IllegalArgumentException("Guardian health must be positive");
        if (shield < 0 || crystalWard < 1 || fractureWindow < 0) throw new IllegalArgumentException("Invalid guardian shield settings");
        if (!(playerScaling >= 0F) || playerScaling > 4F) throw new IllegalArgumentException("Guardian player scaling must be within 0..4");
    }

    public GuardianSettings withHealth(int health) {
        return new GuardianSettings(health, shield, crystalWard, fractureWindow, chaoticBypassCrystalShield, playerScaling);
    }
}
