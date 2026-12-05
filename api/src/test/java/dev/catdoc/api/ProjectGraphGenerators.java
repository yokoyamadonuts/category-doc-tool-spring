package dev.catdoc.api;

import static dev.catdoc.domain.testing.DomainGenerators.ids;
import static dev.catdoc.domain.testing.DomainGenerators.names;
import static dev.catdoc.domain.testing.Gen.frequency;
import static dev.catdoc.domain.testing.Gen.weighted;

import dev.catdoc.api.application.ProjectGraph;
import dev.catdoc.domain.Category;
import dev.catdoc.domain.CategoryObject;
import dev.catdoc.domain.Composition;
import dev.catdoc.domain.Functor;
import dev.catdoc.domain.Morphism;
import dev.catdoc.domain.NaturalTransformation;
import dev.catdoc.domain.testing.DomainGenerators;
import dev.catdoc.domain.testing.Gen;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * PBT で使う、ランダムな {@link ProjectGraph}。
 * ID には ASCII と日本語と ∘ → η を混ぜる。射には恒等射の印のあるものとないもの、自己射を含め、
 * 合成の表には重複した行や、ない射を指す行を含める。関手の対応と自然変換の成分も、ない対象や射を指しうる。
 * ランダムなものはほとんど正しくないので、正しいもの(順序の鎖のカテゴリ、恒等関手、恒等の自然変換)も混ぜる。
 * 個数は、カテゴリ・対象・射などのリストでは「0 か 1 個」を半分ほど、残りを上限までの一様で選ぶ。
 * 一様だけだと大きなグラフばかりになって、小さなグラフの場合が薄くなるため。
 * 写像やメタデータの大きさだけは、この偏りをつけず、Gen.maps の一様な大きさに任せる。
 */
public final class ProjectGraphGenerators {

    private static final int MAX_CATEGORIES = 4;
    private static final int MAX_OBJECTS = 5;
    private static final int MAX_MORPHISMS = 8;
    private static final int MAX_COMPOSITIONS = 6;
    private static final int MAX_FUNCTORS = 3;
    private static final int MAX_NATURAL_TRANSFORMATIONS = 2;
    private static final int MAX_MAPPINGS = 4;

    private ProjectGraphGenerators() {
    }

    /**
     * 保存できるグラフ。カテゴリ、関手、自然変換の ID と、文書の ID はプロジェクトの中で、射の ID はカテゴリの中で一意。
     * 取り込みはこれらの重複を保存の前に断るので、表の主キーもそれを前提にしている。
     */
    public static Gen<ProjectGraph> graphs() {
        return graphs(true);
    }

    /** ID の重複も許すグラフ。検証器は重複をそのまま受け取り、項目を入力の数だけ返す。 */
    public static Gen<ProjectGraph> graphsWithDuplicateIds() {
        return graphs(false);
    }

    private static Gen<ProjectGraph> graphs(boolean unique) {
        Gen<List<Category>> categoryList = list(category(unique), MAX_CATEGORIES, unique, Category::id);
        // 文書の ID はカテゴリをまたいで一意でなければならない。重複したら、カテゴリごと作り直す
        Gen<List<Category>> categories = !unique ? categoryList : categoryList.filter(cs -> {
            var objectIds = cs.stream().flatMap(c -> c.objects().stream()).map(CategoryObject::id).toList();
            return objectIds.size() == objectIds.stream().distinct().count();
        });
        return r -> {
            var cs = categories.generate(r);
            var categoryIds = cs.stream().map(Category::id).toList();
            var objectIds = cs.stream().flatMap(c -> c.objects().stream()).map(CategoryObject::id).toList();
            var morphismIds = cs.stream().flatMap(c -> c.morphisms().stream()).map(Morphism::id).toList();
            Gen<Functor> functor = cs.isEmpty() ? functor(categoryIds, objectIds, morphismIds)
                    : frequency(weighted(3, functor(categoryIds, objectIds, morphismIds)),
                            weighted(1, Gen.of(cs).flatMap(ProjectGraphGenerators::identityFunctor)));
            var fs = list(functor, MAX_FUNCTORS, unique, Functor::id).generate(r);
            var functorIds = fs.stream().map(Functor::id).toList();
            Gen<NaturalTransformation> naturalTransformation = fs.isEmpty()
                    ? naturalTransformation(functorIds, objectIds, morphismIds)
                    : frequency(weighted(1, naturalTransformation(functorIds, objectIds, morphismIds)),
                            weighted(1, Gen.of(fs).flatMap(ProjectGraphGenerators::identityNaturalTransformation)));
            var ns = list(naturalTransformation, MAX_NATURAL_TRANSFORMATIONS, unique, NaturalTransformation::id)
                    .generate(r);
            return new ProjectGraph(cs, fs, ns);
        };
    }

    private static Gen<Category> category(boolean unique) {
        return frequency(weighted(3, randomCategory(unique)), weighted(1, chainCategory(unique)));
    }

    private static Gen<Category> randomCategory(boolean unique) {
        Gen<List<CategoryObject>> objects = list(object(), MAX_OBJECTS, unique, CategoryObject::id);
        return r -> {
            var id = ids().generate(r);
            var name = names().generate(r);
            var os = objects.generate(r);
            var withIdentities = Gen.of(true, false).generate(r);
            var ms = morphisms(os, withIdentities, unique).generate(r);
            return new Category(id, name, os, ms, compositions(ms).generate(r));
        };
    }

