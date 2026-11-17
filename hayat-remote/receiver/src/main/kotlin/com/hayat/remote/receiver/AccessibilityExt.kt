package com.hayat.remote.receiver

import android.view.accessibility.AccessibilityNodeInfo

/**
 * Whether a text field currently has input focus on the TV, and what it contains.
 * The phone polls this so its keyboard can open by itself when a search box is focused.
 */
fun HayatAccessibilityService.editState(): Pair<Boolean, String> {
    val root = rootInActiveWindow ?: return Pair(false, "")
    val node = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return Pair(false, "")
    if (!node.isEditable) return Pair(false, "")
    val text = if (node.isShowingHintText) "" else (node.text?.toString() ?: "")
    return Pair(true, text)
}
