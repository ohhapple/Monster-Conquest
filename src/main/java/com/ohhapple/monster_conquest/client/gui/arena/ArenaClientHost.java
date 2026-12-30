package com.ohhapple.monster_conquest.client.gui.arena;

import com.ohhapple.monster_conquest.Monster_conquest;
import com.ohhapple.monster_conquest.arena.external.ArenaClientHostProfile;
import com.ohhapple.monster_conquest.arena.external.ArenaRuntime;
import com.ohhapple.monster_conquest.config.ArenaConfig;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.NarratorStatus;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.lwjgl.glfw.GLFW;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** 单人模式使用的独立竞技客户端。 */
@EventBusSubscriber(modid = Monster_conquest.MODID, value = Dist.CLIENT)
public final class ArenaClientHost {

    private static final String WORLD_ID = "monster_conquest_arena";
    private static final String VOID_WORLD_MARKER =
            ".monster_conquest_void_arena";
    private static final int PUBLISH_RETRY_TICKS = 20;
    private static final int PARENT_CHECK_TICKS = 10;

    private static State state = State.WAITING_FOR_TITLE;
    private static int retryTicks;
    private static int parentCheckTicks;
    private static boolean startupWindowMinimized;

    private ArenaClientHost() {
    }

    private enum State {
        WAITING_FOR_TITLE,
        OPENING_WORLD,
        WAITING_FOR_PLAYER,
        PUBLISHING,
        PUBLISHED,
        STOPPING
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!ArenaRuntime.isArenaClientHost()
                || state == State.STOPPING) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        enforceBackgroundOptions(minecraft);
        minimizeWindowAtStartup(minecraft);
        if (++parentCheckTicks >= PARENT_CHECK_TICKS) {
            parentCheckTicks = 0;
            if (parentMissing()) {
                stop("parent game exited");
                return;
            }
        }
        if (Files.isRegularFile(ArenaRuntime.bridgeDirectory()
                .resolve(ArenaRuntime.STOP_FILE_NAME))) {
            stop("main server requested stop");
            return;
        }
        if (retryTicks > 0) retryTicks--;

