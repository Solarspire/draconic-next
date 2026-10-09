package net.solarspire.draconicnext.api.world;

import java.util.function.IntUnaryOperator;

/**
 * Draconium ore yields (docs/next/audit.md). {@code randomInt} returns a uniformly distributed integer in
 * {@code [0, bound)}; a negative fortune level is rejected.
 */
public interface OreRules {
    /** Dust from one ore block: a base handful plus an independent bonus roll per fortune level. */
    int draconiumDust(int fortune, IntUnaryOperator randomInt);
    /** Experience from one ore block mined without silk touch; fortune adds a fixed amount per level. */
    int draconiumExperience(int fortune, IntUnaryOperator randomInt);
}
