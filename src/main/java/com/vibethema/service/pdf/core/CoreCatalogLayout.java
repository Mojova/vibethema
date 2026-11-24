package com.vibethema.service.pdf.core;

import com.vibethema.model.equipment.Weapon;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

final class CoreCatalogLayout {
    private static final List<String> REQUIRED_FILES =
            List.of(
                    "charms/keywords.json",
                    "spells/terrestrial.json",
                    "spells/celestial.json",
                    "spells/solar.json",
                    "merits/merits.json",
                    "anima/anima.json",
                    "equipment/equipment_tags.json",
                    "equipment/weapons/" + Weapon.UNARMED_ID + ".json");
    private static final List<String> REQUIRED_COLLECTIONS =
            List.of(
                    "charms/solar",
                    "charms/martial_arts",
                    "charms/evocations",
                    "equipment/weapons",
                    "equipment/armors");

    static void requireComplete(Path source) throws IOException {
        for (String file : REQUIRED_FILES) {
            Path path = source.resolve(file);
            if (!Files.isRegularFile(path) || Files.size(path) == 0) {
                throw new IOException("Missing Core import data: " + file);
            }
        }
        for (String collection : REQUIRED_COLLECTIONS) {
            try (var files = Files.newDirectoryStream(source.resolve(collection), "*.json")) {
                var entries = files.iterator();
                if (!entries.hasNext()) {
                    throw new IOException("Empty Core import collection: " + collection);
                }
                while (entries.hasNext()) {
                    Path file = entries.next();
                    if (!Files.isRegularFile(file) || Files.size(file) == 0) {
                        throw new IOException("Invalid Core import data: " + file);
                    }
                }
            }
        }
    }

    private CoreCatalogLayout() {}
}
