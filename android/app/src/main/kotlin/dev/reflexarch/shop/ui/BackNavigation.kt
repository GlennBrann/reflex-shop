package dev.reflexarch.shop.ui

import dev.reflexarch.shop.core.navigation.AppRoot

/**
 * Android's system back. Core decides what back means (AppRoot.handleBack): pop a screen,
 * then Cart → Shop. When Core has nothing to do, the app closes, as Android users expect.
 */
fun handleSystemBack(root: AppRoot, finish: () -> Unit) {
    if (!root.handleBack()) finish()
}
