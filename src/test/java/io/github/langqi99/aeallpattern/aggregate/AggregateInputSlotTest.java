package io.github.langqi99.aeallpattern.aggregate;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.langqi99.aeallpattern.TestMinecraftBootstrap;
import java.util.List;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class AggregateInputSlotTest {
    @BeforeAll
    static void bootstrap() {
        TestMinecraftBootstrap.initialize();
    }

    /** A method, because Items must not load before the bootstrap. */
    private static List<Item> planks() {
        return List.of(Items.WARPED_PLANKS, Items.ACACIA_PLANKS, Items.BIRCH_PLANKS);
    }

    @Test
    void preferredItemSurvivesTheTagLimit() {
        assertEquals(List.of(Items.WARPED_PLANKS), AggregateInputSlot.orderedMembers(
                planks(), Items.WARPED_PLANKS, IngredientPreference.of(List.of("minecraft:warped_planks")), 1));
        assertEquals(List.of(Items.WARPED_PLANKS), AggregateInputSlot.orderedMembers(
                planks(), Items.WARPED_PLANKS, IngredientPreference.of(List.of()), 1));
    }

    @Test
    void theLeadingCandidateOfTheSlotStaysAhead() {
        // The catalog view keeps acacia ahead here, for example because the recipe returns it.
        assertEquals(List.of(Items.ACACIA_PLANKS, Items.BIRCH_PLANKS, Items.WARPED_PLANKS),
                AggregateInputSlot.orderedMembers(planks(), Items.ACACIA_PLANKS,
                        IngredientPreference.of(List.of("minecraft:birch_planks")), 1024));
    }

    @Test
    void theLeadingCandidateOfTheSlotIsFirstEvenWhenUnlisted() {
        assertEquals(List.of(Items.WARPED_PLANKS, Items.ACACIA_PLANKS, Items.BIRCH_PLANKS),
                AggregateInputSlot.orderedMembers(planks(), Items.WARPED_PLANKS,
                        IngredientPreference.of(List.of("botania")), 1024));
    }
}
