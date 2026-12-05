package dev.catdoc.domain.testing;

import static dev.catdoc.domain.testing.Gen.frequency;
import static dev.catdoc.domain.testing.Gen.weighted;

import dev.catdoc.domain.Category;
import dev.catdoc.domain.CategoryObject;
import dev.catdoc.domain.Functor;
import dev.catdoc.domain.Morphism;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * domain の PBT の生成器。経路の探索({@link #pathQueries()})と追跡({@link #chainedTraces()}、{@link #brokenTraces()})の入力を作る。
 * 経路の探索の入力は、閉路、恒等射の印のない自己射、恒等射の印のある自己射でない射、届かない文書、平行な射が出るようにしている。
 * 射の端は、ときどきカテゴリの文書の一覧にない ID を指す(取り込みは射の端の参照を確かめないので、実際にありうる)。
 * 大きさはどれも一様に選ぶ(縮小をしないので、小さく保って失敗した入力をそのまま読めるようにする)。
 */
public final class DomainGenerators {

    /** i と d と f と m と c を含めない。恒等射の "id-"、この生成器が付ける射の "m"、カテゴリの "c"、関手の "f" で始まる ID と、ランダムな ID が重ならない。 */
    public static final String ID_CHARS = "abxyAB01-_要件仕様∘→η";

    private static final int MAX_PATH_OBJECTS = 7;
    private static final int MAX_PATH_MORPHISMS = 14;
    private static final int MAX_TRACE_OBJECTS = 5;
    private static final int MAX_CHAIN = 4;

    private DomainGenerators() {
    }

    /** 短くして、ID の重複が起きやすくする。 */
    public static Gen<String> ids() {
        return Gen.strings(ID_CHARS, 1, 4);
    }

    /** 空白だけでない名前。 */
    public static Gen<String> names() {
        return Gen.strings(ID_CHARS + " ", 1, 8).filter(s -> !s.isBlank());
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
    public static Gen<PathQuery> pathQueries() {
        return r -> {
            var objectIds = objectIds(1, MAX_PATH_OBJECTS).generate(r);
            // 一覧にない ID は、カテゴリごとに1つか2つだけ選ぶ。何度も出るので、一覧にない節点を通る経路ができる
            var ghosts = missingId(objectIds).uniqueList(1, 2).generate(r);
            Gen<String> missing = Gen.of(ghosts);
            Gen<String> documents = Gen.of(objectIds);
            Gen<String> reference = frequency(weighted(19, documents), weighted(1, missing));
            Gen<String> endpoint = frequency(weighted(39, documents), weighted(1, missing));
            var base = edges(endpoint).generate(r);
            var bridged = withBridge(base, documents, missing).generate(r);
            var category = pathCategory(objectIds, bridged.edges());

            var from = reference.generate(r);
            // to は from と別の文書を選ぶ。文書が少ないと偶然同じになりすぎて、届く組が減る
            var others = objectIds.stream().filter(id -> !id.equals(from)).toList();
            Gen<String> other = others.isEmpty() ? missing : Gen.of(others);
            Gen<String> to = frequency(weighted(28, other), weighted(1, missing), weighted(1, Gen.constant(from)));
            Gen<PathQuery> random = rr -> new PathQuery(category, from, to.generate(rr));
            // 足した橋の両端を from と to にした問いも混ぜる。そうしないと、橋を通る問いがほとんど出ない
            if (bridged.from() == null || bridged.from().equals(bridged.to())) {
                return random.generate(r);
            }
            Gen<PathQuery> bridge = Gen.constant(new PathQuery(category, bridged.from(), bridged.to()));
            return frequency(weighted(2, random), weighted(1, bridge)).generate(r);
        };
    }

    /** 追跡の入力。start から chain の関手を順にたどる。 */
    public record TraceSetup(Category start, List<Functor> chain) {
    }

    /**
     * つながった関手の列。元のカテゴリは文書 0 から 5 個、関手は 1 から 4 本で、c0→c1→… とつながる。
     * ときどき次のカテゴリが同じ ID(自分に戻る関手)になる。
     * 対応は部分的で、ときどき先のカテゴリにない ID を指す。
     */
    public static Gen<TraceSetup> chainedTraces() {
        return r -> {
            var startObjects = objectIds(0, MAX_TRACE_OBJECTS).generate(r);
            var start = category("c0", startObjects);
            var length = Gen.integers(1, MAX_CHAIN).generate(r);
            return new TraceSetup(start, chain(r, "c0", startObjects, shuffledLabels(r, length)));
        };
    }

    /**
     * つながらない関手の列。空の列、最初の関手の元が start と違う列、途中で前の関手の先と次の関手の元が合わない列のどれか。
     * 途中で合わない列は 2 本以上の列からしか作れないので、1 本の列では最初の元が違う列になる。
     */
    public static Gen<TraceSetup> brokenTraces() {
        return r -> {
            var setup = chainedTraces().generate(r);
            var chain = setup.chain();
            Gen<TraceSetup> empty = Gen.constant(new TraceSetup(setup.start(), List.of()));
            Gen<TraceSetup> wrongFirst = Gen.constant(new TraceSetup(setup.start(), replaceSource(chain, 0)));
            if (chain.size() < 2) {
                return Gen.oneOf(empty, wrongFirst).generate(r);
            }
            Gen<TraceSetup> wrongMiddle = rr -> new TraceSetup(setup.start(),
                    replaceSource(chain, Gen.integers(1, chain.size() - 1).generate(rr)));
            return Gen.oneOf(empty, wrongFirst, wrongMiddle).generate(r);
        };
    }

    private static List<Functor> replaceSource(List<Functor> chain, int index) {
        var changed = new ArrayList<>(chain);
        var f = chain.get(index);
        // 生成する ID は "c" と数字だけなので、これとは重ならない
        changed.set(index, new Functor(f.id(), f.name(), "other", f.targetCategory(), f.objectMapping(),
                f.morphismMapping()));
        return changed;
    }

    /** 0 から length-1 の並べ替え。関手の ID の添え字に使い、列の順と ID の順が一致しないようにする。 */
    private static List<Integer> shuffledLabels(SplittableRandom r, int length) {
        var labels = new ArrayList<Integer>();
        for (int i = 0; i < length; i++) {
            labels.add(i);
        }
        for (int i = length - 1; i > 0; i--) {
            Collections.swap(labels, i, r.nextInt(i + 1));
        }
        return labels;
    }

    /**
     * from のカテゴリから labels.size() 本の関手を作る。pool は from のカテゴリの文書の ID。
     * 自分に戻る関手は先の文書も pool と同じ、そうでなければ新しい文書の ID を使う。
     * 関手の ID は "f" + labels の値で、列の中で重ならないが、列の順とは限らない。
     */
    private static List<Functor> chain(SplittableRandom r, String from, List<String> pool, List<Integer> labels) {
        var functors = new ArrayList<Functor>();
        var currentFrom = from;
        var currentPool = pool;
        for (int i = 0; i < labels.size(); i++) {
            var to = frequency(weighted(1, Gen.constant(currentFrom)), weighted(3, Gen.constant("c" + (i + 1))))
                    .generate(r);
            var targets = to.equals(currentFrom) ? currentPool : objectIds(0, MAX_TRACE_OBJECTS).generate(r);
            var mapping = objectMapping(currentPool, targets).generate(r);
            var id = "f" + labels.get(i);
            functors.add(new Functor(id, id, currentFrom, to, mapping, Map.of()));
            currentFrom = to;
            currentPool = targets;
        }
        return List.copyOf(functors);
    }

    /** 元の文書の一部だけを、多くは先の文書に、ときどき先にない ID に移す。 */
    private static Gen<Map<String, String>> objectMapping(List<String> sources, List<String> targets) {
        Gen<String> target = targets.isEmpty() ? ids()
                : frequency(weighted(4, Gen.of(targets)), weighted(1, missingId(targets)));
        Gen<Boolean> mapped = Gen.of(true, false);
        return r -> {
            var mapping = new LinkedHashMap<String, String>();
            for (var source : sources) {
                if (mapped.generate(r)) {
                    mapping.put(source, target.generate(r));
                }
            }
            return mapping;
        };
    }

    /** 重ならない文書の ID の列。 */
    private static Gen<List<String>> objectIds(int min, int max) {
        // 個数は一様に選ぶ
        return ids().uniqueList(min, max);
    }

    /** objectIds にない ID。 */
    private static Gen<String> missingId(List<String> objectIds) {
        return ids().filter(id -> !objectIds.contains(id));
    }

    /** 射の端。恒等射の印は始点と終点に関わらず付ける。 */
    private record Edge(String source, String target, boolean identity) {
    }

    private static Gen<List<Edge>> edges(Gen<String> reference) {
        // 印は少なめにして、届く組が減りすぎないようにする。本数は一様に選ぶ
        Gen<Boolean> flag = frequency(weighted(1, Gen.constant(true)), weighted(4, Gen.constant(false)));
        Gen<Edge> edge = r -> new Edge(reference.generate(r), reference.generate(r), flag.generate(r));
        return r -> {
            var edges = edge.list(0, MAX_PATH_MORPHISMS).generate(r);
            if (edges.isEmpty() || edges.size() == MAX_PATH_MORPHISMS) {
                return edges;
            }
            // -1 は足さない。足すときは、既にある射と同じ端で、印だけ変わりうる射を足す
            var i = frequency(weighted(2, Gen.constant(-1)), weighted(1, Gen.integers(0, edges.size() - 1)))
                    .generate(r);
            var identity = flag.generate(r);
            if (i < 0) {
                return edges;
            }
            var all = new ArrayList<>(edges);
            all.add(new Edge(edges.get(i).source(), edges.get(i).target(), identity));
            return List.copyOf(all);
        };
    }

    /**
     * ときどき、文書 a から一覧にない ID g を通って文書 b に行く 2 本の射(a→g→b)を足す。
     * 端がばらばらに一覧にない ID を指すだけでは、一覧にない節点を通る経路がほとんどできない。足すのは全体が 14 本以下のときだけ。
     */
    private static Gen<Bridged> withBridge(List<Edge> base, Gen<String> documents, Gen<String> missing) {
        Gen<Bridged> none = Gen.constant(new Bridged(base, null, null));
        if (base.size() > MAX_PATH_MORPHISMS - 2) {
            return none;
        }
        Gen<Bridged> bridge = r -> {
            var a = documents.generate(r);
            var g = missing.generate(r);
            var b = documents.generate(r);
            var all = new ArrayList<>(base);
            all.add(new Edge(a, g, false));
            all.add(new Edge(g, b, false));
            return new Bridged(List.copyOf(all), a, b);
        };
        return frequency(weighted(1, none), weighted(1, bridge));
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

    private static Category category(String id, List<String> objectIds) {
        var objects = objectIds.stream().map(o -> CategoryObject.of(o, o, "doc")).toList();
        return new Category(id, id, objects, List.of());
    }
}
