package com.vibethema.service.pdf;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.vibethema.model.CharacterData;
import com.vibethema.model.ExaltType;
import com.vibethema.model.equipment.Armor;
import com.vibethema.model.equipment.Weapon;
import com.vibethema.model.mystic.Charm;
import com.vibethema.model.mystic.CharmKind;
import com.vibethema.model.mystic.PurchasedCharm;
import com.vibethema.model.mystic.SolarCharm;
import com.vibethema.model.traits.Ability;
import com.vibethema.service.CharmDataService;
import com.vibethema.service.CharmJson;
import com.vibethema.service.DefinitionId;
import com.vibethema.service.EquipmentDataService;
import com.vibethema.service.PdfExtractor;
import com.vibethema.service.SourceManifest;
import com.vibethema.service.pdf.core.CoreSpellExtractor;
import com.vibethema.service.pdf.mse.MseBookImporter;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class PdfImportRegressionTest {
    private static final Logger logger = LoggerFactory.getLogger(PdfImportRegressionTest.class);
    private static final Path DATA_SOURCE = Paths.get("data_source");
    private static final Path CORE_PDF = DATA_SOURCE.resolve("core_book.pdf");
    private static final Path MSE_PDF = DATA_SOURCE.resolve("miracles_of_the_solar_exalted.pdf");
    private static final String SOURCE_ID = SourceManifest.CORE_SOURCE_ID;
    private static final Set<String> RESTORED_BUREAUCRACY_CHARMS =
            Set.of(
                    "Bureau-Rectifying Method",
                    "Bureau-Reforming Kata",
                    "Indolent Official Charm",
                    "Woe-Capturing Web",
                    "Omen-Spawning Beast",
                    "Foul Air of Argument Technique",
                    "Infinitely-Efficient Register",
                    "Taboo-Inflicting Diatribe",
                    "Order-Conferring Action");
    private static final Map<Path, Set<String>> LEGACY_SNAPSHOT_OMISSIONS =
            Map.of(
                    Path.of("charms/solar/bureaucracy.json"), RESTORED_BUREAUCRACY_CHARMS,
                    Path.of("charms/solar/craft.json"), Set.of("Dual Magnus Prana"),
                    Path.of("charms/solar/lore.json"), Set.of("Tome-Rearing Gesture"));
    private static final Path REFERENCE_DIR =
            DATA_SOURCE
                    .resolve("reference")
                    .resolve(SOURCE_ID)
                    .resolve(com.vibethema.service.CharmCollection.VERSION);
    private static final String SORCERY_PAGE_HEADER =
            "M A R T I A L  A R T S  A N D  S O R C E R Y";
    private static final Pattern LEGACY_SPELL_PAGE_BREAK =
            Pattern.compile(
                    "(?m)^(?:(?:"
                            + SORCERY_PAGE_HEADER
                            + ")?\\h*\\R)?EX3\\h*\\R[0-9]{3}\\h*(?:\\R|\\z)");
    private static final Pattern SPELL_PAGE_FURNITURE =
            Pattern.compile(
                    "(?m)^\\h*(?:EX3|C H A P T E R  [78]|[0-9]{3}|"
                            + SORCERY_PAGE_HEADER
                            + ")\\h*$");

    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    @Test
    public void testCoreImportRegression(@TempDir Path tempDir) throws IOException {
        assumeTrue(Files.isRegularFile(CORE_PDF), () -> "Core PDF is unavailable at " + CORE_PDF);

        logger.info("Running PDF import regression test...");
        PdfExtractor extractor = new PdfExtractor();
        Path source = tempDir.resolve("official").resolve(SOURCE_ID);
        Path staleWeapon = source.resolve("equipment/weapons/obsolete.json");
        Files.createDirectories(staleWeapon.getParent());
        Files.writeString(staleWeapon, "{}");

        // Reimport over a catalog containing an old definition.
        extractor.importBook(
                CORE_PDF,
                SOURCE_ID,
                source.getParent(),
                progress -> {
                    // Log progress occasionally
                    if (progress % 0.2 < 0.01)
                        logger.info("Extraction progress: {}%", (int) (progress * 100));
                });

        assertFalse(Files.exists(staleWeapon));
        assertEyeOfTheUnconqueredSunPrerequisite(source);
        assertRestoredBureaucracyCharms(source);
        assertMultiAbilityCharms(source);
        assertCharmDescriptionCleanup(source);
        assertEquipmentTags(source);
        assertWeaponTemplates(source);
        assertArmorTemplates(source);
        assertNamedArtifacts(source);
        assertEquipmentCatalogLoads(tempDir);
        assertSpellMetadata(source);
        var anima =
                JsonParser.parseString(Files.readString(source.resolve("anima/anima.json")))
                        .getAsJsonObject();
        assertEquals(SOURCE_ID, anima.get("sourceId").getAsString());
        assertEquals(7, anima.getAsJsonArray("animaAbilities").size());
        assertEquals(
                4,
                anima.getAsJsonArray("animaAbilities")
                        .get(1)
                        .getAsJsonObject()
                        .getAsJsonArray("levels")
                        .size());
        assertTrue(
                charmDescription(source, "martial_arts/snake-style", "Essence Venom Strike")
                        .startsWith("Distilling her killing intent"));
        assertFalse(
                charmDescription(source, "martial_arts/snake-style", "Essence Venom Strike")
                        .contains("Armor:"));
        assertNotNull(
                charmDescription(
                        source,
                        "martial_arts/silver-voiced-nightingale-style",
                        "Shattering Discord Cacophony"));
        assertNotNull(
                charmDescription(
                        source,
                        "martial_arts/dreaming-pearl-courtesan-style",
                        "Invoking the Chimera’s Coils"));
        assertTrue(
                charmDescription(source, "resistance", "Diamond-Body Prana")
                        .contains("(Stamina + Resistance)"));
        assertTrue(
                charmDescription(source, "resistance", "Spirit Strengthens the Skin")
                        .contains("withering-only magic"));
        String keywordText = Files.readString(source.resolve("charms/keywords.json"));
        assertFalse(keywordText.contains("pre- requisites"));
        assertFalse(keywordText.contains("non-Integri- ty"));

        // Exact snapshots are versioned independently of earlier, incompatible output layouts.
        // Always run the semantic extraction checks above, even without current-format snapshots.
        if (!Files.isDirectory(REFERENCE_DIR)) {
            logger.warn(
                    "Current-format reference snapshots are unavailable at {}; semantic import"
                            + " checks passed, exact snapshot comparison was not run.",
                    REFERENCE_DIR);
            return;
        }

        Set<Path> expected = jsonPaths(REFERENCE_DIR);
        assertEquals(expected, jsonPaths(source), "Catalog files must match the reference");
        for (Path relative : expected) {
            assertJsonEquals(REFERENCE_DIR.resolve(relative), source.resolve(relative));
        }
    }

    @Test
    void testMiraclesImportRegression(@TempDir Path tempDir) throws IOException {
        assumeTrue(
                Files.isRegularFile(CORE_PDF) && Files.isRegularFile(MSE_PDF),
                "Both local PDFs are needed for the Miracles import");
        Path root = tempDir.resolve("official");
        var extractor = new PdfExtractor();
        extractor.importBook(CORE_PDF, SOURCE_ID, root, null);
        extractor.importBook(MSE_PDF, MseBookImporter.SOURCE_ID, root, null);
        assertTrue(extractor.isInstalled(MseBookImporter.SOURCE_ID, root));

        Path imported = root.resolve(MseBookImporter.SOURCE_ID);
        Path core = root.resolve(SOURCE_ID);
        assertMiraclesCatalog(loadSolarCharms(imported), loadSolarCharms(core));
        var keywords =
                JsonParser.parseString(Files.readString(imported.resolve("charms/keywords.json")))
                        .getAsJsonArray();
        assertEquals(1, keywords.size());
        var apocryphal = keywords.get(0).getAsJsonObject();
        assertEquals("Apocryphal", apocryphal.get("name").getAsString());
        assertTrue(
                apocryphal
                        .get("description")
                        .getAsString()
                        .endsWith("an actual Charm of the Solar Exalted."));

        var ids =
                loadSolarCharms(imported).values().stream()
                        .map(Charm::getId)
                        .collect(Collectors.toSet());
        extractor.importBook(MSE_PDF, MseBookImporter.SOURCE_ID, root, null);
        assertEquals(
                ids,
                loadSolarCharms(imported).values().stream()
                        .map(Charm::getId)
                        .collect(Collectors.toSet()));

        Path reference =
                DATA_SOURCE
                        .resolve("reference")
                        .resolve(MseBookImporter.SOURCE_ID)
                        .resolve(com.vibethema.service.CharmCollection.VERSION);
        if (Files.isDirectory(reference)) {
            var expected = jsonPaths(reference);
            assertEquals(expected, jsonPaths(imported));
            for (Path relative : expected)
                assertJsonEquals(reference.resolve(relative), imported.resolve(relative));
        }
    }

    private void assertRestoredBureaucracyCharms(Path core) throws IOException {
        var charms = new CharmJson().read(core.resolve("charms/solar/bureaucracy.json")).charms;
        var restored =
                charms.stream()
                        .filter(c -> RESTORED_BUREAUCRACY_CHARMS.contains(c.getName()))
                        .toList();
        assertEquals(
                RESTORED_BUREAUCRACY_CHARMS,
                restored.stream().map(Charm::getName).collect(Collectors.toSet()));
        for (Charm charm : restored) {
            assertFalse(charm.getFullText().isBlank(), charm.getName());
            assertTrue(
                    charm.getImportWarnings() == null || charm.getImportWarnings().isEmpty(),
                    charm.getName());
        }
    }

    private static void assertMultiAbilityCharms(Path source) throws IOException {
        var charms = loadSolarCharms(source);
        assertCharmMinimumsAndPrerequisites(
                charms,
                "Dual Magnus Prana",
                "Craft",
                5,
                Map.of("Occult", 3),
                5,
                List.of("Terrestrial Circle Sorcery", "Wonder-Forging Genius"));
        assertCharmMinimumsAndPrerequisites(
                charms,
                "Tome-Rearing Gesture",
                "Lore",
                5,
                Map.of("Linguistics", 5),
                3,
                List.of("Wyld-Shaping Technique", "Mind-Scribing Method"));
    }

    private static void assertCharmMinimumsAndPrerequisites(
            Map<String, SolarCharm> charms,
            String name,
            String ability,
            int minAbility,
            Map<String, Integer> additionalAbilityMinimums,
            int minEssence,
            List<String> prerequisiteNames) {
        SolarCharm charm = charms.get(name);
        assertNotNull(charm, name);
        assertEquals(ability, charm.getAbility());
        assertEquals(minAbility, charm.getMinAbility());
        assertEquals(additionalAbilityMinimums, charm.getAdditionalAbilityMinimums());
        assertEquals(minEssence, charm.getMinEssence());
        assertFalse(charm.getFullText().isBlank(), name);
        assertTrue(charm.getImportWarnings() == null || charm.getImportWarnings().isEmpty(), name);
        assertEquals("allOf", charm.getPrerequisites().getType());
        var prerequisiteIds = new HashSet<String>();
        charm.getPrerequisites().collectCharmIds(prerequisiteIds);
        assertEquals(
                prerequisiteNames.stream()
                        .map(prerequisite -> charms.get(prerequisite).getId())
                        .collect(Collectors.toSet()),
                prerequisiteIds);
    }

    private static Map<String, SolarCharm> loadSolarCharms(Path source) throws IOException {
        var codec = new CharmJson();
        try (Stream<Path> files = Files.list(source.resolve("charms/solar"))) {
            var result = new java.util.HashMap<String, SolarCharm>();
            for (Path file : files.filter(path -> path.toString().endsWith(".json")).toList()) {
                for (Charm charm : codec.read(file).charms) {
                    assertNull(result.put(charm.getName(), (SolarCharm) charm), charm.getName());
                }
            }
            return result;
        }
    }

    private void assertMiraclesCatalog(
            Map<String, SolarCharm> charms, Map<String, SolarCharm> core) {
        assertEquals(83, charms.size());
        assertEquals(
                5,
                charms.values().stream()
                        .filter(c -> c.getKeywords().contains("Apocryphal"))
                        .count());
        var ids = new HashSet<String>();
        core.values().forEach(c -> ids.add(c.getId()));
        var contamination =
                Pattern.compile(
                        "(?i)\\b(?:Backer:|Keywords:|Prerequisite Charms:|Disclaimer:|EX3\\b|The"
                                + " backer\\b)");
        for (SolarCharm charm : charms.values())
            assertTrue(ids.add(charm.getId()), charm.getName());
        for (SolarCharm charm : charms.values()) {
            String description = charm.getFullText();
            assertTrue(description.length() > 100, charm.getName());
            assertTrue(description.endsWith(".") || description.endsWith(".”"), charm.getName());
            assertFalse(contamination.matcher(description).find(), charm.getName());
            String primaryName = charm.getName().split(" \\(", 2)[0];
            assertFalse(description.contains("On " + primaryName), charm.getName());
            if (charm.getPrerequisites() != null) {
                var prerequisites = new HashSet<String>();
                charm.getPrerequisites().collectCharmIds(prerequisites);
                assertTrue(ids.containsAll(prerequisites), charm.getName());
            }
        }

        String armed = charms.get("Armed and Ready Discipline").getFullText();
        assertTrue(armed.startsWith("On each round"));
        assertTrue(
                charms.get("Blade-Turning Body Technique")
                        .getFullText()
                        .endsWith("Diamond-Body Prana."));
        String hanging = charms.get("Hanging Judgment Arc").getFullText();
        assertTrue(hanging.contains("\n\nSpecial activation rules:"));
        assertTrue(
                charms.get("Indelible Spoken Script")
                        .getFullText()
                        .startsWith("The Lawgiver’s words emblazon"));
        assertEquals("Supplemental", charms.get("Fetich-Tracing Eye").getType());
        assertNotNull(charms.get("Victorious Wreath (Against the World Stance)"));

        SolarCharm special =
                charms.get("Hallowed Bond of Night and Flame (Hallowed Soul and Flesh Merging)");
        assertEquals(SolarCharm.SPECIAL_GROUP, special.getAbility());
        assertEquals(3, special.getMinEssence());
        assertTrue(special.isStorytellerApprovalRequired());
        assertTrue(special.getFullText().contains("In any case, the merged Exalt"));
        assertTrue(special.getFullText().endsWith("fall into Initiative Crash."));
        assertEquals(
                core.get("Infinitely-Efficient Register").getId(),
                charms.get("Spectacle-Inciting Order").getPrerequisites().getCharmId());

        var conviction = charms.get("Strength from Conviction Stance").getPrerequisites();
        assertEquals("anyOf", conviction.getType());
        assertEquals("bridgeFromOtherAbility", conviction.getOptions().get(1).getType());
        assertEquals(
                "countFromAbilities",
                charms.get("Death-Daring Maneuver").getPrerequisites().getType());

        var data = new CharacterData();
        data.getAbility(Ability.ARCHERY).set(4);
        data.essenceProperty().set(2);
        SolarCharm hangingCharm = charms.get("Hanging Judgment Arc");
        assertFalse(hangingCharm.isEligible(data));
        grant(data, core.get("Fiery Arrow Attack"));
        assertTrue(hangingCharm.isEligible(data));

        SolarCharm storm = charms.get("Storm-Racing Destrier");
        assertEquals(Map.of("Survival", 3), storm.getAdditionalAbilityMinimums());
        assertEquals(
                Map.of("Survival", 5),
                charms.get("Ash and Storm Aegis").getAdditionalAbilityMinimums());
        data.getAbility(Ability.RIDE).set(3);
        grant(data, core.get("Flashing Thunderbolt Steed"));
        grant(data, core.get("Hardship-Surviving Mendicant Spirit"));
        data.getAbility(Ability.SURVIVAL).set(2);
        assertFalse(storm.isEligible(data));
        data.getAbility(Ability.SURVIVAL).set(3);
        assertTrue(storm.isEligible(data));

        SolarCharm commander = charms.get("Master and Commander Method");
        assertEquals(4, commander.getRepurchaseEssence());
        data.essenceProperty().set(3);
        assertEquals(
                1, com.vibethema.model.logic.CharmPurchaseRules.purchaseLimit(commander, data));
        data.essenceProperty().set(4);
        assertEquals(
                2, com.vibethema.model.logic.CharmPurchaseRules.purchaseLimit(commander, data));
    }

    private static void grant(CharacterData data, Charm charm) {
        data.addCharm(
                new PurchasedCharm(
                        charm.getId(), charm.getName(), charm.getAbility(), charm.getSourceId()));
    }

    private static Set<Path> jsonPaths(Path root) throws IOException {
        try (Stream<Path> stream = Files.walk(root)) {
            return stream.filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".json"))
                    .map(root::relativize)
                    .collect(Collectors.toCollection(TreeSet::new));
        }
    }

    private void assertSpellMetadata(Path source) throws IOException {
        var counts = Map.of("terrestrial", 12, "celestial", 8, "solar", 4);
        boolean foundSummonElemental = false;
        for (var circle : counts.entrySet()) {
            var collection =
                    JsonParser.parseString(
                                    Files.readString(
                                            source.resolve("spells/" + circle.getKey() + ".json")))
                            .getAsJsonObject();
            assertEquals(CoreSpellExtractor.VERSION, collection.get("version").getAsString());
            var spells = collection.getAsJsonArray("spells");
            assertEquals(circle.getValue().intValue(), spells.size(), circle.getKey());
            for (var entry : spells) {
                var spell = entry.getAsJsonObject();
                String name = spell.get("name").getAsString();
                String description = spell.get("description").getAsString();
                String duration = spell.get("duration").getAsString();
                assertFalse(duration.isBlank(), name);
                assertFalse(description.isBlank(), name);
                assertFalse(SPELL_PAGE_FURNITURE.matcher(description).find(), name);
                assertFalse(description.contains("Duration:"), name);
                assertFalse(description.contains("Keywords:"), name);
                if ("Summon Elemental".equals(name)) {
                    foundSummonElemental = true;
                    assertEquals("Instant", duration);
                    assertTrue(spell.getAsJsonArray("keywords").isEmpty());
                    assertTrue(description.startsWith("Drawing and shaping Essence"));
                }
            }
        }
        assertTrue(foundSummonElemental);
    }

    private void assertEquipmentCatalogLoads(Path dataDirectory) {
        String property = "vibethema.data.dir";
        String previousDirectory = System.getProperty(property);
        System.setProperty(property, dataDirectory.toString());
        try {
            var equipment = new EquipmentDataService();
            var weapons = equipment.getGlobalWeapons();
            var armors = equipment.getGlobalArmors();
            assertEquals(76, weapons.size());
            assertEquals(19, armors.size());
            assertNotNull(equipment.loadWeapon(Weapon.UNARMED_ID));
            assertEquals(
                    43, equipment.loadEquipmentTags().values().stream().mapToInt(List::size).sum());

            var equipmentIds = new HashSet<String>();
            weapons.forEach(
                    weapon -> assertTrue(equipmentIds.add(weapon.getId()), weapon.getName()));
            armors.forEach(armor -> assertTrue(equipmentIds.add(armor.getId()), armor.getName()));

            var charms = new CharmDataService();
            var artifactIds = charms.getArtifactIdsWithEvocationCollections();
            assertEquals(10, artifactIds.size());
            assertTrue(equipmentIds.containsAll(artifactIds));
            int evocationCount = 0;
            for (String artifactId : artifactIds) {
                var collection = charms.loadEvocations(artifactId);
                assertFalse(collection.evocations.isEmpty(), collection.artifactName);
                evocationCount += collection.evocations.size();
                for (Charm evocation : collection.evocations) {
                    var prerequisiteIds = new HashSet<String>();
                    evocation.getPrerequisites().collectCharmIds(prerequisiteIds);
                    for (String id : prerequisiteIds) {
                        assertNotNull(
                                charms.findCharmById(id),
                                evocation.getName() + " prerequisite " + id);
                    }
                }
            }
            assertEquals(42, evocationCount);
        } finally {
            if (previousDirectory == null) System.clearProperty(property);
            else System.setProperty(property, previousDirectory);
        }
    }

    private void assertWeaponTemplates(Path source) throws IOException {
        var weapons = new java.util.HashMap<String, Weapon.WeaponData>();
        var counts = new java.util.HashMap<String, Integer>();
        try (var files = Files.list(source.resolve("equipment/weapons"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".json")).toList()) {
                var weapon = gson.fromJson(Files.readString(file), Weapon.WeaponData.class);
                assertNull(weapons.put(weapon.name, weapon), weapon.name);
                assertEquals(weapon.id + ".json", file.getFileName().toString());
                assertNull(weapon.instanceId, weapon.name);
                if (!Weapon.UNARMED_ID.equals(weapon.id)) {
                    assertEquals(SOURCE_ID, weapon.sourceId);
                    assertEquals(
                            DefinitionId.forEquipment(SOURCE_ID, "weapons", weapon.name),
                            weapon.id);
                    assertFalse(weapon.description.isBlank(), weapon.name);
                }
                counts.merge(weapon.type.name() + "/" + weapon.range.name(), 1, Integer::sum);
            }
        }
        assertEquals(
                Map.of(
                        "MORTAL/CLOSE",
                        28,
                        "MORTAL/THROWN",
                        7,
                        "MORTAL/ARCHERY",
                        7,
                        "ARTIFACT/CLOSE",
                        23,
                        "ARTIFACT/THROWN",
                        5,
                        "ARTIFACT/ARCHERY",
                        6),
                counts);
        assertEquals(Weapon.UNARMED_ID, weapons.get("Unarmed").id);
        assertEquals(Weapon.WeaponCategory.HEAVY, weapons.get("Great Sword").category);
        assertTrue(weapons.get("Great Sword").description.endsWith("Cost: ••"));
        assertEquals(Weapon.WeaponRange.THROWN, weapons.get("Shuriken").range);
        assertTrue(weapons.get("Shuriken").tags.contains("Poisonable"));
        assertTrue(weapons.get("Flame Piece").tags.contains("One-Handed"));
        assertEquals(Weapon.WeaponCategory.MEDIUM, weapons.get("Powerbow").category);
        assertEquals(Weapon.WeaponType.ARTIFACT, weapons.get("Slayer Khatar").type);
        assertTrue(weapons.get("Direlance").tags.contains("Two-Handed when on foot"));
    }

    private void assertArmorTemplates(Path source) throws IOException {
        var armors = new java.util.HashMap<String, Armor.ArmorData>();
        var counts = new java.util.HashMap<String, Integer>();
        try (var files = Files.list(source.resolve("equipment/armors"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".json")).toList()) {
                var armor = gson.fromJson(Files.readString(file), Armor.ArmorData.class);
                assertNull(armors.put(armor.type.name() + "/" + armor.name, armor), armor.name);
                assertEquals(armor.id + ".json", file.getFileName().toString());
                assertEquals(SOURCE_ID, armor.sourceId);
                assertNull(armor.instanceId, armor.name);
                assertFalse(armor.description.isBlank(), armor.name);
                assertFalse(armor.tags.contains("None"), armor.name);
                counts.merge(armor.type.name() + "/" + armor.weight.name(), 1, Integer::sum);
            }
        }
        assertEquals(
                Map.of(
                        "MORTAL/LIGHT",
                        3,
                        "MORTAL/MEDIUM",
                        4,
                        "MORTAL/HEAVY",
                        2,
                        "ARTIFACT/LIGHT",
                        4,
                        "ARTIFACT/MEDIUM",
                        3,
                        "ARTIFACT/HEAVY",
                        3),
                counts);

        var mundane = armors.get("MORTAL/Reinforced Breastplate");
        var artifact = armors.get("ARTIFACT/Reinforced Breastplate");
        assertNotEquals(mundane.id, artifact.id);
        assertEquals(Armor.ArmorWeight.MEDIUM, mundane.weight);
        assertEquals(Armor.ArmorWeight.HEAVY, artifact.weight);
        assertEquals(List.of("Concealable"), armors.get("MORTAL/Chain Shirt").tags);
        assertEquals(List.of("Silent", "Special"), armors.get("ARTIFACT/Silken Armor").tags);
        assertTrue(armors.get("MORTAL/Buff Jacket").description.endsWith("Cost: •"));
        assertTrue(armors.get("ARTIFACT/Articulated Plate").description.endsWith("divine patron."));
    }

    private void assertNamedArtifacts(Path source) throws IOException {
        Map<String, Integer> counts =
                Map.of(
                        "Beloved Adorei",
                        5,
                        "Brilliant Sentinel",
                        3,
                        "Moonlit Huntress",
                        1,
                        "Shining Ice Mirror",
                        4,
                        "Spring Razor",
                        5,
                        "Freedom’s Cadence",
                        5,
                        "Orichalcum Hunting Hawk",
                        5,
                        "Dauntless",
                        4,
                        "Black Wind",
                        5,
                        "Volcano Cutter",
                        5);
        var ratings =
                Map.of(
                        "Beloved Adorei",
                        3,
                        "Brilliant Sentinel",
                        3,
                        "Moonlit Huntress",
                        3,
                        "Shining Ice Mirror",
                        3,
                        "Spring Razor",
                        3,
                        "Freedom’s Cadence",
                        4,
                        "Orichalcum Hunting Hawk",
                        4,
                        "Dauntless",
                        5,
                        "Black Wind",
                        5,
                        "Volcano Cutter",
                        5);
        String monkeyLeapId =
                DefinitionId.forCharm(
                        SOURCE_ID,
                        CharmKind.EXALTED,
                        ExaltType.SOLAR,
                        "Monkey Leap Technique",
                        "Athletics");
        var actual = new java.util.HashMap<String, Integer>();
        var codec = new CharmJson();
        try (var files = Files.list(source.resolve("charms/evocations"))) {
            for (Path path : files.toList()) {
                var tree = codec.read(path);
                assertEquals(CharmKind.EVOCATION, tree.kind);
                assertEquals(SOURCE_ID, tree.sourceId);
                actual.put(tree.artifactName, tree.charms.size());
                Path weapon = source.resolve("equipment/weapons").resolve(path.getFileName());
                Path armor = source.resolve("equipment/armors").resolve(path.getFileName());
                assertNotEquals(Files.exists(weapon), Files.exists(armor));
                var equipment =
                        JsonParser.parseString(
                                        Files.readString(Files.exists(weapon) ? weapon : armor))
                                .getAsJsonObject();
                assertEquals(tree.artifactId, equipment.get("id").getAsString());
                assertEquals(tree.artifactName, equipment.get("name").getAsString());
                assertEquals("ARTIFACT", equipment.get("type").getAsString());
                assertEquals(
                        ratings.get(tree.artifactName).intValue(),
                        equipment.get("artifactRating").getAsInt());
                var ids = new java.util.HashSet<String>();
                tree.charms.forEach(charm -> assertTrue(ids.add(charm.getId())));
                for (var charm : tree.charms) {
                    assertFalse(charm.getFullText().isBlank());
                    assertFalse(charm.getFullText().contains("THE QUEST TO RESURRECT"));
                    if (charm.getName().equals("Dawn of a Hundred Rebukes")) {
                        String[] paragraphs = charm.getFullText().split("\n\n");
                        assertEquals(4, paragraphs.length);
                        assertTrue(paragraphs[1].startsWith("If the gambit is successful"));
                        assertTrue(paragraphs[2].startsWith("This effect only lasts"));
                        assertTrue(paragraphs[3].startsWith("Using this Charm"));
                    }
                    if (charm.getName().equals("Life-Drinking Resurgence")) {
                        assertTrue(charm.getFullText().contains("creates two blood blades"));
                    }
                    var references = new java.util.HashSet<String>();
                    charm.getPrerequisites().collectCharmIds(references);
                    if (charm.getName().equals("Orichalcum Wings Elevation")) {
                        assertEquals(java.util.Set.of(monkeyLeapId), references);
                    } else {
                        assertTrue(ids.containsAll(references), charm.getName());
                    }
                }
            }
        }
        assertEquals(counts, actual);
    }

    private void assertEquipmentTags(Path source) throws IOException {
        var tags =
                JsonParser.parseString(
                                Files.readString(source.resolve("equipment/equipment_tags.json")))
                        .getAsJsonObject();
        assertTagNames(
                tags,
                "melee",
                "Balanced, Bashing, Brawl, Chopping, Disarming, Flexible, Improvised, Grappling,"
                        + " Lethal, Martial Arts, Melee, Natural, Piercing, Reaching, Shield,"
                        + " Smashing, Thrown, Two-Handed, Worn");
        assertTagNames(
                tags,
                "thrown",
                "Bashing, Concealable, Cutting, Lethal, Mounted, Poisonable, Special, Subtle,"
                        + " Thrown");
        assertTagNames(
                tags,
                "archery",
                "Archery, Bashing, Concealable, Crossbow, Flame, Lethal, Mounted, One-Handed,"
                        + " Piercing, Powerful, Slow, Special");
        assertTagNames(tags, "armor", "Buoyant, Concealable, Silent");

        var melee = tags.getAsJsonArray("melee");
        String chopping = melee.get(3).getAsJsonObject().get("description").getAsString();
        assertTrue(chopping.contains("Defense until the attacker’s next turn"));
        assertTrue(chopping.endsWith("such as axes and chopping swords."));
        String worn = melee.get(18).getAsJsonObject().get("description").getAsString();
        assertTrue(worn.endsWith("weapon with the worn tag takes an action."));
    }

    private void assertTagNames(JsonObject tags, String category, String expectedNames) {
        assertEquals(
                List.of(expectedNames.split(", ")),
                tags.getAsJsonArray(category).asList().stream()
                        .map(tag -> tag.getAsJsonObject().get("name").getAsString())
                        .toList(),
                category);
    }

    private void assertCharmDescriptionCleanup(Path importedSource) throws IOException {
        String whirlingBrush =
                charmDescription(importedSource, "linguistics", "Whirling Brush Method");
        assertFalse(whirlingBrush.contains("WRITTEN VS. SPOKEN EFFECTS"));
        assertTrue(whirlingBrush.contains("perfectly transcribe a rapid conversation"));

        assertTrue(
                charmDescription(importedSource, "stealth", "Perfect Shadow Stillness")
                        .contains("Stealth-based action"));
        assertTrue(
                charmDescription(importedSource, "performance", "Impassioned Orator Technique")
                        .contains("Performance-based speech"));
        assertTrue(
                charmDescription(importedSource, "survival", "Eye-Deceiving Camouflage")
                        .contains("Awareness-based attempts"));
        assertTrue(
                charmDescription(importedSource, "socialize", "Face-Charming Prana")
                        .contains("Socialize-based persuade action"));
        assertTrue(
                charmDescription(importedSource, "presence", "Blazing Glorious Icon")
                        .contains("Presence-based attempts"));
        assertTrue(
                charmDescription(importedSource, "larceny", "Perfect Mirror")
                        .contains("Essence-based visual dynamics"));

        String flowingHand =
                charmDescription(importedSource, "linguistics", "Flowing Elegant Hand");
        assertFalse(flowingHand.contains("ARTISTIC TALENT: LINGUISTICS OR CRAFT"));
        assertTrue(flowingHand.contains("At Linguistics 5+"));

        String singleVoice = charmDescription(importedSource, "linguistics", "Single Voice Kata");
        assertFalse(singleVoice.contains("THAT BURNING QUESTION"));
        assertTrue(singleVoice.contains("no intelligible words, letters or mechanics"));

        String divineInspiration =
                charmDescription(importedSource, "craft", "Divine Inspiration Technique");
        assertFalse(divineInspiration.startsWith("Supreme Masterwork Focus"));

        String investigation =
                charmDescription(importedSource, "investigation", "Inquisitor’s Unfailing Notice");
        assertFalse(investigation.contains("but those powers aren’t necessarily called out"));
        assertFalse(investigation.contains("Divine Mantle exists"));

        String melee =
                charmDescription(importedSource, "melee", "Ready in Eight Directions Stance");
        assertFalse(melee.contains("Fivefold Bulwark Stance ignores"));
        assertTrue(melee.contains("counter an opponent in the first round"));

        String performance =
                charmDescription(importedSource, "performance", "Infectious Zealotry Approach");
        assertFalse(performance.contains("mentarily blanks out"));

        String war = charmDescription(importedSource, "war", "Battle-Visionary’s Foresight");
        assertFalse(war.contains("The neighborhood had once been an affluent district"));
        assertTrue(war.contains("two prepared tactics to counter one of these reflexively"));

        String powerAwarding = charmDescription(importedSource, "lore", "Power-Awarding Prana");
        assertFalse(powerAwarding.contains("FATE OF THE MIDDLEMARCHES"));

        String stageFright =
                charmDescription(importedSource, "performance", "Stillness-Drawing Meditation");
        assertFalse(stageFright.contains("DON’T GET STAGE FRIGHT"));

        String redRule = charmDescription(importedSource, "presence", "Crowned King of Eternity");
        assertFalse(redRule.contains("REMEMBER THE RED RULE"));

        String mariner = charmDescription(importedSource, "sail", "Immortal Mariner’s Advantage");
        assertFalse(mariner.contains("EXAMPLE HAZARD"));
        assertTrue(mariner.contains("decisive marine gambits"));

        String heartEclipsing =
                charmDescription(importedSource, "socialize", "Heart-Eclipsing Shroud");
        assertFalse(heartEclipsing.contains("SOCIETAL INFLUENCE AND GROUP DYNAMICS"));
        assertTrue(heartEclipsing.contains("Special rules:"));

        String legendMask =
                charmDescription(importedSource, "socialize", "Legend Mask Methodology");
        assertFalse(legendMask.contains("PERSONAS AND LIMIT BREAK"));

        String stalkingWolf = charmDescription(importedSource, "stealth", "Stalking Wolf Attitude");
        assertFalse(stalkingWolf.contains("PERSONAS: RULES AND LIMITATIONS"));

        String shadowReplacement =
                charmDescription(importedSource, "stealth", "Shadow Replacement Technique");
        assertFalse(
                shadowReplacement.contains("crown by vanishing from the minds of her subjects"));
        assertTrue(shadowReplacement.contains("requires the Lawgiver be in control of a grapple"));

        String camouflage =
                charmDescription(importedSource, "survival", "Eye-Deceiving Camouflage");
        assertFalse(camouflage.contains("A FAMILIAR INVESTMENT"));
        assertTrue(camouflage.contains("These successes directly counter"));

        String mistOnWater = charmDescription(importedSource, "thrown", "Mist on Water Attack");
        assertFalse(mistOnWater.contains("ELECTED TARGETS"));
        assertTrue(mistOnWater.contains("they may die standing up"));

        String destiny =
                charmDescription(importedSource, "integrity", "Destiny-Manifesting Method");
        assertEquals(1, occurrences(destiny, "which she derived this Charm."));
        assertFalse(destiny.contains("This means, literally"));

        String measurement = charmDescription(importedSource, "bureaucracy", "Measuring Glance");
        assertTrue(measurement.contains("([Social or Mental Attribute] + Bureaucracy)"));

        String bodyRestoring =
                charmDescription(importedSource, "integrity", "Body-Restoring Benison");
        assertFalse(bodyRestoring.contains("use this Divine Mantle"));
        String divineMantle = charmDescription(importedSource, "integrity", "Divine Mantle");
        assertTrue(divineMantle.contains("If a spirit recognizes the Lawgiver as king"));
        assertTrue(divineMantle.contains("use this Divine Mantle to gain the powers"));

        String repeatedFury = charmDescription(importedSource, "brawl", "Rampage-Berserker Attack");
        assertTrue(repeatedFury.contains("but can be reset if"));
        assertFalse(repeatedFury.contains("but if can be reset if"));

        String firstMovement = charmDescription(importedSource, "brawl", "Fivefold Fury Onslaught");
        assertTrue(firstMovement.contains("each successful strike"));

        String dragonSoul = charmDescription(importedSource, "integrity", "Undying Solar Resolve");
        assertTrue(dragonSoul.contains("the initiator’s roll"));

        String oxStunning = charmDescription(importedSource, "brawl", "Ox-Stunning Blow");
        assertTrue(oxStunning.contains("for every two successes"));

        String forceRending = charmDescription(importedSource, "brawl", "Force-Rending Strike");
        assertTrue(forceRending.contains("Brawl-based"));
        String rampage = charmDescription(importedSource, "brawl", "Rampage-Berserker Attack");
        assertTrue(rampage.contains("Brawl-based withering attack"));
        assertFalse(rampage.contains("Brawlbased"));

        assertFalse(whirlingBrush.contains("\u0007"));
        assertAbilityBasedTermsAreHyphenated(importedSource);
    }

    private void assertAbilityBasedTermsAreHyphenated(Path importedSource) throws IOException {
        java.util.regex.Pattern unhyphenatedAbilityBased =
                java.util.regex.Pattern.compile(
                        "(?i)\\b(?:Archery|Athletics|Awareness|Brawl|Bureaucracy|Craft|Dodge|"
                                + "Integrity|Investigation|Larceny|Linguistics|Lore|Medicine|"
                                + "Melee|Occult|Performance|Presence|Resistance|Ride|Sail|"
                                + "Socialize|Stealth|Survival|Thrown|War|Essence)based\\b");
        try (Stream<Path> charmFiles = Files.walk(importedSource.resolve("charms"))) {
            for (Path charmFile : charmFiles.filter(p -> p.toString().endsWith(".json")).toList()) {
                JsonElement file = JsonParser.parseString(Files.readString(charmFile));
                if (!file.isJsonObject() || !file.getAsJsonObject().has("charms")) continue;
                for (JsonElement charm : file.getAsJsonObject().getAsJsonArray("charms")) {
                    String description = charm.getAsJsonObject().get("fullText").getAsString();
                    assertFalse(
                            unhyphenatedAbilityBased.matcher(description).find(),
                            () -> "Found an unhyphenated Ability-based term in " + charmFile);
                }
            }
        }
    }

    private String charmDescription(Path importedSource, String ability, String charmName)
            throws IOException {
        Path charmFile =
                importedSource
                        .resolve("charms")
                        .resolve(
                                ability.startsWith("martial_arts/")
                                        ? ability + ".json"
                                        : "solar/" + ability + ".json");
        JsonElement charms = JsonParser.parseString(Files.readString(charmFile));
        return charms.getAsJsonObject().getAsJsonArray("charms").asList().stream()
                .filter(charm ->
                        charmName.equals(charm.getAsJsonObject().get("name").getAsString()))
                .map(charm -> charm.getAsJsonObject().get("fullText").getAsString())
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing charm: " + charmName));
    }

    private int occurrences(String text, String target) {
        int count = 0;
        int offset = 0;
        while ((offset = text.indexOf(target, offset)) >= 0) {
            count++;
            offset += target.length();
        }
        return count;
    }

    private void assertEyeOfTheUnconqueredSunPrerequisite(Path importedSource) throws IOException {
        Path awarenessFile = importedSource.resolve("charms/solar/awareness.json");
        JsonElement awareness = JsonParser.parseString(Files.readString(awarenessFile));
        JsonElement eye =
                awareness.getAsJsonObject().getAsJsonArray("charms").asList().stream()
                        .filter(charm ->
                                "Eye of the Unconquered Sun"
                                        .equals(charm.getAsJsonObject().get("name").getAsString()))
                        .findFirst()
                        .orElseThrow();
        JsonElement prerequisites = eye.getAsJsonObject().get("prerequisites");
        assertFalse(eye.getAsJsonObject().has("importWarnings"));
        assertTrue(hasCharmPrerequisite(prerequisites, "Awakening Eye"));
        JsonElement countRule = findRule(prerequisites, "countFromAbilities");
        assertNotNull(countRule, "The non-Excellency Awareness count should be structured");
        assertEquals(3, countRule.getAsJsonObject().get("count").getAsInt());
        assertEquals(
                "Awareness",
                countRule.getAsJsonObject().getAsJsonArray("abilities").get(0).getAsString());
        assertTrue(countRule.getAsJsonObject().get("excludeExcellencies").getAsBoolean());
        java.util.Set<String> excludedIds = new java.util.HashSet<>();
        countRule
                .getAsJsonObject()
                .getAsJsonArray("excludedCharmIds")
                .forEach(id -> excludedIds.add(id.getAsString()));
        assertEquals(java.util.Set.of(charmId("Awakening Eye")), excludedIds);

        java.util.Set<java.util.Set<String>> prerequisitePaths = new java.util.HashSet<>();
        countRule
                .getAsJsonObject()
                .getAsJsonArray("excludedPrerequisitePaths")
                .forEach(path -> {
                    java.util.Set<String> ids = new java.util.HashSet<>();
                    path.getAsJsonArray().forEach(id -> ids.add(id.getAsString()));
                    prerequisitePaths.add(ids);
                });
        String sensoryAcuity = charmId("Sensory Acuity Prana");
        assertEquals(
                java.util.Set.of(
                        java.util.Set.of(
                                sensoryAcuity,
                                charmId("Keen Sight Technique"),
                                charmId("Keen Hearing and Touch Technique")),
                        java.util.Set.of(
                                sensoryAcuity,
                                charmId("Keen Sight Technique"),
                                charmId("Keen Taste and Smell Technique")),
                        java.util.Set.of(
                                sensoryAcuity,
                                charmId("Keen Hearing and Touch Technique"),
                                charmId("Keen Taste and Smell Technique"))),
                prerequisitePaths,
                "Each valid two-of-three Awakening Eye path should be an alternative exclusion");
    }

    private String charmId(String name) {
        return com.vibethema.service.DefinitionId.forCharm(
                SOURCE_ID,
                com.vibethema.model.mystic.CharmKind.EXALTED,
                com.vibethema.model.ExaltType.SOLAR,
                name,
                "Awareness");
    }

    private boolean hasCharmPrerequisite(JsonElement rule, String charmName) {
        if (rule == null || !rule.isJsonObject()) return false;
        JsonElement charmId = rule.getAsJsonObject().get("charmId");
        if ("charm".equals(rule.getAsJsonObject().get("type").getAsString())
                && charmId != null
                && charmId.getAsString()
                        .equals(
                                com.vibethema.service.DefinitionId.forCharm(
                                        SOURCE_ID,
                                        com.vibethema.model.mystic.CharmKind.EXALTED,
                                        com.vibethema.model.ExaltType.SOLAR,
                                        charmName,
                                        "Awareness"))) return true;
        return hasRuleInChildren(rule, "requirements", charmName)
                || hasRuleInChildren(rule, "options", charmName);
    }

    private boolean hasRuleInChildren(JsonElement rule, String key, String charmName) {
        JsonElement children = rule.getAsJsonObject().get(key);
        if (children == null || !children.isJsonArray()) return false;
        for (JsonElement child : children.getAsJsonArray()) {
            if (hasCharmPrerequisite(child, charmName)) return true;
        }
        return false;
    }

    private JsonElement findRule(JsonElement rule, String type) {
        if (rule == null || !rule.isJsonObject()) return null;
        JsonElement ruleType = rule.getAsJsonObject().get("type");
        if (ruleType != null && type.equals(ruleType.getAsString())) return rule;
        for (String key : new String[] {"requirements", "options"}) {
            JsonElement children = rule.getAsJsonObject().get(key);
            if (children != null && children.isJsonArray()) {
                for (JsonElement child : children.getAsJsonArray()) {
                    JsonElement found = findRule(child, type);
                    if (found != null) return found;
                }
            }
        }
        return null;
    }

    private void assertJsonEquals(Path expected, Path actual) {
        try (Reader refReader = Files.newBufferedReader(expected, StandardCharsets.UTF_8);
                Reader actReader = Files.newBufferedReader(actual, StandardCharsets.UTF_8)) {

            JsonElement refJson = JsonParser.parseReader(refReader);
            JsonElement actJson = JsonParser.parseReader(actReader);

            if (expected.getFileName().toString().equals("manifest.json")) {
                refJson.getAsJsonObject().remove("importedAt");
                actJson.getAsJsonObject().remove("importedAt");
            }
            if (expected.getParent().getFileName().toString().equals("spells")
                    && "0.1.0".equals(refJson.getAsJsonObject().get("version").getAsString())) {
                correctLegacySpellSnapshot(refJson.getAsJsonObject());
            }
            if (expected.startsWith(REFERENCE_DIR)) {
                var omissions = LEGACY_SNAPSHOT_OMISSIONS.get(REFERENCE_DIR.relativize(expected));
                if (omissions != null) {
                    removeLegacySnapshotOmissions(
                            refJson.getAsJsonObject(), actJson.getAsJsonObject(), omissions);
                }
            }

            // Old named-artifact snapshots stored the rating in the description heading.
            if (actJson.isJsonObject()
                    && refJson.isJsonObject()
                    && actJson.getAsJsonObject().has("artifactRating")
                    && !refJson.getAsJsonObject().has("artifactRating")) {
                var heading =
                        Pattern.compile("^[^\\r\\n]+, Artifact ([2-5])(?=\\R|$)")
                                .matcher(
                                        refJson.getAsJsonObject().get("description").getAsString());
                assertTrue(heading.find(), "Named artifact is missing its rating in " + expected);
                refJson.getAsJsonObject()
                        .addProperty("artifactRating", Integer.parseInt(heading.group(1)));
            }

            // Using Gson's built-in equality which is content-based and formatting-agnostic
            if (!refJson.equals(actJson)) {
                // If they don't match, print them for debugging (trimmed)
                String expectedStr = gson.toJson(refJson);
                String actualStr = gson.toJson(actJson);
                assertEquals(
                        expectedStr, actualStr, "Content mismatch in " + expected.getFileName());
            }
        } catch (IOException e) {
            fail("Failed to read JSON files for comparison: " + e.getMessage());
        }
    }

    private static void removeLegacySnapshotOmissions(
            JsonObject expected, JsonObject actual, Set<String> omissions) {
        // Older snapshots omit these restored Charms. The semantic checks above cover them.
        var snapshotNames =
                expected.getAsJsonArray("charms").asList().stream()
                        .map(c -> c.getAsJsonObject().get("name").getAsString())
                        .collect(Collectors.toSet());
        var charms = actual.getAsJsonArray("charms");
        for (int i = charms.size() - 1; i >= 0; i--) {
            String name = charms.get(i).getAsJsonObject().get("name").getAsString();
            if (omissions.contains(name) && !snapshotNames.contains(name)) charms.remove(i);
        }
    }

    /** Apply the known page-break corrections to the old reference in memory. */
    private static void correctLegacySpellSnapshot(JsonObject collection) {
        collection.addProperty("version", CoreSpellExtractor.VERSION);
        var misplacedMetadata =
                Pattern.compile("^Keywords:\\h*None\\h*\\RDuration:\\h*(Instant)\\h*\\R");
        for (var entry : collection.getAsJsonArray("spells")) {
            var spell = entry.getAsJsonObject();
            String description =
                    LEGACY_SPELL_PAGE_BREAK
                            .matcher(spell.get("description").getAsString())
                            .replaceAll("");
            if ("Summon Elemental".equals(spell.get("name").getAsString())) {
                var metadata = misplacedMetadata.matcher(description);
                if (metadata.find()) {
                    spell.addProperty("duration", metadata.group(1));
                    description = description.substring(metadata.end());
                }
            }
            spell.addProperty("description", description.strip());
        }
    }
}