    /**
     * 文書 o0, o1, ... の順序の鎖。恒等射と、i < j ごとに oi から oj への射を1本ずつ持ち、合成の表は過不足ない。
     * 射が上限の8本に収まるよう、文書は3つまで。
     */
    private static Gen<Category> chainCategory(boolean unique) {
        Gen<List<CategoryObject>> objects = list(object(), 3, unique, CategoryObject::id);
        return r -> {
            var id = ids().generate(r);
            var name = names().generate(r);
            var os = objects.generate(r);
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
        };
    }

    private static String arrow(int from, int to) {
        return "f" + from + to;
    }

    private static Gen<CategoryObject> object() {
        return r -> new CategoryObject(ids().generate(r), names().generate(r), names().generate(r),
                metadata().generate(r), texts().generate(r));
    }

    /** withIdentities なら、すべての文書の恒等射を先に置く。正しいカテゴリも生まれるようにする。 */
    private static Gen<List<Morphism>> morphisms(List<CategoryObject> objects, boolean withIdentities,
            boolean unique) {
        var objectIds = objects.stream().map(CategoryObject::id).toList();
        var identities = withIdentities ? objectIds.stream().map(Morphism::identity).toList() : List.<Morphism>of();
        if (objectIds.isEmpty()) {
            return Gen.constant(identities);
        }
        Gen<String> endpoint = Gen.of(objectIds);
        // 印は始点と終点に関わらず付ける。印のない自己射も、印のある自己射でない射も生まれる
        Gen<Morphism> morphism = r -> new Morphism(ids().generate(r), names().generate(r), endpoint.generate(r),
                endpoint.generate(r), Gen.of(true, false).generate(r), metadata().generate(r));
        return list(morphism, MAX_MORPHISMS - identities.size(), unique, Morphism::id)
                .map(ms -> concat(identities, ms));
    }

    /** 重複した行が出やすいよう、ときどき既にある行をもう1つ足す。 */
    private static Gen<List<Composition>> compositions(List<Morphism> morphisms) {
        Gen<String> ref = reference(morphisms.stream().map(Morphism::id).toList());
        Gen<Composition> row = r -> new Composition(ref.generate(r), ref.generate(r), ref.generate(r));
        return r -> {
            var rows = row.list(size(MAX_COMPOSITIONS - 1).generate(r)).generate(r);
            if (rows.isEmpty()) {
                return rows;
            }
            int i = Gen.integers(-1, rows.size() - 1).generate(r);
            return i < 0 ? rows : concat(rows, List.of(rows.get(i)));
        };
    }

    private static Gen<Functor> functor(List<String> categoryIds, List<String> objectIds, List<String> morphismIds) {
        Gen<String> category = reference(categoryIds);
        return r -> new Functor(ids().generate(r), names().generate(r), category.generate(r), category.generate(r),
                mapping(objectIds, objectIds).generate(r), mapping(morphismIds, morphismIds).generate(r));
    }

    /** 文書も射もそれ自身に移す関手。 */
    private static Gen<Functor> identityFunctor(Category c) {
        var objects = new LinkedHashMap<String, String>();
        c.objects().forEach(o -> objects.put(o.id(), o.id()));
        var morphisms = new LinkedHashMap<String, String>();
        c.morphisms().forEach(m -> morphisms.put(m.id(), m.id()));
        return r -> new Functor(ids().generate(r), names().generate(r), c.id(), c.id(), objects, morphisms);
    }

    /** F から F への、成分がすべて恒等射の自然変換。恒等射の ID は {@link Morphism#identity} に合わせる。 */
    private static Gen<NaturalTransformation> identityNaturalTransformation(Functor f) {
        var components = new LinkedHashMap<String, String>();
        f.objectMapping().forEach((from, to) -> components.put(from, Morphism.identity(to).id()));
        return r -> new NaturalTransformation(ids().generate(r), names().generate(r), f.id(), f.id(), components);
    }

    private static Gen<NaturalTransformation> naturalTransformation(List<String> functorIds, List<String> objectIds,
            List<String> morphismIds) {
        Gen<String> functor = reference(functorIds);
        return r -> new NaturalTransformation(ids().generate(r), names().generate(r), functor.generate(r),
                functor.generate(r), mapping(objectIds, morphismIds).generate(r));
    }

    private static Gen<Map<String, String>> mapping(List<String> keys, List<String> values) {
        return Gen.maps(reference(keys), reference(values), 0, MAX_MAPPINGS);
    }

    /** 多くはグラフにある ID を、ときどきない ID を指す。 */
    private static Gen<String> reference(List<String> existing) {
        if (existing.isEmpty()) {
            return ids();
        }
        return frequency(weighted(4, Gen.of(existing)), weighted(1, ids()));
    }

    private static Gen<String> texts() {
        return Gen.strings(DomainGenerators.ID_CHARS + " \n#", 0, 20);
    }

    private static Gen<Map<String, Object>> metadata() {
        Gen<Object> value = Gen.oneOf(texts(), Gen.integers(-1000, 1000), Gen.of(true, false));
        return Gen.maps(ids(), value, 0, 2);
    }

    /** 0 から max までの個数。0 か 1 を半分ほど、残りを 0 から max までの一様で選ぶ。 */
    private static Gen<Integer> size(int max) {
        return frequency(weighted(1, Gen.integers(0, Math.min(1, max))), weighted(1, Gen.integers(0, max)));
    }

    /** 0 から max 個のリスト。unique なら、id が重ならない。 */
    private static <T> Gen<List<T>> list(Gen<T> element, int max, boolean unique, Function<T, String> id) {
        return r -> {
            int n = size(max).generate(r);
            return unique ? element.uniqueList(n, n, id::apply).generate(r) : element.list(n).generate(r);
        };
    }

    private static <T> List<T> concat(List<T> first, List<T> second) {
        var all = new ArrayList<T>(first);
        all.addAll(second);
        return List.copyOf(all);
    }
}
