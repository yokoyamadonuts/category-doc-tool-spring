package dev.catdoc.domain.testing;

import dev.catdoc.domain.Category;
import dev.catdoc.domain.CategoryObject;
import dev.catdoc.domain.Functor;
import dev.catdoc.domain.Morphism;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.Tuple;

/**
 * domain と api の PBT で共有する生成器。
 * ID と名前の生成器のほか、経路の探索({@link #pathQueries()})と追跡({@link #chainedTraces()}、{@link #brokenTraces()})の入力を作る。
 * 経路の探索の入力は、閉路、恒等射の印のない自己射、恒等射の印のある自己射でない射、届かない文書、平行な射が出るようにしている。
 * 射の端は、ときどきカテゴリの文書の一覧にない ID を指す(取り込みは射の端の参照を確かめないので、実際にありうる)。
 */
public final class DomainArbitraries {

    /** i と d と f と m と c を含めない。恒等射の "id-"、この生成器が付ける射の "m"、カテゴリの "c"、関手の "f" で始まる ID と、ランダムな ID が重ならない。 */
    public static final String ID_CHARS = "abxyAB01-_要件仕様∘→η";

    private static final int MAX_PATH_OBJECTS = 7;
    private static final int MAX_PATH_MORPHISMS = 14;
    private static final int MAX_TRACE_OBJECTS = 5;
    private static final int MAX_CHAIN = 4;

    private DomainArbitraries() {
    }

    /** 短くして、ID の重複が起きやすくする。 */
    public static Arbitrary<String> ids() {
        return Arbitraries.strings().withChars(ID_CHARS).ofMinLength(1).ofMaxLength(4);
    }

    public static Arbitrary<String> names() {
        return Arbitraries.strings().withChars(ID_CHARS + " ").ofMinLength(1).ofMaxLength(8)
                .filter(s -> !s.isBlank());
    }

    /** 経路を探す問い。category の中で from から to への経路を探す。 */
    public record PathQuery(Category category, String from, String to) {
    }

    /**
     * 文書 1 から 7 個、射 0 から 14 本のカテゴリと、そこでの from と to。射の ID はカテゴリの中で一意。
     * 射の端は多くは文書を指し、ときどき一覧にない ID(カテゴリごとに1つか2つ)を指す。同じ ID が繰り返し出るので、一覧にない節点を通る経路もできる。恒等射の印は、自己射にもそうでない射にも付きうる。
     * ときどき、既にある射と同じ端の射(平行な射)を1本足す。ときどき、文書から一覧にない ID を通って文書に行く2本の射を足す。
     * from は、多くは文書の ID、ときどき一覧にない ID。to は、多くは from と別の文書の ID、ときどき from と同じ ID、ときどき一覧にない ID。
     */
    public static Arbitrary<PathQuery> pathQueries() {
        return objectIds(1, MAX_PATH_OBJECTS).flatMap(objectIds ->
                // 一覧にない ID は、カテゴリごとに1つか2つだけ選ぶ。何度も出るので、一覧にない節点を通る経路ができる
                missingId(objectIds).list().ofMinSize(1).ofMaxSize(2).uniqueElements().flatMap(ghosts -> {
            var missing = Arbitraries.of(ghosts);
            var reference = Arbitraries.frequencyOf(Tuple.of(19, Arbitraries.of(objectIds)), Tuple.of(1, missing))
                    .edgeCases(c -> c.none());
            var endpoint = Arbitraries.frequencyOf(Tuple.of(39, Arbitraries.of(objectIds)), Tuple.of(1, missing))
                    .edgeCases(c -> c.none());
            return edges(endpoint).flatMap(base -> withBridge(base, objectIds, missing)).flatMap(bridged -> {
                var category = pathCategory(objectIds, bridged.edges());
                var random = reference.flatMap(from -> {
                    // to は from と別の文書を選ぶ。文書が少ないと偶然同じになりすぎて、届く組が減る
                    var others = objectIds.stream().filter(id -> !id.equals(from)).toList();
                    var other = others.isEmpty() ? missing : Arbitraries.of(others);
                    return Arbitraries.frequencyOf(Tuple.of(28, other), Tuple.of(1, missing),
                            Tuple.of(1, Arbitraries.just(from))).map(to -> new PathQuery(category, from, to));
                });
                // 足した橋の両端を from と to にした問いも混ぜる。そうしないと、橋を通る問いがほとんど出ない
                if (bridged.from() == null || bridged.from().equals(bridged.to())) {
                    return random;
                }
                return Arbitraries.frequencyOf(Tuple.of(2, random),
                        Tuple.of(1, Arbitraries.just(new PathQuery(category, bridged.from(), bridged.to()))));
            });
        }));
    }

