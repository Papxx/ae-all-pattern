package io.github.langqi99.aeallpattern.aggregate.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.JsonOps;
import io.github.langqi99.aeallpattern.aggregate.AggregatePatternOptions;
import io.github.langqi99.aeallpattern.aggregate.AggregatePatternSelection;
import io.github.langqi99.aeallpattern.aggregate.AggregateSearchMode;
import java.util.List;
import org.junit.jupiter.api.Test;

class AggregatePatternRulesTest {
    @Test
    void overridesApplyOnlySetBits() {
        var base = AggregatePatternOptions.DEFAULT;
        var o = OptionOverrides.NONE.with(7, true).with(1, false);
        assertTrue(o.applyTo(base).removeInputFluids());
        assertFalse(o.applyTo(base).ignoreOutputComponents());
        assertEquals(base.skipProbabilisticMainOutput(), o.applyTo(base).skipProbabilisticMainOutput());
        assertEquals(base.recipeFilters(), o.applyTo(base).recipeFilters());
        assertNull(o.with(7, null).get(7));
    }

    @Test
    void blankQueryRejected() {
        assertThrows(IllegalArgumentException.class, () -> new RecipeRule("  ", AggregateSearchMode.OUTPUTS, RuleAction.EXCLUDE, OptionOverrides.NONE));
        assertThrows(IllegalArgumentException.class, () -> new RecipeRule("x".repeat(65), AggregateSearchMode.OUTPUTS, RuleAction.EXCLUDE, OptionOverrides.NONE));
    }

    @Test
    void blankQueryRejectedByCodec() {
        var json = com.google.gson.JsonParser.parseString("{\"query\":\" \",\"scope\":\"outputs\",\"action\":\"exclude\"}");
        assertTrue(RecipeRule.CODEC.parse(JsonOps.INSTANCE, json).result().isEmpty());
    }

    @Test
    void excludeNormalizesOverrides() {
        var rule = new RecipeRule("a", AggregateSearchMode.ALL, RuleAction.EXCLUDE, OptionOverrides.NONE.with(0, true));
        assertTrue(rule.overrides().isEmpty());
    }

    @Test
    void overridesIgnoreNonOverridableBits() {
        assertEquals(OptionOverrides.NONE, new OptionOverrides(1 << 14, 1 << 14));
        assertEquals(0x3FFF, new OptionOverrides(-1, -1).setMask());
    }

    @Test
    void migrateNonInvertedKeepsDisabledAsForcedOff() {
        var old = new AggregatePatternSelection(false, List.of("b"));
        var r = AggregatePatternRules.migrate(old, List.of("a", "b", "c"));
        assertEquals(ManualState.FOLLOW, r.manualState("a"));
        assertEquals(ManualState.FORCED_OFF, r.manualState("b"));
        assertEquals(old.reconciled(List.of("a", "b", "c")), r.legacySelection(List.of("a", "b", "c")));
    }

    @Test
    void migrateInvertedForcesEverythingElseOff() {
        var old = new AggregatePatternSelection(true, List.of("a"));
        var r = AggregatePatternRules.migrate(old, List.of("a", "b", "c"));
        assertEquals(ManualState.FORCED_ON, r.manualState("a"));
        assertEquals(ManualState.FORCED_OFF, r.manualState("b"));
        assertEquals(ManualState.FORCED_OFF, r.manualState("c"));
        assertEquals(old.reconciled(List.of("a", "b", "c")), r.legacySelection(List.of("a", "b", "c")));
    }

    @Test
    void migrateTieKeepsLegacySelection() {
        var current = List.of("a", "b");
        var old = new AggregatePatternSelection(true, List.of("a"));
        assertEquals(old.reconciled(current), AggregatePatternRules.migrate(old, current).legacySelection(current));
    }

    @Test
    void legacySelectionIgnoresInvalidCatalogIds() {
        var current = java.util.Arrays.asList("a", "b", "c", "x".repeat(161), " ", null);
        var old = new AggregatePatternSelection(true, List.of("a"));
        var r = AggregatePatternRules.migrate(old, current);
        assertEquals(old.reconciled(current), r.legacySelection(current));
    }

    @Test
    void legacySelectionMatchesForNoneEnabledAndNonInvertedTie() {
        var current = List.of("a", "b");
        var none = new AggregatePatternSelection(true, List.of());
        assertEquals(none.reconciled(current), AggregatePatternRules.migrate(none, current).legacySelection(current));
        var tie = new AggregatePatternSelection(false, List.of("a"));
        assertEquals(tie.reconciled(current), AggregatePatternRules.migrate(tie, current).legacySelection(current));
    }

