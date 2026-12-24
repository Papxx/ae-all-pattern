package io.github.langqi99.aeallpattern.aggregate;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

/**
 * Stored recipes as patterns should use them: the preferred candidate leads every input slot.
 * Recipe ids never change, because selections, pins and rules refer to them.
 */
final class PreferredRecipes {
    private PreferredRecipes() {
    }

    /**
     * @param tagMembers items of an item tag in tag order; empty when the tag does not exist
     * @return the recipes in the same order; recipes without a better candidate are the same objects
     */
    static List<AggregateRecipe> view(
            List<AggregateRecipe> stored,
            IngredientPreference preference,
            Function<ResourceLocation, List<Item>> tagMembers) {
        Map<ResourceLocation, Optional<Item>> preferredMembers = new HashMap<>();
        Function<ResourceLocation, Optional<Item>> preferredMember = tag -> preferredMembers.computeIfAbsent(
                tag, id -> preference.order(tagMembers.apply(id), PreferredRecipes::itemId, null).stream()
                        .findFirst()
                        .filter(item -> preference.prefers(itemId(item))));
        List<AggregateRecipe> result = new ArrayList<>(stored.size());
        for (AggregateRecipe recipe : stored) {
            result.add(withPreferredInputs(recipe, preference, preferredMember));
        }
        return List.copyOf(result);
    }

    private static AggregateRecipe withPreferredInputs(
            AggregateRecipe recipe,
            IngredientPreference preference,
            Function<ResourceLocation, Optional<Item>> preferredMember) {
        List<AggregateInputSlot> slots = null;
        for (int index = 0; index < recipe.inputSlots().size(); index++) {
            AggregateInputSlot slot = recipe.inputSlots().get(index);
            AggregateInputSlot preferred = withPreferredCandidate(slot, preference, preferredMember);
            if (preferred != slot) {
                if (slots == null) {
                    slots = new ArrayList<>(recipe.inputSlots());
                }
                slots.set(index, preferred);
            }
        }
        return slots == null ? recipe : recipe.withInputSlots(slots);
    }

    private static AggregateInputSlot withPreferredCandidate(
            AggregateInputSlot slot,
            IngredientPreference preference,
            Function<ResourceLocation, Optional<Item>> preferredMember) {
        GenericStack primary = slot.primary();
        if (slot.itemTag().isPresent()) {
            return preferredMember.apply(slot.itemTag().orElseThrow())
                    .filter(item -> !itemId(item).equals(primary.what().getId()))
                    .map(item -> new AggregateInputSlot(
                            List.of(new GenericStack(AEItemKey.of(item), primary.amount())),
                            slot.itemTag(), slot.viewerCatalyst()))
                    .orElse(slot);
        }
        if (slot.alternatives().size() == 1) {
            return slot;
        }
        List<GenericStack> ordered = preference.order(slot.alternatives(), stack -> stack.what().getId(), null);
        return ordered.equals(slot.alternatives())
                ? slot
                : new AggregateInputSlot(ordered, slot.itemTag(), slot.viewerCatalyst());
    }

    private static ResourceLocation itemId(Item item) {
        return BuiltInRegistries.ITEM.getKey(item);
    }
}
