package com.ohhapple.monster_conquest.arena.external;

import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** 复用主进程现有运行时启动竞技子进程。 */
final class ArenaServerRuntime {

    private static final Set<String> CLIENT_VALUE_ARGUMENTS = Set.of(
            "--username", "--version", "--assetsDir", "--assetIndex",
            "--uuid", "--accessToken", "--clientId", "--xuid",
            "--userType", "--versionType", "--width", "--height",
            "--quickPlaySingleplayer", "--quickPlayMultiplayer",
            "--quickPlayRealms", "--server", "--port");
    private static final Logger LOGGER =
            LoggerFactory.getLogger("monster_conquest");

    private ArenaServerRuntime() {
    }

    record LaunchPlan(List<String> command, Path workingDirectory) {
    }

    static LaunchPlan buildLaunchCommand(
            MinecraftServer mainServer, Path childDirectory,
            Path bridgeDirectory, BooleanSupplier active)
            throws IOException, InterruptedException {
        if (mainServer.isDedicatedServer()
                && !ArenaRuntime.isArenaServer()) {
            return buildReusedDedicatedCommand(
                    childDirectory, bridgeDirectory);
        }
        requireActive(active);
        Path workingDirectory = currentWorkingDirectory();
        return new LaunchPlan(
                buildClientHostCommand(
                        childDirectory, bridgeDirectory, workingDirectory),
                childDirectory);
    }

    private static LaunchPlan buildReusedDedicatedCommand(
            Path childDirectory, Path bridgeDirectory) throws IOException {
        Path workingDirectory = currentWorkingDirectory();
        List<String> command = new ArrayList<>();
        command.add(Path.of(System.getProperty("java.home"), "bin",
                isWindows() ? "java.exe" : "java").toString());
        appendParentJvmArguments(
                command, workingDirectory, null);

        String classPath = absoluteClassPath();
        if (!classPath.isBlank()) {
            command.add("-cp");
            command.add(classPath);
        }
        command.add("-Djava.awt.headless=true");
        command.add("-D" + ArenaRuntime.ARENA_SERVER_PROPERTY + "=true");
        command.add("-D" + ArenaRuntime.BRIDGE_DIR_PROPERTY + "="
                + bridgeDirectory.toAbsolutePath().normalize());
        command.add("-D" + ArenaRuntime.PARENT_PID_PROPERTY + "="
                + ProcessHandle.current().pid());

        List<String> mainCommand = currentMainCommand(workingDirectory);
        if (mainCommand.isEmpty()) {
            throw new IOException(
                    "Cannot determine the current BootstrapLauncher command");
        }
        command.addAll(sanitizeLaunchArguments(
                mainCommand, childDirectory, null, workingDirectory));
        LOGGER.info(
                "[ARENA-RUNTIME] Reusing parent dedicated runtime with {}",
                command.getFirst());
        return new LaunchPlan(List.copyOf(command), childDirectory);
    }

    private static List<String> buildClientHostCommand(
            Path childDirectory, Path bridgeDirectory,
            Path workingDirectory) throws IOException {
        List<String> command = new ArrayList<>();
        command.add(Path.of(System.getProperty("java.home"), "bin",
                isWindows() ? "java.exe" : "java").toString());
        appendParentJvmArguments(
                command, workingDirectory, null);
        String classPath = absoluteClassPath();
        if (!classPath.isBlank()) {
            command.add("-cp");
            command.add(classPath);
        }
        command.add("-D" + ArenaRuntime.ARENA_SERVER_PROPERTY + "=true");
        command.add("-D" + ArenaRuntime.ARENA_CLIENT_HOST_PROPERTY + "=true");
        command.add("-D" + ArenaRuntime.BRIDGE_DIR_PROPERTY + "="
                + bridgeDirectory.toAbsolutePath().normalize());
        command.add("-D" + ArenaRuntime.PARENT_PID_PROPERTY + "="
                + ProcessHandle.current().pid());
        List<String> mainCommand = currentMainCommand(workingDirectory);
        command.addAll(sanitizeClientHostArguments(
                mainCommand, childDirectory));
        ArenaClientHostProfile.prepareOptionsFile(childDirectory);
        LOGGER.info(
                "[ARENA-RUNTIME] Launching integrated arena client host");
        return command;
    }

    static List<String> sanitizeLaunchArguments(
            List<String> source, Path childDirectory) throws IOException {
        return sanitizeLaunchArguments(
                source, childDirectory, "forgeserver",
                currentWorkingDirectory());
    }

