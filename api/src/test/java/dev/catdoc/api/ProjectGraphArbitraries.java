package dev.catdoc.api;

import dev.catdoc.api.application.ProjectGraph;
import dev.catdoc.domain.Category;
import dev.catdoc.domain.CategoryObject;
import dev.catdoc.domain.Composition;
import dev.catdoc.domain.Functor;
import dev.catdoc.domain.Morphism;
import dev.catdoc.domain.NaturalTransformation;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.Tuple;
import net.jqwik.api.arbitraries.ListArbitrary;

/**
 * PBT で使う、ランダムな {@link ProjectGraph}。
 * ID には ASCII と日本語と ∘ → η を混ぜる。射には恒等射の印のあるものとないもの、自己射を含め、
 * 合成の表には重複した行や、ない射を指す行を含める。関手の対応と自然変換の成分も、ない対象や射を指しうる。
 * ランダムなものはほとんど正しくないので、正しいもの(順序の鎖のカテゴリ、恒等関手、恒等の自然変換)も混ぜる。
 */
public final class ProjectGraphArbitraries {

    /** i と d と f を含めない。恒等射の "id-" や鎖の射の "f" で始まる ID と、ランダムな ID が重ならない。 */
    private static final String ID_CHARS = "abxyAB01-_要件仕様∘→η";

    private static final int MAX_CATEGORIES = 4;
    private static final int MAX_OBJECTS = 5;
    private static final int MAX_MORPHISMS = 8;
    private static final int MAX_COMPOSITIONS = 6;
    private static final int MAX_FUNCTORS = 3;
    private static final int MAX_NATURAL_TRANSFORMATIONS = 2;
    private static final int MAX_MAPPINGS = 4;

    private ProjectGraphArbitraries() {
    }

    /**
     * 保存できるグラフ。カテゴリ、関手、自然変換の ID と、文書の ID はプロジェクトの中で、射の ID はカテゴリの中で一意。
     * 取り込みはこれらの重複を保存の前に断るので、表の主キーもそれを前提にしている。
     */
    public static Arbitrary<ProjectGraph> graphs() {
        return graphs(true);
    }

    /** ID の重複も許すグラフ。検証器は重複をそのまま受け取り、項目を入力の数だけ返す。 */
    public static Arbitrary<ProjectGraph> graphsWithDuplicateIds() {
        return graphs(false);
    }

    private static Arbitrary<ProjectGraph> graphs(boolean unique) {
        Arbitrary<List<Category>> categories =
                uniqueIf(unique, category(unique).list().ofMaxSize(MAX_CATEGORIES), Category::id);
        if (unique) {
            categories = categories.filter(cs -> {
                var ids = cs.stream().flatMap(c -> c.objects().stream()).map(CategoryObject::id).toList();
                return ids.size() == ids.stream().distinct().count();
            });
        }
        return categories.flatMap(cs -> {
            var categoryIds = cs.stream().map(Category::id).toList();
            var objectIds = cs.stream().flatMap(c -> c.objects().stream()).map(CategoryObject::id).toList();
            var morphismIds = cs.stream().flatMap(c -> c.morphisms().stream()).map(Morphism::id).toList();
            var functor = cs.isEmpty() ? functor(categoryIds, objectIds, morphismIds)
                    : Arbitraries.frequencyOf(Tuple.of(3, functor(categoryIds, objectIds, morphismIds)),
                            Tuple.of(1, Arbitraries.of(cs).flatMap(ProjectGraphArbitraries::identityFunctor)));
            var functors = uniqueIf(unique, functor.list().ofMaxSize(MAX_FUNCTORS), Functor::id);
            return functors.flatMap(fs -> {
                var functorIds = fs.stream().map(Functor::id).toList();
                var naturalTransformation = fs.isEmpty()
                        ? naturalTransformation(functorIds, objectIds, morphismIds)
                        : Arbitraries.frequencyOf(
                                Tuple.of(1, naturalTransformation(functorIds, objectIds, morphismIds)),
                                Tuple.of(1, Arbitraries.of(fs)
                                        .flatMap(ProjectGraphArbitraries::identityNaturalTransformation)));
                var naturalTransformations = uniqueIf(unique,
                        naturalTransformation.list().ofMaxSize(MAX_NATURAL_TRANSFORMATIONS),
                        NaturalTransformation::id);
                return naturalTransformations.map(ns -> new ProjectGraph(cs, fs, ns));
            });
        });
    }

