package com.stickbuug.pvsoundpad.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import java.nio.file.Files;
import java.nio.file.Path;

public final class MiniPlayer {
    private static boolean transparent=true;
    private static int theme, corner;
    private static final String[] NAMES={"Default","Bourbon","Stellar","Moonrise","Peach","Dracula","Titanium","Midnight city","Moss"};
    private static final int[] COLORS={0xFF58A6FF,0xFFEC6F66,0xFF7474BF,0xFFDAE2F8,0xFFED4264,0xFFDC2424,0xFF859398,0xFF414345,0xFF71B280};
    private static Path file() { return Minecraft.getInstance().gameDirectory.toPath().resolve("config/pvsoundpad/mini-player.json"); }
    public static void load() { try (var r=Files.newBufferedReader(file())) { var j=com.google.gson.JsonParser.parseReader(r).getAsJsonObject(); transparent=j.get("transparent").getAsBoolean(); theme=Math.floorMod(j.get("theme").getAsInt(),NAMES.length); corner=j.has("corner")?Math.floorMod(j.get("corner").getAsInt(),4):0; } catch(Exception ignored) {} }
    private static void save() { try { Files.createDirectories(file().getParent()); var j=new com.google.gson.JsonObject(); j.addProperty("transparent",transparent); j.addProperty("theme",theme); j.addProperty("corner",corner); try(var w=Files.newBufferedWriter(file())) { new com.google.gson.Gson().toJson(j,w); } } catch(Exception e) { System.err.println("Soundpad: could not save mini player: "+e.getMessage()); } }
    public static boolean transparent() { return transparent; }
    public static String themeName() { return NAMES[theme]; }
    public static void toggleTransparency() { transparent=!transparent; save(); }
    public static String cornerName(boolean russian) { String[] ru={"Снизу слева","Снизу справа","Сверху справа","Сверху слева"}; String[] en={"Bottom left","Bottom right","Top right","Top left"}; return (russian?ru:en)[corner]; }
    public static void nextCorner() { corner=(corner+1)%4; save(); }
    public static void nextTheme() { theme=(theme+1)%NAMES.length; save(); }
    public static void initialize() {
        load();
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("plasmovoice-soundpad","mini_player"), (g,t) -> render(g));
    }
    private static void render(GuiGraphicsExtractor g) {
        var p=SoundpadAddon.getAudioPlayer(); if(!p.isPlaying() || !p.isManuallyStarted()) return;
        int w=Math.min(170,Math.max(60,g.guiWidth()-16)),h=46;
        int x=(corner==1 || corner==2)?g.guiWidth()-w-8:8;
        int y=(corner==2 || corner==3)?8:g.guiHeight()-h-24;
        rounded(g,x,y,w,h,transparent?0xA51B2028:0xF51B2028);
        int accent=COLORS[theme]; g.fill(x+9,y+9,x+12,y+30,accent);
        String title=p.getActiveTrackName(); var font=Minecraft.getInstance().font;
        while(font.width(title)>w-30 && title.length()>1) title=title.substring(0,title.length()-1);
        g.text(font,title,x+19,y+9,0xFFF6F6F8);
        int sec=p.getPositionSeconds(), total=p.getDurationSeconds();
        String time=String.format(java.util.Locale.ROOT,"%d:%02d / %d:%02d",sec/60,sec%60,total/60,total%60);
        g.text(font,(p.isPaused()?"Ⅱ  ":"♪  ")+time,x+19,y+22,0xFFC8CDD6);
        g.fill(x+9,y+36,x+w-9,y+38,0xFF535B68); g.fill(x+9,y+36,x+9+(int)((w-18)*p.getProgress()),y+38,accent);
    }
    public static void rounded(GuiGraphicsExtractor g,int x,int y,int w,int h,int c) {
        g.fill(x+4,y,x+w-4,y+h,c); g.fill(x+1,y+3,x+w-1,y+h-3,c); g.fill(x,y+6,x+w,y+h-6,c);
    }
}
