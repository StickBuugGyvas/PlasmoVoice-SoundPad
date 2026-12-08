package com.stickbuug.pvsoundpad.client.mixin;

import com.stickbuug.pvsoundpad.client.SoundpadAddon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import su.plo.voice.api.client.audio.capture.ClientActivation;

@Mixin(targets = "su.plo.voice.client.render.voice.HudIconRenderer", remap = false)
public abstract class VoiceHudMixin {
    @Redirect(method = "onRender", at = @At(value = "INVOKE", target = "Lsu/plo/voice/api/client/audio/capture/ClientActivation;getIcon()Ljava/lang/String;"), remap = false)
    private String soundpad$icon(ClientActivation activation) {
        var player = SoundpadAddon.getAudioPlayer();
        return player.isPlaying() && !player.isPaused() && player.isOutputToMic()
                ? "plasmovoice-soundpad:textures/icons/microphone_playing.png" : activation.getIcon();
    }
}
