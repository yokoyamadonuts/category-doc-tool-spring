package dev.catdoc.domain.testing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** 自前の PBT の仕組み({@link Gen}、{@link Pbt}、{@link Statistics})のテスト。 */
class PbtTest {

    private static final Gen<List<Integer>> INPUTS = Gen.integers(0, 1_000_000).list(0, 5);

    // ---- 種 ----

    @Test
    void 同じ種なら同じ入力の列になる() {
        assertThat(inputs(42, "性質", INPUTS)).isEqualTo(inputs(42, "性質", INPUTS));
    }

    @Test
    void 種が違えば違う入力の列になる() {
        assertThat(inputs(42, "性質", INPUTS)).isNotEqualTo(inputs(43, "性質", INPUTS));
    }

    @Test
    void 種が同じでも性質の名前が違えば違う入力の列になる() {
        assertThat(inputs(42, "性質 a", INPUTS)).isNotEqualTo(inputs(42, "性質 b", INPUTS));
    }

    @Test
    void ほかの性質を先に回しても入力の列は変わらない() {
        var alone = inputs(42, "性質 a", INPUTS);
        inputs(42, "性質 b", INPUTS);
        inputs(42, "性質 c", Gen.integers(0, 9));
        assertThat(inputs(42, "性質 a", INPUTS)).isEqualTo(alone);
    }

    @Test
    void 試行の回数だけ確かめる() {
        assertThat(inputs(42, "性質", INPUTS)).hasSize(20);
    }

    @Test
    void 種の文字列は整数として読み_空なら毎回変わる種を使う() {
        assertThat(Pbt.resolveSeed("20261130")).isEqualTo(20261130L);
        assertThat(Pbt.resolveSeed(" -7 ")).isEqualTo(-7L);
        assertThat(Pbt.resolveSeed(null)).isEqualTo(Pbt.resolveSeed(""));
        assertThat(Pbt.resolveSeed("  ")).isEqualTo(Pbt.resolveSeed(null));
        assertThatIllegalArgumentException().isThrownBy(() -> Pbt.resolveSeed("abc"))
                .withMessageContaining("catdoc.pbt.seed").withMessageContaining("abc");
    }

    // ---- 失敗 ----

    @Test
    void 失敗の文に種と試行の番号と入力と元の例外と再現の方法が入る() {
        var failure = failure(7, Gen.integers(0, 99), n -> {
            if (n >= 50) {
                throw new IllegalStateException("大きすぎる " + n);
            }
        });

        assertThat(failure).hasMessageContaining("「小さい」")
                .hasMessageContaining("種 7")
                .hasMessageContaining("PBT_SEED=7")
                .hasMessageContaining("大きすぎる")
                .hasCauseInstanceOf(IllegalStateException.class);
        var input = failure.getCause().getMessage().replace("大きすぎる ", "");
        assertThat(failure).hasMessageContaining("入力: " + input);
        assertThat(failure.getMessage()).containsPattern("\\d+ 回目の試行");
    }

    @Test
    void 同じ種なら同じ試行で同じ入力の失敗が再現する() {
        Pbt.Check<Integer> check = n -> {
            if (n % 7 == 3) {
                throw new AssertionError("7 で割って 3 余る");
            }
        };
        var first = failure(20261130, Gen.integers(0, 1000), check);
        var second = failure(20261130, Gen.integers(0, 1000), check);

        assertThat(second).hasMessage(first.getMessage());
    }

    @Test
    void 検査された例外も失敗になる() {
        var failure = failure(1, Gen.constant("x"), s -> {
            throw new IOException("読めない");
        });

        assertThat(failure).hasCauseInstanceOf(IOException.class).hasMessageContaining("読めない");
    }

    @Test
    void 入力を作れなければ種を添えて落ちる() {
        var failure = failure(5, Gen.integers(0, 9).filter(n -> n > 100), n -> {
        });

        assertThat(failure).hasMessageContaining("PBT_SEED=5").hasMessageContaining("1 回目の試行")
                .hasCauseInstanceOf(Gen.GenerationException.class);
    }

