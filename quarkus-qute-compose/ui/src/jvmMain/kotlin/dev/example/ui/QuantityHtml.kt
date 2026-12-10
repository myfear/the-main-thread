package dev.example.ui

import org.jetbrains.compose.web.composeHtmlToString

object QuantityHtml {
    @JvmStatic
    fun render(initialQuantity: Int): String {
        require(initialQuantity in MIN_QUANTITY..MAX_QUANTITY)
        return composeHtmlToString {
            QuantityPicker(initialQuantity.toString(), interactive = false)
        }
    }
}
