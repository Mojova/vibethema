package com.vibethema.service.pdf.core;

import java.util.List;
import java.util.Map;

record ParsedCharm(
        String id,
        String name,
        String ability,
        int minAbility,
        Map<String, Integer> additionalAbilityMinimums,
        int minEssence,
        String cost,
        String type,
        List<String> keywords,
        String duration,
        String fullText,
        String rawData,
        CoreCharmPrerequisiteParser.Parsed prerequisites) {

    ParsedCharm withFullText(String description) {
        return new ParsedCharm(
                id,
                name,
                ability,
                minAbility,
                additionalAbilityMinimums,
                minEssence,
                cost,
                type,
                keywords,
                duration,
                description,
                rawData,
                prerequisites);
    }
}
