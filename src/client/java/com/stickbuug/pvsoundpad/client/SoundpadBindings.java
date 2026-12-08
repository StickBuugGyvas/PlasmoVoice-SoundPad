package com.stickbuug.pvsoundpad.client;

import com.google.gson.Gson;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemUseAnimation;
import java.io.File;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class SoundpadBindings {
    public Map<String, Integer> keys = new HashMap<>();
    public Map<String, String> actions = new HashMap<>();
    private static SoundpadBindings instance;
    private transient final Set<Integer> held = new HashSet<>();
    private transient boolean initialized, ground, dead, eating;
    private transient float health;
    private transient File file;
    private SoundpadBindings() {}
    public static SoundpadBindings get() {
        if (instance == null) {
            File f = new File(Minecraft.getInstance().gameDirectory, "config/pvsoundpad/bindings.json");
            try (var reader = Files.newBufferedReader(f.toPath())) { instance = new Gson().fromJson(reader, SoundpadBindings.class); }
            catch (Exception ignored) { }
            if (instance == null) instance = new SoundpadBindings();
            if (instance.keys == null) instance.keys = new HashMap<>();
            if (instance.actions == null) instance.actions = new HashMap<>();
            instance.file = f;
        }
        return instance;
    }
    public void save() {
        try { Files.createDirectories(file.toPath().getParent()); try (var writer = Files.newBufferedWriter(file.toPath())) { new Gson().toJson(this, writer); } }
        catch (Exception e) { System.err.println("Cannot save soundpad bindings: " + e.getMessage()); }
    }
    public void setKey(String target, int code) {
        keys.values().removeIf(value -> value == code);
        keys.put(target, code); save();
    }
    private void play(String filename) {
        if (filename == null || filename.contains("/") || filename.contains("\\")) return;
        SoundpadAddon.getAudioPlayer().playFile(new File(Minecraft.getInstance().gameDirectory, "config/pvsoundpad/sounds/" + filename));
    }
    private void trigger(String action) { play(actions.get(action)); }
    public void tick(Minecraft client) {
        if (client.player == null) { initialized=false; held.clear(); return; }
        var player = SoundpadAddon.getAudioPlayer();
        Set<Integer> now = new HashSet<>();
        for (var binding : keys.entrySet()) {
            int key = binding.getValue();
            if (InputConstants.isKeyDown(key)) {
                now.add(key);
                if (!held.contains(key) && client.gui.screen() == null) {
                    String target = binding.getKey();
                    if (target.equals("@pause")) player.togglePause();
                    else if (target.equals("@stop")) player.stop();
                    else if (target.equals("@restart")) player.seekTo(0);
                    else if (target.startsWith("track:")) play(target.substring(6));
                }
            }
        }
        held.clear(); held.addAll(now);
        boolean onGround=client.player.onGround(), isDead=client.player.isDeadOrDying();
        boolean isEating=client.player.isUsingItem() && client.player.getUseItem().getUseAnimation() == ItemUseAnimation.EAT && client.player.getUseItemRemainingTicks() <= 1;
        float hp=client.player.getHealth();
        if (initialized) {
            if (ground && !onGround && client.player.getDeltaMovement().y > 0) trigger("jump");
            if (!ground && onGround) trigger("land");
            if (hp < health && !isDead) trigger("damage");
            if (!dead && isDead) trigger("death");
            if (!eating && isEating) trigger("eat");
        }
        ground=onGround; dead=isDead; eating=isEating; health=hp; initialized=true;
    }
}
