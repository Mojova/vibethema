package com.vibethema.viewmodel.charms;

import com.vibethema.model.*;
import com.vibethema.model.logic.CharmPurchaseRules;
import com.vibethema.model.mystic.*;
import com.vibethema.model.traits.*;
import com.vibethema.service.CharmDataService;
import com.vibethema.viewmodel.MainViewModel.CheckpointRequest;
import com.vibethema.viewmodel.util.Messenger;
import de.saxsys.mvvmfx.ViewModel;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javafx.beans.property.*;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class CharmDetailsViewModel implements ViewModel {
    private static final Logger logger = LoggerFactory.getLogger(CharmDetailsViewModel.class);

    private final CharacterData data;
    private final CharmDataService dataService;
    private final Map<String, String> keywordDefs;

    private final ObjectProperty<Charm> selectedCharm = new SimpleObjectProperty<>();
    private final StringProperty filterType = new SimpleStringProperty("Ability");
    private final StringProperty artifactName = new SimpleStringProperty("");

    // Detail properties
    private final StringProperty detailTitle = new SimpleStringProperty("No Charm Selected");
    private final StringProperty detailReqs = new SimpleStringProperty("");
    private final StringProperty costText = new SimpleStringProperty("");
    private final StringProperty typeText = new SimpleStringProperty("");
    private final StringProperty durationText = new SimpleStringProperty("");
    private final ObservableList<String> keywords = FXCollections.observableArrayList();
    private final StringProperty descriptionText = new SimpleStringProperty("");

    // Action button properties
    private final StringProperty purchaseBtnText = new SimpleStringProperty("Purchase Charm");
    private final BooleanProperty purchaseBtnDisabled = new SimpleBooleanProperty(true);
    private final BooleanProperty purchaseBtnVisible = new SimpleBooleanProperty(false);
    private final StringProperty purchaseBtnStyle = new SimpleStringProperty("-fx-base: #d4af37;");

    private final StringProperty refundBtnText = new SimpleStringProperty("Refund");
    private final BooleanProperty refundBtnVisible = new SimpleBooleanProperty(false);

    private final BooleanProperty deleteCustomBtnVisible = new SimpleBooleanProperty(false);
    private final StringProperty deleteCustomBtnText =
            new SimpleStringProperty("Delete Custom Charm");

    private final BooleanProperty editBtnVisible = new SimpleBooleanProperty(false);

    public CharmDetailsViewModel(
            CharacterData data, CharmDataService dataService, Map<String, String> keywordDefs) {
        this.data = data;
        this.dataService = dataService;
        this.keywordDefs = keywordDefs;

        // Reimports can replace the selected definition while keeping its ID and equality.
        selectedCharm.addListener(obs -> updateSidebar(selectedCharm.get()));

        // Subscribe to selection updates from the tree
        Messenger.subscribe(
                "charm_selected",
                (name, payload) -> {
                    if (payload != null && payload.length > 0 && payload[0] instanceof Charm) {
                        selectedCharm.set((Charm) payload[0]);
                    } else if (payload != null && payload.length > 0 && payload[0] == null) {
                        selectedCharm.set(null);
                    }
                });

        // Context info for the "term" (Charm or Evocation)
        Messenger.subscribe(
                "charm_context_update",
                (name, payload) -> {
                    if (payload != null && payload.length >= 2) {
                        filterType.set((String) payload[0]);
                        artifactName.set((String) payload[1]);
                        updateSidebar(selectedCharm.get());
                    }
                });

        Messenger.subscribe(
                "refresh_all_ui", (name, payload) -> updateSidebar(selectedCharm.get()));
    }

    public void updateSidebar(Charm c) {
        if (c == null) {
            detailTitle.set("No Charm Selected");
            detailReqs.set("");
            costText.set("");
            typeText.set("");
            durationText.set("");
            keywords.clear();
            descriptionText.set("");
            purchaseBtnVisible.set(false);
            refundBtnVisible.set(false);
            deleteCustomBtnVisible.set(false);
            editBtnVisible.set(false);
            return;
        }

        detailTitle.set(c.getName());

        String prereqStr = describePrerequisites(c.getPrerequisites());

        if (CharmPurchaseRules.requiresStorytellerApproval(c)) prereqStr = "Storyteller approval";
        List<String> minimums = new ArrayList<>();
        if (!"Evocation".equals(filterType.get())
                && !(c instanceof SolarCharm solar && solar.isSpecial())) {
            minimums.add(c.getAbility() + " " + c.getMinAbility());
        }
        if (c instanceof SolarCharm solar) {
            solar.getAdditionalAbilityMinimums()
                    .forEach((name, rating) -> minimums.add(name + " " + rating));
        }
        minimums.add("Essence " + c.getMinEssence());
        String baseReqs = "Mins: " + String.join(", ", minimums) + "\nPrereqs: " + prereqStr;
        if (c instanceof SolarCharm solar && solar.getRepurchaseEssence() != null) {
            baseReqs += "\nRepurchase: Essence " + solar.getRepurchaseEssence();
        }
        if (c.getRulesRevisionSource() != null) {
            baseReqs += "\nRules revised by " + c.getRulesRevisionSource();
        }

        if (c.getImportWarnings() != null && !c.getImportWarnings().isEmpty()) {
            baseReqs = "⚠️ WARNING: Problematic Import\n" + baseReqs;
        }
        detailReqs.set(baseReqs);
        costText.set(c.getCost() != null ? c.getCost() : "");
        typeText.set(c.getType() != null ? c.getType() : "");
        durationText.set(c.getDuration() != null ? c.getDuration() : "");
        keywords.setAll(c.getKeywords() != null ? c.getKeywords() : new ArrayList<>());
        descriptionText.set(c.getFullText() != null ? c.getFullText() : "");

        updateButtonStates(c);
        editBtnVisible.set(true);
    }

    private String describePrerequisites(PrerequisiteRule rule) {
        if (rule == null) return "None";
        return switch (rule.getType()) {
            case "charm" -> resolveCharmName(rule.getCharmId());
            case "allOf" -> joinRules(rule.getRequirements(), " and ");
            case "anyOf" -> joinRules(rule.getOptions(), " or ");
            case "countOf" ->
                    "Any "
                            + rule.getCount()
                            + " of: "
                            + rule.getCharmIds().stream()
                                    .map(this::resolveCharmName)
                                    .collect(java.util.stream.Collectors.joining(", "));
            case "countFromAbilities" -> {
                String from =
                        rule.getAbilities() == null ? "" : String.join(", ", rule.getAbilities());
                if (rule.isExcludeExcellencies()) {
                    yield "Other non-Excellency "
                            + from
                            + " Charms: "
                            + rule.getSatisfiedCount(data)
                            + "/"
                            + rule.getCount();
                }
                yield "Any " + rule.getCount() + " Charms from " + from;
            }
            case "countFromSingleAbility" -> "Any " + rule.getCount() + " Charms from one Ability";
            case "bridgeFromOtherAbility" ->
                    "Any " + rule.getRequiredCount(data) + " Charms from one other Ability";
            case "countMatchingPredicate" -> {
                String predicate = rule.getPredicate();
                String casteFavoredPrefix = "abilityIsCasteOrFavored:";
                if (predicate != null && predicate.startsWith(casteFavoredPrefix)) {
                    yield predicate.substring(casteFavoredPrefix.length()) + " as Caste or Favored";
                }
                yield "Any " + rule.getCount() + " Charms that " + predicate;
            }
            default -> "Unrecognized prerequisite";
        };
    }

    private String resolveCharmName(String id) {
        if (selectedCharm.get() instanceof Evocation artifactNode) {
            for (Evocation node : data.getEvocations(artifactNode.getArtifactId())) {
                if (node.getId().equals(id)) return node.getName();
            }
        }
        return dataService.getCharmName(id);
    }

    private String joinRules(List<PrerequisiteRule> rules, String separator) {
        if (rules == null || rules.isEmpty()) return "None";
        return rules.stream()
                .map(this::describePrerequisites)
                .collect(java.util.stream.Collectors.joining(separator));
    }

    private void updateButtonStates(Charm c) {
        int count = data.getCharmCount(c.getId());
        boolean bought = data.hasCharm(c.getId());
        boolean eligible = CharmPurchaseRules.meetsRequirements(c, data);
        boolean stackable = CharmPurchaseRules.isStackable(c);

        String term = "Evocation".equals(filterType.get()) ? "Evocation" : "Charm";
        deleteCustomBtnVisible.set(c.isCustom());
        deleteCustomBtnText.set("Delete Custom " + term);

        if (stackable) {
            int limit = CharmPurchaseRules.purchaseLimit(c, data);
            purchaseBtnText.set("Purchase (" + count + "/" + limit + ")");
            purchaseBtnDisabled.set(count >= limit || !eligible);
            purchaseBtnStyle.set("-fx-base: #d4af37;");
            purchaseBtnVisible.set(true);
            refundBtnVisible.set(count > 0);
            refundBtnText.set("Refund " + term);
        } else if (bought) {
            purchaseBtnText.set("Refund " + term);
            purchaseBtnDisabled.set(false);
            purchaseBtnStyle.set("-fx-base: #a03030;");
            purchaseBtnVisible.set(true);
            refundBtnVisible.set(false);
        } else {
            String action =
                    CharmPurchaseRules.requiresStorytellerApproval(c)
                            ? "Approve and Purchase "
                            : "Purchase ";
            purchaseBtnText.set(eligible ? action + term : "Requirements Not Met");
            purchaseBtnDisabled.set(!eligible);
            purchaseBtnStyle.set(eligible ? "-fx-base: #d4af37;" : "-fx-base: #444444;");
            purchaseBtnVisible.set(true);
            refundBtnVisible.set(false);
        }
    }

    public void togglePurchase() {
        Charm c = selectedCharm.get();
        if (c == null) return;
        boolean stackable = CharmPurchaseRules.isStackable(c);
        boolean owned = data.hasCharm(c.getId());

        if ((!owned || stackable) && CharmPurchaseRules.canPurchase(c, data)) {
            if (CharmPurchaseRules.requiresStorytellerApproval(c)) {
                Messenger.publish(
                        "approve_charm_purchase",
                        new Object[] {c.getName(), (Runnable) () -> purchase(c)});
                return;
            }
            purchase(c);
            return;
        } else if (owned && !stackable) {
            data.removeCharm(c.getId());
        }
        updateButtonStates(c);
        Messenger.publish("refresh_all_ui");
    }

    private void purchase(Charm charm) {
        if (!CharmPurchaseRules.canPurchase(charm, data)) return;
        data.addCharm(
                new PurchasedCharm(
                        charm.getId(), charm.getName(), charm.getAbility(), charm.getSourceId()));
        updateButtonStates(charm);
        Messenger.publish("refresh_all_ui");
    }

    public void refundOne() {
        Charm c = selectedCharm.get();
        if (c != null) {
            data.removeOneCharm(c.getId());
            updateButtonStates(c);
            Messenger.publish("refresh_all_ui");
        }
    }

    public void deleteCustom() {
        Charm c = selectedCharm.get();
        if (c != null && c.isCustom()) {
            try {
                if (c instanceof Evocation evocation) {
                    Messenger.publish(
                            "RECORD_UNDO_CHECKPOINT",
                            new CheckpointRequest(
                                    "Charms",
                                    "Delete Evocation: " + c.getName(),
                                    "charm_" + c.getId()));
                    data.deleteEvocation(evocation);
                } else {
                    dataService.deleteCustomCharm(c);
                }
                Messenger.publish("refresh_all_ui");
                selectedCharm.set(null);
            } catch (IllegalArgumentException ex) {
                Messenger.publish(
                        "show_info_alert",
                        new Object[] {"Cannot Delete Evocation", ex.getMessage()});
            } catch (Exception ex) {
                logger.error("Failed to delete custom charm: {}", c.getName(), ex);
            }
        }
    }

    public void onEditRequest() {
        Charm c = selectedCharm.get();
        if (c != null) {
            Messenger.publish(
                    "open_edit_charm_dialog",
                    new Object[] {
                        c, artifactName.get(), filterType.get(), (Runnable) this::refresh
                    });
        }
    }

    private void refresh() {
        updateSidebar(selectedCharm.get());
    }

    // Getters
    public ObjectProperty<Charm> selectedCharmProperty() {
        return selectedCharm;
    }

    public StringProperty detailTitleProperty() {
        return detailTitle;
    }

    public StringProperty detailReqsProperty() {
        return detailReqs;
    }

    public StringProperty costTextProperty() {
        return costText;
    }

    public StringProperty typeTextProperty() {
        return typeText;
    }

    public StringProperty durationTextProperty() {
        return durationText;
    }

    public ObservableList<String> getKeywords() {
        return keywords;
    }

    public StringProperty descriptionTextProperty() {
        return descriptionText;
    }

    public Map<String, String> getKeywordDefs() {
        return keywordDefs;
    }

    public StringProperty purchaseBtnTextProperty() {
        return purchaseBtnText;
    }

    public BooleanProperty purchaseBtnDisabledProperty() {
        return purchaseBtnDisabled;
    }

    public BooleanProperty purchaseBtnVisibleProperty() {
        return purchaseBtnVisible;
    }

    public StringProperty purchaseBtnStyleProperty() {
        return purchaseBtnStyle;
    }

    public StringProperty refundBtnTextProperty() {
        return refundBtnText;
    }

    public BooleanProperty refundBtnVisibleProperty() {
        return refundBtnVisible;
    }

    public BooleanProperty deleteCustomBtnVisibleProperty() {
        return deleteCustomBtnVisible;
    }

    public StringProperty deleteCustomBtnTextProperty() {
        return deleteCustomBtnText;
    }

    public BooleanProperty editBtnVisibleProperty() {
        return editBtnVisible;
    }
}