    @Test
    void migrateNullOrAllEnabledIsEmpty() {
        assertSame(AggregatePatternRules.EMPTY, AggregatePatternRules.migrate(null, List.of("a")));
        assertSame(AggregatePatternRules.EMPTY, AggregatePatternRules.migrate(AggregatePatternSelection.ALL_ENABLED, List.of("a")));
        var r = AggregatePatternRules.migrate(new AggregatePatternSelection(false, List.of("gone")), List.of("a"));
        assertTrue(r.manual().isEmpty());
    }

    @Test
    void reconcileDropsMissingAndNewFollowRules() {
        var r = AggregatePatternRules.migrate(new AggregatePatternSelection(true, List.of("a")), List.of("a", "b"))
                .withRecipeOptions("b", OptionOverrides.NONE.with(0, true))
                .reconciled(List.of("a", "c"));
        assertFalse(r.manual().containsKey("b"));
        assertFalse(r.recipeOptions().containsKey("b"));
        assertEquals(ManualState.FOLLOW, r.manualState("c"));
    }

    @Test
    void ruleLimitAndMoves() {
        var r = AggregatePatternRules.EMPTY;
        for (int i = 0; i < 33; i++) {
            r = r.withRuleAdded(new RecipeRule("q" + i, AggregateSearchMode.OUTPUTS, RuleAction.EXCLUDE, OptionOverrides.NONE));
        }
        assertEquals(32, r.rules().size());
        assertEquals("q1", r.withRuleMoved(1, -1).rules().get(0).query());
        assertSame(r, r.withRuleMoved(0, -1));
    }

    @Test
    void manualAndOptionEditing() {
        var r = AggregatePatternRules.EMPTY
                .withManual("a", ManualState.FORCED_ON)
                .withManual("b", ManualState.FORCED_OFF)
                .withRecipeOptions("a", OptionOverrides.NONE.with(2, false));
        assertTrue(r.hasRulesOrOptions());
        assertEquals(ManualState.FORCED_OFF, r.manualState("b"));
        assertFalse(r.withManual("b", ManualState.FOLLOW).manual().containsKey("b"));
        assertFalse(r.withRecipeOptions("a", OptionOverrides.NONE).hasRulesOrOptions());
        assertTrue(r.withoutAllManual().manual().isEmpty());
        assertEquals(1, r.withoutManual(List.of("a")).manual().size());
        assertThrows(IllegalArgumentException.class, () -> AggregatePatternRules.EMPTY.withManual("x".repeat(161), ManualState.FORCED_ON));
    }

    @Test
    void codecRoundTrip() {
        var r = AggregatePatternRules.EMPTY
                .withRuleAdded(new RecipeRule("@minecraft", AggregateSearchMode.OUTPUTS, RuleAction.EXCLUDE, OptionOverrides.NONE))
                .withRuleAdded(new RecipeRule("$tag", AggregateSearchMode.INPUTS, RuleAction.SET_OPTIONS, OptionOverrides.NONE.with(7, true).with(1, false)))
                .withManual("a", ManualState.FORCED_ON)
                .withManual("b", ManualState.FORCED_OFF)
                .withRecipeOptions("c", OptionOverrides.NONE.with(3, true));
        var json = AggregatePatternRules.CODEC.encodeStart(JsonOps.INSTANCE, r).getOrThrow(false, error -> { throw new AssertionError(error); });
        var decoded = AggregatePatternRules.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow(false, error -> { throw new AssertionError(error); });
        assertEquals(r, decoded);
        assertEquals(List.of("a", "b"), List.copyOf(decoded.manual().keySet()));
    }

    @Test
    void streamCodecRoundTrip() {
        var r = AggregatePatternRules.EMPTY
                .withRuleAdded(new RecipeRule("x", AggregateSearchMode.ALL, RuleAction.SET_OPTIONS, OptionOverrides.NONE.with(5, true)))
                .withManual("a", ManualState.FORCED_OFF)
                .withRecipeOptions("c", OptionOverrides.NONE.with(3, true));
        var buffer = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        AggregatePatternRules.STREAM_CODEC.encode(buffer, r);
        assertEquals(r, AggregatePatternRules.STREAM_CODEC.decode(buffer));
    }
}
