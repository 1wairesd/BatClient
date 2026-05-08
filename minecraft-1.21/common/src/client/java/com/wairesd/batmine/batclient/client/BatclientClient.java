package com.wairesd.batmine.batclient.client;

import com.wairesd.batmine.batclient.client.gui.BatClientScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class BatclientClient implements ClientModInitializer {

    public static KeyBinding openMenuKey;

    @Override
    public void onInitializeClient() {
        KeyBinding.Category batClientCategory = KeyBinding.Category.create(
            Identifier.of("batclient", "main")
        );

        openMenuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.batclient.open_menu",
            InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_B,
            batClientCategory
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openMenuKey.wasPressed()) {
                if (client.currentScreen == null) {
                    client.setScreen(new BatClientScreen(null));
                }
            }
        });

        QuickChatHandler.register();
    }
}
