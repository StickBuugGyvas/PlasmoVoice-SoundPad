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
    private static net.minecraft.core.BlockPos placementPos, placementAdjacent;
    private static net.minecraft.world.level.block.state.BlockState placementBefore, adjacentBefore;
    private static net.minecraft.world.level.block.Block expectedBlock;
    private static net.minecraft.client.multiplayer.ClientLevel placementWorld;

	@Override
	public void onInitializeClient() {
		PlasmoVoiceClient.getAddonsLoader().load(new SoundpadAddon());
        MiniPlayer.initialize();
        net.fabricmc.fabric.api.event.player.AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
            if (player == Minecraft.getInstance().player && hand == net.minecraft.world.InteractionHand.MAIN_HAND && !player.isSpectator()) {
                SoundpadBindings.get().onBlockBroken(world.getBlockState(pos), player.getMainHandItem());
            }
            return net.minecraft.world.InteractionResult.PASS;
        });
        net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (player != Minecraft.getInstance().player || !(world instanceof net.minecraft.client.multiplayer.ClientLevel clientWorld)) return net.minecraft.world.InteractionResult.PASS;
            var stack=player.getItemInHand(hand);
            if (stack.getItem() instanceof net.minecraft.world.item.BlockItem item) {
                placementWorld=clientWorld; placementPos=hit.getBlockPos(); placementAdjacent=placementPos.relative(hit.getDirection());
                placementBefore=clientWorld.getBlockState(placementPos); adjacentBefore=clientWorld.getBlockState(placementAdjacent); expectedBlock=item.getBlock();
            }
            return net.minecraft.world.InteractionResult.PASS;
        });

		openSoundpadKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.pvsoundpad.open",
				InputConstants.Type.KEYBOARD,
				InputConstants.KEY_V,
				KeyMapping.Category.MISC
		));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (placementWorld != null) {
                if (client.level == placementWorld) {
                    var first=placementWorld.getBlockState(placementPos); var second=placementWorld.getBlockState(placementAdjacent);
                    if (first != placementBefore && first.getBlock()==expectedBlock) SoundpadBindings.get().onBlockPlaced(first.getBlock());
                    else if (second != adjacentBefore && second.getBlock()==expectedBlock) SoundpadBindings.get().onBlockPlaced(second.getBlock());
                }
                placementWorld=null;
            }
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