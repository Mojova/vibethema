# Vibethema: Exalted 3e Character Builder - AI Context

This document serves as a high-level technical summary and guide for AI assistants working on the Vibethema project.

## Project Overview
A JavaFX-based character creator for Exalted 3rd Edition. The application focuses on real-time feedback for character creation constraints, bonus point (BP) calculations, and charm management.

## Core Architecture

### Model Layer (`com.vibethema.model`)
The model is organized into logical, functional sub-packages. `CharacterData` serves as the central facade for all sub-models and manages character lifecycle states.

- **`com.vibethema.model.traits`**: Attributes, Abilities (including Craft and Martial Arts), Merits, and Specialties.
- **`com.vibethema.model.equipment`**: Weapons, Armor, and Gear management including Hearthstones.
- **`com.vibethema.model.mystic`**: Charms, Spells, Evocations, and Shaping Rituals.
- **`com.vibethema.model.combat`**: Combat pools (Evasion, Parry, Soak, Join Battle) and Health/Motes.
- **`com.vibethema.model.social`**: Intimacies and social traits.
- **`com.vibethema.model.progression`**: Experience (XP) tracking and awards.
- **`com.vibethema.model.logic`**: Rule engines (`CreationRuleEngine`, `ExperienceRuleEngine`) and complex calculators.

**Key Concepts:**
- **`CharacterData`**: The "Source of Truth". Uses composition to delegate to sub-models.
- **`CharacterMode`**: Distinguishes between `CREATION` (BP-based) and `EXPERIENCED` (XP-based) states. This affects UI constraints and field locking.
- **Creation profile**: The Stats tab offers Standard Solar and Experienced Solar profiles at creation.
  The latter starts at Essence 2 with 13 Merit dots, 20 Charms, and 18 bonus points.
- **Experience accounting**: The footer and Experience tab share the same status. Advancement above the
  creation snapshot records its regular and Solar XP split when acquired. The Experience tab also
  accepts manual XP expenditures. The printed character sheet leaves XP fields blank for manual use.
- **Creation validation**: `CreationValidator` returns immutable, coded issues. It validates the free pools,
  identity choices, Favored minimums, valid Specialties, both Intimacy polarities, the Limit Trigger, and
  Terrestrial initiation choices. Merit allocation allows up to ten free dots. The catalog-aware overload
  also checks Merit ratings and rated trait prerequisites, and rechecks purchased Charm definitions,
  eligibility, and repeat limits. Martial Arts requires Brawl 1 and the four-dot Martial Artist Merit.
  Artifact validation reserves one sufficient Artifact Merit per owned artifact. Named Core Book
  artifacts carry their imported rating, and Evocations purchased with bonus points cost four BP.
  `MainViewModel` uses the validator before opening and accepting finalization, and the footer shows
  its navigable checklist. `CreationStatus.isReadyToFinalize` uses the character-state checks.
- **Sorcery initiation**: The character's chosen control spell is saved by circle and spell ID.
  The first learned spell of an initiated circle is selected by default and can be changed in the
  Sorcery tab. Only the control spell of an initiated circle receives the free-spell allowance.
- **Reactive Properties**: Uses JavaFX Properties (`IntegerProperty`, etc.) for real-time UI synchronization.
- **`CharacterSaveState`**: Central DTO for GSON serialization. Use `exportState()` and `importState()` in `CharacterData`.
- **`CharacterFactory`**: Responsible for initializing new character data with default values.

### MVVM Pattern (`de.saxsys.mvvmfx`)
The project strictly follows the **Model-View-ViewModel (MVVM)** pattern using the **mvvmFX** framework.
- **View**: Handles UI layout and standard JavaFX events. Implements `JavaView<VM>`.
- **ViewModel**: Manages the state of the View and interacts with the Model. Implements `ViewModel`.
- **DI and Loading**: Components are loaded via `FluentViewLoader.javaView(...).load()`.
- **Inter-View Communication**: Uses `com.vibethema.viewmodel.util.Messenger` for decoupled notifications (e.g., "refresh_all_ui", "jump_to_charms").

