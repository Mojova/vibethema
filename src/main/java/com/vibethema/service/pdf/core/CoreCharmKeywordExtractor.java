package com.vibethema.service.pdf.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Imports the glossary entries from the Core Charm and Martial Arts chapters. */
public final class CoreCharmKeywordExtractor {
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    public void extractAndSave(String text, Path outputBasePath) throws IOException {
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