    @Test
    void 種を渡さなければシステムプロパティの種で回す() {
        var previous = System.getProperty(Pbt.SEED_PROPERTY);
        System.setProperty(Pbt.SEED_PROPERTY, "1234");
        try {
            var seen = new ArrayList<List<Integer>>();
            var out = stdout(() -> Pbt.forAll("性質", 20, INPUTS, seen::add));

            assertThat(Pbt.seed()).isEqualTo(1234L);
            assertThat(out).contains("種 1234、");
            assertThat(seen).isEqualTo(inputs(1234, "性質", INPUTS));
        } finally {
            if (previous == null) {
                System.clearProperty(Pbt.SEED_PROPERTY);
            } else {
                System.setProperty(Pbt.SEED_PROPERTY, previous);
            }
        }
    }

    @Test
    void 確かめる関数が投げたErrorも種と試行の番号と入力を添えて落ちる() {
        var failure = failure(11, Gen.constant("循環"), s -> {
            throw new StackOverflowError("深すぎる");
        });

        assertThat(failure).hasMessageContaining("PBT_SEED=11").hasMessageContaining("1 回目の試行")
                .hasMessageContaining("入力: 循環").hasCauseInstanceOf(StackOverflowError.class);
    }

    @Test
    void 生成器が投げたErrorも種を添えて落ちる() {
        Gen<String> overflowing = r -> {
            throw new StackOverflowError("深すぎる");
        };
        var failure = failure(12, overflowing, s -> {
        });

        assertThat(failure).hasMessageContaining("PBT_SEED=12").hasCauseInstanceOf(StackOverflowError.class);
    }

    @Test
    void メモリが尽きたときはそのまま投げる() {
        assertThatThrownBy(() -> stdout(() -> Pbt.forAll(13, "メモリ", 10, Gen.constant(0), n -> {
            throw new OutOfMemoryError("試し");
        }))).isExactlyInstanceOf(OutOfMemoryError.class);
    }

