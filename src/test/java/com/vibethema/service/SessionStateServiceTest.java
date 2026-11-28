package com.vibethema.service;

import static org.junit.jupiter.api.Assertions.*;

import com.vibethema.service.SessionStateService.SessionState;
import com.vibethema.service.SessionStateService.WindowBounds;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SessionStateServiceTest {
    @TempDir Path directory;

    @Test
    void restoresCharacterTabAndWindowAndReplacesThePreviousSession() throws Exception {
        var sessions = new SessionStateService(directory.resolve("config"));
        Path character = Files.createFile(directory.resolve("Väinö Dawn.vbtm"));
        var bounds = new WindowBounds(-1000, 54, 800, 600);
        var previous = new SessionState(character.toString(), "Gameplay", bounds, true);
        sessions.save(previous);

        var reopened = new SessionStateService(directory.resolve("config"));
        assertEquals(previous, reopened.load());
        assertEquals(character.toFile(), reopened.load().characterFile());

        var welcomeScreen = new SessionState(null, null, bounds, false);
        reopened.save(welcomeScreen);
        assertEquals(welcomeScreen, sessions.load());
    }

    @Test
    void ignoresUnavailableCharacterPathsAndStillRestoresWindowBounds() throws Exception {
        var sessions = new SessionStateService(directory);
        Path character = Files.createFile(directory.resolve("Old Name.vbtm"));
        var bounds = new WindowBounds(120, 54, 800, 600);
        sessions.save(new SessionState(character.toString(), "Gameplay", bounds, false));
        Files.move(character, directory.resolve("New Name.vbtm"));

        SessionState restored = sessions.load();
        assertNull(restored.characterFile());
        assertEquals(bounds, restored.windowBounds());
        assertNull(new SessionState("relative.vbtm", "Stats", bounds, false).characterFile());
        assertNull(new SessionState("invalid\0path", "Stats", bounds, false).characterFile());
    }

    @Test
    void handlesMissingAndMalformedSessionFiles() throws Exception {
        var sessions = new SessionStateService(directory);
        var empty = new SessionState(null, null, null, false);
        assertEquals(empty, sessions.load());

        Files.writeString(directory.resolve("session.json"), "{\"windowBounds\":");
        assertEquals(empty, sessions.load());
    }
}
