package io.github.langqi99.aeallpattern.aggregate.rules;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.langqi99.aeallpattern.aggregate.AggregatePatternSelection;
import io.github.langqi99.aeallpattern.network.FriendlyStreamCodec;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.network.FriendlyByteBuf;

/**
 * Rules, manual tile states and per-recipe options of one aggregate pattern.
 *
 * <p>{@code manual} maps recipe id to {@code true} (forced on) or {@code false} (forced off);
 * absent ids follow the rules. All collections are immutable, insertion-ordered copies.</p>
 */
public record AggregatePatternRules(
        List<RecipeRule> rules,
        Map<String, Boolean> manual,
        Map<String, OptionOverrides> recipeOptions) {
    public static final int MAX_RULES = 32;
    public static final int MAX_ID_LENGTH = AggregatePatternSelection.MAX_ID_LENGTH;
    /** Upper bound for decoded manual states and per-recipe options, each. */
    public static final int MAX_STREAM_ENTRIES = 16384;

    public static final AggregatePatternRules EMPTY =
            new AggregatePatternRules(List.of(), Map.of(), Map.of());

    private record ManualEntry(String id, boolean on) {
    }

    private record OptionsEntry(String id, OptionOverrides overrides) {
    }

    private static final Codec<ManualEntry> MANUAL_ENTRY_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("id").forGetter(ManualEntry::id),
            Codec.BOOL.fieldOf("on").forGetter(ManualEntry::on)
    ).apply(instance, ManualEntry::new));

    private static final Codec<OptionsEntry> OPTIONS_ENTRY_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("id").forGetter(OptionsEntry::id),
            OptionOverrides.CODEC.fieldOf("overrides").forGetter(OptionsEntry::overrides)
    ).apply(instance, OptionsEntry::new));

    private record Raw(List<RecipeRule> rules, List<ManualEntry> manual, List<OptionsEntry> options) {
    }

    /** Decoding rejects invalid data with an error result instead of throwing. */
    public static final Codec<AggregatePatternRules> CODEC = RecordCodecBuilder.<Raw>create(instance -> instance.group(
            RecipeRule.CODEC.listOf().optionalFieldOf("rules", List.of()).forGetter(Raw::rules),
            MANUAL_ENTRY_CODEC.listOf().optionalFieldOf("manual", List.of()).forGetter(Raw::manual),
            OPTIONS_ENTRY_CODEC.listOf().optionalFieldOf("recipe_options", List.of()).forGetter(Raw::options)
    ).apply(instance, Raw::new)).flatXmap(
            raw -> {
                try {
                    Map<String, Boolean> manual = new LinkedHashMap<>();
                    raw.manual.forEach(entry -> manual.put(entry.id, entry.on));
                    Map<String, OptionOverrides> options = new LinkedHashMap<>();
                    raw.options.forEach(entry -> options.put(entry.id, entry.overrides));
                    return DataResult.success(new AggregatePatternRules(raw.rules, manual, options));
                } catch (IllegalArgumentException error) {
                    return DataResult.error(error::getMessage);
                }
            },
            rules -> {
                List<ManualEntry> manual = new ArrayList<>();
                rules.manual.forEach((id, on) -> manual.add(new ManualEntry(id, on)));
                List<OptionsEntry> options = new ArrayList<>();
                rules.recipeOptions.forEach((id, overrides) -> options.add(new OptionsEntry(id, overrides)));
                return DataResult.success(new Raw(rules.rules, manual, options));
            });

    public static final FriendlyStreamCodec<AggregatePatternRules> STREAM_CODEC =
            FriendlyStreamCodec.of(AggregatePatternRules::encode, AggregatePatternRules::decode);

    public AggregatePatternRules {
        rules = rules == null ? List.of() : List.copyOf(rules);
        if (rules.size() > MAX_RULES) {
            throw new IllegalArgumentException("aggregate pattern rules exceed " + MAX_RULES);
        }
        manual = immutableCopy(manual);
        recipeOptions = immutableCopy(recipeOptions);
        recipeOptions.values().forEach(overrides -> {
            if (overrides == null) {
                throw new IllegalArgumentException("null recipe options");
            }
        });
    }

    private static <V> Map<String, V> immutableCopy(@Nullable Map<String, V> source) {
        if (source == null || source.isEmpty()) {
            return Map.of();
        }
        Map<String, V> copy = new LinkedHashMap<>(source.size());
        for (Map.Entry<String, V> entry : source.entrySet()) {
            requireValidId(entry.getKey());
            copy.put(entry.getKey(), entry.getValue());
        }
        return Collections.unmodifiableMap(copy);
    }

    private static void requireValidId(@Nullable String id) {
        if (id == null || id.isBlank() || id.length() > MAX_ID_LENGTH) {
            throw new IllegalArgumentException("invalid aggregate pattern rules id");
        }
    }

    public boolean isEmpty() {
        return rules.isEmpty() && manual.isEmpty() && recipeOptions.isEmpty();
    }

    /** True when evaluation needs more than manual states: any rule or per-recipe option exists. */
    public boolean hasRulesOrOptions() {
        return !rules.isEmpty() || !recipeOptions.isEmpty();
    }

    public ManualState manualState(String id) {
        Boolean on = manual.get(id);
        if (on == null) {
            return ManualState.FOLLOW;
        }
        return on ? ManualState.FORCED_ON : ManualState.FORCED_OFF;
    }

    public AggregatePatternRules withManual(String id, ManualState state) {
        requireValidId(id);
        if (manualState(id) == state) {
            return this;
        }
        Map<String, Boolean> updated = new LinkedHashMap<>(manual);
        if (state == ManualState.FOLLOW) {
            updated.remove(id);
        } else {
            updated.put(id, state == ManualState.FORCED_ON);
        }
        return new AggregatePatternRules(rules, updated, recipeOptions);
    }

    public AggregatePatternRules withoutManual(Collection<String> ids) {
        Map<String, Boolean> updated = new LinkedHashMap<>(manual);
        if (!updated.keySet().removeAll(ids)) {
            return this;
        }
        return new AggregatePatternRules(rules, updated, recipeOptions);
    }

    public AggregatePatternRules withoutAllManual() {
        return manual.isEmpty() ? this : new AggregatePatternRules(rules, Map.of(), recipeOptions);
    }

    /** Appends a rule; returns this unchanged when the list already holds {@link #MAX_RULES}. */
    public AggregatePatternRules withRuleAdded(RecipeRule rule) {
        if (rules.size() >= MAX_RULES) {
            return this;
        }
        List<RecipeRule> updated = new ArrayList<>(rules);
        updated.add(rule);
        return new AggregatePatternRules(updated, manual, recipeOptions);
    }

    public AggregatePatternRules withRuleReplaced(int index, RecipeRule rule) {
        if (index < 0 || index >= rules.size()) {
            return this;
        }
        List<RecipeRule> updated = new ArrayList<>(rules);
        updated.set(index, rule);
        return new AggregatePatternRules(updated, manual, recipeOptions);
    }

    public AggregatePatternRules withRuleRemoved(int index) {
        if (index < 0 || index >= rules.size()) {
            return this;
        }
        List<RecipeRule> updated = new ArrayList<>(rules);
        updated.remove(index);
        return new AggregatePatternRules(updated, manual, recipeOptions);
    }

    /** Moves a rule by {@code delta} positions; out-of-range moves leave the rules unchanged. */
    public AggregatePatternRules withRuleMoved(int index, int delta) {
        int target = index + delta;
        if (delta == 0 || index < 0 || index >= rules.size() || target < 0 || target >= rules.size()) {
            return this;
        }
        List<RecipeRule> updated = new ArrayList<>(rules);
        updated.add(target, updated.remove(index));
        return new AggregatePatternRules(updated, manual, recipeOptions);
    }

    /** Sets the per-recipe options; empty options remove the entry. */
    public AggregatePatternRules withRecipeOptions(String id, OptionOverrides overrides) {
        requireValidId(id);
        if (overrides.equals(recipeOptions.getOrDefault(id, OptionOverrides.NONE))) {
            return this;
        }
        Map<String, OptionOverrides> updated = new LinkedHashMap<>(recipeOptions);
        if (overrides.isEmpty()) {
            updated.remove(id);
        } else {
            updated.put(id, overrides);
        }
        return new AggregatePatternRules(rules, manual, updated);
    }

    /** Drops manual states and per-recipe options whose recipe ids are no longer present. */
    public AggregatePatternRules reconciled(Collection<String> currentIds) {
        Collection<String> current = currentIds instanceof java.util.Set<?> ? currentIds : new LinkedHashSet<>(currentIds);
        Map<String, Boolean> keptManual = new LinkedHashMap<>(manual);
        Map<String, OptionOverrides> keptOptions = new LinkedHashMap<>(recipeOptions);
        boolean changed = keptManual.keySet().retainAll(current);
        changed |= keptOptions.keySet().retainAll(current);
        return changed ? new AggregatePatternRules(rules, keptManual, keptOptions) : this;
    }

    /**
     * Converts a legacy selection to manual states using the current catalog: disabled recipes
     * become forced off, and recipes an inverted selection enabled become forced on. A missing or
     * all-enabled selection yields {@link #EMPTY}; ids outside {@code currentIds} are ignored.
     */
    public static AggregatePatternRules migrate(@Nullable AggregatePatternSelection old, Collection<String> currentIds) {
        if (old == null || old.isAllEnabled()) {
            return EMPTY;
        }
        Map<String, Boolean> manual = new LinkedHashMap<>();
        for (String id : new LinkedHashSet<>(currentIds)) {
            if (id == null || id.isBlank() || id.length() > MAX_ID_LENGTH) {
                continue;
            }
            if (!old.isEnabled(id)) {
                manual.put(id, false);
            } else if (old.inverted()) {
                manual.put(id, true);
            }
        }
        return new AggregatePatternRules(List.of(), manual, Map.of());
    }

    /**
     * The legacy selection the manual states alone represent over {@code currentIds}, reconciled.
     * Forced-off recipes are disabled; forced-on and following recipes are enabled. Used to keep
     * virtual ids of migrated patterns identical. Storage mode is inverted when any forced-on
     * state exists, which is what {@link #migrate} produces from an inverted selection, so that
     * equal-cost ties reconcile exactly as the original selection did.
     */
    public AggregatePatternSelection legacySelection(Collection<String> currentIds) {
        LinkedHashSet<String> current = new LinkedHashSet<>();
        for (String id : currentIds) {
            if (id != null && !id.isBlank() && id.length() <= MAX_ID_LENGTH) {
                current.add(id);
            }
        }
        boolean inverted = false;
        List<String> enabled = new ArrayList<>();
        List<String> disabled = new ArrayList<>();
        for (String id : current) {
            ManualState state = manualState(id);
            if (state == ManualState.FORCED_OFF) {
                disabled.add(id);
            } else {
                enabled.add(id);
                inverted |= state == ManualState.FORCED_ON;
            }
        }
        List<String> ids = inverted ? enabled : disabled;
        return new AggregatePatternSelection(inverted, ids).reconciled(current);
    }

    private static void encode(FriendlyByteBuf buffer, AggregatePatternRules rules) {
        buffer.writeVarInt(rules.rules.size());
        for (RecipeRule rule : rules.rules) {
            RecipeRule.STREAM_CODEC.encode(buffer, rule);
        }
        buffer.writeVarInt(rules.manual.size());
        rules.manual.forEach((id, on) -> {
            buffer.writeUtf(id, MAX_ID_LENGTH);
            buffer.writeBoolean(on);
        });
        buffer.writeVarInt(rules.recipeOptions.size());
        rules.recipeOptions.forEach((id, overrides) -> {
            buffer.writeUtf(id, MAX_ID_LENGTH);
            OptionOverrides.STREAM_CODEC.encode(buffer, overrides);
        });
    }

    private static AggregatePatternRules decode(FriendlyByteBuf buffer) {
        int ruleCount = buffer.readVarInt();
        if (ruleCount < 0 || ruleCount > MAX_RULES) {
            throw new IllegalArgumentException("invalid aggregate pattern rule count: " + ruleCount);
        }
        List<RecipeRule> rules = new ArrayList<>(ruleCount);
        for (int index = 0; index < ruleCount; index++) {
            rules.add(RecipeRule.STREAM_CODEC.decode(buffer));
        }
        int manualCount = buffer.readVarInt();
        if (manualCount < 0 || manualCount > MAX_STREAM_ENTRIES) {
            throw new IllegalArgumentException("invalid aggregate pattern manual count: " + manualCount);
        }
        Map<String, Boolean> manual = new LinkedHashMap<>();
        for (int index = 0; index < manualCount; index++) {
            manual.put(buffer.readUtf(MAX_ID_LENGTH), buffer.readBoolean());
        }
        int optionCount = buffer.readVarInt();
        if (optionCount < 0 || optionCount > MAX_STREAM_ENTRIES) {
            throw new IllegalArgumentException("invalid aggregate pattern option count: " + optionCount);
        }
        Map<String, OptionOverrides> options = new LinkedHashMap<>();
        for (int index = 0; index < optionCount; index++) {
            options.put(buffer.readUtf(MAX_ID_LENGTH), OptionOverrides.STREAM_CODEC.decode(buffer));
        }
        return new AggregatePatternRules(rules, manual, options);
    }
}
