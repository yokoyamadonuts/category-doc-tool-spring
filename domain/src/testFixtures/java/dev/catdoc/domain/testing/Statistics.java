package dev.catdoc.domain.testing;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 性質の入力の偏りを数える。{@link Pbt#forAll} の確かめる関数の中から、ラベルごとに値を数える。
 * {@code Statistics.label("届く組か").collect(reachable).atLeast(true, 20).atLeast(false, 20);}
 * 性質が終わると、ラベルごとに値の割合(そのラベルで数えた回数に対する割合)を標準出力に出す。
 * {@link Label#atLeast} で指定した下限を下回る値があれば、性質は落ちる。
 * 1つの試行で同じラベルを何度数えてもよい(行ごとに数える、など)。
 */
public final class Statistics {

    private static final ThreadLocal<Statistics> CURRENT = new ThreadLocal<>();

    private final Map<String, Label> labels = new LinkedHashMap<>();
    private final Statistics previous;

    private Statistics(Statistics previous) {
        this.previous = previous;
    }

    /** いま回している性質の、name のラベル。{@link Pbt#forAll} の外で呼ぶと IllegalStateException。 */
    public static Label label(String name) {
        var current = CURRENT.get();
        if (current == null) {
            throw new IllegalStateException("Statistics は Pbt.forAll の確かめる関数の中でだけ使える: " + name);
        }
        return current.labels.computeIfAbsent(name, Label::new);
    }

    /** 1つのラベルの数え上げ。 */
    public static final class Label {

        private final String name;
        private final Map<Object, Integer> counts = new LinkedHashMap<>();
        private final Map<Object, Double> floors = new LinkedHashMap<>();
        private int total;

        private Label(String name) {
            this.name = name;
        }

        /** value を1回数える。 */
        public Label collect(Object value) {
            counts.merge(value, 1, Integer::sum);
            total++;
            return this;
        }

        /** 性質が終わったとき、value の割合が percent % 以上でなければ落とす。何度呼んでも、最後に指定した下限を使う。 */
        public Label atLeast(Object value, double percent) {
            floors.put(value, percent);
            return this;
        }

        private double percentage(Object value) {
            return total == 0 ? 0 : 100.0 * counts.getOrDefault(value, 0) / total;
        }
    }

    // ---- Pbt から使う ----

    /** この性質の数え上げを始める。終わったら {@link #close} を呼ぶ。 */
    static Statistics open() {
        var statistics = new Statistics(CURRENT.get());
        CURRENT.set(statistics);
        return statistics;
    }

    void close() {
        if (previous == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(previous);
        }
    }

    /** ラベルごとに、多い値から順に割合と回数を並べた文。 */
    String format() {
        var text = new StringBuilder();
        labels.values().forEach(label -> {
            text.append("  ").append(label.name).append('\n');
            label.counts.entrySet().stream()
                    .sorted(Map.Entry.<Object, Integer>comparingByValue(Comparator.reverseOrder()))
                    .forEach(e -> text.append(String.format(Locale.ROOT, "    %-8s %7s (%d)%n",
                            e.getKey(), percent(label.percentage(e.getKey())), e.getValue())));
        });
        return text.toString();
    }

    /** 下限を下回った値の説明。なければ空。 */
    List<String> shortfalls() {
        var shortfalls = new ArrayList<String>();
        labels.values().forEach(label -> label.floors.forEach((value, floor) -> {
            var actual = label.percentage(value);
            if (actual < floor) {
                shortfalls.add("「" + label.name + "」の " + value + " は " + percent(actual) + "(下限 "
                        + percent(floor) + ")");
            }
        }));
        return shortfalls;
    }

    private static String percent(double value) {
        return String.format(Locale.ROOT, "%.2f%%", value);
    }
}
