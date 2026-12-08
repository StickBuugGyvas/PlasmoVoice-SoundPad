package com.stickbuug.pvsoundpad.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import su.plo.voice.api.client.PlasmoVoiceClient;

import java.io.File;

public class PlasmoVoiceSoundPadClient implements ClientModInitializer {

	private static KeyMapping openSoundpadKey;

	@Override
	public void onInitializeClient() {
		PlasmoVoiceClient.getAddonsLoader().load(new SoundpadAddon());

		openSoundpadKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.pvsoundpad.open",
				InputConstants.Type.KEYBOARD,
				InputConstants.KEY_V,
				KeyMapping.Category.MISC
		));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
            SoundpadBindings.get().tick(client);
			while (openSoundpadKey.consumeClick()) {
				if (client.player != null) {
					File soundsDir = new File(client.gameDirectory, "config/pvsoundpad/sounds");
					client.gui.setScreen(new SoundpadScreen(soundsDir));
				}
			}
		});
	}
}