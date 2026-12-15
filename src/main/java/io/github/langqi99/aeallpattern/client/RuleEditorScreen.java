package io.github.langqi99.aeallpattern.client;

import io.github.langqi99.aeallpattern.aggregate.AggregateSearchMode;
import io.github.langqi99.aeallpattern.aggregate.rules.OptionOverrides;
import io.github.langqi99.aeallpattern.aggregate.rules.RecipeRule;
import io.github.langqi99.aeallpattern.aggregate.rules.RuleAction;
import io.github.langqi99.aeallpattern.network.AggregateRecipeOptionsPayload;
import io.github.langqi99.aeallpattern.network.AggregateRuleEditPayload;
import io.github.langqi99.aeallpattern.network.AggregateRulePreviewPayload;
import io.github.langqi99.aeallpattern.network.BindingNetwork;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

/**
 * Sub-screen of the aggregate pattern screen: edits one rule (query, scope, action, option
 * overrides) or the own option overrides of one recipe. Closing returns to the same parent screen.
 */
public final class RuleEditorScreen extends Screen {
    /** Option labels by bit index 0-13 of {@code AggregatePatternOptions.flags()}. */
    private static final String[] OPTION_KEYS = {
            "split_same_items",
            "ignore_output_nbt",
            "skip_probabilistic_main",
            "ignore_probabilistic_byproducts",
            "remove_processing_catalysts",
            "allow_item_substitutions",
            "allow_fluid_substitutions",
            "remove_input_fluids",
            "remove_output_fluids",
            "remove_input_chemicals",
            "remove_output_chemicals",
            "swap_first_and_last_inputs",
            "skip_durability_consuming_recipes",
            "ignore_input_nbt"
    };
    private static final long PREVIEW_DEBOUNCE_MS = 300;
    private static final int PANEL_WIDTH = 320;
    /** Three option columns at an 18 px pitch keep both modes within 240 GUI px (auto scale, 1080p). */
    private static final int OPTION_COLUMNS = 3;
    private static final int ROW = 18;
    private static final String KEY = "gui.aeallpattern.aggregate_rules.editor.";

    private final AggregatePatternSelectionScreen parent;
    private final boolean recipeMode;
    private final int ruleIndex;
    @Nullable
    private final String patternId;
    private String query;
    private AggregateSearchMode scope;
    private RuleAction action;
    private OptionOverrides overrides;

    private EditBox queryBox;
    private Button saveButton;
    private int left;
    private int top;
    private int panelHeight;
    private int countY;

    private boolean previewDirty;
    private long lastChangeAt;
    @Nullable
    private UUID previewRequestId;

    private RuleEditorScreen(
            AggregatePatternSelectionScreen parent, Component title, boolean recipeMode, int ruleIndex,
            @Nullable String patternId, String query, AggregateSearchMode scope, RuleAction action,
            OptionOverrides overrides) {
        super(title);
        this.parent = parent;
        this.recipeMode = recipeMode;
        this.ruleIndex = ruleIndex;
        this.patternId = patternId;
        this.query = query;
        this.scope = scope;
        this.action = action;
        this.overrides = overrides;
        this.previewDirty = !recipeMode && !query.isBlank();
    }

    /** Opens the rule editor; {@code index} is -1 for a new rule. */
    public static void openForRule(
            AggregatePatternSelectionScreen parent, int index, String query, AggregateSearchMode scope,
            RuleAction action, OptionOverrides overrides) {
        Component title = Component.translatable(index < 0 ? KEY + "title_new" : KEY + "title_edit");
        Minecraft.getInstance().setScreen(new RuleEditorScreen(
                parent, title, false, index, null, query, scope, action, overrides));
    }

    /** Opens the editor for the own option overrides of one recipe. */
    public static void openForRecipe(
            AggregatePatternSelectionScreen parent, String patternId, Component title, OptionOverrides current) {
        Minecraft.getInstance().setScreen(new RuleEditorScreen(
                parent, title, true, -1, patternId, "", AggregateSearchMode.OUTPUTS, RuleAction.SET_OPTIONS,
                current));
    }

    private boolean showOptions() {
        return recipeMode || action == RuleAction.SET_OPTIONS;
    }

