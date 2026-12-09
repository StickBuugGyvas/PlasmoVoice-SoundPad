package com.stickbuug.pvsoundpad.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public final class SoundpadObjectScreen extends Screen {
    private record Choice(String id, String name) {}
    private final SoundpadScreen parent;
    private final File track;
    private final boolean tools;
    private final boolean russian;
    private final net.minecraft.client.resources.language.ClientLanguage names;
    private String tr(String en,String ru) { return russian ? ru : en; }
    private String query="";
    private boolean placement;
    private int page;
    private EditBox search;
    private boolean restoreSearchFocus;
    private int totalPages=1;
    public SoundpadObjectScreen(SoundpadScreen parent, File track, boolean tools) {
        super(Component.literal(tools ? (parent.isRussian()?"Инструменты":"Tools") : (parent.isRussian()?"Блоки":"Blocks")));
        this.parent=parent; this.track=track; this.tools=tools; this.russian=parent.isRussian();
        this.names=net.minecraft.client.resources.language.ClientLanguage.loadFrom(Minecraft.getInstance().getResourceManager(), java.util.List.of("en_us", russian ? "ru_ru" : "en_us"), false);
    }
    private String key(String id) { return (tools?"tool:":placement?"block_place:":"block:")+id; }
    private String translated(Component component) {
        if (component.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text) {
            String key=text.getKey();
            String value=names.getOrDefault(key, "");
            if (value.isEmpty()) value=names.getOrDefault(key.replace("_wall_", "_"), "");
            if (value.isEmpty()) value=names.getOrDefault(key.replace("wall_", ""), "");
            if (!value.isEmpty()) return value;
            return key.substring(key.lastIndexOf('.')+1).replace('_',' ');
        }
        return component.getString();
    }
    private void toggle(String id) {
        var bindings=SoundpadBindings.get(); String key=key(id);
        if(track.getName().equals(bindings.actions.get(key))) bindings.actions.remove(key);
        else bindings.actions.put(key,track.getName());
        bindings.save(); rebuildWidgets();
    }
    @Override protected void init() {
        super.init(); clearWidgets(); int x=width/2-155, y=height/2-110;
        search=addRenderableWidget(new EditBox(font,x,y,270,20,Component.literal(tr("Search", "Поиск"))));
        search.setMaxLength(100); search.setValue(query);
        if (restoreSearchFocus) { setInitialFocus(search); search.moveCursorToEnd(false); restoreSearchFocus=false; }
        addRenderableWidget(SoundpadUi.button(Component.literal("×"), b -> { query=""; page=0; restoreSearchFocus=true; rebuildWidgets(); }).bounds(x+274,y,36,20).build());
        if (!tools) {
            addRenderableWidget(SoundpadUi.button(Component.literal(tr("On break", "При ломании") + (!placement ? " ✓" : "")), b -> { placement=false; page=0; rebuildWidgets(); }).bounds(x,y+24,153,20).build());
            addRenderableWidget(SoundpadUi.button(Component.literal(tr("On placement", "При установке блока") + (placement ? " ✓" : "")), b -> { placement=true; page=0; rebuildWidgets(); }).bounds(x+157,y+24,153,20).build());
        }
        int shift=tools?0:24;
        boolean all=track.getName().equals(SoundpadBindings.get().actions.get(key("*")));
        addRenderableWidget(SoundpadUi.button(Component.literal((tools?tr("All tools","Все инструменты"):tr("All blocks","Все блоки"))+(all?" [ON]":"")), b -> toggle("*")).bounds(x,y+25+shift,310,20).build());
        List<Choice> list=new ArrayList<>(); String filter=query.toLowerCase(Locale.ROOT);
        if(tools) {
            for(var item:BuiltInRegistries.ITEM) {
                ItemStack stack=new ItemStack(item); if(!SoundpadBindings.isTool(stack)) continue;
                String id=BuiltInRegistries.ITEM.getKey(item).toString(); String name=translated(stack.getHoverName());
                if((name+" "+id).toLowerCase(Locale.ROOT).contains(filter)) list.add(new Choice(id,name));
            }
        } else {
            for(var block:BuiltInRegistries.BLOCK) {
                String id=BuiltInRegistries.BLOCK.getKey(block).toString(); String name=translated(block.getName());
                if((name+" "+id).toLowerCase(Locale.ROOT).contains(filter)) list.add(new Choice(id,name));
            }
        }
        list.sort(Comparator.comparing(Choice::name,String.CASE_INSENSITIVE_ORDER));
        int pages=Math.max(1,(list.size()+5)/6); totalPages=pages; page=Math.min(page,pages-1);
        for(int i=page*6;i<Math.min(list.size(),page*6+6);i++) {
            Choice choice=list.get(i); boolean selected=track.getName().equals(SoundpadBindings.get().actions.get(key(choice.id())));
            String label=(selected?"✓ ":"")+choice.name(); while(font.width(label)>295 && label.length()>1) label=label.substring(0,label.length()-1);
            int yy=y+49+shift+(i-page*6)*21;
            addRenderableWidget(SoundpadUi.button(Component.literal(label),b -> toggle(choice.id())).bounds(x,yy,310,19).build());
        }
        addRenderableWidget(SoundpadUi.button(Component.literal("<"),b -> { page=Math.max(0,page-1); rebuildWidgets(); }).bounds(x,y+177+shift,40,20).build());
        addRenderableWidget(SoundpadUi.button(Component.literal(">"),b -> { page++; rebuildWidgets(); }).bounds(x+44,y+177+shift,40,20).build());
        addRenderableWidget(SoundpadUi.button(Component.literal(tr("Back", "Назад")),b -> onClose()).bounds(x+190,y+177+shift,120,20).build());
    }
    @Override public void tick() {
        super.tick();
        if (search != null && !search.getValue().equals(query)) {
            query=search.getValue(); page=0; restoreSearchFocus=true; rebuildWidgets();
        }
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float delta) {
        SoundpadUi.panel(g,width/2-175,height/2-142,350,tools?252:276); g.centeredText(font,title,width/2,height/2-127,0xffffffff);
        g.centeredText(font,Component.literal((page+1)+" / "+totalPages),width/2,height/2+74+(tools?0:24),0xffaeb8c7);
        super.extractRenderState(g,mx,my,delta);
    }
    @Override public void onClose() { Minecraft.getInstance().gui.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