    /** 追跡の入力。start から chain の関手を順にたどる。 */
    public record TraceSetup(Category start, List<Functor> chain) {
    }

    /**
     * つながった関手の列。元のカテゴリは文書 0 から 5 個、関手は 1 から 4 本で、c0→c1→… とつながる。
     * ときどき次のカテゴリが同じ ID(自分に戻る関手)になる。
     * 対応は部分的で、ときどき先のカテゴリにない ID を指す。
     */
    public static Arbitrary<TraceSetup> chainedTraces() {
        return objectIds(0, MAX_TRACE_OBJECTS).flatMap(startObjects -> {
            var start = category("c0", startObjects, List.of());
            return Arbitraries.integers().between(1, MAX_CHAIN)
                    .flatMap(length -> chain("c0", startObjects, 0, length))
                    .map(chain -> new TraceSetup(start, chain));
        });
    }

    /**
     * つながらない関手の列。空の列、最初の関手の元が start と違う列、途中で前の関手の先と次の関手の元が合わない列のどれか。
     * 途中で合わない列は 2 本以上の列からしか作れないので、1 本の列では最初の元が違う列になる。
     */
    public static Arbitrary<TraceSetup> brokenTraces() {
        return chainedTraces().flatMap(setup -> {
            var chain = setup.chain();
            var empty = Arbitraries.just(new TraceSetup(setup.start(), List.of()));
            var wrongFirst = Arbitraries.just(new TraceSetup(setup.start(), replaceSource(chain, 0)));
            if (chain.size() < 2) {
                return Arbitraries.oneOf(empty, wrongFirst);
            }
            var wrongMiddle = Arbitraries.integers().between(1, chain.size() - 1)
                    .map(i -> new TraceSetup(setup.start(), replaceSource(chain, i)));
            return Arbitraries.oneOf(empty, wrongFirst, wrongMiddle);
        });
    }

    private static List<Functor> replaceSource(List<Functor> chain, int index) {
        var changed = new ArrayList<>(chain);
        var f = chain.get(index);
        // 生成する ID は "c" と数字だけなので、これとは重ならない
        changed.set(index, new Functor(f.id(), f.name(), "other", f.targetCategory(), f.objectMapping(),
                f.morphismMapping()));
        return changed;
    }

    /**
     * from のカテゴリから length 本の関手を作る。pool は from のカテゴリの文書の ID。
     * 自分に戻る関手は先の文書も pool と同じ、そうでなければ新しい文書の ID を使う。
     */
    private static Arbitrary<List<Functor>> chain(String from, List<String> pool, int index, int length) {
        if (index == length) {
            return Arbitraries.just(List.of());
        }
        return Arbitraries.frequencyOf(Tuple.of(1, Arbitraries.just(from)),
                Tuple.of(3, Arbitraries.just("c" + (index + 1)))).flatMap(to -> {
                    var toPool = to.equals(from) ? Arbitraries.just(pool) : objectIds(0, MAX_TRACE_OBJECTS);
                    return toPool.flatMap(targets -> objectMapping(pool, targets).flatMap(mapping -> chain(to,
                            targets, index + 1, length).map(rest -> {
                                var functors = new ArrayList<Functor>();
                                functors.add(new Functor("f" + index, "f" + index, from, to, mapping, Map.of()));
                                functors.addAll(rest);
                                return List.copyOf(functors);
                            })));
                });
    }

    /** 元の文書の一部だけを、多くは先の文書に、ときどき先にない ID に移す。 */
    private static Arbitrary<Map<String, String>> objectMapping(List<String> sources, List<String> targets) {
        var target = targets.isEmpty() ? ids()
                : Arbitraries.frequencyOf(Tuple.of(4, Arbitraries.of(targets)), Tuple.of(1, missingId(targets)));
        if (sources.isEmpty()) {
            return Arbitraries.just(Map.of());
        }
        return Arbitraries.of(true, false).list().ofSize(sources.size()).flatMap(mapped -> {
            var chosen = new ArrayList<String>();
            for (int i = 0; i < sources.size(); i++) {
                if (mapped.get(i)) {
                    chosen.add(sources.get(i));
                }
            }
            return target.list().ofSize(chosen.size()).map(values -> {
                var mapping = new LinkedHashMap<String, String>();
                for (int i = 0; i < chosen.size(); i++) {
                    mapping.put(chosen.get(i), values.get(i));
                }
                return mapping;
            });
        });
    }

