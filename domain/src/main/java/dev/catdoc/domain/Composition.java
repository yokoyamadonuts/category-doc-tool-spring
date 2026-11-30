package dev.catdoc.domain;

import static dev.catdoc.domain.Validation.requireNonBlank;

/** 合成の表の1行。first の後に then をたどる合成が result の射になる。 */
public record Composition(String first, String then, String result) {

    public Composition {
        requireNonBlank(first, "first");
        requireNonBlank(then, "then");
        requireNonBlank(result, "result");
    }
}