        switch (state) {
            case WAITING_FOR_TITLE -> waitForTitle(minecraft);
            case OPENING_WORLD -> waitForServer(minecraft);
            case WAITING_FOR_PLAYER -> waitForPlayer(minecraft);
            case PUBLISHING -> publish(minecraft);
            case PUBLISHED -> {
            }
            case STOPPING -> {
            }
        }
    }

    private static void waitForTitle(Minecraft minecraft) {
        if (minecraft.getOverlay() == null
                && minecraft.screen != null
                && !(minecraft.screen instanceof TitleScreen)
                && minecraft.getSingleplayerServer() == null
                && minecraft.level == null) {
            minecraft.setScreen(new TitleScreen());
            return;
        }
        if (retryTicks > 0
                || minecraft.getSingleplayerServer() != null
                || minecraft.level != null
                || !(minecraft.screen instanceof TitleScreen)) {
            return;
        }
        state = State.OPENING_WORLD;
        Path world = minecraft.gameDirectory.toPath()
                .resolve("saves").resolve(WORLD_ID);
        boolean existingVoidWorld;
        try {
            existingVoidWorld = prepareVoidWorldDirectory(world);
        } catch (Exception exception) {
            Monster_conquest.LOGGER.error(
                    "[ARENA-CLIENT-HOST] Failed to prepare void arena world",
                    exception);
            stop("arena world preparation failure");
            return;
        }
        if (existingVoidWorld) {
            minecraft.createWorldOpenFlows().openWorld(
                    WORLD_ID, () -> {
                        state = State.WAITING_FOR_TITLE;
                        retryTicks = 40;
                    });
        } else {
            var settings = new net.minecraft.world.level.LevelSettings(
                    "Monster Conquest Arena",
                    GameType.SPECTATOR, false, Difficulty.PEACEFUL, true,
                    new GameRules(),
                    net.minecraft.world.level.WorldDataConfiguration.DEFAULT);
            var options = net.minecraft.world.level.levelgen.WorldOptions
                    .defaultWithRandomSeed().withStructures(false);
            minecraft.createWorldOpenFlows().createFreshLevel(
                    WORLD_ID, settings, options,
                    ArenaClientHost::createVoidArenaDimensions,
                    new TitleScreen());
        }
    }

    private static boolean prepareVoidWorldDirectory(Path world)
            throws Exception {
        boolean markedVoid = Files.isRegularFile(
                world.resolve(VOID_WORLD_MARKER));
        boolean hasLevelData = Files.isRegularFile(
                world.resolve("level.dat"));
        if (Files.exists(world) && (!markedVoid || !hasLevelData)) {
            try (var paths = Files.walk(world)) {
                for (Path path : paths.sorted(
                        java.util.Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(path);
                }
            }
            markedVoid = false;
            hasLevelData = false;
        }
        if (!markedVoid) {
            Files.createDirectories(world);
            Files.writeString(world.resolve(VOID_WORLD_MARKER),
                    "1\n", StandardCharsets.US_ASCII);
        }
        return markedVoid && hasLevelData;
    }

    private static WorldDimensions createVoidArenaDimensions(
            RegistryAccess registryAccess) {
        var voidSettings = new FlatLevelGeneratorSettings(
                Optional.<HolderSet<StructureSet>>empty(),
                registryAccess.registryOrThrow(Registries.BIOME)
                        .getHolderOrThrow(Biomes.THE_VOID),
                List.<net.minecraft.core.Holder<PlacedFeature>>of());
        voidSettings.updateLayers();
        WorldDimensions preset = registryAccess
                .registryOrThrow(Registries.WORLD_PRESET)
                .getHolderOrThrow(WorldPresets.FLAT)
                .value().createWorldDimensions();
        return preset.replaceOverworldGenerator(
                registryAccess, new FlatLevelSource(voidSettings));
    }

    private static void waitForServer(Minecraft minecraft) {
        if (minecraft.getSingleplayerServer() != null) {
            state = State.WAITING_FOR_PLAYER;
        }
    }

    private static void waitForPlayer(Minecraft minecraft) {
        IntegratedServer server = minecraft.getSingleplayerServer();
        if (server == null || minecraft.player == null) return;
        if (server.getPlayerList().getPlayer(
                minecraft.player.getUUID()) == null) {
            return;
        }
        if (!server.getPlayerList().isUsingWhitelist()) {
            server.getPlayerList().setUsingWhiteList(true);
        }
        if (retryTicks > 0) return;
        state = State.PUBLISHING;
        if (!server.publishServer(
                GameType.SPECTATOR, false,
                ArenaConfig.arenaServerPort)) {
            state = State.WAITING_FOR_PLAYER;
            retryTicks = PUBLISH_RETRY_TICKS;
        }
    }

    private static void publish(Minecraft minecraft) {
        IntegratedServer server = minecraft.getSingleplayerServer();
        if (server == null) {
            state = State.OPENING_WORLD;
            return;
        }
        if (!server.isPublished()
                || server.getPort() != ArenaConfig.arenaServerPort) {
            return;
        }
        try {
            Path ready = ArenaRuntime.bridgeDirectory()
                    .resolve(ArenaRuntime.READY_FILE_NAME);
            Files.createDirectories(ready.getParent());
            Files.writeString(ready,
                    Integer.toString(server.getPort()),
                    StandardCharsets.US_ASCII);
            state = State.PUBLISHED;
            minimizeWindow(minecraft);
            Monster_conquest.LOGGER.info(
                    "[ARENA-CLIENT-HOST] Published integrated arena world "
                            + "on port {}", server.getPort());
        } catch (Exception exception) {
            Monster_conquest.LOGGER.error(
                    "[ARENA-CLIENT-HOST] Failed to write ready marker",
                    exception);
            stop("ready marker failure");
        }
    }

    private static void minimizeWindowAtStartup(Minecraft minecraft) {
        if (startupWindowMinimized) return;
        startupWindowMinimized = true;
        minimizeWindow(minecraft);
    }

    private static void minimizeWindow(Minecraft minecraft) {
        GLFW.glfwIconifyWindow(minecraft.getWindow().getWindow());
    }

    private static void enforceBackgroundOptions(Minecraft minecraft) {
        Options options = minecraft.options;
        boolean changed = false;

        // 主音量排在第一，先归零会停掉当前所有声道，后面的选项回调也不会再出声。
        for (SoundSource source : SoundSource.values()) {
            changed |= setOption(
                    options.getSoundSourceOptionInstance(source),
                    ArenaClientHostProfile.MUTED_VOLUME);
        }
        changed |= setOption(options.soundDevice(), "");
        changed |= setOption(options.narratorHotkey(), false);
        changed |= setOption(options.narrator(), NarratorStatus.OFF);
        changed |= setOption(options.showSubtitles(), false);
        changed |= setOption(options.directionalAudio(), false);
        if (options.pauseOnLostFocus) {
            options.pauseOnLostFocus = false;
            changed = true;
        }
        changed |= setOption(options.fullscreen(), false);
        changed |= setOption(options.enableVsync(), false);
        changed |= setOption(options.framerateLimit(),
                ArenaClientHostProfile.MAX_FPS);
        boolean graphicsChanged = setOption(
                options.graphicsMode(), GraphicsStatus.FAST);
        changed |= graphicsChanged;
        changed |= setOption(options.renderDistance(),
                ArenaClientHostProfile.RENDER_DISTANCE);
        changed |= setOption(options.simulationDistance(),
                ArenaClientHostProfile.SIMULATION_DISTANCE);
        changed |= setOption(options.particles(), ParticleStatus.MINIMAL);
        changed |= setOption(options.cloudStatus(), CloudStatus.OFF);
        changed |= setOption(options.entityShadows(), false);
        changed |= setOption(options.bobView(), false);
        changed |= setOption(options.ambientOcclusion(), false);
        changed |= setOption(options.mipmapLevels(),
                ArenaClientHostProfile.MIPMAP_LEVELS);
        changed |= setOption(options.panoramaSpeed(),
                ArenaClientHostProfile.PANORAMA_SPEED);
        changed |= setOption(options.menuBackgroundBlurriness(),
                ArenaClientHostProfile.MENU_BLUR);
        changed |= setOption(options.showAutosaveIndicator(), false);
        changed |= setOption(options.rawMouseInput(), false);
        changed |= setOption(options.autoJump(), false);
        changed |= setOption(options.autoSuggestions(), false);
        changed |= setOption(options.realmsNotifications(), false);
        changed |= setOption(options.allowServerListing(), false);
        changed |= setOption(options.telemetryOptInExtra(), false);
        if (!options.hideGui) {
            options.hideGui = true;
            changed = true;
        }
        if (options.onboardAccessibility) {
            options.onboardAccessibility = false;
            changed = true;
        }
        if (!options.skipMultiplayerWarning) {
            options.skipMultiplayerWarning = true;
            changed = true;
        }
        if (!options.joinedFirstServer) {
            options.joinedFirstServer = true;
            changed = true;
        }
        if (!options.hideBundleTutorial) {
            options.hideBundleTutorial = true;
            changed = true;
        }
        if (options.tutorialStep != TutorialSteps.NONE) {
            options.tutorialStep = TutorialSteps.NONE;
            changed = true;
        }
        if (options.glDebugVerbosity
                != ArenaClientHostProfile.GL_DEBUG_VERBOSITY) {
            options.glDebugVerbosity =
                    ArenaClientHostProfile.GL_DEBUG_VERBOSITY;
            changed = true;
        }

        if (!changed) return;
        if (graphicsChanged) {
            minecraft.levelRenderer.allChanged();
        }
        options.save();
        minecraft.getSoundManager().stop();
        Monster_conquest.LOGGER.info(
                "[ARENA-CLIENT-HOST] Enforced isolated background options");
    }

    private static <T> boolean setOption(
            OptionInstance<T> option, T expected) {
        if (Objects.equals(option.get(), expected)) return false;
        option.set(expected);
        return true;
    }

    private static void stop(String reason) {
        if (state == State.STOPPING) return;
        state = State.STOPPING;
        Monster_conquest.LOGGER.info(
                "[ARENA-CLIENT-HOST] Stopping: {}", reason);
        Minecraft minecraft = Minecraft.getInstance();
        IntegratedServer server = minecraft.getSingleplayerServer();
        if (server != null && minecraft.level != null) {
            server.halt(false);
            minecraft.stop();
        } else if (server == null) {
            minecraft.stop();
        } else {
            Runtime.getRuntime().halt(0);
        }
    }

    private static boolean parentMissing() {
        long parentPid = ArenaRuntime.parentPid();
        return parentPid > 0 && ProcessHandle.of(parentPid)
                .map(handle -> !handle.isAlive())
                .orElse(true);
    }
}