| Tab / Component | View Class | ViewModel Class |
| :--- | :--- | :--- |
| **Main Window** | `MainView` | `MainViewModel` |
| **Stats** | `StatsTab` | `StatsViewModel` |
| **Anima Effects** (after Stats) | `AnimaEffectsTab` | `AnimaEffectsViewModel` |
| **Merits** | `MeritsTab` | `MeritsViewModel` |
| **Intimacies** | `IntimaciesTab` | `IntimaciesViewModel` |
| **Solar Charms** | `CharmsTab` | `CharmsViewModel` |
| **Martial Arts** | `MartialArtsTab` | `MartialArtsViewModel` |
| **Martial Arts Row** | `MartialArtsRowView` | `MartialArtsRowViewModel` |
| **Sorcery** | `SorceryTab` | `SorceryViewModel` |
| **Equipment** | `EquipmentTab` | `EquipmentViewModel` |
| **Experience** | `ExperienceTab` | `ExperienceViewModel` |
| **Footer (BP/XP)** | `FooterView` | `FooterViewModel` |
| **Preferences** | `PreferencesView` | `PreferencesViewModel` |
 
 ## History & Undo/Redo System
 
 The application implements a centralized history system for non-destructive character editing.
 
 ### Architecture
 - **`UndoManager`**: The core service managing the undo and redo stacks. It stores `UndoEntry` objects containing a `CharacterSaveState`, a `contextId` (the active tab title like "Stats" or "Equipment"), a `description` for UI display, and a `targetId` (the specific UI element changed).
 - **Checkpointing**: ViewModels are responsible for pushing state snapshots to the `UndoManager`. 
   - Use `undoManager.pushCheckpoint(data.exportState(), contextId, "Description", "target_id")`.
   - Prefer debounced checkpoints for text inputs to avoid flooding the history stack.
   - For complex changes (like merit editing), ensure a single checkpoint is pushed after the operation is committed.
 
 ### ID Naming Convention (CRITICAL)
 - **Underscores Only**: All JavaFX `id` and `targetId` strings **MUST** use underscore separators (`_`), not dots (`.`).
 - **Rationale**: JavaFX's `lookup()` method interprets dots as CSS class selectors. Using dots (e.g., `stats.essence`) prevents the visual feedback system from locating the node.
 - **Example**: Use `attribute_strength`, `ability_melee`, `stats_essence`.
 
 ### Visual Feedback
 - **Pulse Highlight**: The system automatically applies the `.pulse-highlight` CSS class to the `targetId` node for 800ms during history traversal.
 - **Auto-Scroll**: `MainView` automatically identifies the nearest `ScrollPane` ancestor and scrolls the highlighted element into the viewport.
 - **Context Awareness**: 
   - History actions on the **current tab** trigger visual feedback instantly.
   - History actions requiring a **tab switch** include a 100ms safety delay to allow for UI rendering before highlighting.

### Service Layer (`com.vibethema.service`)
- **`UndoManager`**: Core service managing the undo and redo stacks for character editing.
- **`CharmDataService`**: Manages Charm/spell loading and custom definitions. Charm format 0.3.0 uses
  `kind` (`exalted`, `martialArts`, `evocation`) and native-only `exaltType`. `CharmJson` is the strict
  codec; entries inherit source and family metadata from `CharmCollection`. Unknown or unsupported
  native families raise errors; nothing defaults to Solar. Official and custom native files live under
  `charms/solar/`, shared disciplines under `martial_arts/` and `evocations/`. Legacy flat/old-format
  collections are unsupported. Core imports require manifest schema version 2 and must be re-imported.
  New custom Charms must use the correct model subclass, including `Evocation` for artifacts.
- **`EquipmentDataService`**: Handles equipment tags and database management.
- **`MeritService`**: Manages merit definitions and validation.
- **`SystemDataService`**: Checks for core book data presence.
- **`PathService`**: Provides standard, platform-specific paths for app data and config.
- **`UserPreferencesService`**: Manages persistent user settings (Paper Size, Base Theme).
- **`SessionStateService`**: Stores the last character file, selected main tab, and window geometry across launches.
- **`PdfExtractor`**: Coordinates registered PDF book imports and checks catalog dependencies.
- **`PdfExportService`**: Exports character and charms to formatted PDF sheets.
- **`EquipmentDialogService`**: Provides MVVM-based dialogs for adding/editing equipment.

### UI Utilities (`com.vibethema.ui.util`)
- **`ThemeManager`**: Applies layered themes to UI components. It combines a **Base Theme** (Light/Dark) with a **Character Theme** (Solar/Lunar, based on **Exalt Type**) using CSS class layering (`theme-dark`, `theme-solar`).
- **`ViewCache`**: Optimizes performance by caching eagerly loaded view instances.

## PDF Import Architecture

The PDF extraction system is designed for high-fidelity parsing of official Exalted 3e rulebooks and supplements.

