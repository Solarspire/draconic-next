package net.solarspire.draconicnext.core.world;

import net.solarspire.draconicnext.api.world.OreRules;
import java.util.function.IntUnaryOperator;

/**
 * Dust: 3 or 4 base, then every fortune level rolls 0 to 2 extra on its own, so fortune raises the average by one dust
 * per level while the spread grows slowly. Experience: 4 to 8, plus 2 per fortune level. Fortune levels beyond any
 * enchantable value are capped at 64 rolls so a modded level cannot stall the server.
 */
public final class DraconiumOreRules implements OreRules {
    static final int BASE_DUST = 3, BASE_DUST_SPREAD = 2, BONUS_PER_LEVEL_SPREAD = 3, MAX_FORTUNE_ROLLS = 64;
    static final int BASE_XP = 4, BASE_XP_SPREAD = 5, XP_PER_FORTUNE = 2;

    private static int checked(int fortune) {
        if (fortune < 0) throw new IllegalArgumentException("Negative fortune level");
        return fortune;
    }

    @Override public int draconiumDust(int fortune, IntUnaryOperator randomInt) {
        int rolls = Math.min(checked(fortune), MAX_FORTUNE_ROLLS);
        int dust = BASE_DUST + randomInt.applyAsInt(BASE_DUST_SPREAD);
        for (int level = 0; level < rolls; level++) dust += randomInt.applyAsInt(BONUS_PER_LEVEL_SPREAD);
        return dust;
    }

    @Override public int draconiumExperience(int fortune, IntUnaryOperator randomInt) {
        long xp = BASE_XP + randomInt.applyAsInt(BASE_XP_SPREAD) + (long) XP_PER_FORTUNE * checked(fortune);
        return (int) Math.min(Integer.MAX_VALUE, xp);
    }
}
