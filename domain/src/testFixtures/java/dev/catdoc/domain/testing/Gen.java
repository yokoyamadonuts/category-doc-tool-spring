package dev.catdoc.domain.testing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * PBT の生成器。乱数から値を1つ作る関数。
 * 同じ状態の乱数からは同じ値を作る(乱数のほかの状態を持たない)ので、種が同じなら入力の列も同じになる。
 * 分布は一様で、jqwik のような端の値の偏りはない。リストや文字列の長さも範囲の中から一様に選ぶ。
 *
 * <p>いくつかの生成器を組み合わせるときは、ラムダで書く。
 * {@code Gen<Edge> edge = r -> new Edge(source.generate(r), target.generate(r), flag.generate(r));}
 */
@FunctionalInterface
public interface Gen<T> {

    /** filter と、一意のリストや Map の鍵が、続けて値を退けてよい回数。これを超えると {@link GenerationException}。 */
    int MAX_TRIES = 1000;

    /** random から値を1つ作る。 */
    T generate(SplittableRandom random);

    // ---- 作る ----

    /** いつも value。 */
    static <T> Gen<T> constant(T value) {
        return random -> value;
    }

    /** min 以上 max 以下の整数。 */
    static Gen<Integer> integers(int min, int max) {
        requireRange(min, max);
        return random -> (int) random.nextLong(min, (long) max + 1);
    }

    /** values のどれか。どれも同じ重み。 */
    static <T> Gen<T> of(List<T> values) {
        if (values.isEmpty()) {
            throw new IllegalArgumentException("選ぶ値が1つもない");
        }
        var copy = List.copyOf(values);
        return random -> copy.get(random.nextInt(copy.size()));
    }

    /** values のどれか。生成器から選ぶときは {@link #oneOf} を使う({@code of(genA, genB)} は生成器そのものを返す)。 */
    @SafeVarargs
    static <T> Gen<T> of(T... values) {
        return of(List.of(values));
    }

    /** gens のどれかの値。どれも同じ重み。 */
    @SafeVarargs
    static <T> Gen<T> oneOf(Gen<? extends T>... gens) {
        Gen<Gen<? extends T>> chosen = of(List.of(gens));
        return random -> chosen.generate(random).generate(random);
    }

    /** 重みつきの生成器。{@link #frequency} に渡す。 */
    record Weighted<T>(int weight, Gen<? extends T> gen) {

        public Weighted {
            if (weight < 1) {
                throw new IllegalArgumentException("重みは 1 以上: " + weight);
            }
        }
    }

    static <T> Weighted<T> weighted(int weight, Gen<? extends T> gen) {
        return new Weighted<>(weight, gen);
    }

    /** 重みの割合で生成器を選び、その値を返す。{@code frequency(weighted(3, a), weighted(1, b))} は 4 回に 3 回 a。 */
    @SafeVarargs
    static <T> Gen<T> frequency(Weighted<? extends T>... choices) {
        if (choices.length == 0) {
            throw new IllegalArgumentException("選ぶ生成器が1つもない");
        }
        var copy = List.of(choices);
        int total = copy.stream().mapToInt(Weighted::weight).sum();
        return random -> {
            int ticket = random.nextInt(total);
            for (var choice : copy) {
                ticket -= choice.weight();
                if (ticket < 0) {
                    return choice.gen().generate(random);
                }
            }
            throw new AssertionError("届かない");
        };
    }

    /** chars の文字(コードポイント)からできた、長さ min 以上 max 以下の文字列。 */
    static Gen<String> strings(String chars, int minLength, int maxLength) {
        requireSizes(minLength, maxLength);
        var codePoints = chars.codePoints().toArray();
        if (codePoints.length == 0 && maxLength > 0) {
            throw new IllegalArgumentException("文字の集合が空");
        }
        return random -> {
            int length = random.nextInt(minLength, maxLength + 1);
            var builder = new StringBuilder();
            for (int i = 0; i < length; i++) {
                builder.appendCodePoint(codePoints[random.nextInt(codePoints.length)]);
            }
            return builder.toString();
        };
    }

