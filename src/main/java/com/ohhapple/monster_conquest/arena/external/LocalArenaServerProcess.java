package com.ohhapple.monster_conquest.arena.external;

import com.ohhapple.monster_conquest.Monster_conquest;
import com.ohhapple.monster_conquest.config.ArenaConfig;
import net.minecraft.server.MinecraftServer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModFileInfo;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** 主服管理的唯一本地虚空竞技子服进程。 */
public final class LocalArenaServerProcess {

    private static final String SERVER_DIRECTORY = "monster_conquest/arena_server";

    @Nullable private static Process process;
    @Nullable private static Path serverDirectory;
    @Nullable private static Path bridgeDirectory;
    private static boolean stopRequested;
    private static boolean preparing;
    private static long lifecycleGeneration;

    private LocalArenaServerProcess() {
    }

    public static boolean ensureStarted(MinecraftServer mainServer) {
        if (!ArenaConfig.arenaServerEnabled) {
            requestStop();
            return false;
        }
        Path mainDirectory = mainServer.getServerDirectory().toAbsolutePath().normalize();
        long attempt;
        synchronized (LocalArenaServerProcess.class) {
            if (process != null && !process.isAlive()) {
                process = null;
                stopRequested = false;
            }
            if (stopRequested) return false;
            if (process != null && process.isAlive()) return true;
            if (preparing) return false;

            attempt = ++lifecycleGeneration;
            preparing = true;
            serverDirectory = mainDirectory.resolve(SERVER_DIRECTORY);
            bridgeDirectory = mainDirectory.resolve(
                    "monster_conquest/arena_bridge");
        }

        Path childDirectory = serverDirectory;
        Path sharedBridge = bridgeDirectory;
        if (childDirectory == null || sharedBridge == null) return false;
        boolean started = false;
        try {
            Files.deleteIfExists(
                    sharedBridge.resolve(ArenaRuntime.STOP_FILE_NAME));
            if (!ArenaEula.authorizeChildLaunch(
                    mainServer, mainDirectory, childDirectory)) {
                String reason = mainServer.isDedicatedServer()
                        ? "the main dedicated server's EULA is not accepted"
                        : "single-player EULA confirmation is missing";
                Monster_conquest.LOGGER.warn(
                        "[ARENA-EULA] Refusing to start child server: {}",
                        reason);
                return false;
            }
            prepareRuntime(
                    mainServer, mainDirectory, childDirectory, sharedBridge);
            ArenaServerRuntime.LaunchPlan launch =
                    ArenaServerRuntime.buildLaunchCommand(
                    mainServer, childDirectory, sharedBridge,
                    () -> isAttemptActive(attempt));
            synchronized (LocalArenaServerProcess.class) {
                if (!isAttemptActiveLocked(attempt)) return false;
                ProcessBuilder builder = new ProcessBuilder(launch.command());
                builder.directory(launch.workingDirectory().toFile());
                builder.redirectErrorStream(true);
                Files.createDirectories(childDirectory.resolve("logs"));
                builder.redirectOutput(ProcessBuilder.Redirect.appendTo(
                        childDirectory.resolve(
                                "logs/arena-subprocess.log").toFile()));
                process = builder.start();
                preparing = false;
                started = true;
                Monster_conquest.LOGGER.info(
                        "[ARENA-SERVER] Started local child pid={} port={}",
                        process.pid(), ArenaConfig.arenaServerPort);
                return true;
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception exception) {
            if (isAttemptCurrent(attempt)) {
                Monster_conquest.LOGGER.error(
                        "[ARENA-SERVER] Failed to start local child server",
                        exception);
            }
            return false;
        } finally {
            if (!started) {
                synchronized (LocalArenaServerProcess.class) {
                    if (lifecycleGeneration == attempt) {
                        preparing = false;
                        process = null;
                    }
                }
            }
        }
    }

    private static synchronized boolean isAttemptActive(long attempt) {
        return isAttemptActiveLocked(attempt);
    }

    private static synchronized boolean isAttemptCurrent(long attempt) {
        return lifecycleGeneration == attempt;
    }

    private static boolean isAttemptActiveLocked(long attempt) {
        return lifecycleGeneration == attempt
                && preparing
                && !stopRequested;
    }

    public static synchronized boolean isRunning() {
        return process != null && process.isAlive();
    }

    public static synchronized void stop() {
        lifecycleGeneration++;
        preparing = false;
        writeClientHostStop();
        Process current = process;
        process = null;
        stopRequested = false;
        if (current == null || !current.isAlive()) return;
        try {
            current.getOutputStream().write("stop\n".getBytes(StandardCharsets.US_ASCII));
            current.getOutputStream().flush();
        } catch (IOException ignored) {
            current.destroy();
        }
        try {
            if (!current.waitFor(15, TimeUnit.SECONDS)) current.destroyForcibly();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            current.destroyForcibly();
        }
    }

    public static synchronized void requestStop() {
        lifecycleGeneration++;
        preparing = false;
        stopRequested = true;
        writeClientHostStop();
        Process current = process;
        if (current == null || !current.isAlive()) return;
        try {
            current.getOutputStream().write(
                    "stop\n".getBytes(StandardCharsets.US_ASCII));
            current.getOutputStream().flush();
        } catch (IOException exception) {
            current.destroy();
        }
        Thread waiter = new Thread(() -> {
            try {
                if (!current.waitFor(12, TimeUnit.SECONDS)) {
                    current.destroyForcibly();
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                current.destroyForcibly();
            }
        }, "monster-conquest-arena-stop");
        waiter.setDaemon(true);
        waiter.start();
    }

    private static void writeClientHostStop() {
        Path bridge = bridgeDirectory;
        if (bridge == null) return;
        try {
            Files.createDirectories(bridge);
            Files.writeString(
                    bridge.resolve(ArenaRuntime.STOP_FILE_NAME),
                    Long.toString(System.currentTimeMillis()),
                    StandardCharsets.US_ASCII);
        } catch (IOException exception) {
            Monster_conquest.LOGGER.warn(
                    "[ARENA-SERVER] Failed to write client-host stop request",
                    exception);
        }
    }

    @Nullable
    public static Path serverDirectory() {
        return serverDirectory;
    }

    @Nullable
    public static Path bridgeDirectory() {
        return bridgeDirectory;
    }

    private static void prepareRuntime(MinecraftServer mainServer,
                                       Path mainDirectory,
                                       Path childDirectory,
                                       Path bridgeDirectory) throws IOException {
        Files.createDirectories(childDirectory.resolve("mods"));
        Files.createDirectories(childDirectory.resolve("config"));
        Files.createDirectories(childDirectory.resolve(
                "config/monster_conquest"));
        Files.createDirectories(childDirectory.resolve("logs"));
        Files.createDirectories(bridgeDirectory.resolve("requests"));
        Files.writeString(childDirectory.resolve("whitelist.json"), "[]\n",
                StandardCharsets.US_ASCII);
        Path mainArenaConfig = mainDirectory.resolve(
                "config/monster_conquest/arena-common.toml");
        if (Files.isRegularFile(mainArenaConfig)) {
            Files.copy(mainArenaConfig,
                    childDirectory.resolve(
                            "config/monster_conquest/arena-common.toml"),
                    StandardCopyOption.REPLACE_EXISTING);
        }

        boolean onlineMode = mainServer.isDedicatedServer()
                && mainServer.usesAuthentication();
        boolean secureProfile = mainServer.enforceSecureProfile();
        String properties = String.join("\n",
                "accepts-transfers=true",
                "allow-flight=false",
                "allow-nether=false",
                "difficulty=normal",
                "enable-command-block=false",
                "enable-query=false",
                "enable-rcon=false",
                "enable-status=false",
                "enforce-secure-profile=" + secureProfile,
                "gamemode=spectator",
                "generate-structures=false",
                "generator-settings={\"layers\":[],\"biome\":\"minecraft:the_void\",\"features\":false,\"lakes\":false,\"structure_overrides\":[]}",
                "level-name=arena_world",
                "level-type=minecraft:flat",
                "max-players=" + ArenaConfig.arenaMaxPlayers,
                "motd=Monster Conquest Arena",
                "online-mode=" + onlineMode,
                "pvp=false",
                "server-port=" + ArenaConfig.arenaServerPort,
                "simulation-distance=4",
                "spawn-animals=false",
                "spawn-monsters=false",
                "spawn-npcs=false",
                "view-distance=6",
                "");
        Files.writeString(childDirectory.resolve("server.properties"),
                properties, StandardCharsets.UTF_8);

        Path currentModJar = null;
        IModFileInfo modFile = ModList.get().getModFileById(Monster_conquest.MODID);
        if (modFile != null) {
            Path jar = modFile.getFile().getFilePath();
            if (jar != null && Files.isRegularFile(jar)
                    && jar.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar")) {
                currentModJar = jar.toAbsolutePath().normalize();
            }
        }
        List<Path> removedMods = ArenaModDirectorySynchronizer.synchronize(
                mainDirectory, childDirectory, currentModJar);
        for (Path removedMod : removedMods) {
            Monster_conquest.LOGGER.info(
                    "[ARENA-SERVER] Removed stale child mod {}",
                    removedMod);
        }

        // 主服与子服只通过共享桥接目录交换数据。
        Files.createDirectories(bridgeDirectory);
    }

}
