package io.github.langqi99.aeallpattern.aggregate.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import io.github.langqi99.aeallpattern.aggregate.AggregatePatternSelection;
import io.github.langqi99.aeallpattern.aggregate.AggregateSearchMode;
import java.util.List;
import org.junit.jupiter.api.Test;

class CompiledRulesTest {
    private static AggregatePatternRules fixedRules() {
        return AggregatePatternRules.migrate(new AggregatePatternSelection(true, List.of("a")), List.of("a", "b", "c"))
                .withRuleAdded(new RecipeRule("@minecraft", AggregateSearchMode.OUTPUTS, RuleAction.EXCLUDE,
                        OptionOverrides.NONE))
                .withRuleAdded(new RecipeRule("$ingots", AggregateSearchMode.INPUTS, RuleAction.SET_OPTIONS,
                        OptionOverrides.NONE.with(7, true).with(1, false)))
                .withManual("d", ManualState.FORCED_OFF)
                .withRecipeOptions("c", OptionOverrides.NONE.with(3, true));
    }

    /** The hash ends up in virtual pattern ids; it must never change between releases. */
    @Test
    void stableHashIsPinned() {
        assertEquals(-2031251948, CompiledRules.of(fixedRules()).stableHash());
    }

    @Test
    void stableHashSeesManualValueAndBaseline() {
        var on = AggregatePatternRules.EMPTY.withManual("a", ManualState.FORCED_ON);
        var off = AggregatePatternRules.EMPTY.withManual("a", ManualState.FORCED_OFF);
        assertNotEquals(CompiledRules.of(on).stableHash(), CompiledRules.of(off).stableHash());
        var migrated = fixedRules();
        assertNotEquals(CompiledRules.of(migrated).stableHash(),
                CompiledRules.of(migrated.withManual("b", ManualState.FOLLOW)).stableHash());
    }

    @Test
    void compiledInstancesAreFreshButShareTheParsedRules() {
        var rules = fixedRules();
        var first = CompiledRules.of(rules);
        var second = CompiledRules.of(rules);
        assertNotSame(first, second);
        assertSame(first.rules(), second.rules());
        assertEquals(first.stableHash(), second.stableHash());
    }
}
