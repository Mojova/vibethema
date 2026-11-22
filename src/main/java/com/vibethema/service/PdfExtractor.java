package com.vibethema.service;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.vibethema.model.equipment.Weapon;
import com.vibethema.service.pdf.core.CoreAnimaExtractor;
import com.vibethema.service.pdf.core.CoreArtifactExtractor;
import com.vibethema.service.pdf.core.CoreCharmExtractor;
import com.vibethema.service.pdf.core.CoreEquipmentExtractor;
import com.vibethema.service.pdf.core.CoreMeritExtractor;
import com.vibethema.service.pdf.core.CoreSpellExtractor;
import java.io.File;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

public class PdfExtractor {
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    public void extractAll(File pdfFile, ImportContext context, Consumer<Double> progressCallback)
            throws IOException {
        SourceInstaller.install(
                context,
                staging -> {
                    try (PDDocument document = Loader.loadPDF(pdfFile)) {
                        validateCorePdf(document);
                        extractCore(document, context.sourceId(), staging, progressCallback);
                    }
                    CoreCatalogLayout.requireComplete(staging);
                });
        reportProgress(progressCallback, 1.0);
    }

    private void extractCore(
            PDDocument document, String sourceId, Path output, Consumer<Double> progressCallback)
            throws IOException {
        PDFTextStripper stripper = new PDFTextStripper();

        reportProgress(progressCallback, 0.1);
        CoreCharmExtractor charms = new CoreCharmExtractor();
        charms.setSourceId(sourceId);
        charms.setOverrideOutputPath(output);
        charms.extractAndSave(readPages(document, stripper, 250, 466), "");

        reportProgress(progressCallback, 0.5);
        CoreSpellExtractor spells = new CoreSpellExtractor();
        spells.setSourceId(sourceId);
        spells.setOverrideOutputPath(output);
        spells.extractAndSave(readPages(document, stripper, 470, 495), "");

        reportProgress(progressCallback, 0.8);
        // Weapon and armor templates and tags (printed pages 580–601).
        String equipmentText = readPages(document, stripper, 581, 602);
        CoreEquipmentExtractor equipment = new CoreEquipmentExtractor();
        equipment.setSourceId(sourceId);
        equipment.setOverrideOutputPath(output);
        equipment.extractAndSaveTags(equipmentText);
        equipment.extractAndSaveWeapons(equipmentText);
        equipment.extractAndSaveArmor(equipmentText);

        // Named artifacts and their Evocations (printed pages 614–629).
        PDFTextStripper artifactStripper = new PDFTextStripper();
        artifactStripper.setParagraphStart("\n");
        new CoreArtifactExtractor()
                .extractAndSave(readPages(document, artifactStripper, 615, 630), sourceId, output);

        reportProgress(progressCallback, 0.9);
        CoreMeritExtractor merits = new CoreMeritExtractor();
        merits.setSourceId(sourceId);
        merits.setOverrideOutputPath(output);
        merits.extractAndSave(readPages(document, stripper, 157, 168), "");

        reportProgress(progressCallback, 0.95);
        // Anima abilities (printed pages 175–177).
        CoreAnimaExtractor anima = new CoreAnimaExtractor();
        anima.setSourceId(sourceId);
        anima.setOverrideOutputPath(output);
        anima.extractAndSave(readPages(document, stripper, 176, 178), "");

        String generalKeywords = readPages(document, stripper, 250, 260);
        String martialArtsKeywords = readPages(document, stripper, 426, 428);
        extractAndSaveKeywords(generalKeywords + "\n" + martialArtsKeywords, output);
        saveDefaultUnarmedWeapon(output);
    }

    private static String readPages(
            PDDocument document, PDFTextStripper stripper, int start, int end) throws IOException {
        stripper.setStartPage(start);
        stripper.setEndPage(end);
        return stripper.getText(document);
    }

    private static void reportProgress(Consumer<Double> callback, double progress) {
        if (callback != null) callback.accept(progress);
    }

    /** Reject PDFs that do not resemble the Core book before creating any import output. */
    static void validateCorePdf(PDDocument document) throws IOException {
        if (document.getNumberOfPages() < 630) {
            throw new IOException(
                    "This PDF is too short to be the Exalted 3rd Edition Core book. "
                            + "Please select the complete Core PDF.");
        }

        PDFTextStripper stripper = new PDFTextStripper();
        String[] markers = {"Charms", "Sorcery", "weapons", "Merits"};
        int[][] ranges = {{250, 466}, {470, 495}, {581, 602}, {157, 168}};
        for (int i = 0; i < ranges.length; i++) {
            String text =
                    readPages(document, stripper, ranges[i][0], ranges[i][1])
                            .toLowerCase(Locale.ROOT);
            if (!text.contains(markers[i].toLowerCase(Locale.ROOT))) {
                throw new IOException(
                        "This PDF does not appear to be the Exalted 3rd Edition Core book "
                                + "(expected the "
                                + markers[i]
                                + " section). "
                                + "Please select the complete Core PDF.");
            }
        }
    }

