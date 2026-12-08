package com.stickbuug.pvsoundpad.client.mixin;

import com.stickbuug.pvsoundpad.client.SoundpadAddon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import su.plo.voice.api.client.config.hotkey.Hotkey;

@Mixin(targets = "su.plo.voice.client.audio.capture.VoiceClientActivation", remap = false)
public abstract class VoiceActivationMixin {
    @Redirect(method = "handlePTT", at = @At(value = "INVOKE", target = "Lsu/plo/voice/api/client/config/hotkey/Hotkey;isPressed()Z"), remap = false)
    private boolean soundpad$activate(Hotkey key) {
        return key.isPressed() || SoundpadAddon.shouldActivate(this);
    }
}
