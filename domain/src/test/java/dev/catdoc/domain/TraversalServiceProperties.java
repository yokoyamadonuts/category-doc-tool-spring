package dev.catdoc.domain;

import static org.assertj.core.api.Assertions.assertThat;

import dev.catdoc.domain.testing.DomainGenerators;
import dev.catdoc.domain.testing.DomainGenerators.PathQuery;
import dev.catdoc.domain.testing.Gen;
import dev.catdoc.domain.testing.Pbt;
import dev.catdoc.domain.testing.Statistics;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * 最短経路と全経路の性質。結果は、このクラスの中に書いた素朴なオラクル(幅優先の距離と、単純な経路の全列挙)と比べる。
 * オラクルは TraversalService を呼ばない。
 * 経路の節点は、射の端の ID すべて。端が文書の一覧になくても通る(本番の探索と同じ)。from と to だけは文書でなければ空。
 */
class TraversalServiceProperties {

    private static final int TRIES = 1000;

    /** 全経路の入力。maxDepth は 0 から 6。 */
    record AllPathsInput(PathQuery q, int maxDepth, int maxPaths) {
    }

    private static final Gen<PathQuery> QUERIES = DomainGenerators.pathQueries();

    /** 1 から 25。小さい値に寄せて、本数の上限で打ち切るケースが十分出るようにする。 */
    private static final Gen<Integer> MAX_PATHS = Gen.frequency(Gen.weighted(6, Gen.integers(1, 2)),
            Gen.weighted(2, Gen.integers(3, 8)), Gen.weighted(2, Gen.integers(9, 25)));

    private static final Gen<AllPathsInput> ALL_PATHS = r -> new AllPathsInput(QUERIES.generate(r),
            Gen.integers(0, 6).generate(r), MAX_PATHS.generate(r));

    // ---- shortestPath ----

    @Test
    void 最短経路は恒等射を含まない単純な経路で_空になるのは届かないときだけ() {
        Pbt.forAll("最短経路は恒等射を含まない単純な経路で_空になるのは届かないときだけ", TRIES, QUERIES, q -> {
            report(q);
            var path = TraversalService.shortestPath(q.category(), q.from(), q.to());
            var distance = distance(q);
            assertThat(path.isEmpty()).isEqualTo(distance < 0);
            if (!path.isEmpty()) {
                assertSimplePath(q, path);
            }
        });
    }

    @Test
    void 最短経路の長さはオラクルの最短の距離と同じ() {
        Pbt.forAll("最短経路の長さはオラクルの最短の距離と同じ", TRIES, QUERIES, q -> {
            report(q);
            var distance = distance(q);
            var path = TraversalService.shortestPath(q.category(), q.from(), q.to());
            assertThat(path).hasSize(Math.max(distance, 0));
        });
    }

    // ---- allPaths ----

    @Test
    void 全経路のどれも恒等射を含まない単純な経路で_深さの上限以下() {
        Pbt.forAll("全経路のどれも恒等射を含まない単純な経路で_深さの上限以下", TRIES, ALL_PATHS, in -> {
            var q = in.q();
            report(q);
            var paths = TraversalService.allPaths(q.category(), q.from(), q.to(), in.maxDepth(), in.maxPaths());
            for (var path : paths) {
                assertSimplePath(q, path);
                assertThat(path.size()).isLessThanOrEqualTo(in.maxDepth());
            }
        });
    }

    @Test
    void 全経路は短い順に並び_重複がなく_本数の上限以下() {
        Pbt.forAll("全経路は短い順に並び_重複がなく_本数の上限以下", TRIES, ALL_PATHS, in -> {
            var q = in.q();
            report(q);
            var paths = TraversalService.allPaths(q.category(), q.from(), q.to(), in.maxDepth(), in.maxPaths());
            assertThat(paths).hasSizeLessThanOrEqualTo(in.maxPaths());
            assertThat(new HashSet<>(paths)).hasSameSizeAs(paths);
            for (int i = 1; i < paths.size(); i++) {
                assertThat(paths.get(i).size()).isGreaterThanOrEqualTo(paths.get(i - 1).size());
            }
        });
    }

