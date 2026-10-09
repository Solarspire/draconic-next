package net.solarspire.draconicnext.api.fusion;

import java.util.Objects;

/**
 * An accepted fusion craft (docs/next/fusion.md): recipe id, total craft energy, participating injector count, recipe
 * tier and the lowest participating injector tier (0 basic, 1 wyvern, 2 draconic, 3 chaotic).
 */
public record FusionPlan(String recipeId, long energy, int injectors, int recipeTier, int injectorTier) {
    public FusionPlan {
        Objects.requireNonNull(recipeId, "recipeId");
        if (recipeId.isBlank() || energy <= 0 || injectors < 1 || injectors > FusionRules.MAX_INGREDIENTS
                || recipeTier < 0 || recipeTier >= FusionRules.TIERS || injectorTier < recipeTier || injectorTier >= FusionRules.TIERS) {
            throw new IllegalArgumentException("Invalid fusion plan");
        }
    }
}
