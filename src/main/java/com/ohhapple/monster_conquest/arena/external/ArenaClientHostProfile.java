package com.ohhapple.monster_conquest.arena.external;

import net.minecraft.SharedConstants;
import net.minecraft.sounds.SoundSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** 单人竞技托管客户端使用的原版设置。 */
public final class ArenaClientHostProfile {

    public static final int WINDOW_WIDTH = 320;
    public static final int WINDOW_HEIGHT = 240;
    public static final double MUTED_VOLUME = 0.0D;
    public static final int MAX_FPS = 10;
    // 集成服会把这里的客户端视距用于联机玩家，需要与专用子服保持一致。
    public static final int RENDER_DISTANCE = 6;
    public static final int SIMULATION_DISTANCE = 5;
    public static final int MIPMAP_LEVELS = 0;
    public static final double PANORAMA_SPEED = 0.0D;
    public static final int MENU_BLUR = 0;
    public static final int GL_DEBUG_VERBOSITY = 0;

    private ArenaClientHostProfile() {
    }

    static void prepareOptionsFile(Path gameDirectory) throws IOException {
        List<String> options = new ArrayList<>();
        options.add("version:" + SharedConstants.getCurrentVersion()
                .getDataVersion().getVersion());
        options.add("onboardAccessibility:false");
        options.add("skipMultiplayerWarning:true");
        options.add("joinedFirstServer:true");
        options.add("hideBundleTutorial:true");
        options.add("tutorialStep:none");
        options.add("lang:en_us");
        options.add("resourcePacks:[]");
        options.add("incompatibleResourcePacks:[]");
        options.add("fullscreen:false");
        options.add("enableVsync:false");
        options.add("maxFps:" + MAX_FPS);
        options.add("graphicsMode:0");
        options.add("renderDistance:" + RENDER_DISTANCE);
        options.add("simulationDistance:" + SIMULATION_DISTANCE);
        options.add("particles:2");
        options.add("renderClouds:\"false\"");
        options.add("entityShadows:false");
        options.add("bobView:false");
        options.add("ao:false");
        options.add("mipmapLevels:" + MIPMAP_LEVELS);
        options.add("glDebugVerbosity:" + GL_DEBUG_VERBOSITY);
        options.add("rawMouseInput:false");
        options.add("autoJump:false");
        options.add("autoSuggestions:false");
        options.add("pauseOnLostFocus:false");
        options.add("narrator:0");
        options.add("narratorHotkey:false");
        options.add("showSubtitles:false");
        options.add("directionalAudio:false");
        options.add("soundDevice:\"\"");
        options.add("realmsNotifications:false");
        options.add("allowServerListing:false");
        options.add("telemetryOptInExtra:false");
        options.add("showAutosaveIndicator:false");
        options.add("menuBackgroundBlurriness:" + MENU_BLUR);
        options.add("panoramaScrollSpeed:" + PANORAMA_SPEED);
        for (SoundSource source : SoundSource.values()) {
            options.add("soundCategory_" + source.getName() + ":"
                    + MUTED_VOLUME);
        }

        Files.createDirectories(gameDirectory);
        Files.writeString(gameDirectory.resolve("options.txt"),
                String.join("\n", options) + "\n",
                StandardCharsets.UTF_8);
    }
}
