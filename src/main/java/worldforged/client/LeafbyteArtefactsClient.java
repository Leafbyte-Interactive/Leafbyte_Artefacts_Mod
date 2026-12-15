package worldforged.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;\nimport net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;\nimport net.minecraft.client.input.MouseButtonEvent;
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
                    client.gui.setScreen(new ArtefactControlsScreen());
                }
            }
        });
    }

    private static final class ArtefactControlsScreen extends Screen {
        private ArtefactControlsScreen() {
            super(Component.literal("The Worldforged | Artefact Controls"));
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            super.extractRenderState(graphics, mouseX, mouseY, partialTick);

            Minecraft client = Minecraft.getInstance();
            int panelWidth = Math.min(500, this.width - 28);
            int panelHeight = Math.min(414, this.height - 24);
            int left = (this.width - panelWidth) / 2;
            int top = (this.height - panelHeight) / 2;
            int centre = this.width / 2;

            graphics.fill(0, 0, this.width, this.height, 0xB9000000);
            graphics.fill(left, top, left + panelWidth, top + panelHeight, 0xF0161D2A);
            graphics.fill(left, top, left + panelWidth, top + 3, 0xFF8DCFFF);
            graphics.centeredText(this.font, this.title, centre, top + 12, 0xFFFFFFFF);

            String attack = client.options.keyAttack.getTranslatedKeyMessage().getString();
            String use = client.options.keyUse.getTranslatedKeyMessage().getString();
            String sneak = client.options.keyShift.getTranslatedKeyMessage().getString();

            int x = left + 18;
            int y = top + 36;
            int gap = 13;

            heading(graphics, "SHARED ACTION BINDS", x, y); y += gap;
            line(graphics, "Hit: " + attack + "   |   Shift + hit: " + sneak + " + " + attack, x, y); y += gap;
            line(graphics, "Right-click: " + use + "   |   Shift + right-click: " + sneak + " + " + use, x, y); y += gap + 5;

            heading(graphics, "THE CROWN", x, y); y += gap;
            line(graphics, "Wear in the helmet slot for flight and defensive buffs.", x, y); y += gap;
            line(graphics, "Shift + right-click: toggle the lightning shield.", x, y); y += gap;
            line(graphics, key(toggleShield) + ": toggle the lightning shield while empowered.", x, y); y += gap + 5;

            heading(graphics, "THE STAFF", x, y); y += gap;
            line(graphics, "Right-click: launch a fireball.", x, y); y += gap;
            line(graphics, "Shift + right-click: pull nearby creatures inward.", x, y); y += gap;
            line(graphics, "Hit a creature: launch a timed TNT charge.", x, y); y += gap;
            line(graphics, "Shift + hit: drain its life while you keep sneaking nearby.", x, y); y += gap + 5;

            heading(graphics, "AETHERION", x, y); y += gap;
            line(graphics, "Right-click: launch a powerful fireball.", x, y); y += gap;
            line(graphics, "Shift + right-click: unleash a stronger gravity burst.", x, y); y += gap;
            line(graphics, "Hit / shift + hit: TNT charge / soul drain, as with the Staff.", x, y); y += gap;
            line(graphics, key(superExplosion) + ": charge Cataclysm for 4 seconds, then release.", x, y); y += gap;
            line(graphics, key(toggleShield) + ": toggle the lightning shield; Aetherion also grants protection.", x, y);

            graphics.centeredText(this.font,
                    Component.literal("Press " + key(openControls) + " or ESC to close. Rebind any action in Options > Controls."),
                    centre, top + panelHeight - 18, 0xFFB8C7D9);
        }

        private static String key(KeyMapping mapping) {
            return mapping.getTranslatedKeyMessage().getString();
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
            int panelWidth = Math.min(500, this.width - 28);
            int panelHeight = Math.min(414, this.height - 24);
            int left = (this.width - panelWidth) / 2;
            int top = (this.height - panelHeight) / 2;
            if (click.button() == InputConstants.MOUSE_BUTTON_LEFT
                    && click.x() >= left && click.x() <= left + panelWidth
                    && click.y() >= top + panelHeight - 32 && click.y() <= top + panelHeight - 4) {
                Minecraft client = Minecraft.getInstance();
                client.gui.setScreen(new KeyBindsScreen(this, client.options));
                return true;
            }
            return super.mouseClicked(click, doubled);
        }

        private void heading(GuiGraphicsExtractor graphics, String text, int x, int y) {
            graphics.text(this.font, Component.literal(text), x, y, 0xFF8DCFFF, false);
        }

        private void line(GuiGraphicsExtractor graphics, String text, int x, int y) {
            graphics.text(this.font, Component.literal(text), x, y, 0xFFE8EDF5, false);
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }
}
