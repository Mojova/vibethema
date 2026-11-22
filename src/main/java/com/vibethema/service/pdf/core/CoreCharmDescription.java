package com.vibethema.service.pdf.core;

import java.util.List;

/** Repairs the Core Charm chapter's PDF reading order and transcription quirks. */
final class CoreCharmDescription {
    static String cleanField(String val) {
        if (val == null) return "";
        // Use a more aggressive regex to catch header/footer junk in fields
        String cleaned =
                val.replaceAll("(?i)\\s*C\\s*H\\s*A\\s*R\\s*M\\s*S\\s*", " ")
                        .replaceAll("(?i)\\s*E\\s*X\\s*3\\s*", " ")
                        .replaceAll("\\s*\\d{3}\\s*", " ")
                        .replaceAll("\\s+", " ")
                        .trim();
        return cleaned;
    }

    static String cleanDescription(String text) {
        text = removeKnownSidebarInterleaving(text);

        // Surgical sidebar removal for Core book
        // Handles sidebars which often interrupt mid-sentence or mid-word.
        text = text.replaceAll("(?s)WHEN DO I NEED TO AIM\\?.*?waive the aim action\\.", "");
        text =
                text.replaceAll(
                        "(?s)WHEN DO I NEED TO AIM\\?.*?(?=laden shot|CHAPTER|EX3|\\d{3}\\n)", "");
        text =
                text.replaceAll(
                        "(?s)MASTER’S HAND: SOLAR MASTERY AND TERRESTRIAL"
                                + " EFFECTS.*?(?=CHAPTER|EX3|\\d{3})",
                        "");
        text =
                text.replaceAll(
                        "(?s)ON TEN OX MEDITATION.*?(?=on her next turn|ment action for the"
                                + " round|CHAPTER|EX3|\\d{3}\\n"
                                + ")",
                        "");
        text =
                text.replaceAll(
                        "(?s)ON HUNDRED SHADOW WAYS.*?(?=applicable|On her next|On the"
                                + " next|CHAPTER|EX3|\\d{3}\\n"
                                + ")",
                        "");
        // Awareness sidebars
        text =
                text.replaceAll(
                        "(?s)ON\\s+SURPRISE\\s+ANTICIPATION\\s+METHOD.*?(?=The Iron"
                                + " Wolf|CHAPTER|EX3|\\d{3}\\n"
                                + ")",
                        "");
        text =
                text.replaceAll(
                        "(?s)That’s\\s+not\\s+a\\s+typo.*?investment\\s+of\\s+experience\\s+points\\.?",
                        "");
        text =
                text.replaceAll(
                        "(?s)SPACE-SAVING\\s+CONCESSION.*?extends\\s+all\\s+of\\s+them\\.", "");

        // Brawl sidebars
        text =
                text.replaceAll(
                        "(?s)AN\\s+EXAMPLE\\s+OF\\s+FALLING\\s+HAMMER\\s+STRIKE.*?her\\s+next\\s+attack\\.",
                        "");
        text =
                text.replaceAll(
                        "(?s)ON\\s+THUNDERCLAP\\s+RUSH\\s+ATTACK.*?before\\s+she\\s+makes\\s+her\\s+attack\\s+roll\\.",
                        "");
        text =
                text.replaceAll(
                        "(?s)FELLING\\s+GIGANTIC\\s+FOES.*?grapple\\s+gigantic\\s+foes\\s+in\\s+the\\s+first\\s+place\\.?",
                        "");

        // Craft sidebars
        text =
                text.replaceAll(
                        "(?s)ON\\s+POINT-GENERATING\\s+CHARMS.*?use\\s+Craft\\s+intermittently\\.",
                        "");
        text = text.replaceAll("(?s)SHOCKWAVE\\s+TECHNIQUE.*?target\\s+is\\s+thrown\\.", "");

        // Correct a small set of source/PDF transcription errors that otherwise become
        // misleading in the imported Charm descriptions. Keep these exact and auditable.
        text = text.replace("Brawlbased", "Brawl-based");
        text = text.replace("succesful strike", "successful strike");
        text = text.replace("for every two success,", "for every two successes,");
        text = text.replace("but if can be reset if", "but can be reset if");
        text = text.replace("Dvine Mantle", "Divine Mantle");
        text = text.replace("the initiate’s roll", "the initiator’s roll");
        text =
                text.replaceAll(
                        "(?i)\\[Social or Mental\\s+Attribute\\]", "[Social or Mental Attribute]");

        // PDF bullet glyph extraction can leave an ASCII bell control character after the
        // visible bullet. It is not meaningful description content.
        text = text.replace("\u0007", "");

        text = CorePdfDescription.clean(text);
        // Base cleanup can resume after an uppercase sidebar heading and inadvertently retain
        // its mixed-case body. Apply source-specific block rules to the cleaned result as well.
        text = removeKnownSidebarInterleaving(text);
        text = text.replace("Brawlbased", "Brawl-based");
        text = text.replace("control  of a grapple", "control of a grapple");
        text =
                text.replaceAll(
                        "(?i)\\b(Archery|Athletics|Awareness|Brawl|Bureaucracy|Craft|Dodge|"
                                + "Integrity|Investigation|Larceny|Linguistics|Lore|Medicine|"
                                + "Melee|Occult|Performance|Presence|Resistance|Ride|Sail|"
                                + "Socialize|Stealth|Survival|Thrown|War|Essence)-?based\\b",
                        "$1-based");
        return text.replace("\u0007", "")
                .replace("witheringonly", "withering-only")
                .replaceAll("\\(Stamina\\s+\\+ Resistance\\)", "(Stamina + Resistance)");
    }

