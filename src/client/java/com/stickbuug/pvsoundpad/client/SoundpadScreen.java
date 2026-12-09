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
    private boolean animations = true;
    private long screenOpened = System.nanoTime(), settingsOpened, menuOpened;
    private int widgetAnimation;
    private final java.util.IdentityHashMap<AbstractWidget,Integer> animationGroups = new java.util.IdentityHashMap<>();
    private float progress(long start, long duration) {
        if (!animations || start == 0) return 1f;
        float t=Math.max(0f,Math.min(1f,(System.nanoTime()-start)/(duration*1_000_000f)));
        return 1f-(1f-t)*(1f-t)*(1f-t);
    }
    private float screenProgress() { return progress(screenOpened,200); }
    private float groupProgress(int group) { return group==1 ? progress(menuOpened,130) : group==2 ? progress(settingsOpened,170) : 1f; }
    private int fade(int color,float alpha) { return (Math.round(((color>>>24)&255)*alpha)<<24)|(color&0xffffff); }
    private void loadAnimations() { try { animations=!java.nio.file.Files.readString(new File(soundsDir.getParentFile(),"animations.txt").toPath()).trim().equals("off"); } catch(Exception ignored) {} }
    private void saveAnimations() { try { java.nio.file.Files.createDirectories(soundsDir.getParentFile().toPath()); java.nio.file.Files.writeString(new File(soundsDir.getParentFile(),"animations.txt").toPath(),animations?"on":"off"); } catch(Exception e) { statusMessage=tr("Could not save settings","Не удалось сохранить настройки"); } }
    @Override public void added() { super.added(); screenOpened=System.nanoTime(); }

    private int themeIndex;
    private static final String[] THEMES={"Default","Bourbon","Stellar","Moonrise","Peach","Dracula","Titanium","Midnight city","Moss"};
    private static final int[] THEME_START={0xff58a6ff,0xffec6f66,0xff7474bf,0xffdae2f8,0xffed4264,0xffdc2424,0xff283048,0xff232526,0xff134e5e};
    private static final int[] THEME_END={0xff58a6ff,0xfff3a183,0xff348ac7,0xffd6a4a4,0xffffedbc,0xff4a569d,0xff859398,0xff414345,0xff71b280};
    private void loadTheme() {
        try {
            String saved=java.nio.file.Files.readString(new File(soundsDir.getParentFile(),"theme.txt").toPath()).trim();
            try { themeIndex=Math.floorMod(Integer.parseInt(saved), THEMES.length-1)+1; }
            catch (NumberFormatException ignored) { for (int i=0;i<THEMES.length;i++) if (THEMES[i].equals(saved)) themeIndex=i; }
        } catch (Exception ignored) { themeIndex=0; }
    }
    private void saveTheme() {
        try { java.nio.file.Files.createDirectories(soundsDir.getParentFile().toPath()); java.nio.file.Files.writeString(new File(soundsDir.getParentFile(),"theme.txt").toPath(),THEMES[themeIndex]); }
        catch (Exception e) { statusMessage=tr("Could not save theme", "Не удалось сохранить тему"); }
    }
    private static int mix(int a,int b,float t) {
        int r=Math.round(((a>>16)&255)*(1-t)+((b>>16)&255)*t);
        int g=Math.round(((a>>8)&255)*(1-t)+((b>>8)&255)*t);
        int bl=Math.round((a&255)*(1-t)+(b&255)*t);
        return 0xff000000|r<<16|g<<8|bl;
    }
    private int surface(int original,float amount) { return themeIndex==0 ? original : mix(original, mix(THEME_START[themeIndex], THEME_END[themeIndex],0.5f), amount); }
    private int panelColor() { return surface(0xff171a22,0.17f); }
    private int headerColor() { return surface(0xff222630,0.24f); }
    private int buttonColor() { return surface(BUTTON,0.30f); }
    private int hoverColor() { return surface(HOVER,0.38f); }
    private int accentColor() { return themeIndex==0 ? 0xff58a6ff : mix(THEME_START[themeIndex],THEME_END[themeIndex],0.5f); }
    private void gradient(GuiGraphicsExtractor g,int x,int y,int w,int h) {
        int a=THEME_START[themeIndex],b=THEME_END[themeIndex];
        for(int i=0;i<w;i++) { float t=w<=1?0:(float)i/(w-1); int r=(int)(((a>>16)&255)*(1-t)+((b>>16)&255)*t), gr=(int)(((a>>8)&255)*(1-t)+((b>>8)&255)*t), bl=(int)((a&255)*(1-t)+(b&255)*t); g.fill(x+i,y,x+i+1,y+h,0xff000000|r<<16|gr<<8|bl); }
    }
    boolean isRussian() { return russian; }
    private String tr(String en, String ru) { return russian ? ru : en; }
    private void saveLanguage() { try { java.nio.file.Files.writeString(new File(soundsDir.getParentFile(), "language.txt").toPath(), russian ? "ru" : "en"); } catch (Exception ignored) {} }
    private void loadLanguage() { try { russian = java.nio.file.Files.readString(new File(soundsDir.getParentFile(), "language.txt").toPath()).trim().equals("ru"); } catch (Exception ignored) { russian=net.minecraft.client.Minecraft.getInstance().getLanguageManager().getSelected().equalsIgnoreCase("ru_ru"); } }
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

    public SoundpadScreen(File soundsDir) { super(Component.literal("PlasmoVoice SoundPad")); this.soundsDir = soundsDir; loadGroups(); loadColors(); loadLanguage(); loadRepeat(); loadPins(); loadTheme(); loadAnimations(); }

    @Override protected void init() {
        super.init(); clearWidgets(); animationGroups.clear(); widgetAnimation=0; soundsDir.mkdirs();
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
                    long originalSize=input.length(), originalTime=input.lastModified();
                    if (SoundpadAddon.getAudioPlayer().convertToWav(input, output)) {
                        converted++;
                        if (input.getName().toLowerCase(Locale.ROOT).endsWith(".mp3")) {
                            try {
                                byte[] header;
                                try (var stream = java.nio.file.Files.newInputStream(output.toPath())) { header=stream.readNBytes(44); }
                                boolean valid=header.length==44 && output.length()>44 && header[0]=='R' && header[1]=='I' && header[2]=='F' && header[3]=='F' && header[8]=='W' && header[9]=='A' && header[10]=='V' && header[11]=='E';
                                if (valid && input.length()==originalSize && input.lastModified()==originalTime) java.nio.file.Files.delete(input.toPath());
                                else failed++;
                            } catch (java.io.IOException e) { failed++; }
                        }
                    }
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
        addRenderableWidget(new FlatButton(panelX+panelWidth-27,panelY+6,20,19,"X",this::onClose));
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
        addRenderableWidget(new FlatButton(panelX + panelWidth - 28, panelY + 39, 22, 20, settingsOpen ? "<" : "gear", () -> { settingsOpen = !settingsOpen; if (settingsOpen) settingsOpened=System.nanoTime(); rebuildWidgets(); }));
        addRenderableWidget(new FlatButton(panelX + panelWidth - right + 6, panelY + 64, right - 12, 20, tr("↓  Convert", "↓  Конвертировать"), () -> { if (!conversionRunning) { conversionStarted=false; rebuildWidgets(); } }));
        addRenderableWidget(new FlatButton(panelX + panelWidth - right + 6, panelY + 88, right - 12, 20, tr("Get sounds", "Скачать звуки"), () -> net.minecraft.client.Minecraft.getInstance().gui.setScreen(new MyInstantsScreen(this,soundsDir))));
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
                    addRenderableWidget(new FlatButton(panelX + panelWidth - right + 6, top + 80, 34, 18, "<", () -> { page = Math.max(0, page - 1); rebuildWidgets(); }));
                    addRenderableWidget(new FlatButton(panelX + panelWidth - right + 44, top + 80, 34, 18, ">", () -> { page++; rebuildWidgets(); }));
                }
            }
        }
        addRenderableWidget(new Timeline(panelX + 15, panelY + panelHeight - 71, panelWidth - 30, 12));
        addRenderableWidget(new FlatButton(panelX + 15, panelY + panelHeight - 37, 28, 25, player.isPaused() ? "play" : "pause", () -> { player.togglePause(); rebuildWidgets(); }));
        addRenderableWidget(new FlatButton(panelX + 48, panelY + panelHeight - 37, 28, 25, "■", () -> { player.stop(); statusMessage = tr("Stopped", "Остановлено"); rebuildWidgets(); }));
        addRenderableWidget(new FlatButton(panelX+panelWidth-79,panelY+panelHeight-37,32,25,player.isOutputToMic()?"mic-on":"mic-off", () -> { player.setOutputToMic(!player.isOutputToMic()); rebuildWidgets(); }));
        addRenderableWidget(new FlatButton(panelX+panelWidth-42,panelY+panelHeight-37,32,25,player.isOutputToHeadphones()?"headphones-on":"headphones-off", () -> { player.setOutputToHeadphones(!player.isOutputToHeadphones()); rebuildWidgets(); }));
        widgetAnimation=1;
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
        widgetAnimation=2;
        if (settingsOpen) {
            for (var child : children()) if (child instanceof AbstractWidget widget) widget.active = false;
            int ox = panelX + panelWidth/2 - 120, oy = panelY + panelHeight/2 - 100;
            addRenderableWidget(new Overlay(ox, oy, 240, 200));
            addRenderableWidget(new FlatButton(ox+208,oy+8,24,18,"X", () -> { settingsOpen=false; rebuildWidgets(); }));
            addRenderableWidget(new FlatButton(ox+8,oy+32,224,18,tr("Mic: ", "Микрофон: ") + (player.isOutputToMic()?tr("ON","ВКЛ"):tr("OFF","ВЫКЛ")), () -> { player.setOutputToMic(!player.isOutputToMic()); rebuildWidgets(); }));
            addRenderableWidget(new FlatButton(ox+8,oy+54,224,18,tr("Headphones: ", "Наушники: ") + (player.isOutputToHeadphones()?tr("ON","ВКЛ"):tr("OFF","ВЫКЛ")), () -> { player.setOutputToHeadphones(!player.isOutputToHeadphones()); rebuildWidgets(); }));
            addRenderableWidget(new FlatButton(ox+8,oy+76,108,18,"-5 dB", () -> { player.setGainDb(player.getGainDb()-5); rebuildWidgets(); }));
            addRenderableWidget(new FlatButton(ox+124,oy+76,108,18,"+5 dB", () -> { player.setGainDb(player.getGainDb()+5); rebuildWidgets(); }));
            addRenderableWidget(new FlatButton(ox+8,oy+99,108,18,String.format(Locale.ROOT,tr("Gain: %+.0f dB", "Громкость: %+.0f дБ"),player.getGainDb()), () -> {}));
            addRenderableWidget(new FlatButton(ox+8,oy+122,224,18,tr("Language: English", "Язык: Русский"), () -> { russian=!russian; saveLanguage(); rebuildWidgets(); }));
            addRenderableWidget(new FlatButton(ox+8,oy+145,224,18,tr("Theme: ", "Тема: ")+THEMES[themeIndex], () -> { themeIndex=(themeIndex+1)%THEMES.length; saveTheme(); rebuildWidgets(); }));
            addRenderableWidget(new FlatButton(ox+8,oy+168,108,18,tr("Animations", "Анимации")+": "+(animations?tr("ON","ВКЛ"):tr("OFF","ВЫКЛ")), () -> { animations=!animations; saveAnimations(); rebuildWidgets(); }));
            addRenderableWidget(new FlatButton(ox+124,oy+168,108,18,tr("Mini player", "Мини-плеер"), () -> { settingsOpen=false; dialog="mini"; rebuildWidgets(); }));
            addRenderableWidget(new FlatButton(ox+124,oy+99,108,18,tr("Key bindings", "Клавиши"), () -> { settingsOpen=false; dialog="bindings"; rebuildWidgets(); }));
        }

        widgetAnimation=0;
        if (!dialog.isEmpty() || waitingForKey != null) {
            for (var child : children()) if (child instanceof AbstractWidget widget) widget.active=false;
            int ox=panelX+panelWidth/2-120, oy=panelY+panelHeight/2-70;
            addRenderableWidget(new Overlay(ox,oy,240,168));
            addRenderableWidget(new FlatButton(ox+208,oy+6,24,18,"X", () -> { dialog=""; waitingForKey=null; actionFile=null; rebuildWidgets(); }));
            if (waitingForKey != null) {
                addRenderableWidget(new FlatButton(ox+10,oy+46,220,20,tr("Press key (Esc cancels)", "Нажмите клавишу (Esc — отмена)"), () -> {}));
            } else if (dialog.equals("mini")) {
                addRenderableWidget(new FlatButton(ox+10,oy+33,220,20,tr("Background: ","Фон: ")+(MiniPlayer.transparent()?tr("Transparent","Прозрачный"):tr("Opaque","Непрозрачный")), () -> { MiniPlayer.toggleTransparency(); rebuildWidgets(); }));
                addRenderableWidget(new FlatButton(ox+10,oy+58,220,20,tr("Theme: ","Тема: ")+MiniPlayer.themeName(), () -> { MiniPlayer.nextTheme(); rebuildWidgets(); }));
                addRenderableWidget(new FlatButton(ox+10,oy+83,220,20,tr("Position: ","Положение: ")+MiniPlayer.cornerName(russian), () -> { MiniPlayer.nextCorner(); rebuildWidgets(); }));
            } else if (dialog.equals("bindings")) {
                String[] labels={tr("Open soundpad","Открыть soundpad"),tr("Pause / resume","Пауза / играть"), tr("Stop","Стоп"), tr("Restart","С начала")}; String[] ids={"@open","@pause","@stop","@restart"};
                for (int i=0;i<ids.length;i++) { String id=ids[i]; int y=oy+25+i*19;
                    Integer key=SoundpadBindings.get().keys.get(id);
                    addRenderableWidget(new FlatButton(ox+10,y,220,16,labels[i]+": "+(key==null?tr("unbound","не назначено"):key), () -> { waitingForKey=id; rebuildWidgets(); }));
                }
                addRenderableWidget(new FlatButton(ox+10,oy+104,220,18,tr("Clear all bindings", "Сбросить клавиши"), () -> { SoundpadBindings.get().keys.clear(); SoundpadBindings.get().save(); rebuildWidgets(); }));
            } else if (dialog.equals("colors") && actionFile != null) {
                int[] palette={0xFF313955,0xFF70475C,0xFF466B63,0xFF77613E,0xFF574C7A,0xFF8D4851,0xFF386C8C,0xFF71864D};
                for (int i=0;i<palette.length;i++) { int color=palette[i], x=ox+16+(i%4)*53, y=oy+38+(i/4)*32;
                    addRenderableWidget(new FlatButton(x,y,45,24,"", () -> { colors.put(actionFile.getName(),color); saveColors(); actionFile=null; dialog=""; rebuildWidgets(); }) {
                        @Override protected void extractWidgetRenderState(GuiGraphicsExtractor g,int mx,int my,float delta) { g.fill(getX(),getY(),getRight(),getBottom(),color); if (isHoveredOrFocused()) g.fill(getX(),getBottom()-2,getRight(),getBottom(),0xFFFFFFFF); }
                    });
                }
            } else if (dialog.equals("actions") && actionFile != null) {
                addRenderableWidget(new FlatButton(ox+10,oy+136,105,18,tr("Blocks...","Блоки..."), () -> net.minecraft.client.Minecraft.getInstance().gui.setScreen(new SoundpadObjectScreen(this, actionFile, false))));
                addRenderableWidget(new FlatButton(ox+125,oy+136,105,18,tr("Tools...","Инструменты..."), () -> net.minecraft.client.Minecraft.getInstance().gui.setScreen(new SoundpadObjectScreen(this, actionFile, true))));
                String[] labels={tr("While eating","Во время поедания"),tr("Finish eating","Конец еды"), tr("Jump","Прыжок"), tr("Land","Приземление"), tr("Damage","Урон"), tr("Death","Смерть")}; String[] ids={"eat_start","eat","jump","land","damage","death"};
                for (int i=0;i<ids.length;i++) { String id=ids[i]; int y=oy+22+i*18;
                    boolean assigned=actionFile.getName().equals(SoundpadBindings.get().actions.get(id));
                    addRenderableWidget(new FlatButton(ox+10,y,220,16,labels[i]+(assigned?tr(" [ON]"," [ВКЛ]"):""), () -> {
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
        float opening=screenProgress();
        g.pose().pushMatrix();
        g.pose().translate(0, (1f-opening)*14f);
        int sidebar = Math.max(74, panelWidth * 17 / 100), right = Math.max(100, panelWidth * 21 / 100);
        int split = panelX + panelWidth - right, listBottom = panelY + panelHeight - 85;
        g.fill(0, 0, width, height, 0x85000000);
        for (int row=0;row<panelHeight;row++) {
            float t=panelHeight<=1?0:(float)row/(panelHeight-1);
            int col=themeIndex==0?panelColor():mix(mix(0xff171a22,THEME_START[themeIndex],0.24f),mix(0xff171a22,THEME_END[themeIndex],0.24f),t);
            int edge=Math.min(row,panelHeight-1-row);
            int inset=edge<1?7:edge<2?5:edge<4?3:edge<6?2:edge<8?1:0;
            g.fill(panelX+inset,panelY+row,panelX+panelWidth-inset,panelY+row+1,col);
        }
        gradient(g,panelX+7,panelY,panelWidth-14,3);
        g.fill(panelX+3, panelY+3, panelX+panelWidth-3, panelY+8, headerColor());
        g.fill(panelX, panelY+8, panelX+panelWidth, panelY+31, headerColor());
        g.fill(panelX, panelY+31, split, panelY+33, buttonColor());
        g.fill(panelX, panelY+51, split, panelY+53, buttonColor());
        g.fill(panelX+sidebar, panelY+31, panelX+sidebar+2, listBottom, buttonColor());
        g.fill(split, panelY+31, split+2, listBottom, buttonColor());
        g.fill(panelX, listBottom, split+2, listBottom+2, buttonColor());
        g.centeredText(font, title, panelX + panelWidth/2, panelY+11, 0xFFF4F5F9);
        g.text(font, tr("Groups", "Группы"), panelX+5, panelY+37, 0xFFCDD2DE);
        g.centeredText(font, Component.literal(tr("Tracks", "Треки")), panelX+sidebar+(split-panelX-sidebar)/2, panelY+37, 0xFFCDD2DE);
        String info = player.isPlaying() ? String.format(Locale.ROOT, "%d:%02d / %d:%02d  %s", player.getPositionSeconds()/60, player.getPositionSeconds()%60, player.getDurationSeconds()/60, player.getDurationSeconds()%60, player.getActiveTrackName()) : statusMessage;
        if (!player.getOutputError().isEmpty()) info = player.getOutputError();
        g.text(font, fitText(info, panelWidth - 30), panelX+15, panelY+panelHeight-55, 0xFFABB5C9);
        super.extractRenderState(g, mx, my, delta);
        if (settingsOpen) {
            int ox=panelX+panelWidth/2-120, oy=panelY+panelHeight/2-100;
            float progress=groupProgress(2);
            g.pose().pushMatrix(); g.pose().translate(0,(1f-progress)*10f);
            g.text(font, tr("Settings", "Настройки"), ox+10, oy+13, fade(0xFFF2F3F8,progress));
            g.centeredText(font, "all rights reserved to StickBuug", ox+120, oy+190, fade(0xFFABB5C9,progress));
            g.pose().popMatrix();
        }
        if (dialog.equals("actions") && actionFile != null && waitingForKey == null) {
            int ox=panelX+panelWidth/2-120, oy=panelY+panelHeight/2-70;
            g.text(font, fitText(actionFile.getName(),190), ox+10,oy+9,0xFFF2F3F8);
        }
        if (opening < 1f) g.fill(panelX,panelY,panelX+panelWidth,panelY+panelHeight,fade(0xff000000,1f-opening));
        g.pose().popMatrix();
    }
    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (waitingForKey != null) {
            if (event.key() != com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE) SoundpadBindings.get().setKey(waitingForKey,event.key());
            waitingForKey=null; rebuildWidgets(); return true;
        }
        return super.keyPressed(event);
    }
    @Override public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        if (screenProgress()<1f || (settingsOpen && groupProgress(2)<1f) || ((contextFile!=null || contextGroup!=null) && groupProgress(1)<1f)) return true;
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
                        contextGroup=group.name; menuOpened=System.nanoTime();
                        contextX=Math.max(panelX,Math.min((int)e.x(),panelX+panelWidth-140));
                        contextY=Math.max(panelY,Math.min((int)e.y(),panelY+panelHeight-58));
                        confirmDelete=false; rebuildWidgets(); return true;
                    }
                    if (child instanceof TrackButton track && track.isMouseOver(e.x(), e.y())) {
                        contextFile = track.file; menuOpened=System.nanoTime();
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
        FlatButton(int x, int y, int w, int h, String label, Runnable action) { super(x,y,w,h,Component.literal(label)); this.action=action; animationGroups.put(this,widgetAnimation); }
        @Override protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
            int group=animationGroups.getOrDefault(this,0); float ap=groupProgress(group);
            g.pose().pushMatrix(); if(group==2) g.pose().translate(0,(1f-ap)*10f);
            MiniPlayer.rounded(g,getX(),getY(),getWidth(),getHeight(),fade(isHoveredOrFocused() ? hoverColor() : (this instanceof TrackButton t ? colors.getOrDefault(t.file.getName(), buttonColor()) : buttonColor()),ap));
            if (isHoveredOrFocused()) g.fill(getX(), getY(), getX()+2, getBottom(), fade(accentColor(),ap));
            String icon = getMessage().getString();
            int cx = getX()+getWidth()/2, cy = getY()+getHeight()/2;
            if (icon.equals("pause")) {
                g.fill(cx-6,cy-6,cx-2,cy+6,0xFFF2F3F8); g.fill(cx+2,cy-6,cx+6,cy+6,0xFFF2F3F8);
            } else if (icon.equals("gear")) {
                g.fill(cx-5,cy-5,cx+5,cy+5,0xFFF2F3F8); g.fill(cx-2,cy-2,cx+2,cy+2,buttonColor());
                g.fill(cx-1,cy-7,cx+1,cy+7,0xFFF2F3F8); g.fill(cx-7,cy-1,cx+7,cy+1,0xFFF2F3F8); g.fill(cx-2,cy-2,cx+2,cy+2,buttonColor());
            } else if (icon.startsWith("mic-")) {
                int ink=fade(0xFFF2F3F8,ap);
                MiniPlayer.rounded(g,cx-3,cy-7,6,10,ink);
                g.fill(cx-6,cy+1,cx-4,cy+4,ink); g.fill(cx+4,cy+1,cx+6,cy+4,ink);
                g.fill(cx-4,cy+4,cx+4,cy+6,ink); g.fill(cx-1,cy+6,cx+1,cy+9,ink);
                if(icon.endsWith("off")) for(int i=0;i<13;i++) g.fill(cx-6+i,cy+6-i,cx-4+i,cy+8-i,0xffff6b6b);
            } else if (icon.startsWith("headphones-")) {
                int ink=fade(0xFFF2F3F8,ap);
                g.fill(cx-5,cy-6,cx+5,cy-4,ink); g.fill(cx-7,cy-4,cx-5,cy+5,ink); g.fill(cx+5,cy-4,cx+7,cy+5,ink);
                g.fill(cx-6,cy+1,cx-3,cy+6,ink); g.fill(cx+3,cy+1,cx+6,cy+6,ink);
                if(icon.endsWith("off")) for(int i=0;i<13;i++) g.fill(cx-6+i,cy+6-i,cx-4+i,cy+8-i,0xffff6b6b);
            } else if (icon.equals("play")) {
                for (int i=0;i<7;i++) g.fill(cx-4+i,cy-(6-i),cx-3+i,cy+(6-i)+1,0xFFF2F3F8);
            } else g.centeredText(font, getMessage(), cx, getY()+(getHeight()-8)/2, fade(0xFFF2F3F8,ap));
            g.pose().popMatrix();
        }
        @Override public void onClick(MouseButtonEvent event, boolean doubleClick) { action.run(); }
        @Override protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
    }
    private class ContextBackground extends AbstractWidget {
        ContextBackground(int x,int y,int w,int h) { super(x,y,w,h,Component.empty()); active=false; }
        @Override protected void extractWidgetRenderState(GuiGraphicsExtractor g,int x,int y,float delta) {
            MiniPlayer.rounded(g,getX(),getY(),getWidth(),getHeight(),fade(surface(0xff151a22,0.20f),groupProgress(1)));
            g.fill(getX(),getY(),getRight(),getY()+2,fade(accentColor(),groupProgress(1)));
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
        Overlay(int x,int y,int w,int h) { super(x,y,w,h,Component.literal("Settings")); active=false; animationGroups.put(this,widgetAnimation); }
        @Override protected void extractWidgetRenderState(GuiGraphicsExtractor g,int x,int y,float d) {
            int group=animationGroups.getOrDefault(this,0); float ap=groupProgress(group);
            g.fill(panelX,panelY,panelX+panelWidth,panelY+panelHeight,fade(0xB0000000,ap));
            g.pose().pushMatrix(); if(group==2) g.pose().translate(0,(1f-ap)*10f);
            MiniPlayer.rounded(g,getX()-2,getY()-2,getWidth()+4,getHeight()+4,fade(accentColor(),ap));
            MiniPlayer.rounded(g,getX(),getY(),getWidth(),getHeight(),fade(headerColor(),ap));
            g.pose().popMatrix();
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
            g.fill(getX(),y-2,getRight(),y+2,buttonColor()); g.fill(getX(),y-2,pos,y+2,accentColor());
            g.fill(pos-2,y-5,pos+2,y+5,0xFFE6E7ED);
        }
    }
}

