package io.github.langqi99.aeallpattern.aggregate.rules;

import appeng.api.stacks.AEKey;
import io.github.langqi99.aeallpattern.aggregate.AggregatePatternOptions;
import io.github.langqi99.aeallpattern.aggregate.AggregatePatternSearch;
import io.github.langqi99.aeallpattern.aggregate.AggregateRecipe;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Rules of one aggregate pattern prepared for one expansion pass: every query is parsed once and
 * display names are looked up through one cache per instance. Not thread-safe.
 */
public final class CompiledRules {
    public static final CompiledRules EMPTY = new CompiledRules(AggregatePatternRules.EMPTY);

    private final AggregatePatternRules rules;
    private final AggregatePatternSearch.SearchQuery[] queries;
    private final int stableHash;
    private Function<AEKey, String> names;

    private CompiledRules(AggregatePatternRules rules) {
        this.rules = rules;
        List<RecipeRule> list = rules.rules();
        this.queries = new AggregatePatternSearch.SearchQuery[list.size()];
        for (int index = 0; index < queries.length; index++) {
            queries[index] = AggregatePatternSearch.SearchQuery.parse(list.get(index).query());
        }
        this.stableHash = computeStableHash(rules);
    }

    public static CompiledRules of(AggregatePatternRules rules) {
        return rules == null || rules.isEmpty() ? EMPTY : new CompiledRules(rules);
    }

    public AggregatePatternRules rules() {
        return rules;
    }

    public boolean isEmpty() {
        return rules.isEmpty();
    }

    /** Publication and effective options of {@code recipe}; rule queries run only when needed. */
    public RuleEvaluator.Resolution resolve(AggregateRecipe recipe, AggregatePatternOptions base) {
        if (rules.isEmpty()) {
            return new RuleEvaluator.Resolution(true, base, RuleEvaluator.Decider.NONE, -1);
        }
        return RuleEvaluator.resolve(recipe.patternId(), rules, base, index -> matches(index, recipe));
    }

    public boolean matches(int ruleIndex, AggregateRecipe recipe) {
        if (names == null) {
            names = AggregatePatternSearch.cachingNameLookup();
        }
        return AggregatePatternSearch.matchesRecipe(
                recipe, queries[ruleIndex], rules.rules().get(ruleIndex).scope(), names);
    }

    /**
     * Hash of the rules that is identical across JVM runs (it ends up in virtual pattern ids):
     * enums are hashed by name, rule order counts, map order does not.
     */
    public int stableHash() {
        return stableHash;
    }

    private static int computeStableHash(AggregatePatternRules rules) {
        int hash = 1;
        for (RecipeRule rule : rules.rules()) {
            int ruleHash = rule.query().hashCode();
            ruleHash = 31 * ruleHash + rule.scope().name().hashCode();
            ruleHash = 31 * ruleHash + rule.action().name().hashCode();
            ruleHash = 31 * ruleHash + overridesHash(rule.overrides());
            hash = 31 * hash + ruleHash;
        }
        int manualHash = 0;
        for (Map.Entry<String, Boolean> entry : rules.manual().entrySet()) {
            manualHash += entry.getKey().hashCode() ^ Boolean.hashCode(entry.getValue());
        }
        int optionsHash = 0;
        for (Map.Entry<String, OptionOverrides> entry : rules.recipeOptions().entrySet()) {
            optionsHash += entry.getKey().hashCode() ^ overridesHash(entry.getValue());
        }
        return 31 * (31 * hash + manualHash) + optionsHash;
    }

    private static int overridesHash(OptionOverrides overrides) {
        return 31 * overrides.setMask() + overrides.valueMask();
    }
}
