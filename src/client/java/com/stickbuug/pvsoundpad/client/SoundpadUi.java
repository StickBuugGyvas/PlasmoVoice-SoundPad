package com.stickbuug.pvsoundpad.client;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

public final class SoundpadUi {
    private SoundpadUi() {}
    public static Builder button(Component label, Button.OnPress action) { return new Builder(label,action); }
    public static final class Builder {
        private final Component label; private final Button.OnPress action; private int x,y,w,h;
        Builder(Component label,Button.OnPress action){this.label=label;this.action=action;}
        public Builder bounds(int x,int y,int w,int h){this.x=x;this.y=y;this.w=w;this.h=h;return this;}
        public Button build(){return new SoftButton(x,y,w,h,label,action);}
    }
    private static final class SoftButton extends Button {
        SoftButton(int x,int y,int w,int h,Component label,OnPress action){super(x,y,w,h,label,action,DEFAULT_NARRATION);}
        @Override protected void extractContents(GuiGraphicsExtractor g,int mx,int my,float delta){
            MiniPlayer.rounded(g,getX(),getY(),getWidth(),getHeight(),isHoveredOrFocused()?0xFF4C576A:0xFF303743);
            g.centeredText(Minecraft.getInstance().font,getMessage(),getX()+getWidth()/2,getY()+(getHeight()-8)/2,0xFFF5F5F8);
        }
    }
    public static void panel(GuiGraphicsExtractor g,int x,int y,int w,int h){
        g.fill(0,0,g.guiWidth(),g.guiHeight(),0xB0000000);
        MiniPlayer.rounded(g,x,y,w,h,0xF4212630);
        g.fill(x+16,y+1,x+w-16,y+2,0xFF7BA8D5);
    }
}

