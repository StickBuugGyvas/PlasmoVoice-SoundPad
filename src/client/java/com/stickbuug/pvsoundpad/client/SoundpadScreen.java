package com.stickbuug.pvsoundpad.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import java.awt.Desktop;
import java.io.File;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;

public class SoundpadScreen extends Screen {
    private final File soundsDir;
    private boolean russian;
    private String tr(String en, String ru) { return russian ? ru : en; }
    private void saveLanguage() { try { java.nio.file.Files.writeString(new File(soundsDir.getParentFile(), "language.txt").toPath(), russian ? "ru" : "en"); } catch (Exception ignored) {} }
    private void loadLanguage() { try { russian = java.nio.file.Files.readString(new File(soundsDir.getParentFile(), "language.txt").toPath()).trim().equals("ru"); } catch (Exception ignored) {} }
    private boolean conversionStarted, settingsOpen, creatingGroup;
    private volatile boolean conversionRunning;
    private File contextFile;
    private String contextGroup;
    private final java.util.Set<String> pinnedGroups = new java.util.HashSet<>();
    private java.util.List<String> orderedGroups() {
        var names = new java.util.ArrayList<>(groups.keySet());
        names.sort(java.util.Comparator.comparing((String name) -> !pinnedGroups.contains(name)));
        return names;
    }
    private File pinsFile() { return new File(soundsDir.getParentFile(), "pinned-groups.json"); }
    private void loadPins() {
        try (var reader = java.nio.file.Files.newBufferedReader(pinsFile().toPath())) {
            for (var entry : com.google.gson.JsonParser.parseReader(reader).getAsJsonArray()) pinnedGroups.add(entry.getAsString());
        } catch (java.nio.file.NoSuchFileException ignored) { } catch (Exception e) { statusMessage=tr("Could not load pins", "Не удалось загрузить закрепления"); }
    }
    private void savePins() {
        try { java.nio.file.Files.createDirectories(pinsFile().toPath().getParent());
            try (var writer=java.nio.file.Files.newBufferedWriter(pinsFile().toPath())) { new com.google.gson.Gson().toJson(pinnedGroups,writer); }
        } catch (Exception e) { statusMessage=tr("Could not save pins", "Не удалось сохранить закрепления"); }
    }
    private File actionFile;
    private String dialog = "", waitingForKey;
    private int contextX, contextY;
    private boolean confirmDelete;
    private File loopFile() { return new File(soundsDir.getParentFile(), "repeat.json"); }
    private void loadRepeat() {
        try (var r = java.nio.file.Files.newBufferedReader(loopFile().toPath())) {
            var data = com.google.gson.JsonParser.parseReader(r).getAsJsonArray();
            var names = new java.util.HashSet<String>();
            for (var item : data) names.add(item.getAsString());
            player.setLoopTracks(names);
        } catch (java.nio.file.NoSuchFileException ignored) {} catch (Exception e) { statusMessage = tr("Could not load repeats", "Не удалось загрузить повторы"); }
    }
    private void saveRepeat() {
        try { java.nio.file.Files.createDirectories(loopFile().toPath().getParent());
            try (var w = java.nio.file.Files.newBufferedWriter(loopFile().toPath())) { new com.google.gson.Gson().toJson(player.getLoopTracks(), w); }
        } catch (Exception e) { statusMessage = tr("Could not save repeats", "Не удалось сохранить повторы"); }
    }
    private final java.util.Map<String, Integer> colors = new java.util.HashMap<>();
    private File colorFile() { return new File(soundsDir.getParentFile(), "colors.json"); }
    private void loadColors() {
        try (var r = java.nio.file.Files.newBufferedReader(colorFile().toPath())) {
            var obj = com.google.gson.JsonParser.parseReader(r).getAsJsonObject();
            for (var entry : obj.entrySet()) colors.put(entry.getKey(), entry.getValue().getAsInt());
        } catch (Exception ignored) { }
    }
    private void saveColors() {
        try { java.nio.file.Files.createDirectories(colorFile().toPath().getParent());
            try (var w = java.nio.file.Files.newBufferedWriter(colorFile().toPath())) { new com.google.gson.Gson().toJson(colors, w); }
        } catch (Exception e) { statusMessage = "Could not save colors"; }
    }
    private final java.util.LinkedHashMap<String, java.util.Set<String>> groups = new java.util.LinkedHashMap<>();
    private String selectedGroup = "ALL TRACKS";
    private net.minecraft.client.gui.components.EditBox groupName;
    private File groupFile() { return new File(soundsDir.getParentFile(), "groups.json"); }
    private void loadGroups() {
        try (var reader = java.nio.file.Files.newBufferedReader(groupFile().toPath())) {
            var data = com.google.gson.JsonParser.parseReader(reader).getAsJsonObject();
            for (var entry : data.entrySet()) {
                var tracks = new java.util.LinkedHashSet<String>();
                for (var track : entry.getValue().getAsJsonArray()) tracks.add(track.getAsString());
                groups.put(entry.getKey(), tracks);
            }
        } catch (java.io.IOException ignored) {} catch (RuntimeException e) { statusMessage = "Could not read groups"; }
    }
    private void saveGroups() {
        try { java.nio.file.Files.createDirectories(groupFile().toPath().getParent());
            try (var writer = java.nio.file.Files.newBufferedWriter(groupFile().toPath())) { new com.google.gson.Gson().toJson(groups, writer); }
        } catch (java.io.IOException e) { statusMessage = "Could not save groups"; }
    }
    private String statusMessage = "";
    private int panelX, panelY, panelWidth, panelHeight, page;
    private static final int BUTTON = 0xFF303743, HOVER = 0xFF465265;
    private final SoundpadAudioPlayer player = SoundpadAddon.getAudioPlayer();