    static List<String> sanitizeClientHostArguments(
            List<String> source, Path childDirectory) {
        List<String> arguments = new ArrayList<>(source);
        String hostName = ArenaRuntime.CLIENT_HOST_NAME;
        String hostUuid = ArenaRuntime.clientHostId().toString();
        boolean hasGameDir = false;
        boolean hasWidth = false;
        boolean hasHeight = false;
        for (int i = 0; i < arguments.size(); i++) {
            String argument = arguments.get(i);
            if ("--launchTarget".equals(argument)
                    && i + 1 < arguments.size()) {
                arguments.set(++i, "forgeclient");
            } else if ("--gameDir".equals(argument)
                    && i + 1 < arguments.size()) {
                hasGameDir = true;
                arguments.set(++i, childDirectory.toAbsolutePath()
                        .normalize().toString());
            } else if ("--username".equals(argument)
                    && i + 1 < arguments.size()) {
                arguments.set(++i, hostName);
            } else if ("--uuid".equals(argument)
                    && i + 1 < arguments.size()) {
                arguments.set(++i, hostUuid);
            } else if ("--accessToken".equals(argument)
                    && i + 1 < arguments.size()) {
                arguments.set(++i, "0");
            } else if ("--userType".equals(argument)
                    && i + 1 < arguments.size()) {
                arguments.set(++i, "legacy");
            } else if ("--versionType".equals(argument)
                    && i + 1 < arguments.size()) {
                arguments.set(++i, "MonsterConquestArena");
            } else if ("--width".equals(argument)
                    && i + 1 < arguments.size()) {
                hasWidth = true;
                arguments.set(++i, Integer.toString(
                        ArenaClientHostProfile.WINDOW_WIDTH));
            } else if ("--height".equals(argument)
                    && i + 1 < arguments.size()) {
                hasHeight = true;
                arguments.set(++i, Integer.toString(
                        ArenaClientHostProfile.WINDOW_HEIGHT));
            } else if (argument.startsWith("--width=")) {
                hasWidth = true;
                arguments.set(i, "--width="
                        + ArenaClientHostProfile.WINDOW_WIDTH);
            } else if (argument.startsWith("--height=")) {
                hasHeight = true;
                arguments.set(i, "--height="
                        + ArenaClientHostProfile.WINDOW_HEIGHT);
            } else if ("--fullscreen".equals(argument)) {
                arguments.set(i, "");
            } else if ("--clientId".equals(argument)
                    || "--xuid".equals(argument)
                    || "--quickPlaySingleplayer".equals(argument)
                    || "--quickPlayMultiplayer".equals(argument)
                    || "--quickPlayRealms".equals(argument)
                    || "--server".equals(argument)
                    || "--port".equals(argument)) {
                arguments.set(i, "");
                if (i + 1 < arguments.size()) arguments.set(++i, "");
            }
        }
        arguments.removeIf(String::isBlank);
        if (!hasGameDir) {
            int insert = Math.min(arguments.size(), 2);
            arguments.add(insert++, "--gameDir");
            arguments.add(insert, childDirectory.toAbsolutePath()
                    .normalize().toString());
        }
        if (!hasWidth) {
            arguments.add("--width");
            arguments.add(Integer.toString(
                    ArenaClientHostProfile.WINDOW_WIDTH));
        }
        if (!hasHeight) {
            arguments.add("--height");
            arguments.add(Integer.toString(
                    ArenaClientHostProfile.WINDOW_HEIGHT));
        }
        return arguments;
    }

    static List<String> sanitizeLaunchArguments(
            List<String> source, Path childDirectory,
            String launchTarget, Path launchDirectory) throws IOException {
        List<String> arguments = new ArrayList<>(source);
        boolean startsFromArgumentFile = false;
        boolean hasGameDir = false;
        for (int i = 0; i < arguments.size(); i++) {
            String argument = arguments.get(i);
            if (argument.startsWith("@")) {
                Path sourceFile = Path.of(argument.substring(1));
                if (!sourceFile.isAbsolute()) {
                    sourceFile = launchDirectory.resolve(sourceFile);
                }
                sourceFile = sourceFile.toAbsolutePath().normalize();
                arguments.set(i, "@" + prepareServerArgumentFile(
                        sourceFile, childDirectory, launchTarget,
                        launchDirectory));
                startsFromArgumentFile = true;
                hasGameDir = true;
                continue;
            }
            if ("--launchTarget".equals(argument)
                    && i + 1 < arguments.size()
                    && launchTarget != null) {
                arguments.set(++i, launchTarget);
                continue;
            }
            if ("--gameDir".equals(argument)
                    && i + 1 < arguments.size()) {
                hasGameDir = true;
                arguments.set(++i, childDirectory.toString());
                continue;
            }
            if (CLIENT_VALUE_ARGUMENTS.contains(argument)) {
                arguments.set(i, "");
                if (i + 1 < arguments.size()) {
                    arguments.set(++i, "");
                }
            }
        }
        arguments.removeIf(String::isBlank);
        if (!hasGameDir) {
            arguments.add("--gameDir");
            arguments.add(childDirectory.toAbsolutePath()
                    .normalize().toString());
        }
        if (!startsFromArgumentFile
                && !arguments.contains("nogui")) {
            arguments.add("nogui");
        }
        return arguments;
    }

