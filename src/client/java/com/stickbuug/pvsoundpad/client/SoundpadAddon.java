package com.stickbuug.pvsoundpad.client;

import su.plo.voice.api.addon.AddonInitializer;
import su.plo.voice.api.addon.InjectPlasmoVoice;
import su.plo.voice.api.addon.annotation.Addon;
import su.plo.voice.api.client.PlasmoVoiceClient;
import su.plo.voice.api.client.event.audio.capture.AudioCaptureEvent;
import su.plo.voice.api.event.EventSubscribe;

@Addon(
        id = "pvsoundpad-addon",
        name = "PlasmoVoice SoundPad Addon",
        version = "1.0.0",
        authors = {"stickbuug"}
)
public class SoundpadAddon implements AddonInitializer {

    @InjectPlasmoVoice
    private PlasmoVoiceClient voiceClient;

    private static volatile SoundpadAudioPlayer audioPlayer;
    private static volatile SoundpadAddon instance;

    @Override
    public void onAddonInitialize() {
        instance = this;
        getAudioPlayer();
    }

    public static SoundpadAudioPlayer getAudioPlayer() {
        SoundpadAudioPlayer local = audioPlayer;
        if (local == null) {
            synchronized (SoundpadAddon.class) {
                local = audioPlayer;
                if (local == null) {
                    local = new SoundpadAudioPlayer();
                    audioPlayer = local;
                }
            }
        }
        return local;
    }

    public static boolean shouldActivate(Object activation) {
        SoundpadAddon addon = instance;
        SoundpadAudioPlayer player = getAudioPlayer();
        return addon != null && addon.voiceClient != null && player.isPlaying() && !player.isPaused()
                && player.isOutputToMic() && addon.voiceClient.getActivationManager().getParentActivation()
                .map(parent -> parent == activation).orElse(false);
    }

    public PlasmoVoiceClient getVoiceClient() {
        return voiceClient;
    }

    @EventSubscribe
    public void onAudioCapture(AudioCaptureEvent event) {
        SoundpadAudioPlayer player = getAudioPlayer();
        if (!player.isPlaying() || player.isPaused() || !player.isOutputToMic()) {
            return;
        }

        short[] micSamples = event.getSamples();
        if (micSamples == null || micSamples.length == 0) {
            return;
        }

        short[] padSamples = player.readMicFrame(micSamples.length);

        for (int i = 0; i < micSamples.length; i++) {
            int mixed = micSamples[i] + padSamples[i];
            if (mixed > Short.MAX_VALUE) {
                mixed = Short.MAX_VALUE;
            } else if (mixed < Short.MIN_VALUE) {
                mixed = Short.MIN_VALUE;
            }
            micSamples[i] = (short) mixed;
        }
    }
}