    public SoundpadScreen(File soundsDir) { super(Component.literal("PlasmoVoice SoundPad")); this.soundsDir = soundsDir; loadGroups(); loadColors(); loadLanguage(); loadRepeat(); loadPins(); }

    @Override protected void init() {
        super.init(); clearWidgets(); soundsDir.mkdirs();
        if (!conversionStarted && !conversionRunning) {
            conversionStarted = true;
            conversionRunning = true;
            Thread converter = new Thread(() -> {
                File[] inputs = soundsDir.listFiles((dir, name) -> {
                    String lower = name.toLowerCase(Locale.ROOT);
                    return lower.endsWith(".mp3") || lower.endsWith(".ogg");
                });
                if (inputs == null) { conversionRunning=false; return; }
                int converted = 0, failed = 0;
                for (File input : inputs) {
                    File output = new File(soundsDir, input.getName() + ".wav");
                    if (output.exists()) continue;
                    if (SoundpadAddon.getAudioPlayer().convertToWav(input, output)) converted++;
                    else failed++;
                }
                conversionRunning=false;
                final int successCount = converted, failCount = failed;
                if (successCount + failCount > 0) net.minecraft.client.Minecraft.getInstance().execute(() -> {
                    statusMessage = tr("Converted: ", "Конвертировано: ") + successCount + tr(", failed: ", ", ошибок: ") + failCount;
                    rebuildWidgets();
                });
            }, "Soundpad-Converter");
            converter.setDaemon(true);
            converter.start();
        }

        panelWidth = Math.min(600, Math.max(250, width - 24));
        panelHeight = Math.min(350, Math.max(190, height - 24));
        panelX = (width - panelWidth) / 2; panelY = (height - panelHeight) / 2;
        int sidebar = Math.max(74, panelWidth * 17 / 100);
        int right = Math.max(100, panelWidth * 21 / 100);
        int tracksX = panelX + sidebar + 6, tracksW = panelWidth - sidebar - right - 12;
        int top = panelY + 56, bottom = panelY + panelHeight - 84;
        addRenderableWidget(new FlatButton(panelX + 5, top, sidebar - 10, 18, tr("ALL TRACKS", "ВСЕ ТРЕКИ"), () -> { selectedGroup = "ALL TRACKS"; page=0; rebuildWidgets(); }));
        int groupY = top + 22;
        for (String group : orderedGroups()) {
            if (groupY + 40 > bottom) break;
            String name = group;
            addRenderableWidget(new GroupButton(panelX+5, groupY, sidebar-10, name));
            groupY += 22;
        }
        if (creatingGroup) {
            groupName = new net.minecraft.client.gui.components.EditBox(font, panelX+5, groupY, sidebar-34, 18, Component.literal("Group name"));
            groupName.setMaxLength(32); addRenderableWidget(groupName);
            addRenderableWidget(new FlatButton(panelX+sidebar-26, groupY, 21, 18, "+", () -> {
                String name = groupName.getValue().trim();
                if (!name.isEmpty() && !name.equalsIgnoreCase("ALL TRACKS") && !groups.containsKey(name)) { groups.put(name, new java.util.LinkedHashSet<>()); saveGroups(); selectedGroup=name; }
                creatingGroup=false; rebuildWidgets();
            }));
        } else addRenderableWidget(new FlatButton(panelX+5, groupY, sidebar-10, 18, tr("+  Group", "+  Группа"), () -> { creatingGroup=true; rebuildWidgets(); }));
        addRenderableWidget(new FlatButton(panelX + panelWidth - right + 6, panelY + 39, right - 38, 20, tr("▣  Folder", "▣  Папка"), this::openFolder));
        addRenderableWidget(new FlatButton(panelX + panelWidth - 28, panelY + 39, 22, 20, settingsOpen ? "<" : "gear", () -> { settingsOpen = !settingsOpen; rebuildWidgets(); }));
        addRenderableWidget(new FlatButton(panelX + panelWidth - right + 6, panelY + 64, right - 12, 20, tr("↓  Convert", "↓  Конвертировать"), () -> { if (!conversionRunning) { conversionStarted=false; rebuildWidgets(); } }));
        {
            File[] files = soundsDir.listFiles((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".wav") && (selectedGroup.equals("ALL TRACKS") || groups.getOrDefault(selectedGroup, java.util.Set.of()).contains(name)));
            if (files != null) {
                Arrays.sort(files, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
                int perPage = Math.max(1, (bottom - top) / 23);
                int pages = Math.max(1, (files.length + perPage - 1) / perPage); page = Math.min(page, pages - 1);
                for (int i = page * perPage; i < Math.min(files.length, (page + 1) * perPage); i++) {
                    File file = files[i]; int y = top + (i - page * perPage) * 23;
                    addRenderableWidget(new TrackButton(tracksX, y, tracksW, file));
                }
                if (pages > 1) {
                    addRenderableWidget(new FlatButton(panelX + panelWidth - right + 6, top + 56, 34, 18, "<", () -> { page = Math.max(0, page - 1); rebuildWidgets(); }));
                    addRenderableWidget(new FlatButton(panelX + panelWidth - right + 44, top + 56, 34, 18, ">", () -> { page++; rebuildWidgets(); }));
                }
            }
        }
        addRenderableWidget(new Timeline(panelX + 15, panelY + panelHeight - 71, panelWidth - 30, 12));
        addRenderableWidget(new FlatButton(panelX + 15, panelY + panelHeight - 37, 28, 25, player.isPaused() ? "play" : "pause", () -> { player.togglePause(); rebuildWidgets(); }));
        addRenderableWidget(new FlatButton(panelX + 48, panelY + panelHeight - 37, 28, 25, "■", () -> { player.stop(); statusMessage = tr("Stopped", "Остановлено"); rebuildWidgets(); }));
        if (contextFile != null && !settingsOpen) {
            for (var child : children()) if (child instanceof AbstractWidget widget) widget.active = false;
            int x = contextX, y = contextY;
            addRenderableWidget(new ContextBackground(x-3, y-3, 146, 124));
            addRenderableWidget(new FlatButton(x,y,140,18,confirmDelete ? tr("Confirm deletion", "Подтвердить удаление") : tr("×  Delete...", "×  Удалить..."), () -> {
                if (!confirmDelete) { confirmDelete = true; rebuildWidgets(); return; }
                if (contextFile.delete()) { for (var set : groups.values()) set.remove(contextFile.getName()); saveGroups(); colors.remove(contextFile.getName()); saveColors(); if (player.isLooping(contextFile.getName())) { player.toggleLoop(contextFile.getName()); saveRepeat(); } statusMessage=tr("Deleted", "Удалено"); }
                else statusMessage=tr("Could not delete track", "Не удалось удалить трек");
                contextFile=null; confirmDelete=false; rebuildWidgets();
            }));
            addRenderableWidget(new FlatButton(x,y+20,140,18,tr("●  Color...", "●  Цвет..."), () -> { actionFile=contextFile; contextFile=null; dialog="colors"; rebuildWidgets(); }));
            addRenderableWidget(new FlatButton(x,y+40,140,18,tr("⌨  Bind key", "⌨  Клавиша"), () -> { waitingForKey="track:"+contextFile.getName(); contextFile=null; rebuildWidgets(); }));
            addRenderableWidget(new FlatButton(x,y+60,140,18,tr("⚡  Set action", "⚡  Действие"), () -> { actionFile=contextFile; contextFile=null; dialog="actions"; rebuildWidgets(); }));
            addRenderableWidget(new FlatButton(x,y+80,140,18,tr("↻  Repeat", "↻  Повтор") + (player.isLooping(contextFile.getName()) ? " [ON]" : " [OFF]"), () -> { player.toggleLoop(contextFile.getName()); saveRepeat(); contextFile=null; rebuildWidgets(); }));
            addRenderableWidget(new FlatButton(x,y+100,140,18,tr("Close", "Закрыть"), () -> { contextFile=null; confirmDelete=false; rebuildWidgets(); }));
        }
        if (contextGroup != null && !settingsOpen) {
            for (var child : children()) if (child instanceof AbstractWidget widget) widget.active = false;
            int x=contextX, y=contextY;
            addRenderableWidget(new ContextBackground(x-3,y-3,146,64));
            addRenderableWidget(new FlatButton(x,y,140,18,pinnedGroups.contains(contextGroup) ? tr("Unpin", "Открепить") : tr("Pin", "Закрепить"), () -> {
                if (!pinnedGroups.remove(contextGroup)) pinnedGroups.add(contextGroup);
                savePins(); contextGroup=null; rebuildWidgets();
            }));
            addRenderableWidget(new FlatButton(x,y+20,140,18,confirmDelete ? tr("Confirm deletion", "Подтвердить удаление") : tr("Delete group...", "Удалить группу..."), () -> {
                if (!confirmDelete) { confirmDelete=true; rebuildWidgets(); return; }
                groups.remove(contextGroup); pinnedGroups.remove(contextGroup); saveGroups(); savePins();
                if (selectedGroup.equals(contextGroup)) selectedGroup="ALL TRACKS";
                statusMessage=tr("Group deleted", "Группа удалена"); contextGroup=null; confirmDelete=false; page=0; rebuildWidgets();
            }));
            addRenderableWidget(new FlatButton(x,y+40,140,18,tr("Close", "Закрыть"), () -> { contextGroup=null; confirmDelete=false; rebuildWidgets(); }));
        }
        if (settingsOpen) {
            for (var child : children()) if (child instanceof AbstractWidget widget) widget.active = false;
            int ox = panelX + panelWidth/2 - 120, oy = panelY + panelHeight/2 - 80;
            addRenderableWidget(new Overlay(ox, oy, 240, 160));
            addRenderableWidget(new FlatButton(ox+208,oy+8,24,18,"X", () -> { settingsOpen=false; rebuildWidgets(); }));
            addRenderableWidget(new FlatButton(ox+8,oy+32,224,18,tr("Mic: ", "Микрофон: ") + (player.isOutputToMic()?tr("ON","ВКЛ"):tr("OFF","ВЫКЛ")), () -> { player.setOutputToMic(!player.isOutputToMic()); rebuildWidgets(); }));
            addRenderableWidget(new FlatButton(ox+8,oy+54,224,18,tr("Headphones: ", "Наушники: ") + (player.isOutputToHeadphones()?tr("ON","ВКЛ"):tr("OFF","ВЫКЛ")), () -> { player.setOutputToHeadphones(!player.isOutputToHeadphones()); rebuildWidgets(); }));
            addRenderableWidget(new FlatButton(ox+8,oy+76,108,18,"-5 dB", () -> { player.setGainDb(player.getGainDb()-5); rebuildWidgets(); }));
            addRenderableWidget(new FlatButton(ox+124,oy+76,108,18,"+5 dB", () -> { player.setGainDb(player.getGainDb()+5); rebuildWidgets(); }));
            addRenderableWidget(new FlatButton(ox+8,oy+99,108,18,String.format(Locale.ROOT,tr("Gain: %+.0f dB", "Громкость: %+.0f дБ"),player.getGainDb()), () -> {}));
            addRenderableWidget(new FlatButton(ox+8,oy+122,224,18,tr("Language: English", "Язык: Русский"), () -> { russian=!russian; saveLanguage(); rebuildWidgets(); }));
            addRenderableWidget(new FlatButton(ox+124,oy+99,108,18,tr("Key bindings", "Клавиши"), () -> { settingsOpen=false; dialog="bindings"; rebuildWidgets(); }));
        }

        if (!dialog.isEmpty() || waitingForKey != null) {
            for (var child : children()) if (child instanceof AbstractWidget widget) widget.active=false;
            int ox=panelX+panelWidth/2-120, oy=panelY+panelHeight/2-70;
            addRenderableWidget(new Overlay(ox,oy,240,140));
            addRenderableWidget(new FlatButton(ox+208,oy+6,24,18,"X", () -> { dialog=""; waitingForKey=null; actionFile=null; rebuildWidgets(); }));
            if (waitingForKey != null) {
                addRenderableWidget(new FlatButton(ox+10,oy+46,220,20,tr("Press key (Esc cancels)", "Нажмите клавишу (Esc — отмена)"), () -> {}));
            } else if (dialog.equals("bindings")) {
                String[] labels={tr("Pause / resume","Пауза / играть"), tr("Stop","Стоп"), tr("Restart","С начала")}; String[] ids={"@pause","@stop","@restart"};
                for (int i=0;i<ids.length;i++) { String id=ids[i]; int y=oy+30+i*23;
                    Integer key=SoundpadBindings.get().keys.get(id);
                    addRenderableWidget(new FlatButton(ox+10,y,220,18,labels[i]+": "+(key==null?tr("unbound","не назначено"):key), () -> { waitingForKey=id; rebuildWidgets(); }));
                }
                addRenderableWidget(new FlatButton(ox+10,oy+102,220,18,tr("Clear all bindings", "Сбросить клавиши"), () -> { SoundpadBindings.get().keys.clear(); SoundpadBindings.get().save(); rebuildWidgets(); }));
            } else if (dialog.equals("colors") && actionFile != null) {
                int[] palette={0xFF313955,0xFF70475C,0xFF466B63,0xFF77613E,0xFF574C7A,0xFF8D4851,0xFF386C8C,0xFF71864D};
                for (int i=0;i<palette.length;i++) { int color=palette[i], x=ox+16+(i%4)*53, y=oy+38+(i/4)*32;
                    addRenderableWidget(new FlatButton(x,y,45,24,"", () -> { colors.put(actionFile.getName(),color); saveColors(); actionFile=null; dialog=""; rebuildWidgets(); }) {
                        @Override protected void extractWidgetRenderState(GuiGraphicsExtractor g,int mx,int my,float delta) { g.fill(getX(),getY(),getRight(),getBottom(),color); if (isHoveredOrFocused()) g.fill(getX(),getBottom()-2,getRight(),getBottom(),0xFFFFFFFF); }
                    });
                }
            } else if (dialog.equals("actions") && actionFile != null) {
                String[] labels={tr("Eat","Еда"), tr("Jump","Прыжок"), tr("Land","Приземление"), tr("Damage","Урон"), tr("Death","Смерть")}; String[] ids={"eat","jump","land","damage","death"};
                for (int i=0;i<ids.length;i++) { String id=ids[i]; int y=oy+25+i*20;
                    boolean assigned=actionFile.getName().equals(SoundpadBindings.get().actions.get(id));
                    addRenderableWidget(new FlatButton(ox+10,y,220,18,labels[i]+(assigned?tr(" [ON]"," [ВКЛ]"):""), () -> {
                        if (assigned) SoundpadBindings.get().actions.remove(id); else SoundpadBindings.get().actions.put(id,actionFile.getName());
                        SoundpadBindings.get().save(); rebuildWidgets();
                    }));
                }
            }
        }

    }

    private void openFolder() {
        try { new ProcessBuilder("explorer.exe", soundsDir.getAbsolutePath()).start(); }
        catch (Exception e) { statusMessage = "Cannot open folder: " + e.getMessage(); }
    }
    private String fitText(String text, int max) { while (text.length() > 1 && font.width(text) > max) text = text.substring(0, text.length()-1); return text; }
    @Override public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        int sidebar = Math.max(74, panelWidth * 17 / 100), right = Math.max(100, panelWidth * 21 / 100);
        int split = panelX + panelWidth - right, listBottom = panelY + panelHeight - 85;
        g.fill(0, 0, width, height, 0x85000000);
        g.fill(panelX, panelY, panelX+panelWidth, panelY+panelHeight, 0xFF171A22);
        g.fill(panelX, panelY, panelX+panelWidth, panelY+3, 0xFF58A6FF);
        g.fill(panelX, panelY+3, panelX+panelWidth, panelY+31, 0xFF222630);
        g.fill(panelX, panelY+31, split, panelY+33, BUTTON);
        g.fill(panelX, panelY+51, split, panelY+53, BUTTON);
        g.fill(panelX+sidebar, panelY+31, panelX+sidebar+2, listBottom, BUTTON);
        g.fill(split, panelY+31, split+2, listBottom, BUTTON);
        g.fill(panelX, listBottom, split+2, listBottom+2, BUTTON);
        g.centeredText(font, title, panelX + panelWidth/2, panelY+11, 0xFFF4F5F9);
        g.text(font, tr("Groups", "Группы"), panelX+5, panelY+37, 0xFFCDD2DE);
        g.centeredText(font, Component.literal(tr("Tracks", "Треки")), panelX+sidebar+(split-panelX-sidebar)/2, panelY+37, 0xFFCDD2DE);
        String info = player.isPlaying() ? String.format(Locale.ROOT, "%d:%02d / %d:%02d  %s", player.getPositionSeconds()/60, player.getPositionSeconds()%60, player.getDurationSeconds()/60, player.getDurationSeconds()%60, player.getActiveTrackName()) : statusMessage;
        if (!player.getOutputError().isEmpty()) info = player.getOutputError();
        g.text(font, fitText(info, panelWidth - 30), panelX+15, panelY+panelHeight-55, 0xFFABB5C9);
        super.extractRenderState(g, mx, my, delta);
        if (settingsOpen) {
            int ox=panelX+panelWidth/2-120, oy=panelY+panelHeight/2-80;
            g.text(font, tr("Settings", "Настройки"), ox+10, oy+13, 0xFFF2F3F8);
        }
        if (dialog.equals("actions") && actionFile != null && waitingForKey == null) {
            int ox=panelX+panelWidth/2-120, oy=panelY+panelHeight/2-70;
            g.text(font, fitText(actionFile.getName(),190), ox+10,oy+9,0xFFF2F3F8);
        }
    }
    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (waitingForKey != null) {
            if (event.key() != com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE) SoundpadBindings.get().setKey(waitingForKey,event.key());
            waitingForKey=null; rebuildWidgets(); return true;
        }
        return super.keyPressed(event);
    }
    @Override public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        if (!settingsOpen && dialog.isEmpty() && waitingForKey == null) {
            if (contextFile != null || contextGroup != null) {
                int menuHeight = contextGroup != null ? 58 : 118;
                boolean insideMenu = e.x() >= contextX && e.x() < contextX + 140
                        && e.y() >= contextY && e.y() < contextY + menuHeight;
                if (insideMenu) return super.mouseClicked(e, doubleClick);
                contextFile = null;
                contextGroup = null;
                confirmDelete = false;
                rebuildWidgets();
                if (e.button() != org.lwjgl.sdl.SDLMouse.SDL_BUTTON_RIGHT) return true;
            }
            if (e.button() == org.lwjgl.sdl.SDLMouse.SDL_BUTTON_RIGHT) {
                for (var child : children()) {
                    if (child instanceof GroupButton group && group.isMouseOver(e.x(), e.y())) {
                        contextGroup=group.name;
                        contextX=Math.max(panelX,Math.min((int)e.x(),panelX+panelWidth-140));
                        contextY=Math.max(panelY,Math.min((int)e.y(),panelY+panelHeight-58));
                        confirmDelete=false; rebuildWidgets(); return true;
                    }
                    if (child instanceof TrackButton track && track.isMouseOver(e.x(), e.y())) {
                        contextFile = track.file;
                        contextX = Math.max(panelX, Math.min((int) e.x(), panelX + panelWidth - 140));
                        contextY = Math.max(panelY, Math.min((int) e.y(), panelY + panelHeight - 118));
                        confirmDelete = false;
                        rebuildWidgets();
                        return true;
                    }
                }
            }
        }
        return super.mouseClicked(e, doubleClick);
    }
    @Override public boolean isPauseScreen() { return false; }

    private class FlatButton extends AbstractWidget {
        private final Runnable action;
        FlatButton(int x, int y, int w, int h, String label, Runnable action) { super(x,y,w,h,Component.literal(label)); this.action=action; }
        @Override protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
            g.fill(getX(), getY(), getRight(), getBottom(), isHoveredOrFocused() ? HOVER : (this instanceof TrackButton t ? colors.getOrDefault(t.file.getName(), BUTTON) : BUTTON));
            if (isHoveredOrFocused()) g.fill(getX(), getY(), getX()+2, getBottom(), 0xFF58A6FF);
            String icon = getMessage().getString();
            int cx = getX()+getWidth()/2, cy = getY()+getHeight()/2;
            if (icon.equals("pause")) {
                g.fill(cx-6,cy-6,cx-2,cy+6,0xFFF2F3F8); g.fill(cx+2,cy-6,cx+6,cy+6,0xFFF2F3F8);
            } else if (icon.equals("gear")) {
                g.fill(cx-5,cy-5,cx+5,cy+5,0xFFF2F3F8); g.fill(cx-2,cy-2,cx+2,cy+2,BUTTON);
                g.fill(cx-1,cy-7,cx+1,cy+7,0xFFF2F3F8); g.fill(cx-7,cy-1,cx+7,cy+1,0xFFF2F3F8); g.fill(cx-2,cy-2,cx+2,cy+2,BUTTON);
            } else if (icon.equals("play")) {
                for (int i=0;i<7;i++) g.fill(cx-4+i,cy-(6-i),cx-3+i,cy+(6-i)+1,0xFFF2F3F8);
            } else g.centeredText(font, getMessage(), cx, getY()+(getHeight()-8)/2, 0xFFF2F3F8);
        }
        @Override public void onClick(MouseButtonEvent event, boolean doubleClick) { action.run(); }
        @Override protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
    }
    private class ContextBackground extends AbstractWidget {
        ContextBackground(int x,int y,int w,int h) { super(x,y,w,h,Component.empty()); active=false; }
        @Override protected void extractWidgetRenderState(GuiGraphicsExtractor g,int x,int y,float delta) {
            g.fill(getX(),getY(),getRight(),getBottom(),0xFF151A22);
            g.fill(getX(),getY(),getRight(),getY()+1,0xFF58A6FF);
        }
        @Override protected void updateWidgetNarration(NarrationElementOutput output) {}
    }
    private class GroupButton extends FlatButton {
        private final String name;
        GroupButton(int x,int y,int width,String name) {
            super(x,y,width,18,fitText((pinnedGroups.contains(name) ? "★ " : "") + name,width-6), () -> { selectedGroup=name; page=0; rebuildWidgets(); });
            this.name=name;
        }
    }
    private class TrackButton extends FlatButton {
        private final File file; private boolean dragged;
        TrackButton(int x,int y,int w,File file) { super(x,y,w,19,fitText("♪  " + file.getName(),w-12), () -> {}); this.file=file; }
        @Override public void onClick(MouseButtonEvent event, boolean doubleClick) { dragged=false; }
        @Override protected void onDrag(MouseButtonEvent e, double dx, double dy) { dragged=true; }
        @Override public void onRelease(MouseButtonEvent e) {
            if (dragged) {
                int sidebar = Math.max(74, panelWidth*17/100), y=panelY+56+22;
                for (String name : orderedGroups()) {
                    if (e.x() >= panelX+5 && e.x() < panelX+sidebar-5 && e.y() >= y && e.y() < y+18) {
                        groups.get(name).add(file.getName()); saveGroups(); statusMessage=tr("Added to ", "Добавлено в ") + name; rebuildWidgets(); return;
                    }
                    y+=22;
                }
            } else { boolean ok=player.playFile(file); statusMessage=ok ? tr("Playing: ", "Играет: ")+file.getName() : tr("Failed: ", "Ошибка: ")+player.getLastError(); rebuildWidgets(); }
        }
    }
    private class Overlay extends AbstractWidget {
        Overlay(int x,int y,int w,int h) { super(x,y,w,h,Component.literal("Settings")); active=false; }
        @Override protected void extractWidgetRenderState(GuiGraphicsExtractor g,int x,int y,float d) {
            g.fill(panelX,panelY,panelX+panelWidth,panelY+panelHeight,0xB0000000);
            g.fill(getX()-2,getY()-2,getRight()+2,getBottom()+2,0xFF58A6FF);
            g.fill(getX(),getY(),getRight(),getBottom(),0xFF222630);
        }
        @Override protected void updateWidgetNarration(NarrationElementOutput output) {}
    }
    private class Timeline extends AbstractSliderButton {
        private boolean dragging;
        Timeline(int x,int y,int w,int h) { super(x,y,w,h,Component.literal("Seek"), player.getProgress()); }
        @Override protected void updateMessage() {}
        @Override protected void applyValue() { player.seekTo((float)value); }
        @Override public void onClick(MouseButtonEvent e, boolean d) { dragging=true; super.onClick(e,d); }
        @Override public void onRelease(MouseButtonEvent e) { super.onRelease(e); dragging=false; }
        @Override public void extractWidgetRenderState(GuiGraphicsExtractor g,int mx,int my,float delta) {
            if (!dragging) value=player.getProgress();
            int y=getY()+getHeight()/2; int pos=getX()+4+(int)((getWidth()-8)*value);
            g.fill(getX(),y-2,getRight(),y+2,BUTTON); g.fill(getX(),y-2,pos,y+2,0xFF58A6FF);
            g.fill(pos-2,y-5,pos+2,y+5,0xFFE6E7ED);
        }
    }
}

