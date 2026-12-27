package com.ohhapple.monster_conquest.client.gui.arena;

import com.ohhapple.monster_conquest.arena.external.ArenaEula;
import com.ohhapple.monster_conquest.network.serverbound.arena.ArenaEulaResponsePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.UUID;

/**
 * Blocking first-run confirmation for the integrated arena server.
 *
 * The answer is always sent explicitly: accepting records consent and starts
 * the server, while declining, Escape, and closing the screen all refuse the
 * launch. Merely receiving or dismissing this screen never writes eula=true.
 */
public final class ArenaEulaScreen extends Screen {

    private static final int PANEL_MAX_WIDTH = 460;
    private static final int BUTTON_HEIGHT = 20;
    private static final int BUTTON_GAP = 6;
    private static final int TEXT_COLOR = 0xFFE6ECF2;
    private static final int MUTED_COLOR = 0xFFB4C0CB;

    private final UUID requestId;
    private final int roomId;
    private boolean answered;
    private int panelLeft;
    private int panelTop;
    private int panelWidth;
    private int panelHeight;
    private int textWidth;
    private List<FormattedCharSequence> explanationLines = List.of();
    private List<FormattedCharSequence> confirmationLines = List.of();

    public ArenaEulaScreen(UUID requestId, int roomId) {
        super(Component.translatable("gui.monster_conquest.arena.eula.title"));
        this.requestId = requestId;
        this.roomId = roomId;
    }

    @Override
    protected void init() {
        panelWidth = Math.max(220, Math.min(PANEL_MAX_WIDTH, width - 24));
        panelLeft = (width - panelWidth) / 2;
        textWidth = panelWidth - 32;
        explanationLines = font.split(Component.translatable(
                "gui.monster_conquest.arena.eula.explanation",
                roomId), textWidth);
        confirmationLines = font.split(Component.translatable(
                "gui.monster_conquest.arena.eula.confirmation"), textWidth);

        int buttonsHeight = BUTTON_HEIGHT * 2 + BUTTON_GAP;
        panelHeight = 48
                + (explanationLines.size()
                + confirmationLines.size()) * 10
                + 14 + buttonsHeight + 16;
        panelTop = Math.max(8, (height - panelHeight) / 2);

        int buttonWidth = Math.min(300, panelWidth - 32);
        int buttonX = (width - buttonWidth) / 2;
        int buttonY = panelTop + panelHeight - 16 - buttonsHeight;

        addRenderableWidget(Button.builder(
                        Component.translatable(
                                "gui.monster_conquest.arena.eula.open"),
                        ignored -> ConfirmLinkScreen.confirmLinkNow(
                                this, ArenaEula.EULA_URL))
                .bounds(buttonX, buttonY, buttonWidth, BUTTON_HEIGHT)
                .build());
        buttonY += BUTTON_HEIGHT + BUTTON_GAP;
        int decisionWidth = (buttonWidth - BUTTON_GAP) / 2;
        addRenderableWidget(Button.builder(
                        Component.translatable(
                                "gui.monster_conquest.arena.eula.accept"),
                        ignored -> answer(true))
                .bounds(buttonX, buttonY, decisionWidth, BUTTON_HEIGHT)
                .build());
        addRenderableWidget(Button.builder(
                        Component.translatable(
                                "gui.monster_conquest.arena.eula.decline"),
                        ignored -> answer(false))
                .bounds(buttonX + buttonWidth - decisionWidth, buttonY,
                        decisionWidth, BUTTON_HEIGHT)
                .build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY,
                       float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(panelLeft, panelTop,
                panelLeft + panelWidth, panelTop + panelHeight, 0xF0141A20);
        graphics.fill(panelLeft, panelTop,
                panelLeft + panelWidth, panelTop + 1, 0xFF66788A);
        graphics.fill(panelLeft, panelTop + panelHeight - 1,
                panelLeft + panelWidth, panelTop + panelHeight, 0xFF66788A);

        int centerX = width / 2;
        int y = panelTop + 14;
        graphics.drawCenteredString(font, title, centerX, y, 0xFFFFFFFF);
        y += 22;
        for (FormattedCharSequence line : explanationLines) {
            graphics.drawString(font, line,
                    centerX - font.width(line) / 2, y, TEXT_COLOR);
            y += 10;
        }
        y += 12;
        for (FormattedCharSequence line : confirmationLines) {
            graphics.drawString(font, line,
                    centerX - font.width(line) / 2, y, MUTED_COLOR);
            y += 10;
        }
        for (var renderable : renderables) {
            renderable.render(graphics, mouseX, mouseY, partialTick);
        }
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return true;
    }

    @Override
    public void onClose() {
        answer(false);
    }

    private void answer(boolean accepted) {
        if (answered) return;
        answered = true;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.getConnection() != null) {
            PacketDistributor.sendToServer(
                    new ArenaEulaResponsePayload(requestId, accepted));
        }
        minecraft.setScreen(new ArenaLobbyScreen());
    }
}
