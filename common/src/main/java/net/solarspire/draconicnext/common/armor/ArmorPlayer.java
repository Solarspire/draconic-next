package net.solarspire.draconicnext.common.armor;

/**
 * Per-player armor state added to {@code Player} by {@code PlayerArmorMixin}. The shield toggle, shield entropy and last
 * stand cooldown are saved with the player; the toggle and the cooldown survive respawn.
 */
public interface ArmorPlayer {
    boolean de$shieldsDisabled();
    void de$setShieldsDisabled(boolean disabled);
    /** Whether DE armor granted flight last tick, so flight is only revoked when the armor stops providing it. */
    boolean de$armorFlight();
    void de$setArmorFlight(boolean flight);
    /** Shield entropy, 0-1: slows the recharge, grows with every absorbed hit. */
    float de$entropy();
    void de$setEntropy(float entropy);
    /** Ticks until the last stand can save the player again. */
    int de$emergencyCooldown();
    void de$setEmergencyCooldown(int ticks);

    static ArmorPlayer of(net.minecraft.world.entity.player.Player player) { return (ArmorPlayer) player; }
}