    private static Arbitrary<Category> category(boolean unique) {
        return Arbitraries.frequencyOf(Tuple.of(3, randomCategory(unique)), Tuple.of(1, chainCategory(unique)));
    }

    private static Arbitrary<Category> randomCategory(boolean unique) {
        var objects = uniqueIf(unique, object().list().ofMaxSize(MAX_OBJECTS), CategoryObject::id);
        return Combinators.combine(ids(), names(), objects, Arbitraries.of(true, false))
                .flatAs((id, name, os, withIdentities) -> morphisms(os, withIdentities, unique)
                        .flatMap(ms -> compositions(ms).map(rows -> new Category(id, name, os, ms, rows))));
    }

    /**
     * 文書 o0, o1, ... の順序の鎖。恒等射と、i < j ごとに oi から oj への射を1本ずつ持ち、合成の表は過不足ない。
     * 射が上限の8本に収まるよう、文書は3つまで。
     */
    private static Arbitrary<Category> chainCategory(boolean unique) {
        var objects = uniqueIf(unique, object().list().ofMaxSize(3), CategoryObject::id);
        return Combinators.combine(ids(), names(), objects).as((id, name, os) -> {
            var morphisms = new ArrayList<Morphism>();
            var rows = new ArrayList<Composition>();
            for (int i = 0; i < os.size(); i++) {
                morphisms.add(Morphism.identity(os.get(i).id()));
                for (int j = i + 1; j < os.size(); j++) {
                    morphisms.add(Morphism.of(arrow(i, j), arrow(i, j), os.get(i).id(), os.get(j).id()));
                    for (int k = j + 1; k < os.size(); k++) {
                        rows.add(new Composition(arrow(i, j), arrow(j, k), arrow(i, k)));
                    }
                }
            }
            return new Category(id, name, os, morphisms, rows);
        });
    }

    private static String arrow(int from, int to) {
        return "f" + from + to;
    }

    private static Arbitrary<CategoryObject> object() {
        return Combinators.combine(ids(), names(), names(), metadata(), texts()).as(CategoryObject::new);
    }

    /** withIdentities なら、すべての文書の恒等射を先に置く。正しいカテゴリも生まれるようにする。 */
    private static Arbitrary<List<Morphism>> morphisms(List<CategoryObject> objects, boolean withIdentities,
            boolean unique) {
        var objectIds = objects.stream().map(CategoryObject::id).toList();
        var identities = withIdentities ? objectIds.stream().map(Morphism::identity).toList() : List.<Morphism>of();
        if (objectIds.isEmpty()) {
            return Arbitraries.just(identities);
        }
        var endpoint = Arbitraries.of(objectIds);
        // 印は始点と終点に関わらず付ける。印のない自己射も、印のある自己射でない射も生まれる
        var morphism = Combinators.combine(ids(), names(), endpoint, endpoint, Arbitraries.of(true, false), metadata())
                .as(Morphism::new);
        return uniqueIf(unique, morphism.list().ofMaxSize(MAX_MORPHISMS - identities.size()), Morphism::id)
                .map(ms -> concat(identities, ms));
    }

