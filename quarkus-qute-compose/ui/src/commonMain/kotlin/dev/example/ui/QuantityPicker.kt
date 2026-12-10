package dev.example.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import org.jetbrains.compose.web.attributes.ButtonType
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.attributes.disabled
import org.jetbrains.compose.web.attributes.max
import org.jetbrains.compose.web.attributes.min
import org.jetbrains.compose.web.attributes.name
import org.jetbrains.compose.web.attributes.required
import org.jetbrains.compose.web.attributes.type
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.Label
import org.jetbrains.compose.web.dom.Text

internal const val MIN_QUANTITY = 1
internal const val MAX_QUANTITY = 99

@Composable
internal fun QuantityPicker(initialValue: String, interactive: Boolean) {
    var draft by remember { mutableStateOf(initialValue) }
    val quantity = draft.toIntOrNull()

    Label(forId = "quantity") { Text("Quantity") }
    Div(attrs = { classes("quantity-controls") }) {
        Button(attrs = {
            type(ButtonType.Button)
            attr("aria-label", "Decrease quantity")
            if (!interactive || quantity == null || quantity <= MIN_QUANTITY) disabled()
            onClick { quantity?.let { draft = (it - 1).coerceIn(MIN_QUANTITY, MAX_QUANTITY).toString() } }
        }) { Text("−") }
        Input(InputType.Number, attrs = {
            id("quantity")
            name("quantity")
            min(MIN_QUANTITY.toString())
            max(MAX_QUANTITY.toString())
            required()
            value(draft)
            onInput { draft = it.target.value }
        })
        Button(attrs = {
            type(ButtonType.Button)
            attr("aria-label", "Increase quantity")
            if (!interactive || quantity == null || quantity >= MAX_QUANTITY) disabled()
            onClick { quantity?.let { draft = (it + 1).coerceIn(MIN_QUANTITY, MAX_QUANTITY).toString() } }
        }) { Text("+") }
    }
}