### Extraction Pipeline
1.  **Input**: A PDF, a source ID from `PdfBookRegistry`, and the target catalog root.
2.  **Coordination**: `PdfExtractor` checks required sources in the target catalog and dispatches
    to the selected `BookPdfImporter`. `SourceInstaller` stages the output and replaces the
    installed source after validation. `CoreBookImporter` owns the Core page ranges and runs
    the Core section parsers.
    `ArmsBookImporter` reads the two Craft revisions from printed page 19. `CharmDataService`
    applies the installed errata by Core Charm ID before applying user overrides.
    Core imports also use `CoreAnimaExtractor` for printed pages 175-177 (PDF pages 176-178),
    writing `anima/anima.json` beneath the source directory. Its `animaAbilities` array contains
    one universal Solar group, an Anima Levels group, and five caste groups, with stable source-aware IDs, `exaltTypes`,
    `castes`, introductory `description`, and individual `effects` as text. An empty `castes` array
    means all castes of the listed Exalt types. Costs and conditions remain descriptive text;
    importing this data does not apply game rules. The Anima Levels group includes four named
    `levels` (Dim, Glowing, Burning, Bonfire/Iconic) with descriptions, intensification text in
    `description`, and fading text in `effects`. Older imported groups without `levels` still load.
    `AnimaDataService` loads this reference text for the selected Exalt type and caste. The
    Anima Effects tab shows universal effects, anima levels, then caste effects in a column
    capped at 640 pixels. It updates when caste/type
    changes, and reloads after PDF imports. Until a caste is selected it shows
    “Select caste to see anima effects”. No game rules are applied by this tab.
3.  **Charm parsing and resolution**. `CoreCharmExtractor` finds sections and uses `CoreCharmMetadata` to
    find the description boundary. `CoreCharmDescription` removes page headers, footers, "EX3" markers,
    and sidebars. The prerequisite parser interprets the metadata, and the resolver matches it against
    the full catalog and produces `PrerequisiteRule` values. `CoreCharmWriter` records any warnings about
    unresolved references in `importWarnings`.
    All Charm IDs are deterministic **v3 UUIDs** generated by
    `DefinitionId.forCharm(sourceId, kind, exaltType, name, ability)`. Reference resolution uses the same
    identity function. Named artifact import receives the Solar Charm IDs in memory.

