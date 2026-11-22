package com.vibethema.service;

import static org.junit.jupiter.api.Assertions.*;

import com.vibethema.model.equipment.Weapon;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SystemDataServiceTest {

    @TempDir Path dataDirectory;

    @BeforeEach
    void setUp() throws Exception {
        System.setProperty("vibethema.data.dir", dataDirectory.toString());
    }

    @AfterEach
    void tearDown() {
        System.clearProperty("vibethema.data.dir");
    }

    @Test
    void testIsCoreDataImported() {
        // This test verifies the service logic doesn't crash.
        // It relies on CharmDataService.getUserCharmsPath() which is hardcoded.
        SystemDataService service = new SystemDataService();
        assertDoesNotThrow(service::isCoreDataImported);
    }

    @Test
    void recognizesCoreImportInOfficialSourceLayout() throws Exception {
        Path source = PathService.getOfficialSourcePath("exalted-3e-core");
        SystemDataService service = new SystemDataService();
        SourceManifest.coreBook().writeTo(source);
        writeFile(source.resolve("charms/keywords.json"));
        writeFile(source.resolve("charms/solar/test.json"));
        assertFalse(service.isCoreDataImported());

        for (String file :
                List.of(
                        "charms/martial_arts/test.json",
                        "charms/evocations/test.json",
                        "spells/terrestrial.json",
                        "spells/celestial.json",
                        "spells/solar.json",
                        "merits/merits.json",
                        "anima/anima.json",
                        "equipment/equipment_tags.json",
                        "equipment/armors/test.json")) {
            writeFile(source.resolve(file));
        }
        Path unarmed = source.resolve("equipment/weapons/" + Weapon.UNARMED_ID + ".json");
        Files.createDirectories(unarmed);
        assertFalse(service.isCoreDataImported());
        Files.delete(unarmed);
        writeFile(unarmed);
        assertTrue(service.isCoreDataImported());
    }

    private static void writeFile(Path file) throws Exception {
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{}");
    }
}
