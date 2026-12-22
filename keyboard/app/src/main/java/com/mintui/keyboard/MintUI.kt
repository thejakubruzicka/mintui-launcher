package com.mintui.keyboard

import android.content.Intent

/**
 * mintUI ecosystem identity for the keyboard. Other mintUI apps (MintDE launcher, MintOS26 settings, …)
 * can open this app's settings with [ACTION_OPEN_SETTINGS], or discover it through the
 * "com.mintui.ecosystem" meta-data / [CATEGORY_ECOSYSTEM] category declared in the manifest.
 */
object MintUI {
    const val NAME = "mintUI Keyboard"
    const val PRODUCT = "keyboard"
    const val PACKAGE = "com.mintui.keyboard"
    const val ACTION_OPEN_SETTINGS = "com.mintui.action.OPEN_KEYBOARD_SETTINGS"
    const val CATEGORY_ECOSYSTEM = "com.mintui.category.ECOSYSTEM"

    /** Intent other mintUI components can fire to open the keyboard's settings. */
    fun settingsIntent(): Intent =
        Intent(ACTION_OPEN_SETTINGS).setPackage(PACKAGE).addCategory(CATEGORY_ECOSYSTEM)
}