    private static Path prepareServerArgumentFile(
            Path source, Path childDirectory, String launchTarget,
            Path parentDirectory)
            throws IOException {
        if (!Files.isRegularFile(source)) {
            throw new IOException(
                    "Parent launch argument file is unavailable: " + source);
        }
        List<String> lines = new ArrayList<>(
                Files.readAllLines(source, StandardCharsets.UTF_8));
        boolean hasGameDir = false;
        for (int i = 0; i < lines.size(); i++) {
            String value = lines.get(i).trim();
            if ("--launchTarget".equals(value)
                    && i + 1 < lines.size()
                    && launchTarget != null) {
                lines.set(++i, launchTarget);
            } else if ("--gameDir".equals(value)
                    && i + 1 < lines.size()) {
                hasGameDir = true;
                lines.set(++i, childDirectory.toAbsolutePath()
                        .normalize().toString());
            } else if (CLIENT_VALUE_ARGUMENTS.contains(value)) {
                lines.set(i, "");
                if (i + 1 < lines.size()) lines.set(++i, "");
            } else if ("--nogui".equals(value)
                    || "nogui".equals(value)) {
                lines.set(i, "");
            } else if (("-p".equals(value)
                    || "--module-path".equals(value)
                    || "--upgrade-module-path".equals(value)
                    || "-cp".equals(value)
                    || "--class-path".equals(value))
                    && i + 1 < lines.size()) {
                lines.set(i + 1, quoteArgumentFileValue(
                        normalizePathList(
                                lines.get(++i), parentDirectory)));
            } else if (value.startsWith("--module-path=")
                    || value.startsWith("--upgrade-module-path=")
                    || value.startsWith("--class-path=")) {
                int separator = value.indexOf('=');
                lines.set(i, quoteArgumentFileValue(
                        value.substring(0, separator + 1)
                                + normalizePathList(
                                value.substring(separator + 1),
                                parentDirectory)));
            } else if (value.startsWith("-DlibraryDirectory=")) {
                String directory = launchTarget != null
                        ? childDirectory.resolve("libraries")
                        .toAbsolutePath().normalize().toString()
                        : normalizeSinglePath(
                        value.substring("-DlibraryDirectory=".length()),
                        parentDirectory);
                lines.set(i, quoteArgumentFileValue(
                        "-DlibraryDirectory=" + directory));
            } else if (value.startsWith("-DlegacyClassPath=")) {
                lines.set(i, quoteArgumentFileValue(
                        "-DlegacyClassPath=" + normalizePathList(
                                value.substring(
                                        "-DlegacyClassPath=".length()),
                                parentDirectory)));
            }
        }
        lines.removeIf(String::isBlank);
        if (!hasGameDir) {
            lines.add("--gameDir");
            lines.add(childDirectory.toAbsolutePath().normalize().toString());
        }
        lines.add("nogui");
        Files.createDirectories(childDirectory);
        Path target = childDirectory.resolve(
                "arena-server-program-args.txt");
        Files.write(target, lines, StandardCharsets.UTF_8);
        return target.toAbsolutePath().normalize();
    }

    private static String quoteArgumentFileValue(String value) {
        return value.chars().anyMatch(Character::isWhitespace)
                ? "\"" + value + "\""
                : value;
    }

    private static void appendParentJvmArguments(
            List<String> command, Path parentDirectory,
            String libraryDirectoryReplacement) throws IOException {
        List<String> input =
                ManagementFactory.getRuntimeMXBean().getInputArguments();
        for (int i = 0; i < input.size(); i++) {
            String argument = input.get(i);
            if (argument.startsWith("-agentlib:jdwp")
                    || argument.startsWith("-javaagent:")) {
                continue;
            }
            if (("-cp".equals(argument)
                    || "--class-path".equals(argument))
                    && i + 1 < input.size()) {
                i++;
                continue;
            }
            if (("-p".equals(argument)
                    || "--module-path".equals(argument)
                    || "--upgrade-module-path".equals(argument))
                    && i + 1 < input.size()) {
                command.add(argument);
                command.add(normalizePathList(
                        input.get(++i), parentDirectory));
                continue;
            }
            if (argument.startsWith("--module-path=")
                    || argument.startsWith("--upgrade-module-path=")) {
                int separator = argument.indexOf('=');
                command.add(argument.substring(0, separator + 1)
                        + normalizePathList(
                        argument.substring(separator + 1),
                        parentDirectory));
                continue;
            }
            if (argument.startsWith("-DlibraryDirectory=")) {
                String libraryDirectory = libraryDirectoryReplacement != null
                        ? libraryDirectoryReplacement
                        : normalizeSinglePath(
                        argument.substring("-DlibraryDirectory=".length()),
                        parentDirectory);
                command.add("-DlibraryDirectory=" + libraryDirectory);
                continue;
            }
            if (argument.startsWith("-DlegacyClassPath=")) {
                command.add("-DlegacyClassPath=" + normalizePathList(
                        argument.substring(
                                "-DlegacyClassPath=".length()),
                        parentDirectory));
                continue;
            }
            command.add(argument);
        }
    }

