package com.ohhapple.monster_conquest.arena.external;

import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Properties;
import java.util.UUID;

/**
 * Coordinates Minecraft EULA acceptance for the arena child server.
 *
 * The child is a separate Minecraft server, so its eula.txt must never be
 * created as an unconditional side effect of preparing its directory. A
 * dedicated main server delegates its already accepted EULA; an integrated
 * single-player world records an explicit confirmation from the local player.
 * A raw eula.txt is not proof of player confirmation because directory
 * preparation must never be able to create consent on the player's behalf.
 */
public final class ArenaEula {

    public static final String EULA_URL = "https://aka.ms/MinecraftEULA";

    private static final String EULA_FILE_NAME = "eula.txt";
    private static final String ACCEPTANCE_FILE_NAME =
            "monster_conquest_arena_eula.properties";
    private static final String CONFIRMATION_SOURCE = "singleplayer-screen";
    private static final String ACCEPTED_EULA =
            "# Arena server EULA acceptance\n"
                    + "# Written only after the required server or player consent was verified.\n"
                    + "eula=true\n";

    private ArenaEula() {
    }

    static Path childDirectory(MinecraftServer mainServer) {
        return mainServer.getServerDirectory().toAbsolutePath().normalize()
                .resolve("monster_conquest/arena_server");
    }

    static boolean hasRecordedSingleplayerAcceptance(Path childDirectory) {
        Path eulaFile = childDirectory.resolve(EULA_FILE_NAME);
        if (!readEulaFileAccepted(eulaFile)) return false;

        Properties acceptance = new Properties();
        Path acceptanceFile = childDirectory.resolve(ACCEPTANCE_FILE_NAME);
        if (!Files.isRegularFile(acceptanceFile)) return false;
        try (InputStream input = Files.newInputStream(acceptanceFile)) {
            acceptance.load(input);
        } catch (IOException exception) {
            return false;
        }

        if (!"true".equalsIgnoreCase(
                acceptance.getProperty("accepted", "").trim())
                || !CONFIRMATION_SOURCE.equals(
                acceptance.getProperty("source", "").trim())
                || !EULA_URL.equals(
                acceptance.getProperty("termsUrl", "").trim())) {
            return false;
        }
        try {
            UUID.fromString(acceptance.getProperty("acceptedBy", "").trim());
            Instant.parse(acceptance.getProperty("acceptedAt", "").trim());
            return true;
        } catch (IllegalArgumentException | DateTimeParseException exception) {
            return false;
        }
    }

    static void recordSingleplayerAcceptance(Path childDirectory, UUID playerId)
            throws IOException {
        Files.createDirectories(childDirectory);
        Properties acceptance = new Properties();
        acceptance.setProperty("accepted", "true");
        acceptance.setProperty("source", CONFIRMATION_SOURCE);
        acceptance.setProperty("acceptedBy", playerId.toString());
        acceptance.setProperty("acceptedAt", Instant.now().toString());
        acceptance.setProperty("termsUrl", EULA_URL);

        Path acceptanceFile = childDirectory.resolve(ACCEPTANCE_FILE_NAME);
        Path temporary = Files.createTempFile(
                childDirectory, ".arena-eula-", ".properties.tmp");
        try {
            try (OutputStream output = Files.newOutputStream(temporary)) {
                acceptance.store(output,
                        "Explicit Monster Conquest arena server EULA confirmation");
            }
            moveReplacing(temporary, acceptanceFile);
        } finally {
            Files.deleteIfExists(temporary);
        }
        writeAcceptedEula(childDirectory);
    }

    /**
     * Applies or verifies the child server's EULA permission immediately
     * before launch. A dedicated server must already have eula=true in its
     * own official eula.txt. An integrated world must have the explicit local
     * player confirmation. Both paths then use the same child write.
     */
    static boolean authorizeChildLaunch(MinecraftServer mainServer,
                                        Path mainDirectory,
                                        Path childDirectory) throws IOException {
        if (mainServer.isDedicatedServer()) {
            return authorizeDedicatedChild(
                    mainDirectory, childDirectory);
        }
        if (!hasRecordedSingleplayerAcceptance(childDirectory)) {
            return false;
        }
        writeAcceptedEula(childDirectory);
        return true;
    }

    static boolean authorizeDedicatedChild(Path mainDirectory,
                                           Path childDirectory)
            throws IOException {
        if (!readEulaFileAccepted(
                mainDirectory.resolve(EULA_FILE_NAME))) {
            return false;
        }
        writeAcceptedEula(childDirectory);
        return true;
    }

    private static void writeAcceptedEula(Path childDirectory) throws IOException {
        Files.createDirectories(childDirectory);
        Path eulaFile = childDirectory.resolve(EULA_FILE_NAME);
        Path temporary = Files.createTempFile(
                childDirectory, ".arena-eula-", ".txt.tmp");
        try {
            Files.writeString(temporary, ACCEPTED_EULA, StandardCharsets.US_ASCII);
            moveReplacing(temporary, eulaFile);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    static boolean readEulaFileAccepted(Path eulaFile) {
        if (!Files.isRegularFile(eulaFile)) return false;
        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(eulaFile)) {
            properties.load(input);
        } catch (IOException exception) {
            return false;
        }
        return Boolean.parseBoolean(
                properties.getProperty("eula", "").trim());
    }

    private static void moveReplacing(Path source, Path target)
            throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
