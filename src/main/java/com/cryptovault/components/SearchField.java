package com.cryptovault.components;

import javafx.scene.control.TextField;

/** Search input with a leading glyph prompt. */
public class SearchField extends TextField {
    public SearchField(String prompt) {
        super();
        setPromptText("⌕  " + prompt);
        getStyleClass().add("search-field");
        setPrefWidth(260);
    }
}
