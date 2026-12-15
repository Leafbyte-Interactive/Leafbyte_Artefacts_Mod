package worldforged.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import worldforged.network.SuperExplosionPayload;
import worldforged.network.ToggleShieldPayload;

public final class LeafbyteArtefactsClient implements ClientModInitializer {
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(
            Identifier.fromNamespaceAndPath("worldforged", "artefacts"));
    private static KeyMapping toggleShield;
    private static KeyMapping superExplosion;
    private static KeyMapping openControls;

    @Override
    public void onInitializeClient() {
        toggleShield = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.worldforged.toggle_shield",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_K,
                CATEGORY));
        superExplosion = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.worldforged.super_explosion",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_J,
                CATEGORY));
        openControls = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.worldforged.open_controls",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_H,
                CATEGORY));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggleShield.consumeClick()) {
                if (client.player != null && client.getConnection() != null) {
                    ClientPlayNetworking.send(new ToggleShieldPayload());
                }
            }
            while (superExplosion.consumeClick()) {
                if (client.player != null && client.getConnection() != null) {
                    ClientPlayNetworking.send(new SuperExplosionPayload());
                }
            }
            while (openControls.consumeClick()) {
                if (client.player != null) {
                    client.setScreen(new ArtefactControlsScreen());
                }
            }
        });
    }

    private static final class ArtefactControlsScreen extends Screen {
        private ArtefactControlsScreen() {
            super(Component.literal("The Worldforged | Artefact Controls"));
        }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            renderBackground(graphics, mouseX, mouseY, partialTick);

            int panelWidth = Math.min(430, this.width - 32);
            int panelHeight = 286;
            int left = (this.width - panelWidth) / 2;
            int top = (this.height - panelHeight) / 2;
            int centre = this.width / 2;

            graphics.fill(left, top, left + panelWidth, top + panelHeight, 0xE9161D2A);
            graphics.fill(left, top, left + panelWidth, top + 2, 0xFF8DCFFF);
            graphics.drawCenteredString(this.font, this.title, centre, top + 12, 0xFFFFFFFF);

            int x = left + 18;
            int y = top + 38;
            int gap = 15;

            drawHeading(graphics, "THE CROWN", x, y);
            y += gap;
            drawLine(graphics, "Wear in the helmet slot: flight and defensive buffs.", x, y); y += gap;
            drawLine(graphics, "Sneak + right-click: toggle the lightning shield.", x, y); y += gap;
            drawLine(graphics, "K: toggle the lightning shield while empowered.", x, y); y += gap + 5;

            drawHeading(graphics, "THE STAFF", x, y);
            y += gap;
            drawLine(graphics, "Right-click: launch a fireball.", x, y); y += gap;
            drawLine(graphics, "Sneak + right-click: pull nearby creatures inward.", x, y); y += gap;
            drawLine(graphics, "Hit a creature: launch a timed TNT charge.", x, y); y += gap;
            drawLine(graphics, "Sneak + hit: drain its life while you keep sneaking nearby.", x, y); y += gap + 5;

            drawHeading(graphics, "AETHERIUM", x, y);
            y += gap;
            drawLine(graphics, "Right-click: launch a powerful fireball.", x, y); y += gap;
            drawLine(graphics, "Sneak + right-click: unleash a stronger gravity burst.", x, y); y += gap;
            drawLine(graphics, "Hit / sneak + hit: TNT / soul drain, as with the Staff.", x, y); y += gap;
            drawLine(graphics, "J: charge Cataclysm for 4 seconds, then release it.", x, y); y += gap;
            drawLine(graphics, "K: toggle the lightning shield. Holding it grants protection.", x, y);

            graphics.drawCenteredString(this.font,
                    Component.literal("H or ESC to close  |  Rebind keys in Options > Controls"),
                    centre, top + panelHeight - 18, 0xFFB8C7D9);

            super.render(graphics, mouseX, mouseY, partialTick);
        }

        private void drawHeading(GuiGraphics graphics, String text, int x, int y) {
            graphics.drawString(this.font, Component.literal(text), x, y, 0xFF8DCFFF, false);
        }

        private void drawLine(GuiGraphics graphics, String text, int x, int y) {
            graphics.drawString(this.font, Component.literal(text), x, y, 0xFFE8EDF5, false);
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }
}
