package io.github.langqi99.aeallpattern.client;

import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

/** Option row that cycles Default (null), On, Off; used by the rule and per-recipe option editor. */
public final class TriStateOptionButton extends AbstractButton {
    private final Component label;
    private final Consumer<Boolean> onChange;
    @Nullable
    private Boolean value;

    public TriStateOptionButton(
            int x, int y, int width, Component label, Component details,
            @Nullable Boolean initial, Consumer<Boolean> onChange) {
        super(x, y, width, 17, label);
        this.label = label;
        this.value = initial;
        this.onChange = onChange;
        // The narrow editor columns truncate the label, so the tooltip repeats it in full.
        setTooltip(Tooltip.create(label.copy().append("\n").append(details)));
    }

    @Nullable
    public Boolean value() {
        return value;
    }

    public void setValue(@Nullable Boolean value) {
        this.value = value;
    }

    /** Default -> On -> Off -> Default. */
    @Nullable
    static Boolean next(@Nullable Boolean current) {
        if (current == null) {
            return Boolean.TRUE;
        }
        return current ? Boolean.FALSE : null;
    }

    @Override
    public void onPress() {
        value = next(value);
        onChange.accept(value);
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int background = isHoveredOrFocused() ? 0xFFE7E7EE
                : value == null ? 0xFFB8B8C3 : value ? 0xFFC7DFE2 : 0xFFE2CDCD;
        int outline = value == null ? 0xFF777789 : value ? 0xFF2F929D : 0xFF9D2F2F;
        graphics.fill(getX(), getY(), getX() + width, getY() + height - 1, background);
        graphics.renderOutline(getX(), getY(), width, height - 1, outline);
        var font = Minecraft.getInstance().font;
        Component state = Component.translatable(value == null
                ? "gui.aeallpattern.aggregate_rules.editor.default"
                : value ? "gui.aeallpattern.aggregate_rules.editor.on"
                        : "gui.aeallpattern.aggregate_rules.editor.off");
        int color = value == null ? 0xFF666674 : 0xFF303044;
        int labelWidth = Math.max(0, width - 12 - font.width(state));
        String full = label.getString();
        String visible = font.width(full) <= labelWidth
                ? full
                : font.plainSubstrByWidth(full, Math.max(0, labelWidth - font.width("…"))) + "…";
        graphics.drawString(font, visible, getX() + 4, getY() + 4, color, false);
        graphics.drawString(font, state, getX() + width - 4 - font.width(state), getY() + 4, color, false);
    }

    @Override
    protected void updateWidgetNarration(@NotNull NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
