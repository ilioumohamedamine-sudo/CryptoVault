package com.cryptovault.navigation;

import com.cryptovault.components.EmptyState;
import com.cryptovault.components.SectionHeader;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.VBox;

/**
 * Shared controller for all placeholder pages. Renders a polished
 * "coming soon" state identifying the phase that will implement it.
 */
public class PlaceholderController {

    @FXML private ScrollPane scrollPane;

    private NavigationService.Page page;

    @FXML
    public void initialize() {
        // Content is injected by NavigationService after load.
    }

    public void configure(NavigationService.Page page) {
        this.page = page;
        render();
    }

    private void render() {
        VBox content = new VBox(20);
        content.setStyle("-fx-padding: 8;");

        content.getChildren().add(new SectionHeader(page.title));
        Label subtitle = new Label(page.breadcrumb + "  /  " + page.title);
        subtitle.getStyleClass().add("page-subtitle");
        content.getChildren().add(subtitle);

        EmptyState empty = new EmptyState(
                "◌",
                page.placeholderTitle,
                page.placeholderMessage + "  (Planned for " + page.phaseLabel + ".)");
        content.getChildren().add(empty);

        if (scrollPane != null) {
            scrollPane.setContent(content);
        }
    }
}