    @Test
    void 試行の回数は1以上() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Pbt.forAll(1, "性質", 0, Gen.constant(1), n -> {
                }));
    }

    // ---- 統計と網羅 ----

    @Test
    void 統計はラベルごとの割合を標準出力に出す() {
        var counter = new int[1];
        var out = stdout(() -> Pbt.forAll(3, "統計", 200, Gen.constant(0), n -> {
            Statistics.label("4 回に 1 回か").collect(counter[0]++ % 4 == 0);
        }));

        assertThat(out).contains("統計").contains("種 3").contains("200 回")
                .contains("4 回に 1 回か").contains("true").contains("25.00%").contains("false").contains("75.00%");
    }

    @Test
    void 網羅の下限を満たせば通る() {
        var counter = new int[1];
        stdout(() -> Pbt.forAll(3, "網羅", 100, Gen.constant(0), n -> {
            Statistics.label("偶数か").collect(counter[0]++ % 2 == 0).atLeast(true, 50).atLeast(false, 50);
        }));
    }

    @Test
    void 網羅の下限を割ると何パーセントだったかを出して落ちる() {
        var counter = new int[1];
        var failure = catchThrowableOfType(AssertionError.class, () -> stdout(() -> Pbt.forAll(9, "網羅", 100,
                Gen.constant(0), n -> Statistics.label("10 回に 1 回か").collect(counter[0]++ % 10 == 0)
                        .atLeast(true, 20))));

        assertThat(failure).hasMessageContaining("「網羅」").hasMessageContaining("10 回に 1 回か")
                .hasMessageContaining("true").hasMessageContaining("10.00%").hasMessageContaining("20")
                .hasMessageContaining("PBT_SEED=9");
    }

    @Test
    void 一度も出なかった値の網羅は0パーセント() {
        var failure = catchThrowableOfType(AssertionError.class, () -> stdout(() -> Pbt.forAll(9, "網羅", 10,
                Gen.constant(0), n -> Statistics.label("種類").collect("a").atLeast("b", 1))));

        assertThat(failure).hasMessageContaining("b").hasMessageContaining("0.00%");
    }

    @Test
    void 統計は1つの試行で何度も数えてよく_数えた回数に対する割合になる() {
        var out = stdout(() -> Pbt.forAll(3, "何度も", 10, Gen.constant(0), n -> {
            Statistics.label("値").collect("a");
            Statistics.label("値").collect("a");
            Statistics.label("値").collect("b");
        }));

        assertThat(out).contains("66.67%").contains("33.33%");
    }

    @Test
    void 性質の外で統計を数えると分かる例外になる() {
        assertThatIllegalStateException().isThrownBy(() -> Statistics.label("外"))
                .withMessageContaining("Pbt.forAll");
    }

    @Test
    void 統計は性質ごとに別に数える() {
        var out = stdout(() -> {
            Pbt.forAll(3, "一つ目", 10, Gen.constant(0), n -> Statistics.label("ラベル").collect("a"));
            Pbt.forAll(3, "二つ目", 10, Gen.constant(0), n -> Statistics.label("ラベル").collect("b"));
        });

        var second = out.substring(out.indexOf("二つ目"));
        assertThat(second).contains("b").doesNotContain(" a ");
    }

    // ---- 生成器 ----

    @Test
    void 範囲の整数は両端を含み範囲の外に出ない() {
        var values = samples(Gen.integers(-2, 2), 1000);

        assertThat(values).allSatisfy(n -> assertThat(n).isBetween(-2, 2));
        assertThat(new HashSet<>(values)).containsExactlyInAnyOrder(-2, -1, 0, 1, 2);
    }

    @Test
    void 範囲が逆なら分かる例外() {
        assertThatIllegalArgumentException().isThrownBy(() -> Gen.integers(3, 2));
        assertThatIllegalArgumentException().isThrownBy(() -> Gen.constant(1).list(3, 2));
        assertThatIllegalArgumentException().isThrownBy(() -> Gen.strings("ab", -1, 2));
    }

    @Test
    void 定数はいつも同じ値() {
        assertThat(samples(Gen.constant("x"), 10)).containsOnly("x");
    }

    @Test
    void 一覧から選ぶ値はどれも一覧にあり_どれも出る() {
        var values = samples(Gen.of(List.of("a", "b", "c")), 300);

        assertThat(new HashSet<>(values)).containsExactlyInAnyOrder("a", "b", "c");
        assertThat(new HashSet<>(samples(Gen.of(true, false), 100))).containsExactlyInAnyOrder(true, false);
        assertThatIllegalArgumentException().isThrownBy(() -> Gen.of(List.of()));
    }

    @Test
    void 生成器から選ぶ値はどれかの生成器の値() {
        var values = samples(Gen.oneOf(Gen.constant("a"), Gen.constant("b")), 100);

        assertThat(new HashSet<>(values)).containsExactlyInAnyOrder("a", "b");
    }

    @Test
    void 重みつきで選ぶと重みの割合に近くなる() {
        var values = samples(Gen.frequency(Gen.weighted(3, Gen.constant("a")), Gen.weighted(1, Gen.constant("b"))),
                4000);

        var a = values.stream().filter("a"::equals).count();
        assertThat(a).isBetween(2800L, 3200L);
        assertThatIllegalArgumentException().isThrownBy(() -> Gen.weighted(0, Gen.constant("a")));
    }

    @Test
    void リストの長さは範囲に収まり_両端の長さも出る() {
        var lists = samples(Gen.integers(0, 9).list(1, 3), 500);

        assertThat(lists).allSatisfy(l -> assertThat(l).hasSizeBetween(1, 3));
        assertThat(lists.stream().map(List::size).distinct()).containsExactlyInAnyOrder(1, 2, 3);
        assertThat(samples(Gen.integers(0, 9).list(4), 50)).allSatisfy(l -> assertThat(l).hasSize(4));
    }

    @Test
    void 一意のリストは鍵が重ならない() {
        Function<String, Character> firstChar = s -> s.charAt(0);
        var lists = samples(Gen.strings("abcd", 1, 3).uniqueList(0, 4, firstChar), 500);

        assertThat(lists).allSatisfy(l -> {
            assertThat(l).hasSizeBetween(0, 4);
            assertThat(l.stream().map(firstChar).distinct().count()).isEqualTo(l.size());
        });
        assertThat(lists.stream().map(List::size).distinct()).contains(0, 4);
        assertThat(samples(Gen.integers(0, 3).uniqueList(4, 4), 50))
                .allSatisfy(l -> assertThat(l).containsExactlyInAnyOrder(0, 1, 2, 3));
    }

    @Test
    void 一意の値が足りなければ分かる例外() {
        assertThatThrownBy(() -> Gen.integers(0, 2).uniqueList(4, 4).generate(new SplittableRandom(1)))
                .isInstanceOf(Gen.GenerationException.class).hasMessageStartingWith("一意のリストの要素")
                .hasMessageContaining("欲しいのは 4 個");
    }

    @Test
    void 文字列は文字の集合からできていて長さは範囲に収まる() {
        var strings = samples(Gen.strings("ab要∘", 0, 3), 500);

        assertThat(strings).allSatisfy(s -> {
            assertThat(s.codePointCount(0, s.length())).isBetween(0, 3);
            assertThat(s).matches("[ab要∘]*");
        });
        assertThat(strings).contains("");
        assertThat(String.join("", strings)).contains("a", "b", "要", "∘");
    }

    @Test
    void Mapは鍵が重ならず_作った順を保ち_大きさは範囲に収まる() {
        var order = List.of("z", "a", "m", "b");
        Gen<String> keys = new Gen<>() {
            private Iterator<String> next = order.iterator();

            @Override
            public String generate(SplittableRandom random) {
                if (!next.hasNext()) {
                    next = order.iterator();
                }
                return next.next();
            }
        };
        var map = Gen.maps(keys, Gen.integers(0, 9), 4, 4).generate(new SplittableRandom(1));

        assertThat(new ArrayList<>(map.keySet())).isEqualTo(order);
        assertThat(samples(Gen.maps(Gen.strings("ab", 1, 2), Gen.constant(0), 0, 3), 300))
                .allSatisfy(m -> assertThat(m).hasSizeBetween(0, 3));
    }

    @Test
    void mapとflatMapは値を変えて次の生成器につなぐ() {
        assertThat(samples(Gen.integers(1, 3).map(n -> n * 10), 100)).allSatisfy(n -> assertThat(n).isIn(10, 20, 30));
        var lists = samples(Gen.integers(0, 3).flatMap(n -> Gen.constant("x").list(n)), 100);
        assertThat(lists.stream().map(List::size).distinct()).containsExactlyInAnyOrder(0, 1, 2, 3);
    }

    @Test
    void filterは条件に合う値だけを返す() {
        assertThat(samples(Gen.integers(0, 9).filter(n -> n % 2 == 0), 200)).allSatisfy(n -> assertThat(n % 2).isZero());
    }

    @Test
    void filterが続けて退けて上限を超えると分かる例外になる() {
        assertThatThrownBy(() -> Gen.integers(0, 9).filter(n -> n > 9).generate(new SplittableRandom(1)))
                .isInstanceOf(Gen.GenerationException.class)
                .hasMessageContaining("filter")
                .hasMessageContaining(String.valueOf(Gen.MAX_TRIES));
    }

    @Test
    void 生成器はラムダで組み合わせられる() {
        Gen<Integer> small = Gen.integers(0, 9);
        Gen<String> pair = r -> small.generate(r) + "-" + small.generate(r);

        assertThat(samples(pair, 50)).allSatisfy(s -> assertThat(s).matches("\\d-\\d"));
    }

    // ---- 補助 ----

    /** 性質を 20 回回し、確かめた入力を順に返す。 */
    private static <T> List<T> inputs(long seed, String name, Gen<T> gen) {
        var seen = new ArrayList<T>();
        stdout(() -> Pbt.forAll(seed, name, 20, gen, seen::add));
        return seen;
    }

    private static <T> AssertionError failure(long seed, Gen<T> gen, Pbt.Check<T> check) {
        return catchThrowableOfType(AssertionError.class, () -> stdout(() -> Pbt.forAll(seed, "小さい", 100, gen,
                check)));
    }

    private static <T> List<T> samples(Gen<T> gen, int count) {
        var random = new SplittableRandom(20261130);
        var values = new ArrayList<T>();
        for (int i = 0; i < count; i++) {
            values.add(gen.generate(random));
        }
        return values;
    }

    /** run の間に標準出力に出たものを返す。テストの出力を統計で埋めないよう、出力は捨てる。 */
    private static String stdout(Runnable run) {
        var original = System.out;
        var buffer = new ByteArrayOutputStream();
        System.setOut(new PrintStream(buffer, true, StandardCharsets.UTF_8));
        try {
            run.run();
        } finally {
            System.setOut(original);
        }
        return buffer.toString(StandardCharsets.UTF_8);
    }
}