    /** 重複した行が出やすいよう、ときどき既にある行をもう1つ足す。 */
    private static Arbitrary<List<Composition>> compositions(List<Morphism> morphisms) {
        var ref = reference(morphisms.stream().map(Morphism::id).toList());
        var row = Combinators.combine(ref, ref, ref).as(Composition::new);
        return row.list().ofMaxSize(MAX_COMPOSITIONS - 1).flatMap(rows -> rows.isEmpty()
                ? Arbitraries.just(rows)
                : Arbitraries.integers().between(-1, rows.size() - 1)
                        .map(i -> i < 0 ? rows : concat(rows, List.of(rows.get(i)))));
    }

    private static Arbitrary<Functor> functor(List<String> categoryIds, List<String> objectIds,
            List<String> morphismIds) {
        var category = reference(categoryIds);
        return Combinators.combine(ids(), names(), category, category, mapping(objectIds, objectIds),
                mapping(morphismIds, morphismIds)).as(Functor::new);
    }

    /** 文書も射もそれ自身に移す関手。 */
    private static Arbitrary<Functor> identityFunctor(Category c) {
        var objects = new LinkedHashMap<String, String>();
        c.objects().forEach(o -> objects.put(o.id(), o.id()));
        var morphisms = new LinkedHashMap<String, String>();
        c.morphisms().forEach(m -> morphisms.put(m.id(), m.id()));
        return Combinators.combine(ids(), names())
                .as((id, name) -> new Functor(id, name, c.id(), c.id(), objects, morphisms));
    }

    /** F から F への、成分がすべて恒等射の自然変換。恒等射の ID は {@link Morphism#identity} に合わせる。 */
    private static Arbitrary<NaturalTransformation> identityNaturalTransformation(Functor f) {
        var components = new LinkedHashMap<String, String>();
        f.objectMapping().forEach((from, to) -> components.put(from, Morphism.identity(to).id()));
        return Combinators.combine(ids(), names())
                .as((id, name) -> new NaturalTransformation(id, name, f.id(), f.id(), components));
    }

    private static Arbitrary<NaturalTransformation> naturalTransformation(List<String> functorIds,
            List<String> objectIds, List<String> morphismIds) {
        var functor = reference(functorIds);
        return Combinators.combine(ids(), names(), functor, functor, mapping(objectIds, morphismIds))
                .as(NaturalTransformation::new);
    }

    private static Arbitrary<Map<String, String>> mapping(List<String> keys, List<String> values) {
        return Arbitraries.maps(reference(keys), reference(values)).ofMaxSize(MAX_MAPPINGS);
    }

    /** 多くはグラフにある ID を、ときどきない ID を指す。 */
    private static Arbitrary<String> reference(List<String> existing) {
        if (existing.isEmpty()) {
            return ids();
        }
        return Arbitraries.frequencyOf(Tuple.of(4, Arbitraries.of(existing)), Tuple.of(1, ids()));
    }

    /** 短くして、ID の重複が起きやすくする。 */
    private static Arbitrary<String> ids() {
        return Arbitraries.strings().withChars(ID_CHARS).ofMinLength(1).ofMaxLength(4);
    }

    private static Arbitrary<String> names() {
        return Arbitraries.strings().withChars(ID_CHARS + " ").ofMinLength(1).ofMaxLength(8)
                .filter(s -> !s.isBlank());
    }

    private static Arbitrary<String> texts() {
        return Arbitraries.strings().withChars(ID_CHARS + " \n#").ofMaxLength(20);
    }

    private static Arbitrary<Map<String, Object>> metadata() {
        Arbitrary<Object> value = Arbitraries.oneOf(texts(), Arbitraries.integers().between(-1000, 1000),
                Arbitraries.of(true, false));
        return Arbitraries.maps(ids(), value).ofMaxSize(2);
    }

    private static <T> ListArbitrary<T> uniqueIf(boolean unique, ListArbitrary<T> list, Function<T, String> id) {
        return unique ? list.uniqueElements(id::apply) : list;
    }

    private static <T> List<T> concat(List<T> first, List<T> second) {
        var all = new ArrayList<T>(first);
        all.addAll(second);
        return List.copyOf(all);
    }
}
