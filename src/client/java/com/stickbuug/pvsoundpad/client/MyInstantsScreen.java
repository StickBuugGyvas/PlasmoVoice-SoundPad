package com.stickbuug.pvsoundpad.client;

import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.io.File;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

public final class MyInstantsScreen extends Screen {
    private record Result(String name, String slug, URI sound, String extension, String license, String description) {}
    private final SoundpadScreen parent;
    private final File soundsDir;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build();
    private static final SoundpadAudioPlayer PREVIEW = new SoundpadAudioPlayer();
    private volatile boolean closed;
    private List<Result> results=List.of();
    private EditBox search;
    private String query="", status="";
    private int page=1, offset;
    private boolean busy, commons;
    public MyInstantsScreen(SoundpadScreen parent, File soundsDir) {
        super(Component.literal("Myinstants")); this.parent=parent; this.soundsDir=soundsDir; PREVIEW.setOutputToMic(false);
    }
    @Override protected void init() {
        clearWidgets(); int x=width/2-160, y=height/2-110;
        search=addRenderableWidget(new EditBox(font,x,y,220,20,Component.literal("Search"))); search.setMaxLength(100); search.setValue(query);
        addRenderableWidget(SoundpadUi.button(Component.literal("🔎"), b -> { query=search.getValue().trim(); page=1; offset=0; fetch(); }).bounds(x+225,y,40,20).build());
        addRenderableWidget(SoundpadUi.button(Component.literal(commons?"WIKI":"MY"), b -> { commons=!commons; page=1; offset=0; results=List.of(); status=commons?"Wikimedia Commons":"Myinstants"; rebuildWidgets(); }).bounds(x+269,y,51,20).build());
        for (int i=0;i<Math.min(6,results.size()-offset);i++) {
            Result r=results.get(i+offset); int yy=y+27+i*24;
            addRenderableWidget(SoundpadUi.button(Component.literal(fit(r.name(),190)), b -> download(r,true)).bounds(x,yy,200,20).build());
            addRenderableWidget(SoundpadUi.button(Component.literal("▶"), b -> download(r,true)).bounds(x+204,yy,48,20).build());
            addRenderableWidget(SoundpadUi.button(Component.literal("↓"), b -> download(r,false)).bounds(x+256,yy,64,20).build());
        }
        addRenderableWidget(SoundpadUi.button(Component.literal("<"),b -> { if(offset>0) { offset=Math.max(0,offset-6); rebuildWidgets(); } else if(page>1) { page--; offset=0; fetch(); } }).bounds(x,y+176,42,20).build());
        addRenderableWidget(SoundpadUi.button(Component.literal(">"),b -> { if(offset+6<results.size()) { offset+=6; rebuildWidgets(); } else { page++; offset=0; fetch(); } }).bounds(x+46,y+176,42,20).build());
        addRenderableWidget(SoundpadUi.button(Component.literal("Stop / Стоп"),b -> PREVIEW.stop()).bounds(x+92,y+176,106,20).build());
        addRenderableWidget(SoundpadUi.button(Component.literal("Back / Назад"),b -> onClose()).bounds(x+202,y+176,118,20).build());
    }
    private String fit(String text,int max) { while(text.length()>1 && font.width(text)>max) text=text.substring(0,text.length()-1); return text; }
    private void fetch() {
        if (busy) return; busy=true; status="Loading...";
        String encoded=URLEncoder.encode(query,StandardCharsets.UTF_8); int current=page;
        Thread.ofVirtual().start(() -> {
            try {
                String address=commons ? "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrsearch="+encoded+"%20filetype%3Aaudio&gsrnamespace=6&gsrlimit=30&gsroffset="+((current-1)*30)+"&prop=imageinfo&iiprop=url%7Cextmetadata&format=json" : "https://www.myinstants.com/api/v1/instants/?name="+encoded+"&page="+current;
                var req=HttpRequest.newBuilder(URI.create(address)).header("User-Agent","PlasmoVoiceSoundPad/1.0 (https://github.com/StickBuugGyvas/PlasmoVoice-SoundPad)").timeout(Duration.ofSeconds(15)).GET().build();
                var resp=http.send(req,HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode()!=200 || resp.body().length()>1_000_000) throw new IllegalStateException("HTTP "+resp.statusCode());
                var list=new ArrayList<Result>();
                var root=JsonParser.parseString(resp.body()).getAsJsonObject();
                if (commons) {
                    if(root.has("query")) for(var entry:root.getAsJsonObject("query").getAsJsonObject("pages").entrySet()) {
                        var obj=entry.getValue().getAsJsonObject(); if(!obj.has("imageinfo")) continue;
                        var info=obj.getAsJsonArray("imageinfo").get(0).getAsJsonObject(); URI uri=URI.create(info.get("url").getAsString());
                        String path=uri.getPath().toLowerCase(java.util.Locale.ROOT);
                        String extension=path.endsWith(".ogg")?".ogg":path.endsWith(".mp3")?".mp3":path.endsWith(".wav")?".wav":null;
                        if(extension==null || !"https".equals(uri.getScheme()) || !"upload.wikimedia.org".equals(uri.getHost())) continue;
                        String license="Unknown";
                        if(info.has("extmetadata")) { var meta=info.getAsJsonObject("extmetadata"); if(meta.has("LicenseShortName")) license=meta.getAsJsonObject("LicenseShortName").get("value").getAsString(); }
                        list.add(new Result(obj.get("title").getAsString().replaceFirst("^File:",""), "commons-"+obj.get("pageid").getAsString(),uri,extension,license,info.get("descriptionurl").getAsString()));
                    }
                } else for(var item:root.getAsJsonArray("results")) {
                    var obj=item.getAsJsonObject(); URI uri=URI.create(obj.get("sound").getAsString());
                    if (!"https".equalsIgnoreCase(uri.getScheme()) || !"www.myinstants.com".equalsIgnoreCase(uri.getHost())) continue;
                    list.add(new Result(obj.get("name").getAsString(), obj.get("slug").getAsString(),uri,".mp3","Myinstants", "https://www.myinstants.com/instant/"+obj.get("slug").getAsString()+"/"));
                }
                Minecraft.getInstance().execute(() -> { results=list; status=list.isEmpty()?"No results / Нет результатов":""; busy=false; rebuildWidgets(); });
            } catch(Exception e) { Minecraft.getInstance().execute(() -> { status="Error / Ошибка: "+e.getMessage(); busy=false; }); }
        });
    }
    private void download(Result item, boolean listen) {
        if(busy) return; busy=true; status=listen?"Loading...":"Downloading...";
        Thread.ofVirtual().start(() -> {
            java.nio.file.Path temporary=null;
            try {
                var req=HttpRequest.newBuilder(item.sound()).header("User-Agent","PlasmoVoiceSoundPad/1.0 (https://github.com/StickBuugGyvas/PlasmoVoice-SoundPad)").timeout(Duration.ofSeconds(30)).GET().build();
                var resp=http.send(req,HttpResponse.BodyHandlers.ofInputStream());
                if(resp.statusCode()!=200) { resp.body().close(); throw new IllegalStateException("HTTP "+resp.statusCode()); }
                temporary=Files.createTempFile("soundpad-preview-", item.extension());
                try(var in=resp.body(); var out=Files.newOutputStream(temporary)) {
                    byte[] buf=new byte[8192]; int n,total=0;
                    while((n=in.read(buf))!=-1) { total+=n; if(total>10*1024*1024) throw new IllegalStateException("File too large"); out.write(buf,0,n); }
                }
                if(closed) return;
                if(listen) { if(!PREVIEW.playFile(temporary.toFile())) throw new IllegalStateException(PREVIEW.getLastError()); }
                else {
                    Files.createDirectories(soundsDir.toPath());
                    String safe=item.slug().replaceAll("[^a-zA-Z0-9_-]", "_"); if(safe.isEmpty()) throw new IllegalStateException("Invalid name");
                    File output=new File(soundsDir,safe+".wav"); if(output.exists()) throw new IllegalStateException("Already exists");
                    if(!PREVIEW.convertToWav(temporary.toFile(),output)) throw new IllegalStateException(PREVIEW.getLastError());
                    if(!item.license().equals("Myinstants")) {
                        String note="Source: "+item.description()+"\nLicense: "+item.license()+"\nSee source for creator and full attribution requirements.\n";
                        Files.writeString(new File(soundsDir,safe+".source.txt").toPath(),note,StandardCharsets.UTF_8,java.nio.file.StandardOpenOption.CREATE_NEW);
                    }
                }
                Minecraft.getInstance().execute(() -> { status=listen?"▶ "+item.license():"Saved / Сохранено: "+item.license(); busy=false; });
            } catch(Exception e) { Minecraft.getInstance().execute(() -> { status="Error / Ошибка: "+e.getMessage(); busy=false; }); }
            finally { if(temporary!=null) try { Files.deleteIfExists(temporary); } catch(Exception ignored) {} }
        });
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int x,int y,float d) {
        SoundpadUi.panel(g,width/2-180,height/2-142,360,260); g.centeredText(font,title,width/2,height/2-127,0xffffffff);
        g.text(font,fit(status,300),width/2-160,height/2+92,0xffc7d0df); super.extractRenderState(g,x,y,d);
    }
    @Override public void onClose() { closed=true; PREVIEW.stop(); Minecraft.getInstance().gui.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
