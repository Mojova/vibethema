package com.vibethema.viewmodel;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;

import com.vibethema.model.*;
import com.vibethema.model.mystic.*;
import com.vibethema.model.traits.*;
import com.vibethema.service.CharmDataService;
import com.vibethema.service.EquipmentDataService;
import com.vibethema.service.PdfExportService;
import com.vibethema.service.SystemDataService;
import com.vibethema.viewmodel.charms.CharmsViewModel;
import com.vibethema.viewmodel.equipment.EquipmentViewModel;
import com.vibethema.viewmodel.experience.ExperienceViewModel;
import com.vibethema.viewmodel.util.Messenger;
import de.saxsys.mvvmfx.utils.notifications.NotificationObserver;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javafx.application.Platform;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

public class MainViewModelTest {

    @BeforeAll
    static void initToolkit() throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);
        try {
            Platform.startup(latch::countDown);
        } catch (IllegalStateException e) {
            // Toolkit already started
            latch.countDown();
        }
        latch.await(5, TimeUnit.SECONDS);
    }

    @TempDir Path tempDir;

    private MainViewModel viewModel;
    private CharacterData data;
    private EquipmentDataService equipmentService;
    private CharmDataService charmDataService;
    private SystemDataService systemDataService;
    private PdfExportService pdfExportService;

    @BeforeEach
    void setUp() throws InterruptedException {
        data = new CharacterData();
        systemDataService = Mockito.mock(SystemDataService.class);
        equipmentService = Mockito.mock(EquipmentDataService.class);
        charmDataService = Mockito.mock(CharmDataService.class);
        pdfExportService = Mockito.mock(PdfExportService.class);

        // By default, assume core data is imported for these tests
        when(systemDataService.isCoreDataImported()).thenReturn(true);
        CountDownLatch initialLoadFinished = new CountDownLatch(1);
        when(equipmentService.loadEquipmentTags()).thenReturn(new HashMap<>());
        when(charmDataService.loadKeywords())
                .thenAnswer(invocation -> {
                    initialLoadFinished.countDown();
                    return Collections.emptyList();
                });

        viewModel =
                new MainViewModel(
                        data,
                        systemDataService,
                        equipmentService,
                        charmDataService,
                        pdfExportService);
        assertTrue(
                initialLoadFinished.await(5, TimeUnit.SECONDS),
                "Initial data loading should finish before mocks are reconfigured");
    }

    @Test
    void testAsyncDataLoading() throws InterruptedException {
        // Create local mocks to avoid race conditions with the background thread started in setUp()
        EquipmentDataService localEquipmentService = Mockito.mock(EquipmentDataService.class);
        CharmDataService localCharmDataService = Mockito.mock(CharmDataService.class);

        // Prepare mock data
        Map<String, List<EquipmentDataService.Tag>> mockTags = new HashMap<>();
        mockTags.put(
                "weapon", List.of(new EquipmentDataService.Tag("Lethal", "Causes lethal damage")));

        com.vibethema.model.mystic.Keyword mockKeyword = new com.vibethema.model.mystic.Keyword();
        mockKeyword.setName("Aggravated");
        mockKeyword.setDescription("Causes aggravated damage");

        // Stub local mocks BEFORE creating the ViewModel
        doReturn(mockTags).when(localEquipmentService).loadEquipmentTags();
        doReturn(List.of(mockKeyword)).when(localCharmDataService).loadKeywords();

        // Trigger background loading by creating ViewModel with local mocks
        viewModel =
                new MainViewModel(
                        data,
                        systemDataService,
                        localEquipmentService,
                        localCharmDataService,
                        Mockito.mock(PdfExportService.class));

        // Wait briefly for the background thread to complete
        int attempts = 0;
        while ((viewModel.getTagDescriptions().isEmpty() || viewModel.getKeywordDefs().isEmpty())
                && attempts < 10) {
            Thread.sleep(100);
            attempts++;
        }

        assertEquals("Causes lethal damage", viewModel.getTagDescriptions().get("Lethal"));
        assertEquals("Causes aggravated damage", viewModel.getKeywordDefs().get("Aggravated"));
    }

    @Test
    void testNewCharacterRequestWhenClean() {
        // First set some state, which will mark it dirty
        viewModel.getData().nameProperty().set("Modified");
        // Then manually mark it clean to simulate a "just saved" state
        viewModel.getData().setDirty(false);

        viewModel.onNewCharacterRequest();

        assertEquals("", viewModel.getData().nameProperty().get());
        assertFalse(viewModel.dirtyProperty().get());
    }

    @Test
    void testNewCharacterRequestWhenDirtyPublishesConfirmation() {
        AtomicReference<String> receivedMessage = new AtomicReference<>();
        viewModel.getData().setDirty(true);

        NotificationObserver observer = (name, payload) -> receivedMessage.set(name);
        Messenger.subscribe("confirm_discard_changes", observer);

        try {
            viewModel.onNewCharacterRequest();
            assertEquals("confirm_discard_changes", receivedMessage.get());
        } finally {
            Messenger.unsubscribe("confirm_discard_changes", observer);
        }
    }

    @Test
    void testSaveRequestWhenNoFileCallsSaveAs() {
        AtomicReference<Object[]> receivedPayload = new AtomicReference<>();
        viewModel.currentFileProperty().set(null);
        viewModel.getData().nameProperty().set("Tulentanssija");

        NotificationObserver observer = (name, payload) -> receivedPayload.set(payload);
        Messenger.subscribe("request_save_as", observer);

        try {
            viewModel.onSaveRequest();
            assertNotNull(receivedPayload.get());
            assertEquals("Tulentanssija.vbtm", receivedPayload.get()[0]);
        } finally {
            Messenger.unsubscribe("request_save_as", observer);
        }
    }

    @Test
    void testSaveRequestWhenFileExistsSavesDirectly() throws java.io.IOException {
        java.io.File mockFile = tempDir.resolve("direct.vbtm").toFile();
        viewModel.currentFileProperty().set(mockFile);
        viewModel.getData().setDirty(true);

        AtomicReference<String> receivedMessage = new AtomicReference<>();
        NotificationObserver observer = (name, payload) -> receivedMessage.set(name);
        Messenger.subscribe("request_save_as", observer);

        try {
            viewModel.onSaveRequest();

            // Verify it saved (not dirty anymore)
            assertFalse(viewModel.dirtyProperty().get());
            // Verify NO notification was sent (because it saved directly)
            assertNull(receivedMessage.get());
            // Verify file actually exists
            assertTrue(mockFile.exists());
        } finally {
            Messenger.unsubscribe("request_save_as", observer);
        }
    }

    @Test
    void loadsASavedCharacterWithoutAddingDefaultWeapons() {
        var file = tempDir.resolve("Väinö.vbtm").toFile();
        viewModel.getData().nameProperty().set("Väinö");
        viewModel.saveCharacter(file);
        when(equipmentService.loadWeapon(com.vibethema.model.equipment.Weapon.UNARMED_ID))
                .thenReturn(new com.vibethema.model.equipment.Weapon("Unarmed"));
        viewModel.resetToNew();
        assertFalse(data.getWeapons().isEmpty());

        assertTrue(viewModel.loadCharacter(file));
        assertEquals(file, viewModel.currentFileProperty().get());
        assertEquals("Väinö", data.nameProperty().get());
        assertTrue(data.getWeapons().isEmpty());
        assertFalse(viewModel.dirtyProperty().get());
    }

    @Test
    void failedCharacterLoadPreservesTheCurrentCharacter() throws Exception {
        var original = tempDir.resolve("current.vbtm").toFile();
        viewModel.saveCharacter(original);
        data.nameProperty().set("Unsaved name");
        var invalid = tempDir.resolve("invalid.vbtm");
        Files.writeString(
                invalid,
                """
                {"mode":"EXPERIENCED","name":"Other name","caste":"INVALID_CASTE"}
                """);

        assertFalse(viewModel.loadCharacter(invalid.toFile()));
        assertEquals(original, viewModel.currentFileProperty().get());
        assertEquals("Unsaved name", data.nameProperty().get());
        assertEquals(CharacterMode.CREATION, data.getMode());
        assertTrue(viewModel.dirtyProperty().get());
    }

    @Test
    void testSaveAsRequestAlwaysPublishesNotification() {
        java.io.File mockFile = tempDir.resolve("existing.vbtm").toFile();
        viewModel.currentFileProperty().set(mockFile);

        AtomicReference<Object[]> receivedPayload = new AtomicReference<>();
        NotificationObserver observer = (name, payload) -> receivedPayload.set(payload);
        Messenger.subscribe("request_save_as", observer);

        try {
            viewModel.onSaveAsRequest();
            assertNotNull(receivedPayload.get());
            assertEquals("existing.vbtm", receivedPayload.get()[0]);
        } finally {
            Messenger.unsubscribe("request_save_as", observer);
        }
    }

    @Test
    void testSaveAsRequestSuggestedNameWithCharacterName() {
        viewModel.currentFileProperty().set(null);
        viewModel.getData().nameProperty().set("Sol Invictus");

        AtomicReference<Object[]> receivedPayload = new AtomicReference<>();
        NotificationObserver observer = (name, payload) -> receivedPayload.set(payload);
        Messenger.subscribe("request_save_as", observer);

        try {
            viewModel.onSaveAsRequest();
            assertEquals("Sol Invictus.vbtm", receivedPayload.get()[0]);
        } finally {
            Messenger.unsubscribe("request_save_as", observer);
        }
    }

    @Test
    void testLoadRequestWhenDirtyPublishesConfirmation() {
        AtomicReference<String> receivedMessage = new AtomicReference<>();
        viewModel.getData().setDirty(true);

        NotificationObserver observer = (name, payload) -> receivedMessage.set(name);
        Messenger.subscribe("confirm_discard_changes", observer);

        try {
            viewModel.onLoadRequest();
            assertEquals("confirm_discard_changes", receivedMessage.get());
        } finally {
            Messenger.unsubscribe("confirm_discard_changes", observer);
        }
    }

    @Test
    void testExportPdfRequestPublishesWithSuggestedName() {
        AtomicReference<Object[]> receivedPayload = new AtomicReference<>();
        viewModel.currentFileProperty().set(new java.io.File("Hero.vbtm"));

        NotificationObserver observer = (name, payload) -> receivedPayload.set(payload);
        Messenger.subscribe("request_pdf_save_location", observer);

        try {
            viewModel.onExportPdfRequest();
            assertNotNull(receivedPayload.get());
            assertEquals("Hero.pdf", receivedPayload.get()[0]);
        } finally {
            Messenger.unsubscribe("request_pdf_save_location", observer);
        }
    }

    @Test
    void testResetToNewPreservesObjectIdentity() {
        CharacterData originalData = viewModel.getData();
        viewModel.getData().nameProperty().set("ToBeCleared");

        viewModel.resetToNew();

        assertSame(
                originalData,
                viewModel.getData(),
                "CharacterData instance must be preserved for bindings");
        assertEquals("", viewModel.getData().nameProperty().get());
    }

    @Test
    void testRefreshImportStatusUpdatesPropertyAndPublishes() {
        AtomicReference<String> receivedMessage = new AtomicReference<>();
        NotificationObserver observer = (name, payload) -> receivedMessage.set(name);
        Messenger.subscribe("refresh_all_ui", observer);

        try {
            // Initially true from setUp()
            assertTrue(viewModel.coreDataImportedProperty().get());

            // Mock returns false
            when(systemDataService.isCoreDataImported()).thenReturn(false);
            viewModel.refreshImportStatus();

            assertFalse(viewModel.coreDataImportedProperty().get());
            assertEquals("refresh_all_ui", receivedMessage.get());

            // Mock returns true
            receivedMessage.set(null);
            when(systemDataService.isCoreDataImported()).thenReturn(true);
            Keyword keyword = new Keyword();
            keyword.setName("New Keyword");
            keyword.setDescription("Imported Charm keyword");
            when(charmDataService.loadKeywords()).thenReturn(List.of(keyword));
            when(equipmentService.loadEquipmentTags())
                    .thenReturn(
                            Map.of(
                                    "weapon",
                                    List.of(
                                            new EquipmentDataService.Tag(
                                                    "New Tag", "Imported equipment tag"))));
            viewModel.refreshImportStatus();

            assertTrue(viewModel.coreDataImportedProperty().get());
            assertEquals("refresh_all_ui", receivedMessage.get());
            assertEquals("Imported Charm keyword", viewModel.getKeywordDefs().get("New Keyword"));
            assertEquals("Imported equipment tag", viewModel.getTagDescriptions().get("New Tag"));
        } finally {
            Messenger.unsubscribe("refresh_all_ui", observer);
        }
    }

    @Test
    void testShowDatabaseStatsPublishesNotification() {
        AtomicReference<Object[]> receivedPayload = new AtomicReference<>();
        NotificationObserver observer = (name, payload) -> receivedPayload.set(payload);
        Messenger.subscribe("show_info_alert", observer);

        try {
            // The constructor's background loader may still be using these mocks.
            doReturn(50).when(charmDataService).getGlobalCharmCount();
            doReturn(10).when(charmDataService).getGlobalSpellCount();
            doReturn(20).when(equipmentService).getTotalEquipmentCount();

            viewModel.showDatabaseStats();

            assertNotNull(receivedPayload.get());
            assertEquals("Database Statistics", receivedPayload.get()[0]);
            String msg = (String) receivedPayload.get()[1];
            assertTrue(msg.contains("50"));
            assertTrue(msg.contains("10"));
            assertTrue(msg.contains("20"));
        } finally {
            Messenger.unsubscribe("show_info_alert", observer);
        }
    }

    @Test
    void testCheckMissingDataPublishesNotification() {
        AtomicReference<Object[]> receivedPayload = new AtomicReference<>();
        NotificationObserver observer = (name, payload) -> receivedPayload.set(payload);
        Messenger.subscribe("show_info_alert", observer);

        try {
            when(systemDataService.isCoreDataImported()).thenReturn(false);
            viewModel.checkMissingData();

            assertNotNull(receivedPayload.get());
            assertTrue(((String) receivedPayload.get()[0]).contains("Data Check"));
            assertTrue(((String) receivedPayload.get()[1]).contains("missing"));
        } finally {
            Messenger.unsubscribe("show_info_alert", observer);
        }
    }

    @Test
    void testShowAboutDialogPublishesNotification() {
        AtomicReference<Object[]> receivedPayload = new AtomicReference<>();
        NotificationObserver observer = (name, payload) -> receivedPayload.set(payload);
        Messenger.subscribe("show_about_dialog", observer);

        try {
            viewModel.showAboutDialog();

            assertNotNull(receivedPayload.get());
            assertEquals("About Vibethema", receivedPayload.get()[0]);
            String msg = (String) receivedPayload.get()[1];
            assertTrue(msg.contains("Version"));
            assertTrue(msg.contains("GPL v3.0"));
            assertTrue(msg.contains("not official Exalted material"));
        } finally {
            Messenger.unsubscribe("show_about_dialog", observer);
        }
    }

    @Test
    void testValidateCasteChangeNoConflicts() {
        data.casteProperty().set(Caste.DAWN);
        MainViewModel.CasteChangeReport report = viewModel.validateCasteChange(Caste.ZENITH);

        assertTrue(report.isEmpty());
        assertEquals(0, report.lostCasteAbilities().size());
        assertNull(report.lostSupernal());
        assertTrue(report.illegalCharmNames().isEmpty());
    }

    @Test
    void testValidateCasteChangeWithAbilityLoss() {
        data.casteProperty().set(Caste.DAWN);
        data.getCasteAbility(Ability.ARCHERY).set(true); // Dawn ability
        data.getCasteAbility(Ability.MELEE).set(true); // Dawn ability

        // Zenith does not have Archery or Melee in its list
        MainViewModel.CasteChangeReport report = viewModel.validateCasteChange(Caste.ZENITH);

        assertFalse(report.isEmpty());
        assertEquals(2, report.lostCasteAbilities().size());
        assertTrue(report.lostCasteAbilities().contains(Ability.ARCHERY));
        assertTrue(report.lostCasteAbilities().contains(Ability.MELEE));
    }

    @Test
    void testValidateCasteChangeWithSupernalAndCharmLoss() {
        data.casteProperty().set(Caste.DAWN);
        data.getCasteAbility(Ability.ARCHERY).set(true);
        data.supernalAbilityProperty().set("Archery");
        data.essenceProperty().set(1);

        // Add a charm that requires Essence 3
        PurchasedCharm pc = new PurchasedCharm("charm-1", "Blazing Solar Bolt", "Archery");
        data.getUnlockedCharms().add(pc);

        SolarCharm def = new SolarCharm();
        def.setId("charm-1");
        def.setName("Blazing Solar Bolt");
        def.setAbility("Archery");
        def.setMinEssence(3);

        when(charmDataService.loadCharmsForAbility("Archery")).thenReturn(List.of(def));

        // Change to Zenith (Archery is not a Zenith ability)
        MainViewModel.CasteChangeReport report = viewModel.validateCasteChange(Caste.ZENITH);

        assertEquals("Archery", report.lostSupernal());
        assertTrue(report.illegalCharmNames().contains("Blazing Solar Bolt"));
    }

    @Test
    void testApplyCasteChangeCleansUpModel() {
        data.casteProperty().set(Caste.DAWN);
        data.getCasteAbility(Ability.ARCHERY).set(true);
        data.supernalAbilityProperty().set("Archery");
        data.getUnlockedCharms()
                .add(new PurchasedCharm("charm-1", "Blazing Solar Bolt", "Archery"));

        List<Ability> lostAbilities = List.of(Ability.ARCHERY);
        List<String> illegalCharms = List.of("Blazing Solar Bolt");
        MainViewModel.CasteChangeReport report =
                new MainViewModel.CasteChangeReport(lostAbilities, "Archery", illegalCharms);

        viewModel.applyCasteChange(Caste.ZENITH, report);

        assertEquals(Caste.ZENITH, data.casteProperty().get());
        assertFalse(data.getCasteAbility(Ability.ARCHERY).get());
        assertTrue(data.getUnlockedCharms().isEmpty());
    }

    @Test
    void testGenerateCasteChangeWarning() {
        List<Ability> lostAbilities = List.of(Ability.ARCHERY, Ability.MELEE);
        List<String> illegalCharms = List.of("Blazing Solar Bolt");
        MainViewModel.CasteChangeReport report =
                new MainViewModel.CasteChangeReport(lostAbilities, "Archery", illegalCharms);

        String warning = viewModel.generateCasteChangeWarning(Caste.ZENITH, report);

        assertTrue(warning.contains("Zenith"));
        assertTrue(warning.contains("Archery"));
        assertTrue(warning.contains("Melee"));
        assertTrue(warning.contains("Blazing Solar Bolt"));
        assertTrue(warning.contains("no longer a Caste ability"));
    }

    @Test
    void testExportToPdfSuccess() throws java.io.IOException {
        java.io.File mockFile = tempDir.resolve("test.pdf").toFile();
        AtomicReference<String> receivedMessage = new AtomicReference<>();
        NotificationObserver observer = (name, payload) -> receivedMessage.set(name);
        Messenger.subscribe("pdf_export_success", observer);

        try {
            viewModel.exportToPdf(mockFile);
            Mockito.verify(pdfExportService).exportToPdf(data, mockFile);
            assertEquals("pdf_export_success", receivedMessage.get());
        } finally {
            Messenger.unsubscribe("pdf_export_success", observer);
        }
    }

    @Test
    void testExportToPdfFailure() throws java.io.IOException {
        java.io.File mockFile = tempDir.resolve("fail.pdf").toFile();
        Mockito.doThrow(new java.io.IOException("Disk Full"))
                .when(pdfExportService)
                .exportToPdf(data, mockFile);

        AtomicReference<String> receivedMessage = new AtomicReference<>();
        NotificationObserver observer = (name, payload) -> receivedMessage.set(name);
        Messenger.subscribe("pdf_export_error", observer);

        try {
            viewModel.exportToPdf(mockFile);
            assertEquals("pdf_export_error", receivedMessage.get());
        } finally {
            Messenger.unsubscribe("pdf_export_error", observer);
        }
    }

    @Test
    void testPrepareNewCustomCharmSolar() {
        Charm charm = viewModel.prepareNewCustomCharm("Athletics", "Ability");
        assertNotNull(charm);
        assertTrue(charm instanceof SolarCharm);
        assertEquals("Athletics", charm.getAbility());
        assertEquals(com.vibethema.model.mystic.CharmKind.EXALTED, charm.getKind());
        assertTrue(charm.isCustom());
        assertTrue(charm.getName().startsWith("New Charm"));
    }

    @Test
    void testPrepareNewCustomCharmMartialArts() {
        Charm charm = viewModel.prepareNewCustomCharm("Single Point", "Martial Arts Style");
        assertNotNull(charm);
        assertTrue(charm instanceof MartialArtsCharm);
        assertEquals("Single Point", charm.getAbility());
        assertEquals(com.vibethema.model.mystic.CharmKind.MARTIAL_ARTS, charm.getKind());
        assertTrue(charm.isCustom());
    }

    @Test
    void testPrepareNewCustomCharmEvocation() {
        Charm charm = viewModel.prepareNewCustomCharm("Volcano Cutter", "Evocation");
        assertNotNull(charm);
        assertTrue(charm instanceof Evocation);
        assertEquals("Volcano Cutter", charm.getAbility());
        assertEquals(com.vibethema.model.mystic.CharmKind.EVOCATION, charm.getKind());
        assertTrue(charm.getName().startsWith("New Evocation"));
    }

    @Test
    void testResolveNavigationTargetSolar() {
        MainViewModel.NavigationTarget target = viewModel.resolveNavigationTarget("Athletics");
        assertEquals("Solar Charms", target.tabName());
        assertEquals("Ability", target.filterType());
        assertEquals("Athletics", target.filterValue());
    }

    @Test
    void testResolveNavigationTargetMartialArts() {
        CharacterData data = viewModel.getData();
        data.getMartialArtsStyles()
                .add(new com.vibethema.model.traits.MartialArtsStyle("ma1", "Single Point", 1));

        MainViewModel.NavigationTarget target = viewModel.resolveNavigationTarget("Single Point");
        assertEquals("Martial Arts", target.tabName());
        assertEquals("Martial Arts Style", target.filterType());
        assertEquals("Single Point", target.filterValue());
    }

    @Test
    void testResolveEvocationTarget() {
        MainViewModel.NavigationTarget target = viewModel.resolveEvocationTarget("Volcano Cutter");
        assertEquals("Solar Charms", target.tabName());
        assertEquals("Ability", target.filterType());
        assertEquals("Volcano Cutter", target.filterValue());
    }

    @Test
    void testSubViewModelFactories() {
        // Verify lazy loading and caching for various sub-ViewModels
        StatsViewModel s1 = viewModel.getStatsViewModel();
        StatsViewModel s2 = viewModel.getStatsViewModel();
        assertNotNull(s1);
        assertSame(s1, s2, "StatsViewModel should be cached");

        MeritsViewModel m1 = viewModel.getMeritsViewModel();
        assertNotNull(m1);
        assertSame(m1, viewModel.getMeritsViewModel());

        CharmsViewModel c1 = viewModel.getCharmsViewModel("Ability");
        CharmsViewModel c2 = viewModel.getCharmsViewModel("Ability");
        CharmsViewModel c3 = viewModel.getCharmsViewModel("Martial Arts Style");
        assertNotNull(c1);
        assertSame(c1, c2, "CharmsViewModel for the same filter should be cached");
        assertNotSame(c1, c3, "CharmsViewModel for different filters should be separate");

        EquipmentViewModel e1 = viewModel.getEquipmentViewModel();
        assertNotNull(e1);
        assertSame(e1, viewModel.getEquipmentViewModel());

        ExperienceViewModel exp1 = viewModel.getExperienceViewModel();
        assertNotNull(exp1);
        assertSame(exp1, viewModel.getExperienceViewModel());
    }

    @Test
    void finalizationRejectsIncompleteCharacterWithoutChangingState() {
        CharacterSaveState before = data.exportState();
        viewModel.proceedWithFinalization();
        assertEquals(CharacterMode.CREATION, data.getMode());
        assertNull(data.getCreationSnapshot());
        assertEquals(before, data.exportState());
    }

    @Test
    void finalizationRechecksStateAfterConfirmationWasOpened() {
        var ready = com.vibethema.model.logic.CreationTestCharacters.ready();
        data.importState(ready.exportState(), equipmentService);
        for (Charm charm : com.vibethema.model.logic.CreationTestCharacters.definitions()) {
            when(charmDataService.findCharmById(charm.getId())).thenReturn(charm);
        }
        viewModel.getFooterViewModel().update();
        assertFalse(viewModel.getFooterViewModel().finalizeDisabledProperty().get());
        data.supernalAbilityProperty().set("");
        viewModel.proceedWithFinalization();
        assertEquals(CharacterMode.CREATION, data.getMode());
        assertNull(data.getCreationSnapshot());
        data.supernalAbilityProperty().set("Melee");
        viewModel.proceedWithFinalization();
        assertEquals(CharacterMode.EXPERIENCED, data.getMode());
        assertNotNull(data.getCreationSnapshot());
        var snapshot = data.getCreationSnapshot();
        viewModel.proceedWithFinalization();
        assertSame(snapshot, data.getCreationSnapshot());
    }
}