    @Override
    protected void init() {
        left = (width - PANEL_WIDTH) / 2;
        int queryY = 24;
        int scopeY = queryY + 24;
        int actionY = scopeY + 24;
        countY = actionY + 24;
        int optionsY = recipeMode ? 28 : countY + 14;
        int optionRows = (OPTION_KEYS.length + OPTION_COLUMNS - 1) / OPTION_COLUMNS;
        int buttonsY = optionsY + (showOptions() ? optionRows * ROW : 0) + 6;
        panelHeight = buttonsY + 28;
        top = Math.max(4, (height - panelHeight) / 2);
        if (!recipeMode) {
            queryBox = addRenderableWidget(new EditBox(
                    font, left + 10, top + queryY, PANEL_WIDTH - 20, 18, Component.translatable(KEY + "query_hint")));
            queryBox.setMaxLength(RecipeRule.MAX_QUERY_LENGTH);
            queryBox.setHint(Component.translatable(KEY + "query_hint"));
            queryBox.setValue(query);
            queryBox.setResponder(text -> {
                query = text;
                markPreviewDirty();
            });
            int scopeWidth = (PANEL_WIDTH - 20 - 4) / 3;
            addScopeButton(AggregateSearchMode.OUTPUTS, 0, top + scopeY, scopeWidth, "output");
            addScopeButton(AggregateSearchMode.INPUTS, 1, top + scopeY, scopeWidth, "input");
            addScopeButton(AggregateSearchMode.ALL, 2, top + scopeY, scopeWidth, "all");
            addRenderableWidget(Button.builder(actionLabel(), button -> {
                        action = action == RuleAction.EXCLUDE ? RuleAction.SET_OPTIONS : RuleAction.EXCLUDE;
                        rebuildWidgets();
                    })
                    .bounds(left + 10, top + actionY, PANEL_WIDTH - 20, 18).build());
        }
        if (showOptions()) {
            addOptionButtons(top + optionsY);
        }
        int buttonWidth = recipeMode ? (PANEL_WIDTH - 20 - 8) / 3 : (PANEL_WIDTH - 20 - 4) / 2;
        int bx = left + 10;
        if (recipeMode) {
            addRenderableWidget(Button.builder(Component.translatable(KEY + "reset_recipe"), button -> {
                        overrides = OptionOverrides.NONE;
                        rebuildWidgets();
                    })
                    .bounds(bx, top + buttonsY, buttonWidth, 20).build());
            bx += buttonWidth + 4;
        }
        saveButton = addRenderableWidget(Button.builder(Component.translatable(KEY + "save"), button -> save())
                .bounds(bx, top + buttonsY, buttonWidth, 20).build());
        bx += buttonWidth + 4;
        addRenderableWidget(Button.builder(Component.translatable(KEY + "cancel"), button -> onClose())
                .bounds(bx, top + buttonsY, buttonWidth, 20).build());
        updateSaveButton();
        if (queryBox != null) {
            setInitialFocus(queryBox);
        }
    }

    private Component actionLabel() {
        return Component.translatable(KEY + "action").append(": ").append(Component.translatable(
                action == RuleAction.EXCLUDE ? KEY + "action_exclude" : KEY + "action_set_options"));
    }

    private void addScopeButton(AggregateSearchMode mode, int slot, int y, int width, String suffix) {
        addRenderableWidget(new AggregateSearchModeButton(
                left + 10 + slot * (width + 2), y, width,
                Component.translatable("gui.aeallpattern.aggregate_selection.search_scope_" + suffix),
                Component.translatable("gui.aeallpattern.aggregate_selection.search_by_" + suffix + ".tooltip"),
                () -> scope == mode,
                () -> {
                    if (scope != mode) {
                        scope = mode;
                        markPreviewDirty();
                    }
                }));
    }

    private void addOptionButtons(int startY) {
        int columnWidth = (PANEL_WIDTH - 20 - 2 * (OPTION_COLUMNS - 1)) / OPTION_COLUMNS;
        for (int bit = 0; bit < OPTION_KEYS.length; bit++) {
            int bitIndex = bit;
            String base = "gui.aeallpattern.aggregate_config." + OPTION_KEYS[bit];
            addRenderableWidget(new TriStateOptionButton(
                    left + 10 + (bit % OPTION_COLUMNS) * (columnWidth + 2), startY + (bit / OPTION_COLUMNS) * ROW,
                    columnWidth,
                    Component.translatable(base), Component.translatable(base + ".tooltip"),
                    overrides.get(bit), value -> overrides = overrides.with(bitIndex, value)));
        }
    }

    private void markPreviewDirty() {
        previewRequestId = null;
        previewDirty = true;
        lastChangeAt = System.currentTimeMillis();
        updateSaveButton();
    }

    @Override
    public void tick() {
        super.tick();
        if (!recipeMode && previewDirty && System.currentTimeMillis() - lastChangeAt >= PREVIEW_DEBOUNCE_MS) {
            previewDirty = false;
            if (!query.isBlank()) {
                previewRequestId = UUID.randomUUID();
                BindingNetwork.sendToServer(new AggregateRulePreviewPayload(previewRequestId, query, scope));
            }
        }
        updateSaveButton();
    }

    /** Preview answer for the latest request, or null while pending or when there is no query. */
    @Nullable
    private Integer previewCount() {
        if (previewRequestId == null) {
            return null;
        }
        return parent.getMenu().previewCount(previewRequestId);
    }

    private void updateSaveButton() {
        if (saveButton == null) {
            return;
        }
        if (recipeMode) {
            saveButton.active = true;
            return;
        }
        Integer count = previewCount();
        saveButton.active = !query.isBlank() && !previewDirty && count != null && count >= 0;
    }

    private void save() {
        if (recipeMode) {
            BindingNetwork.sendToServer(new AggregateRecipeOptionsPayload(patternId, overrides));
        } else {
            RecipeRule rule = new RecipeRule(query, scope, action, overrides);
            BindingNetwork.sendToServer(new AggregateRuleEditPayload(
                    ruleIndex < 0 ? AggregateRuleEditPayload.Op.ADD : AggregateRuleEditPayload.Op.REPLACE,
                    ruleIndex, rule));
        }
        onClose();
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        graphics.fill(left, top, left + PANEL_WIDTH, top + panelHeight, 0xFFC6C6D0);
        graphics.renderOutline(left, top, PANEL_WIDTH, panelHeight, 0xFF777789);
        graphics.drawString(font, title, left + 10, top + 9, 0xFF303044, false);
        if (!recipeMode) {
            graphics.drawString(font, countLine(), left + 10, top + countY + 4, 0xFF303044, false);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private Component countLine() {
        if (query.isBlank()) {
            return Component.empty();
        }
        Integer count = previewCount();
        if (previewDirty || count == null) {
            return Component.translatable(KEY + "live_count", "…");
        }
        if (count < 0) {
            return Component.translatable(KEY + "invalid_query");
        }
        return Component.translatable(KEY + "live_count", count);
    }
}