### Regression Testing
To ensure parsing logic remains consistent without committing copyrighted material:
- **Harness**: `PdfImportRegressionTest` (JUnit 5).
- **Data Location**: `data_source/` (Git-ignored).
    - `core_book.pdf`: The official PDF for extraction.
    - `reference/`: Directory containing "known good" JSONs (must replicate the app's folder structure, e.g., `reference/<source-id>/0.3.0/charms/solar/archery.json`).
- **Execution**: `mvn test -Dtest=PdfImportRegressionTest`.
- **Logic**: The test reimports into a temporary directory, always runs semantic extraction assertions when the local PDF exists, and compares snapshots when `reference/<source-id>/<format-version>/` exists. It checks the complete set of JSON paths and uses Gson's logical equality for content. The known corrections to the legacy spell snapshots are applied in memory.
- **Reference data**: `reference/` directory contains "known good" JSONs: do not modify these under any circumstances. The user is the only one allowed to modify these files.
- **Manual Extraction**: Use `com.vibethema.util.PdfImportTool` to run the extraction process from the command line and inspect the resulting JSON data.
    - Usage: `mvn compile exec:java -Dexec.mainClass="com.vibethema.util.PdfImportTool" -Dexec.args="<pdf-path> exalted-3e-core <output-root>"`
- **Debugging & Scratch Tools**: For low-level extraction troubleshooting, see `com.vibethema.scratch`:
    - `ExtractDebug`: A hardcoded shortcut to run the `PdfExtractor` and save results to `debug_output`.
    - `DumpText`: Dumps raw, unparsed text from specific PDF pages to a text file. Useful for verifying bracketed text or sidebar markers in the raw stream.

### Test Coverage
The project uses **JaCoCo** for measuring test code coverage.
- **Generation**: Run `mvn clean test` to execute tests and generate the coverage report.
- **Report Location**: `target/site/jacoco/index.html`
- **Goal**: Maintain high coverage for core logic in `com.vibethema.model` and `com.vibethema.service`.

### Code Style & Formatting (Spotless)
The project uses **Spotless** to automate code style enforcement and import optimization.
- **Rules**: Uses `google-java-format` (AOSP style for 4-space indentation) and standard XML formatting.
- **Execution**: Run `./scripts/format.sh` or `mvn spotless:apply` to format the codebase.
- **Check**: Run `mvn spotless:check` to verify compliance without applying changes.
- **Imports**: Unused imports are automatically removed, and imports are sorted by the plugin.

## Accessibility Standards

The application must be fully accessible to screen readers (VoiceOver, NVDA).

### JavaFX Implementation
- **`setLabelFor(node)`**: Every `Label` must be explicitly associated with its target input control.
- **`setAccessibleText(string)`**: All interactive elements (ComboBoxes, TextFields, custom controls) must have descriptive accessible text.
- **Dynamic Metadata**: Custom controls like `DotSelector` must bind their `accessibleText` to their current description and value for real-time announcements.
- **Language Declaration**: The application explicitly sets its locale to **`Locale.UK`** in `Main.java` to ensure correct pronunciation by screen reader engines.

## Key Rules & Logic

| Feature | Creation Rule | Scaling / BP Cost |
| :--- | :--- | :--- |
| **Attributes** | 8+/6+/4+ distribution | Primary/Secondary: 4 BP/dot. Tertiary: 3 BP/dot. |
| **Abilities** | 28 Free Dots | Favored/Caste: 1 BP/dot. Other: 2 BP/dot. Caps at 3 in pool. |
| **Merits** | Up to 10 Free Dots | Above 10: 1 BP per dot. |
| **Specialties** | 4 Free Specialties | Above 4: 1 BP each. |
| **Charms/Spells**| 15 Free | Favored: 4 BP. Other: 5 BP. Evocations: 4 BP. |
| **Willpower** | 5 Starting | 2 BP per dot. |
| **Armor** | Auto-calculations | Soak/Penalty/Hardness auto-calculated from Weight and Type. |

## Development Gotchas

1. **MVVM Integrity**: No business logic (math, validation) should be in the View. Properties in the View should be bound to the ViewModel.
2. **Craft & Martial Arts**: These are dynamic `ObservableList` collections. Use `data.getAbilityRating(Name)` for highest rating.
3. **Charm ID Generation**: **CRITICAL**. Never hardcode charm IDs. Use `DefinitionId.forCharm(sourceId, kind, exaltType, name, ability)` to match the importer. Shared kinds require a null owner; native Exalted Charms require an explicit owner.
4. **Save/Load**: Equipment instances embed their complete item data in character saves and undo snapshots; never resolve them from templates on load or write character edits back to templates. Link-only equipment saves are unsupported. Always update `CharacterSaveState` AND `CharacterData` when adding new persistent fields.
5. **GSON Compatibility**: Redundant fields (like `ability` in charms) are no longer serialized. They are transient or inferred from parents.
6. **Dialog Handling**: Equipment dialogs are refactored to MVVM. Use `FluentViewLoader` to create them via `DefaultEquipmentDialogService`.
7. **Logging**: Standardized on **SLF4J + Logback**. Avoid `System.out`.
8. **Accessibility**: Always link labels to controls using `setLabelFor` and provide `setAccessibleText`. Never assume the layout alone provides enough context for screen readers.
9. **Copyrighted Material**: **NEVER** commit PDF files or imported JSON data (Charms, Spells, etc.) to the repository. Use the `data_source/` directory for local testing.
10. **Martial Arts Style Persistence**: Since Martial Arts style names can change, custom styles are saved in files named after their UUID (`{uuid}.json`). The system identifies styles by scanning the internal `ability` field in these JSON files. Avoid creating files named after the style name itself to prevent breakage when the user renames the style.
11. **Delayed File Creation**: Database entries for new custom styles should only be created when the user first commits a valid name, to avoid cluttering the data directory with empty or "Untitled" style files.

## File Map
- `src/main/java/com/vibethema/Main.java`: App Launcher.
- `src/main/java/com/vibethema/ui/`: JavaView implementations (StatsTab, MainView, etc.).
- `src/main/java/com/vibethema/viewmodel/`: ViewModel implementations.
- `src/main/java/com/vibethema/model/`: Central facade (`CharacterData`) and serialization (`CharacterSaveState`).
    - `traits/`, `equipment/`, `mystic/`, `combat/`, `social/`, `progression/`: Functional model partitions.
    - `logic/`: Rule engines and calculation logic.
- `src/main/java/com/vibethema/service/`: Business services (PDF, Charms, Equipment).
- `src/main/resources/`: CSS, JSON data, and Logback configuration.
- `src/main/java/com/vibethema/util/PdfImportTool.java`: CLI for PDF extraction and inspection.

## AI Workflow
1. **Unit tests**: MANDATORY for all model, service, and ViewModel logic. Use JUnit 5 and Mockito.
2. **Verification**: Always run `./scripts/verify.sh` before completing a task. This script filters for errors and ensures the project compiles and tests pass.
3. **Coverage**: Periodically run `mvn test jacoco:report` to verify the impact of your changes on code coverage. Avoid decreasing coverage for core logic.
4. **Logging**: Use SLF4J: `private static final Logger logger = LoggerFactory.getLogger(ClassName.class);`
5. **Architecture**: Always check if a change requires a new View-ViewModel pair.
6. **Character Mode Constraints**: When a character is in `EXPERIENCED` mode, certain fields (Caste, Supernal Ability) should be visually locked (represented by labels instead of ComboBoxes) to prevent core identity changes after creation.
   **Essence is a manual choice in experienced mode.** Players and Storytellers may set it at their discretion, including outside the Core rulebook’s XP thresholds. Any XP threshold display should be advisory and allow manual edits at every XP balance.
7. **Formatting**: Always run `./scripts/format.sh` before committing to ensure consistent style and optimized imports.
8. **Update this file**: Keep this documentation synchronized with architecture changes.
9. **Commits**: Descriptive messages with logical task breakdown.