    @Test
    void 全経路が上限に届かないときは_オラクルの全列挙と同じ集合() {
        Pbt.forAll("全経路が上限に届かないときは_オラクルの全列挙と同じ集合", TRIES, ALL_PATHS, in -> {
            var q = in.q();
            report(q);
            var paths = TraversalService.allPaths(q.category(), q.from(), q.to(), in.maxDepth(), in.maxPaths());
            var expected = enumerate(q, in.maxDepth());
            var truncated = paths.size() >= in.maxPaths();
            Statistics.label("本数の上限で打ち切った").collect(truncated).atLeast(true, 5);
            if (!truncated) {
                assertThat(new HashSet<>(paths)).isEqualTo(new HashSet<>(expected));
                assertThat(paths).hasSameSizeAs(expected);
            } else {
                // 上限で打ち切ったときは、返ったものがすべてオラクルの経路で、返らなかったどの経路も、返った最長の経路より短くない
                assertThat(expected).containsAll(paths);
                int longest = paths.stream().mapToInt(List::size).max().orElseThrow();
                var returned = new HashSet<>(paths);
                for (var path : expected) {
                    if (!returned.contains(path)) {
                        assertThat(path.size()).isGreaterThanOrEqualTo(longest);
                    }
                }
            }
        });
    }

    @Test
    void 全経路の最初の経路の長さは最短経路と同じ() {
        Pbt.forAll("全経路の最初の経路の長さは最短経路と同じ", TRIES, ALL_PATHS, in -> {
            var q = in.q();
            report(q);
            var paths = TraversalService.allPaths(q.category(), q.from(), q.to(), in.maxDepth(), in.maxPaths());
            var shortest = TraversalService.shortestPath(q.category(), q.from(), q.to());
            if (!paths.isEmpty()) {
                assertThat(paths.get(0)).hasSameSizeAs(shortest);
            }
        });
    }

    // ---- 生成した入力の偏りの確認 ----

    /** 入力の形の割合を出し、どの形も一定以上出ることを確かめる。 */
    private static void report(PathQuery q) {
        var reachable = distance(q) >= 0;
        Statistics.label("届く組か").collect(reachable).atLeast(true, 20).atLeast(false, 20);
        Statistics.label("探せるが届かない").collect(searchable(q) && !reachable).atLeast(true, 5);
        var kind = !objectIds(q.category()).contains(q.from()) ? "from が文書でない"
                : !objectIds(q.category()).contains(q.to()) ? "to が文書でない"
                        : q.from().equals(q.to()) ? "from と to が同じ" : "探せる";
        Statistics.label("探せない入力の種類").collect(kind).atLeast("from が文書でない", 1).atLeast("to が文書でない", 1)
                .atLeast("from と to が同じ", 1);
        Statistics.label("一覧にない節点を通る経路がある").collect(passesThroughGhost(q)).atLeast(true, 5);
        shape("閉路(長さ2以上)を含む", hasCycle(q.category()));
        shape("印のない自己射を含む", q.category().morphisms().stream()
                .anyMatch(m -> !m.isIdentity() && m.source().equals(m.target())));
        shape("印のある自己射でない射を含む", q.category().morphisms().stream()
                .anyMatch(m -> m.isIdentity() && !m.source().equals(m.target())));
        shape("平行な射を含む", hasParallel(q.category()));
        shape("一覧にない端を含む", hasGhostEndpoint(q.category()));
    }

    private static void shape(String label, boolean present) {
        Statistics.label(label).collect(present).atLeast(true, 5);
    }

    /** 深さ6までの単純な経路に、途中で文書の一覧にない節点を通るものがある。 */
    private static boolean passesThroughGhost(PathQuery q) {
        var ids = objectIds(q.category());
        return enumerate(q, 6).stream().anyMatch(path -> path.subList(0, path.size() - 1).stream()
                .anyMatch(m -> !ids.contains(m.target())));
    }

