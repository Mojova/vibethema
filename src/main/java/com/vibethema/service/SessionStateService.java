package com.vibethema.service;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Persists the last desktop session independently of character saves. */
public class SessionStateService {
    private static final Logger logger = LoggerFactory.getLogger(SessionStateService.class);
    private final Gson gson = new Gson();
    private final Path sessionFile;

    public SessionStateService() {
        this(PathService.getConfigPath());
    }

    SessionStateService(Path configDirectory) {
        sessionFile = configDirectory.resolve("session.json");
    }

    public record WindowBounds(double x, double y, double width, double height) {
        public boolean isValid() {
            return Double.isFinite(x)
                    && Double.isFinite(y)
                    && Double.isFinite(width)
                    && Double.isFinite(height)
                    && width > 0
                    && height > 0;
        }
    }

    public record SessionState(
            String characterPath,
            String selectedTab,
            WindowBounds windowBounds,
            boolean maximized) {
        public File characterFile() {
            if (characterPath == null || characterPath.isBlank()) return null;
            try {
                Path path = Path.of(characterPath);
                return path.isAbsolute() && Files.isRegularFile(path) ? path.toFile() : null;
            } catch (InvalidPathException ex) {
                return null;
            }
        }
    }

    public SessionState load() {
        if (Files.notExists(sessionFile)) return new SessionState(null, null, null, false);
        try (var reader = Files.newBufferedReader(sessionFile)) {
            SessionState state = gson.fromJson(reader, SessionState.class);
            if (state != null) return state;
        } catch (IOException | JsonParseException ex) {
            logger.warn("Could not read the previous session", ex);
        }
        return new SessionState(null, null, null, false);
    }

    public void save(SessionState state) {
        Path temporary = null;
        try {
            Path directory = Files.createDirectories(sessionFile.getParent());
            temporary = Files.createTempFile(directory, ".session-", ".tmp");
            Files.writeString(temporary, gson.toJson(state));
            try {
                Files.move(
                        temporary,
                        sessionFile,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temporary, sessionFile, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            logger.warn("Could not save the current session", ex);
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException ex) {
                    logger.warn("Could not remove temporary session file", ex);
                }
            }
        }
    }
}