    private void saveDefaultUnarmedWeapon(Path outputBasePath) throws IOException {
        Map<String, Object> unarmed = new LinkedHashMap<>();
        unarmed.put("id", Weapon.UNARMED_ID);
        unarmed.put("name", "Unarmed");
        unarmed.put("range", "CLOSE");
        unarmed.put("type", "MORTAL");
        unarmed.put("category", "LIGHT");
        unarmed.put("accuracy", 0);
        unarmed.put("damage", 0);
        unarmed.put("defense", 0);
        unarmed.put("overwhelming", 1);
        unarmed.put("attunement", 0);
        unarmed.put("equipped", false);
        unarmed.put("tags", Arrays.asList("Bashing", "Brawl", "Grappling", "Natural"));

        Path outDir = outputBasePath.resolve("equipment/weapons");
        Files.createDirectories(outDir);
        Path filePath = outDir.resolve(Weapon.UNARMED_ID + ".json");
        try (Writer writer = Files.newBufferedWriter(filePath, StandardCharsets.UTF_8)) {
            gson.toJson(unarmed, writer);
        }
    }

    private void extractAndSaveKeywords(String text, Path outputBasePath) throws IOException {
        // Pre-process: Strip Core Book page headers/footers first so they don't interrupt
        // descriptions
        text =
                text.replaceAll(
                                "(?m)^(?:[A-Z\\s]{5,}|SOLAR CHARMS|MARTIAL ARTS CHARMS|Martial Arts"
                                        + " and Sorcery|M A R T I A L  A R T S  A N D  S O R C E"
                                        + " R Y|Chapter Seven|C H A P T E R  [67])\\s*\\n",
                                "")
                        .replaceAll("(?m)^E\\s*X\\s*3\\s*\\n", "")
                        .replaceAll("(?m)^\\d{3}\\s*\\n", "");

        // Keyword list is relatively stable across books
        List<String> keywordsToFind =
                Arrays.asList(
                        "Aggravated",
                        "Bridge",
                        "Clash",
                        "Counterattack",
                        "Decisive-only",
                        "Dual",
                        "Form",
                        "Mastery",
                        "Mute",
                        "Perilous",
                        "Pilot",
                        "Psyche",
                        "Salient",
                        "Stackable",
                        "Terrestrial",
                        "Uniform",
                        "Withering-only",
                        "Written-only");

        List<Map<String, String>> outputKeywords = new ArrayList<>();
        StringBuilder sb = new StringBuilder("•[^A-Z]*?(");
        for (int i = 0; i < keywordsToFind.size(); i++) {
            sb.append(Pattern.quote(keywordsToFind.get(i)));
            if (i < keywordsToFind.size() - 1) sb.append("|");
        }
        sb.append("):");

        Pattern pattern = Pattern.compile(sb.toString());
        Matcher matcher = pattern.matcher(text);

        int lastEnd = 0;
        String currentKeyword = null;

        while (matcher.find()) {
            if (currentKeyword != null) {
                String desc = text.substring(lastEnd, matcher.start()).trim();
                addKeyword(outputKeywords, currentKeyword, desc);
            }
            currentKeyword = matcher.group(1);
            lastEnd = matcher.end();
        }

        if (currentKeyword != null) {
            addKeyword(outputKeywords, currentKeyword, text.substring(lastEnd));
        }

        if (outputKeywords.isEmpty()) throw new IOException("No Core Charm keywords found");
        Path outDir = outputBasePath.resolve("charms");
        Files.createDirectories(outDir);
        Path filePath = outDir.resolve("keywords.json");
        try (Writer writer = Files.newBufferedWriter(filePath, StandardCharsets.UTF_8)) {
            gson.toJson(outputKeywords, writer);
        }
    }

    private void addKeyword(List<Map<String, String>> list, String name, String rawDesc) {
        // Split on major section starts to avoid bleeding into next sections
        String cleaned = rawDesc.split("Duration:|Prerequisite Charms:|Snake Style|Tiger Style")[0];

        Map<String, String> kw = new HashMap<>();
        kw.put("name", name);
        kw.put(
                "description",
                cleaned.replaceAll("[-\\u00AD]\\s*\\R\\s*(?=[a-z])", "")
                        .replaceAll("\\s+", " ")
                        .trim());
        list.add(kw);
    }
}