    private static String normalizePathList(
            String value, Path parentDirectory) throws IOException {
        String unquoted = stripArgumentQuotes(value);
        if (unquoted.isBlank()) return unquoted;
        List<String> normalized = new ArrayList<>();
        for (String entry : unquoted.split(
                java.util.regex.Pattern.quote(File.pathSeparator))) {
            if (entry.isBlank()) continue;
            normalized.add(normalizeSinglePath(entry, parentDirectory));
        }
        return String.join(File.pathSeparator, normalized);
    }

    private static String normalizeSinglePath(
            String value, Path parentDirectory) throws IOException {
        String unquoted = stripArgumentQuotes(value);
        if (unquoted.endsWith("*")) {
            unquoted = unquoted.substring(0, unquoted.length() - 1);
        }
        Path path = Path.of(unquoted);
        if (!path.isAbsolute()) path = parentDirectory.resolve(path);
        path = path.toAbsolutePath().normalize();
        if (!Files.exists(path)) {
            throw new IOException(
                    "Parent server runtime path does not exist: "
                            + path + " (from '" + value + "')");
        }
        String result = path.toString();
        return value.strip().endsWith("*") ? result + "*" : result;
    }

    private static String stripArgumentQuotes(String value) {
        String result = value.strip();
        if (result.length() >= 2
                && result.startsWith("\"")
                && result.endsWith("\"")) {
            return result.substring(1, result.length() - 1);
        }
        return result;
    }

    private static List<String> currentMainCommand(Path workingDirectory) {
        return combineArgumentFiles(
                splitCommandLine(System.getProperty(
                        "sun.java.command", "")),
                workingDirectory);
    }

    private static Path currentWorkingDirectory() {
        return Path.of(System.getProperty("user.dir"))
                .toAbsolutePath().normalize();
    }

    private static String absoluteClassPath() {
        String separator = java.io.File.pathSeparator;
        String current = System.getProperty("java.class.path", "");
        if (current.isBlank()) return "";
        Path base = Path.of(System.getProperty("user.dir"))
                .toAbsolutePath().normalize();
        StringBuilder result = new StringBuilder();
        for (String entry : current.split(
                java.util.regex.Pattern.quote(separator))) {
            if (entry.isBlank()) continue;
            Path path = Path.of(entry);
            if (!path.isAbsolute()) path = base.resolve(path);
            if (!result.isEmpty()) result.append(separator);
            result.append(path.normalize());
        }
        return result.toString();
    }

    private static List<String> splitCommandLine(String commandLine) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < commandLine.length(); i++) {
            char ch = commandLine.charAt(i);
            if (ch == '"') {
                quoted = !quoted;
            } else if (Character.isWhitespace(ch) && !quoted) {
                if (!current.isEmpty()) {
                    result.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(ch);
            }
        }
        if (!current.isEmpty()) result.add(current.toString());
        return result;
    }

    private static List<String> combineArgumentFiles(
            List<String> arguments, Path baseDirectory) {
        List<String> result = new ArrayList<>(arguments.size());
        for (int i = 0; i < arguments.size(); i++) {
            String argument = arguments.get(i);
            if (!argument.startsWith("@")) {
                result.add(argument);
                continue;
            }
            String value = argument.substring(1);
            int end = i;
            while (!argumentFileExists(value, baseDirectory)
                    && end + 1 < arguments.size()) {
                value += " " + arguments.get(++end);
            }
            result.add("@" + value);
            i = end;
        }
        return result;
    }

    private static boolean argumentFileExists(String value,
                                              Path baseDirectory) {
        try {
            Path path = Path.of(value);
            if (!path.isAbsolute()) path = baseDirectory.resolve(path);
            return Files.isRegularFile(path);
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static void requireActive(BooleanSupplier active)
            throws IOException {
        if (!active.getAsBoolean()) {
            throw new IOException("Arena runtime preparation was canceled");
        }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "")
                .toLowerCase(Locale.ROOT).contains("win");
    }
}