    /** 重ならない文書の ID の列。 */
    private static Arbitrary<List<String>> objectIds(int min, int max) {
        // 個数は一様に選ぶ。リストの既定の分布や端の例だと、1 個や最小の個数に偏る
        return Arbitraries.integers().between(min, max).edgeCases(c -> c.none())
                .flatMap(n -> ids().list().ofSize(n).uniqueElements());
    }

    /** objectIds にない ID。 */
    private static Arbitrary<String> missingId(List<String> objectIds) {
        return ids().filter(id -> !objectIds.contains(id));
    }

    /** 射の端。恒等射の印は始点と終点に関わらず付ける。 */
    private record Edge(String source, String target, boolean identity) {
    }

    private static Arbitrary<List<Edge>> edges(Arbitrary<String> reference) {
        // 印は少なめにして、届く組が減りすぎないようにする。本数は一様に選ぶ(リストの既定の分布は少ない方に偏る)
        var flag = Arbitraries.frequencyOf(Tuple.of(1, Arbitraries.just(true)),
                Tuple.of(4, Arbitraries.just(false)));
        var edge = Combinators.combine(reference, reference, flag).as(Edge::new);
        var count = Arbitraries.integers().between(0, MAX_PATH_MORPHISMS).edgeCases(c -> c.none());
        return count.flatMap(n -> edge.list().ofSize(n)).flatMap(edges -> {
            if (edges.isEmpty() || edges.size() == MAX_PATH_MORPHISMS) {
                return Arbitraries.just(edges);
            }
            // -1 は足さない。足すときは、既にある射と同じ端で、印だけ変わりうる射を足す
            var parallel = Arbitraries.frequencyOf(Tuple.of(2, Arbitraries.just(-1)),
                    Tuple.of(1, Arbitraries.integers().between(0, edges.size() - 1)));
            return Combinators.combine(parallel, flag).as((i, identity) -> {
                if (i < 0) {
                    return edges;
                }
                var all = new ArrayList<>(edges);
                all.add(new Edge(edges.get(i).source(), edges.get(i).target(), identity));
                return List.copyOf(all);
            });
        });
    }

    /**
     * ときどき、文書 a から一覧にない ID g を通って文書 b に行く 2 本の射(a→g→b)を足す。
     * 端がばらばらに一覧にない ID を指すだけでは、一覧にない節点を通る経路がほとんどできない。足すのは全体が 14 本以下のときだけ。
     */
    private static Arbitrary<Bridged> withBridge(List<Edge> base, List<String> objectIds,
            Arbitrary<String> missing) {
        var none = Arbitraries.just(new Bridged(base, null, null));
        if (base.size() > MAX_PATH_MORPHISMS - 2) {
            return none;
        }
        var documents = Arbitraries.of(objectIds);
        var bridge = Combinators.combine(documents, missing, documents).as((a, g, b) -> {
            var all = new ArrayList<>(base);
            all.add(new Edge(a, g, false));
            all.add(new Edge(g, b, false));
            return new Bridged(List.copyOf(all), a, b);
        });
        return Arbitraries.frequencyOf(Tuple.of(1, none), Tuple.of(1, bridge));
    }

    /** 橋を足した射の列。橋がなければ from と to は null。 */
    private record Bridged(List<Edge> edges, String from, String to) {
    }

    private static Category pathCategory(List<String> objectIds, List<Edge> edges) {
        var objects = objectIds.stream().map(id -> CategoryObject.of(id, id, "doc")).toList();
        var morphisms = new ArrayList<Morphism>();
        for (int i = 0; i < edges.size(); i++) {
            var e = edges.get(i);
            morphisms.add(new Morphism("m" + i, "m" + i, e.source(), e.target(), e.identity(), Map.of()));
        }
        return new Category("c0", "c0", objects, morphisms);
    }

    private static Category category(String id, List<String> objectIds, List<Morphism> morphisms) {
        var objects = objectIds.stream().map(o -> CategoryObject.of(o, o, "doc")).toList();
        return new Category(id, id, objects, morphisms);
    }
}
