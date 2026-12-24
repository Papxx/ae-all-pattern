package io.github.langqi99.aeallpattern.aggregate;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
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
        Map<ResourceLocation, List<Item>> membersByTag = new HashMap<>();
        Function<ResourceLocation, List<Item>> members = tag -> membersByTag.computeIfAbsent(tag, tagMembers);
        List<AggregateRecipe> result = new ArrayList<>(stored.size());
        for (AggregateRecipe recipe : stored) {
            result.add(withPreferredInputs(recipe, preference, members));
        }
        return List.copyOf(result);
    }

    private static AggregateRecipe withPreferredInputs(
            AggregateRecipe recipe,
            IngredientPreference preference,
            Function<ResourceLocation, List<Item>> tagMembers) {
        if (resultCopiesInputs(recipe)) {
            return recipe;
        }
        Set<ResourceLocation> products = recipe.outputs().stream()
                .map(output -> output.what().getId())
                .collect(Collectors.toSet());
        List<AggregateInputSlot> slots = null;
        for (int index = 0; index < recipe.inputSlots().size(); index++) {
            AggregateInputSlot slot = recipe.inputSlots().get(index);
            AggregateInputSlot preferred = withPreferredCandidate(slot, recipe.kind(), products, preference, tagMembers);
            if (preferred != slot) {
                if (slots == null) {
                    slots = new ArrayList<>(recipe.inputSlots());
                }
                slots.set(index, preferred);
            }
        }
        return slots == null ? recipe : recipe.withInputSlots(slots);
    }

    /**
     * True when the stored result carries data of the stored inputs, for example an armor trim or a
     * dyed item. Other inputs would make another result than the screen shows.
     */
    private static boolean resultCopiesInputs(AggregateRecipe recipe) {
        if (recipe.kind() == AggregatePatternKind.PROCESSING) {
            return false;
        }
        return recipe.outputs().stream().anyMatch(output -> output.what() instanceof AEItemKey result
                && result.hasTag()
                && (recipe.kind() == AggregatePatternKind.SMITHING
                        || recipe.inputs().stream().anyMatch(input -> input.what().getId().equals(result.getId()))));
    }

    private static AggregateInputSlot withPreferredCandidate(
            AggregateInputSlot slot,
            AggregatePatternKind kind,
            Set<ResourceLocation> products,
            IngredientPreference preference,
            Function<ResourceLocation, List<Item>> tagMembers) {
        GenericStack primary = slot.primary();
        ResourceLocation primaryId = primary.what().getId();
        // The outputs of a machine recipe were recorded for this candidate, for example a tool that
        // comes back. With another candidate they would be wrong.
        if (kind == AggregatePatternKind.PROCESSING && products.contains(primaryId)) {
            return slot;
        }
        if (slot.itemTag().isPresent()) {
            return preference.leading(
                            tagMembers.apply(slot.itemTag().orElseThrow()), PreferredRecipes::itemId, products::contains)
                    .filter(item -> !itemId(item).equals(primaryId))
                    .map(item -> new AggregateInputSlot(
                            List.of(new GenericStack(AEItemKey.of(item), primary.amount())),
                            slot.itemTag(), slot.viewerCatalyst()))
                    .orElse(slot);
        }
        if (slot.alternatives().size() == 1) {
            return slot;
        }
        Function<GenericStack, ResourceLocation> stackId = stack -> stack.what().getId();
        Optional<GenericStack> leading = preference.leading(slot.alternatives(), stackId, products::contains);
        if (leading.isEmpty()) {
            return slot;
        }
        List<GenericStack> ordered = preference.order(slot.alternatives(), stackId, null);
        ordered.remove(leading.orElseThrow());
        ordered.add(0, leading.orElseThrow());
        return ordered.equals(slot.alternatives())
                ? slot
                : new AggregateInputSlot(ordered, slot.itemTag(), slot.viewerCatalyst());
    }

    private static ResourceLocation itemId(Item item) {
        return BuiltInRegistries.ITEM.getKey(item);
    }
}
