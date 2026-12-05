package dev.catdoc.domain.testing;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.SplittableRandom;

/**
 * 性質を回す。{@code Pbt.forAll("名前", 1000, gen, input -> { ... })} は、gen から入力を作って確かめることを 1000 回くり返す。
 * 確かめる関数や生成器が例外やエラーを投げたら、種、何回目の試行か、入力、元の例外を含む AssertionError で落ちる
 * (StackOverflowError も包む。ほかの VirtualMachineError はそのまま投げる)。縮小(shrinking)はしない。
 *
 * <p>種はシステムプロパティ {@value #SEED_PROPERTY}(Gradle が環境変数 PBT_SEED から渡す)。なければ JVM ごとに乱数で決める。
 * 性質ごとの乱数は、種と性質の名前から決める。性質の順や数が変わっても、ほかの性質の入力は変わらない。
 * 落ちたときは、出てきた {@code PBT_SEED=<種>} をつけて回せば、同じ試行で同じ入力の失敗が起きる。
 */
public final class Pbt {

    /** 種を渡すシステムプロパティ。 */
    public static final String SEED_PROPERTY = "catdoc.pbt.seed";

    /** 種を指定しないときの種。JVM の中では、どの性質も同じ種を使う。 */
    private static final long RANDOM_SEED = new SecureRandom().nextLong();

    private Pbt() {
    }

    /** 入力を確かめる関数。検査される例外も投げてよい。 */
    @FunctionalInterface
    public interface Check<T> {

        void check(T input) throws Exception;
    }

    /** {@link #seed()} の種で、性質 name を tries 回回す。 */
    public static <T> void forAll(String name, int tries, Gen<T> gen, Check<? super T> check) {
        forAll(seed(), name, tries, gen, check);
    }

    /** 種 seed で、性質 name を tries 回回す。終わったら統計を標準出力に出し、網羅の下限を確かめる。 */
    public static <T> void forAll(long seed, String name, int tries, Gen<T> gen, Check<? super T> check) {
        if (tries < 1) {
            throw new IllegalArgumentException("試行の回数は 1 以上: " + tries);
        }
        var random = new SplittableRandom(mix(seed, name));
        var statistics = Statistics.open();
        try {
            for (int i = 1; i <= tries; i++) {
                // 試行ごとに乱数を分ける。ある試行の入力が乱数をいくつ使っても、次の試行の入力は変わらない
                var tryRandom = random.split();
                T input;
                try {
                    input = gen.generate(tryRandom);
                } catch (Throwable e) {
                    rethrowIfFatal(e);
                    throw new AssertionError(where(name, i, seed) + "で入力を作れなかった。\n原因: " + e
                            + "\n" + hint(seed), e);
                }
                try {
                    check.check(input);
                } catch (Throwable e) {
                    rethrowIfFatal(e);
                    throw new AssertionError(where(name, i, seed) + "で落ちた。\n入力: " + input + "\n原因: " + e
                            + "\n" + hint(seed), e);
                }
            }
        } finally {
            statistics.close();
        }
        System.out.print("性質「" + name + "」 種 " + seed + "、" + tries + " 回\n" + statistics.format());
        var shortfalls = statistics.shortfalls();
        if (!shortfalls.isEmpty()) {
            throw new AssertionError("性質「" + name + "」の入力の網羅が足りない(種 " + seed + "、" + tries + " 回)。\n"
                    + String.join("\n", shortfalls) + "\n" + hint(seed));
        }
    }

    /** システムプロパティ {@value #SEED_PROPERTY} の種。なければ JVM ごとの乱数の種。 */
    public static long seed() {
        return resolveSeed(System.getProperty(SEED_PROPERTY));
    }

    /** value が空なら JVM ごとの乱数の種、そうでなければ整数として読む。 */
    static long resolveSeed(String value) {
        if (value == null || value.isBlank()) {
            return RANDOM_SEED;
        }
        try {
            return Long.parseLong(value.strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(SEED_PROPERTY + "(PBT_SEED)は整数でなければならない: " + value, e);
        }
    }

    /**
     * JVM が続けられないエラー(メモリが尽きた、など)は、包まずにそのまま投げる。
     * StackOverflowError は包む。循環するグラフで再帰が止まらないのは、性質の失敗としてありうる。
     */
    private static void rethrowIfFatal(Throwable e) {
        if (e instanceof VirtualMachineError fatal && !(e instanceof StackOverflowError)) {
            throw fatal;
        }
    }

    private static String where(String name, int attempt, long seed) {
        return "性質「" + name + "」が " + attempt + " 回目の試行(種 " + seed + ")";
    }

    private static String hint(long seed) {
        return "再現するには PBT_SEED=" + seed + " をつけて回す";
    }

    /** 種と性質の名前から、性質の乱数の種を決める。名前は UTF-8 の FNV-1a で 64 ビットにする。 */
    private static long mix(long seed, String name) {
        long hash = 0xcbf29ce484222325L;
        for (byte b : name.getBytes(StandardCharsets.UTF_8)) {
            hash ^= b & 0xff;
            hash *= 0x100000001b3L;
        }
        return seed * 0x9e3779b97f4a7c15L + hash;
    }
}
