package dev.catdoc.api.application;

import java.util.List;

/**
 * 検証の結果。項目は入力の順に並び、ID が重複していればその数だけ並ぶ。
 * valid と誤りの文言は検証器が返したままで、ここでは計算し直さない。warnings はいつも空。
 */
public record VerificationReport(boolean valid, List<Entry> categories, List<Entry> functors,
        List<Entry> naturalTransformations) {

    public VerificationReport {
        categories = List.copyOf(categories);
        functors = List.copyOf(functors);
        naturalTransformations = List.copyOf(naturalTransformations);
    }

    public record Entry(String id, String name, boolean valid, List<String> errors, List<String> warnings) {

        public Entry {
            errors = List.copyOf(errors);
            warnings = List.copyOf(warnings);
        }
    }
}
