package dev.example;

import dev.example.ui.QuantityHtml;
import io.quarkus.qute.RawString;
import io.quarkus.qute.TemplateExtension;

public class ComposeExtensions {
    @TemplateExtension(namespace = "compose")
    static RawString quantityPicker(int quantity) {
        return new RawString(QuantityHtml.render(quantity));
    }
}
