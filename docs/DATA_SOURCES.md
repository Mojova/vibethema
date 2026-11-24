# Data sources

Vibethema keeps imported books and user-authored definitions separate:

```text
<data directory>/
  official/<source-id>/
    manifest.json
    charms/
    spells/
    merits/
    equipment/
  custom/
    charms/
    spells/
    merits/
    equipment/
```

Each `manifest.json` identifies the book, edition, extractor/schema versions, supported Exalt
types, import timestamp, and source PDF hash.

Imported IDs are deterministic UUIDs generated from `sourceId | entityType | canonical identity`.
Charm identity includes its kind, native Exalt owner (when present), name, and Ability/artifact, so
identically named Charms in different families within one book cannot collide.
Identity parts are trimmed, whitespace-normalized, and lower-cased before hashing, so different
books cannot collide when they use the same definition name.

Official definitions load first, followed by official Charm errata and then custom definitions.
A custom definition with the same ID takes precedence over the official rules.

The Core Book importer writes mundane, generic artifact, and named artifact weapons and armor
to `equipment/`. Each published
Evocation collection uses the matching equipment definition ID. Adding an artifact copies its
equipment and tree to the character. The save groups the editable tree and its unlocks by equipment
instance ID. Renaming an item or reimporting the book preserves its existing Evocation IDs.

## Importing the Core Book

```bash
mvn compile exec:java \
  -Dexec.mainClass=com.vibethema.util.PdfImportTool \
  -Dexec.args="/path/to/book.pdf exalted-3e-core /path/to/data"
```

Generated regression fixtures use `data_source/reference/<source-id>/<format-version>/`
(currently `0.3.0`). Semantic extraction checks always run when the local PDF is present;
snapshot comparison requires fixtures for the current format and checks the complete set of JSON files.
The spell collection format marker is `0.2.0`. The regression test applies known page-break fixes in
memory when comparing older spell snapshots. PDFs and generated reference data are local development
inputs and are not distributed by the project.

The importer builds the official source in a staging directory. When extraction and validation
succeed, the new source replaces the old directory, so retired definitions disappear on reimport.
Custom definitions are stored separately.

## Importing Miracles of the Solar Exalted

Use **Import → Import Miracles of the Solar Exalted PDF…** or select the source in the CLI.

```bash
mvn compile exec:java \
  -Dexec.mainClass=com.vibethema.util.PdfImportTool \
  -Dexec.args="/path/to/miracles_of_the_solar_exalted.pdf miracles-of-the-solar-exalted /path/to/data"
```

Import the Core PDF into the same catalog first. Reimport an older Core catalog if the supplement
reports a missing *Infinitely-Efficient Register*. The corrected Core importer reads Bureaucracy
metadata that uses nonbreaking spaces.

The supplement import reads 83 Solar Charms from printed pages 5–39 and the Apocryphal keyword
from page 5. Descriptions preserve rules paragraphs and special activation text. The parser skips
designer commentary and backer credits. *Hallowed Bond of Night and Flame* appears under **Special**
and requires Storyteller confirmation when purchased.

The PDF regression suite checks Core and Miracles when their local PDFs are available. The supplement
also supports optional snapshots under `data_source/reference/miracles-of-the-solar-exalted/0.3.0/`.

## Importing Arms of the Chosen

Import Core first, then choose **Import → Import Arms of the Chosen PDF…** or select the source in the CLI.

```bash
mvn compile exec:java \
  -Dexec.mainClass=com.vibethema.util.PdfImportTool \
  -Dexec.args="/path/to/arms_of_the_chosen.pdf arms-of-the-chosen /path/to/data"
```

The import applies the printed page 19 Craft errata for *Design Beyond Limit* and *Celestial
Reforging Technique*. It stores revised costs and descriptions in the Arms source's
`errata/charms.json`, keyed by the existing Core Charm IDs. The catalog uses those rules for existing
and future purchases and shows the source in Charm details. Reimporting Core preserves the installed
errata. Removing the Arms source and reopening the app restores the original Core rules.

`ArmsPdfImportRegressionTest` checks both local PDFs, the effective catalog, and the purchase and
export paths.

## Adding a PDF source

Implement `BookPdfImporter` and register it in `PdfBookRegistry`. The Import menu and CLI use that
registry. The importer supplies the source manifest, validates the PDF, extracts its own sections,
and validates the catalog files it produces. Keep PDF page ranges and printing-specific fixes in
the book's importer and section parsers. Reuse the existing catalog formats for supported definitions.

Declare required books by source ID. `PdfExtractor` checks the installed manifests and catalogs in
the selected output root, then passes their paths to the importer for prerequisite resolution.
Write new files to the staging path and use `DefinitionId` for definitions owned by the new source.
Use the installed IDs when a prerequisite points to a different source.

## Charm collections (format 0.3.0)

Both official and custom Charm roots use family subdirectories:

```text
charms/
  charm-schema.json
  keywords.json
  solar/<ability>.json
  lunar/<trait>.json                 # Reserved for a future native rules implementation
  martial_arts/<style>.json
  evocations/<artifact-id>.json
```

Imported Martial Arts files use style names; user-authored style files use their stable style UUID.
Native custom collections are grouped by Ability and source, under the owning Exalt's directory.

Each collection declares its classification explicitly:

```json
{
  "version": "0.3.0",
  "sourceId": "exalted-3e-core",
  "kind": "exalted",
  "exaltType": "SOLAR",
  "ability": "Melee",
  "charms": [
    {"id": "example-id", "name": "Example Charm", "minAbility": 1, "minEssence": 1}
  ]
}
```

`kind` is `exalted`, `martialArts`, or `evocation`. Only native Exalted collections declare
`exaltType`. Martial Arts use `ability` for the style; Evocations use `artifactId` and optional
`artifactName` instead. All three store entries in `charms`.

The collection's source, family, and Ability/artifact metadata are inherited by each entry. Entries
must not repeat those fields. `type` on an entry still means its mechanical activation type (such as
Simple or Reflexive); it does not classify the Charm family. The former collection `type`, `exalt`,
and entry `category`/`exaltTypes` fields are unsupported.

Directories organize files; JSON metadata determines their model type. Native-family filtering
happens per collection, so a book can contain several native families and shared disciplines.
Ownership does not itself determine purchase eligibility. Source manifest `exaltTypes` continues to
describe a book's coverage, rather than assigning ownership to every definition in it.

`CharmJson` explicitly dispatches supported families to their model classes. Native Solar Charms,
Martial Arts, and Evocations are implemented. Other native Exalt types and unknown kinds produce
an unsupported-type error rather than loading as Solar. Adding another native family requires its
rules/model implementation and an explicit codec dispatch branch.

There is no legacy-format reader or automatic conversion. Source manifest schema version 2 marks
current imports; re-import the Core PDF to regenerate older data. Existing flat Ability files are
not loaded. Older custom Charm collections must be recreated in the current format.
