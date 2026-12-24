package io.github.langqi99.aeallpattern.aggregate;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Stored recipes as patterns use them: in every input slot the candidate the pattern leads with
 * comes first. Recipe ids never change, because selections, pins and rules refer to them.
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
                && carriesData(result)
                && (recipe.kind() == AggregatePatternKind.SMITHING
                        || recipe.inputs().stream().anyMatch(input -> input.what().getId().equals(result.getId()))));
    }

    /** A new damageable item already has a tag, {@code {Damage:0}}; that is not data of an input. */
    private static boolean carriesData(AEItemKey result) {
        return result.hasTag() && !result.getTag().equals(new ItemStack(result.getItem()).getTag());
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
        // The pattern of a crafting recipe picks the ingredient itself, so the screen needs the same
        // rule. Every other pattern takes the first candidate of the slot.
        boolean crafting = kind == AggregatePatternKind.CRAFTING;
        if (slot.itemTag().isPresent()) {
            List<Item> members = tagMembers.apply(slot.itemTag().orElseThrow());
            Optional<Item> first = crafting || kind == AggregatePatternKind.PROCESSING
                    ? preference.automatic(members, PreferredRecipes::itemId,
                            Comparator.comparing(item -> identity(itemId(item), null)), products::contains)
                    : preference.leading(members, PreferredRecipes::itemId, products::contains);
            return first.filter(item -> !itemId(item).equals(primaryId))
                    .map(item -> new AggregateInputSlot(
                            List.of(new GenericStack(AEItemKey.of(item), primary.amount())),
                            slot.itemTag(), slot.viewerCatalyst()))
                    .orElse(slot);
        }
        if (slot.alternatives().size() == 1) {
            return slot;
        }
        Function<GenericStack, ResourceLocation> stackId = stack -> stack.what().getId();
        Optional<GenericStack> leading = crafting
                ? preference.automatic(slot.alternatives(), stackId,
                        Comparator.comparing(PreferredRecipes::identity), products::contains)
                : preference.leading(slot.alternatives(), stackId, products::contains);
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

    private static String identity(GenericStack stack) {
        return identity(stack.what().getId(), stack.what() instanceof AEItemKey item ? item.getTag() : null);
    }

    /** Orders candidates that the preference does not rank: registry id, then NBT text. */
    static String identity(ResourceLocation id, @Nullable CompoundTag tag) {
        return id + "*" + tag;
    }

    private static ResourceLocation itemId(Item item) {
        return BuiltInRegistries.ITEM.getKey(item);
    }
}