    private static boolean hasCycle(Category category) {
        var edges = nonIdentity(category);
        // 自己射は数えない。a→b の射があり、b から a に戻れれば閉路
        return edges.stream().anyMatch(m -> !m.source().equals(m.target())
                && bfsDistance(edges, m.target(), m.source()) >= 0);
    }

    private static boolean hasParallel(Category category) {
        var seen = new HashSet<List<String>>();
        for (var m : category.morphisms()) {
            if (!seen.add(List.of(m.source(), m.target()))) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasGhostEndpoint(Category category) {
        var ids = objectIds(category);
        return category.morphisms().stream().anyMatch(m -> !ids.contains(m.source()) || !ids.contains(m.target()));
    }

    // ---- オラクル ----

    private static Set<String> objectIds(Category category) {
        var ids = new HashSet<String>();
        category.objects().forEach(o -> ids.add(o.id()));
        return ids;
    }

    private static List<Morphism> nonIdentity(Category category) {
        return category.morphisms().stream().filter(m -> !m.isIdentity()).toList();
    }

    /** from から to を探せる問いか。from と to が違い、どちらも文書の一覧にある。 */
    private static boolean searchable(PathQuery q) {
        var ids = objectIds(q.category());
        return !q.from().equals(q.to()) && ids.contains(q.from()) && ids.contains(q.to());
    }

    /** 探せない問いと、届かない問いは -1。 */
    private static int distance(PathQuery q) {
        return searchable(q) ? bfsDistance(nonIdentity(q.category()), q.from(), q.to()) : -1;
    }

    /** 素朴な幅優先探索。届かなければ -1。 */
    private static int bfsDistance(List<Morphism> edges, String from, String to) {
        var distance = new HashMap<String, Integer>();
        distance.put(from, 0);
        var queue = new ArrayDeque<String>();
        queue.add(from);
        while (!queue.isEmpty()) {
            var node = queue.poll();
            for (var m : edges) {
                if (m.source().equals(node) && !distance.containsKey(m.target())) {
                    distance.put(m.target(), distance.get(node) + 1);
                    queue.add(m.target());
                }
            }
        }
        return distance.getOrDefault(to, -1);
    }

    /** 深さ maxDepth までの、同じ節点を2度通らない(from にも戻らない)経路をすべて数える深さ優先探索。 */
    private static List<List<Morphism>> enumerate(PathQuery q, int maxDepth) {
        var result = new ArrayList<List<Morphism>>();
        if (searchable(q)) {
            var visited = new HashSet<String>();
            visited.add(q.from());
            walk(nonIdentity(q.category()), q.from(), q.to(), maxDepth, visited, new ArrayList<>(), result);
        }
        return result;
    }

    private static void walk(List<Morphism> edges, String node, String to, int maxDepth, Set<String> visited,
            List<Morphism> path, List<List<Morphism>> result) {
        if (path.size() >= maxDepth) {
            return;
        }
        for (var m : edges) {
            if (!m.source().equals(node) || visited.contains(m.target())) {
                continue;
            }
            path.add(m);
            if (m.target().equals(to)) {
                result.add(List.copyOf(path));
            } else {
                visited.add(m.target());
                walk(edges, m.target(), to, maxDepth, visited, path, result);
                visited.remove(m.target());
            }
            path.remove(path.size() - 1);
        }
    }

    /** from で始まり to で終わる、つながった経路。カテゴリの恒等射でない射だけで、同じ節点を2度通らない。 */
    private static void assertSimplePath(PathQuery q, List<Morphism> path) {
        assertThat(path).isNotEmpty();
        assertThat(path.get(0).source()).isEqualTo(q.from());
        assertThat(path.get(path.size() - 1).target()).isEqualTo(q.to());
        var nodes = new ArrayList<String>();
        nodes.add(q.from());
        for (int i = 0; i < path.size(); i++) {
            var m = path.get(i);
            assertThat(q.category().morphisms()).contains(m);
            assertThat(m.isIdentity()).isFalse();
            if (i > 0) {
                assertThat(m.source()).isEqualTo(path.get(i - 1).target());
            }
            nodes.add(m.target());
        }
        assertThat(new HashSet<>(nodes)).hasSameSizeAs(nodes);
    }
}
