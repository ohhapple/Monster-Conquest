package com.ohhapple.monster_conquest.client.gui;

import com.ohhapple.monster_conquest.Monster_conquest;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** 打开单位界面时只绘制该界面，跳过 HUD、其他界面层和渲染后钩子，不修改其他模组配置。 */
@EventBusSubscriber(modid = Monster_conquest.MODID, value = Dist.CLIENT)
public final class UnitScreenGuiIsolation {

    private UnitScreenGuiIsolation() {}

    @SubscribeEvent
    public static void hideHud(RenderGuiEvent.Pre event) {
        if (Minecraft.getInstance().screen instanceof UnitScreen) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public static void isolateScreenRenderPre(ScreenEvent.Render.Pre event) {
        if (Minecraft.getInstance().screen instanceof UnitScreen) {
            event.setCanceled(true);
        }
    }

    /** Render.Post 不能取消，所以在所有后置监听器执行完后再补绘一次，盖住已经写入的遮挡内容。 */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void restoreAfterScreenRenderPost(ScreenEvent.Render.Post event) {
        Screen active = Minecraft.getInstance().screen;
        if (event.getScreen() == active
                && active instanceof UnitScreen unitScreen) {
            unitScreen.render(event.getGuiGraphics(),
                    event.getMouseX(), event.getMouseY(), event.getPartialTick());
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public static void isolateTooltipPre(RenderTooltipEvent.Pre event) {
        if (Minecraft.getInstance().screen instanceof UnitScreen) {
            event.getGraphics().enableScissor(0, 0, 0, 0);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void restoreTooltipPre(RenderTooltipEvent.Pre event) {
        if (Minecraft.getInstance().screen instanceof UnitScreen) {
            event.getGraphics().disableScissor();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void isolateTooltipColor(RenderTooltipEvent.Color event) {
        if (Minecraft.getInstance().screen instanceof UnitScreen) {
            event.getGraphics().enableScissor(0, 0, 0, 0);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void restoreTooltipColor(RenderTooltipEvent.Color event) {
        if (Minecraft.getInstance().screen instanceof UnitScreen) {
            event.getGraphics().disableScissor();
        }
    }
}