    private static String removeKnownSidebarInterleaving(String text) {
        // These rules remove editorial callouts which PDFBox interleaves with body text.
        // Lookahead anchors preserve the Charm prose on either side of the callout.
        text =
                text.replaceAll(
                        "(?is)WRITTEN\\s+VS\\.\\s+SPOKEN\\s+EFFECTS.*?(?=transcribe a rapid"
                                + " conversation between multiple parties\\.)",
                        "");
        text =
                text.replaceAll(
                        "(?is)ARTISTIC TALENT:\\s*LINGUISTICS OR CRAFT\\?.*?(?=At Linguistics"
                                + " 5\\+)",
                        "");
        text = text.replaceAll("(?is)THAT BURNING QUESTION\\s*Q:.*?A:\\s*You tell me\\.\\s*", "");
        text =
                text.replaceAll(
                        "(?is)crown by vanishing from the minds of her subjects\\. This Charm is"
                                + " not selective\\. Until the Solar voluntarily terminates the"
                                + " Charm, everyone forgets her\\.",
                        "");
        text =
                text.replaceAll(
                        "(?is)\\s+but those powers aren’t necessarily called out in the text\\..*$",
                        "");
        text =
                text.replaceAll(
                        "(?is)op-\\s*ON FIVEFOLD BULWARK STANCE.*?ponent in the first round",
                        "opponent in the first round");
        text =
                text.replaceAll(
                        "(?is)\\s+mentarily blanks out a character’s mind, erasing his social"
                                + " impetus\\..*$",
                        "");
        text =
                text.replaceAll(
                        "(?is)ON INFECTIOUS ZEALOTRY APPROACH.*?without a Resolve check\\.", "");
        text = text.replaceAll("(?is)^\\s*Supreme Masterwork Focus \\(x2\\)\\s*", "");
        text =
                text.replaceAll(
                        "(?is)FATE OF THE MIDDLEMARCHES.*?(?=The Solar can uplift another"
                                + " Lawgiver)",
                        "");
        text = text.replaceAll("(?is)DON’T GET STAGE FRIGHT.*?page 221\\.", "");
        text =
                text.replaceAll(
                        "(?is)REMEMBER THE RED RULE!?\\s*.*?(?=The Lawgiver sits at the cycle of"
                                + " events)",
                        "");
        text =
                text.replaceAll(
                        "(?is)ON DESTINY-MANIFESTING METHOD.*?(?=This Charm may be repurchased for"
                                + " every ten different Charms)",
                        "");
        text =
                text.replaceAll(
                        "(?is)\\s+which she derived this Charm\\. This means, literally,.*?(?=This"
                                + " Charm may be repurchased for every ten different Charms)",
                        "\n\n");
        text = text.replaceAll("(?is)EXAMPLE HAZARD.*?has bested\\.", "");
        text =
                text.replaceAll(
                        "(?is)SOCIETAL INFLUENCE AND GROUP DYNAMICS.*?(?=Special rules:)", "");
        text = text.replaceAll("(?is)PERSONAS AND LIMIT BREAK.*?$", "");
        text = text.replaceAll("(?is)PERSONAS: RULES AND LIMITATIONS.*?$", "");
        text =
                text.replaceAll(
                        "(?is)A FAMILIAR INVESTMENT.*?(?=These successes directly counter)", "");
        text = text.replaceAll("(?is)ELECTED TARGETS.*?(?=they may die standing up)", "");
        text =
                text.replaceAll(
                        "(?is)\\n\\s*T\\s+he neighborhood had once been an affluent district.*$",
                        "");
        return text;
    }

    static void repairInterleavedDescriptions(List<ParsedCharm> charms) {
        // PDFBox interleaves the end of Divine Mantle with Body-Restoring Benison.
        for (int index = 0; index < charms.size(); index++) {
            ParsedCharm benison = charms.get(index);
            if (!benison.name().equals("Body-Restoring Benison")) continue;
            int continuationStart =
                    benison.fullText().indexOf("If a spirit recognizes the Lawgiver as king");
            if (continuationStart < 0) return;
            for (int previous = 0; previous < charms.size(); previous++) {
                ParsedCharm mantle = charms.get(previous);
                if (!mantle.name().equals("Divine Mantle")) continue;
                String continuation =
                        benison.fullText()
                                .substring(continuationStart)
                                .trim()
                                .replace("Dvine Mantle", "Divine Mantle");
                charms.set(
                        previous, mantle.withFullText(mantle.fullText() + "\n\n" + continuation));
                charms.set(
                        index,
                        benison.withFullText(
                                benison.fullText().substring(0, continuationStart).trim()));
                return;
            }
        }
    }

    private CoreCharmDescription() {}
}
