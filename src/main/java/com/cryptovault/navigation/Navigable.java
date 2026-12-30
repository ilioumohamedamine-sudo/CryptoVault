package com.cryptovault.navigation;

/** Implemented by page controllers that need to trigger navigation. */
public interface Navigable {
    void setNavigation(NavigationService navigation);
}
