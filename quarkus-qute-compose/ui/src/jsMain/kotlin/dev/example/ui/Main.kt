package dev.example.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.browser.document
import kotlinx.browser.dom.HTMLInputElement
import org.jetbrains.compose.web.hydrateComposable

fun main() {
    val root = document.getElementById("quantity-picker") ?: return
    val initialQuantity = root.getAttribute("data-initial")?.toIntOrNull() ?: return
    if (initialQuantity !in MIN_QUANTITY..MAX_QUANTITY) return

    val input = root.querySelector("input[name=quantity]") as? HTMLInputElement ?: return
    // The form is usable while the browser downloads this bundle. Keep any edit made during that time.
    val initialValue = if (input.value == input.defaultValue) initialQuantity.toString() else input.value
    var interactive by mutableStateOf(false)
    hydrateComposable(root) {
        QuantityPicker(initialValue, interactive)
    }
    interactive = true
    root.setAttribute("data-hydrated", "true")
}
