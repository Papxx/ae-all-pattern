package io.github.langqi99.aeallpattern.aggregate.rules;

import io.github.langqi99.aeallpattern.registry.ModDataComponents;
import java.util.Collection;
import net.minecraft.world.item.ItemStack;

/** Loads the rules of an aggregate pattern item, migrating the legacy selection on first access. */
public final class AggregatePatternRulesStore {
    private AggregatePatternRulesStore() {
    }

    /**
     * Returns the reconciled rules of {@code stack}. A stored rules value is reconciled and wins
     * over a legacy selection, whose key is then cleared; otherwise a legacy selection is
     * migrated and its key cleared. The result is written back only when it
     * differs from what is stored, and nothing is stored for an empty result. A stored value
     * that cannot be decoded is left untouched (with any legacy key) and loads as empty.
     * Without any current id the catalog is not known: the item stays as it is, stored rules are
     * returned unchanged and a legacy selection waits for its migration.
     */
    public static AggregatePatternRules load(ItemStack stack, Collection<String> currentIds) {
        AggregatePatternRules stored = ModDataComponents.getAggregatePatternRules(stack);
        if (stored == null && ModDataComponents.hasAggregatePatternRules(stack)) {
            return AggregatePatternRules.EMPTY;
        }
        if (currentIds.isEmpty()) {
            return stored == null ? AggregatePatternRules.EMPTY : stored;
        }
        AggregatePatternRules result;
        if (stored != null) {
            result = stored.reconciled(currentIds);
            // Stored rules win over a legacy key written next to them; drop the stale key.
            if (ModDataComponents.hasAggregatePatternSelection(stack)) {
                ModDataComponents.clearAggregatePatternSelection(stack);
            }
        } else if (ModDataComponents.hasAggregatePatternSelection(stack)) {
            result = AggregatePatternRules.migrate(
                    ModDataComponents.getAggregatePatternSelection(stack), currentIds);
            ModDataComponents.clearAggregatePatternSelection(stack);
        } else {
            result = AggregatePatternRules.EMPTY;
        }
        if (result.isEmpty()) {
            if (ModDataComponents.hasAggregatePatternRules(stack)) {
                ModDataComponents.clearAggregatePatternRules(stack);
            }
        } else if (result != stored && !result.equals(stored)) {
            ModDataComponents.setAggregatePatternRules(stack, result);
        }
        return result;
    }
}