    /** 大きさ min 以上 max 以下の Map。鍵は重ならず、作った順に並ぶ。変えられない。 */
    static <K, V> Gen<Map<K, V>> maps(Gen<K> keys, Gen<V> values, int minSize, int maxSize) {
        requireSizes(minSize, maxSize);
        return random -> {
            int size = random.nextInt(minSize, maxSize + 1);
            var map = new LinkedHashMap<K, V>();
            int misses = 0;
            while (map.size() < size) {
                var key = keys.generate(random);
                if (map.containsKey(key)) {
                    misses = countMiss(misses, "Map の鍵", map.size(), size);
                    continue;
                }
                misses = 0;
                map.put(key, values.generate(random));
            }
            return Collections.unmodifiableMap(map);
        };
    }

    // ---- 変える ----

    /** 値を f で変える。 */
    default <R> Gen<R> map(Function<? super T, ? extends R> f) {
        return random -> f.apply(generate(random));
    }

    /** 値から次の生成器を選び、その値を返す。 */
    default <R> Gen<R> flatMap(Function<? super T, ? extends Gen<? extends R>> f) {
        return random -> f.apply(generate(random)).generate(random);
    }

    /** condition を満たす値だけを返す。{@link #MAX_TRIES} 回続けて満たさなければ {@link GenerationException}。 */
    default Gen<T> filter(Predicate<? super T> condition) {
        return random -> {
            for (int i = 0; i < MAX_TRIES; i++) {
                var value = generate(random);
                if (condition.test(value)) {
                    return value;
                }
            }
            throw new GenerationException("filter が " + MAX_TRIES + " 回続けて値を退けた。条件が厳しすぎる");
        };
    }

    /** 長さ min 以上 max 以下のリスト。変えられない。 */
    default Gen<List<T>> list(int minSize, int maxSize) {
        requireSizes(minSize, maxSize);
        return random -> {
            int size = random.nextInt(minSize, maxSize + 1);
            var values = new ArrayList<T>(size);
            for (int i = 0; i < size; i++) {
                values.add(generate(random));
            }
            return List.copyOf(values);
        };
    }

    /** 長さ size のリスト。 */
    default Gen<List<T>> list(int size) {
        return list(size, size);
    }

    /** 長さ min 以上 max 以下で、要素が重ならないリスト。 */
    default Gen<List<T>> uniqueList(int minSize, int maxSize) {
        return uniqueList(minSize, maxSize, Function.identity());
    }

    /**
     * 長さ min 以上 max 以下で、key が重ならないリスト。重なる要素は捨てて作り直す。
     * {@link #MAX_TRIES} 回続けて重なれば {@link GenerationException}。
     */
    default Gen<List<T>> uniqueList(int minSize, int maxSize, Function<? super T, ?> key) {
        requireSizes(minSize, maxSize);
        return random -> {
            int size = random.nextInt(minSize, maxSize + 1);
            var values = new ArrayList<T>(size);
            var keys = new HashSet<Object>();
            int misses = 0;
            while (values.size() < size) {
                var value = generate(random);
                if (!keys.add(key.apply(value))) {
                    misses = countMiss(misses, "一意のリストの要素", values.size(), size);
                    continue;
                }
                misses = 0;
                values.add(value);
            }
            return List.copyOf(values);
        };
    }

    // ---- 例外と補助 ----

    /** 生成器が値を作れなかった。条件が厳しすぎるか、値の種類が足りない。 */
    final class GenerationException extends RuntimeException {

        public GenerationException(String message) {
            super(message);
        }
    }

    private static void requireRange(int min, int max) {
        if (min > max) {
            throw new IllegalArgumentException("範囲が逆: " + min + " から " + max);
        }
    }

    private static void requireSizes(int min, int max) {
        if (min < 0) {
            throw new IllegalArgumentException("長さや大きさは 0 以上: " + min);
        }
        requireRange(min, max);
    }

    private static int countMiss(int misses, String what, int made, int wanted) {
        if (misses + 1 >= MAX_TRIES) {
            throw new GenerationException(what + "が " + MAX_TRIES + " 回続けて重なった。値の種類が足りないかもしれない(作れたのは "
                    + made + " 個、欲しいのは " + wanted + " 個)");
        }
        return misses + 1;
    }
}
