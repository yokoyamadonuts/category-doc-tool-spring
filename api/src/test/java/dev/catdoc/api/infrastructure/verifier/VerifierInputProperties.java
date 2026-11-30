package dev.catdoc.api.infrastructure.verifier;

import static org.assertj.core.api.Assertions.assertThat;

import dev.catdoc.api.ProjectGraphArbitraries;
import dev.catdoc.api.application.ProjectGraph;
import dev.catdoc.domain.Category;
import dev.catdoc.domain.CategoryObject;
import dev.catdoc.domain.Functor;
import dev.catdoc.domain.NaturalTransformation;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * catdoc-verify に渡す JSON を書いて読み戻すと、グラフの中身が順も含めて残っている。
 * 読み戻しは record を通さず木のまま行い、catdoc-verify が読む項目の名前も確かめる。
 */
class VerifierInputProperties {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** JSON の側とグラフの側を、同じ形にそろえて比べる。対応の表は順を比べるため項目の列にする。 */
    record CategoryShape(String id, String name, List<String> objects, List<MorphismShape> morphisms,
            List<CompositionShape> compositions) {
    }

    record MorphismShape(String id, String name, String source, String target, boolean identity) {
    }

    record CompositionShape(String first, String then, String result) {
    }

    record FunctorShape(String id, String name, String sourceCategory, String targetCategory,
            List<Map.Entry<String, String>> objectMapping, List<Map.Entry<String, String>> morphismMapping) {
    }

    record NaturalTransformationShape(String id, String name, String sourceFunctor, String targetFunctor,
            List<Map.Entry<String, String>> components) {
    }

    record GraphShape(List<CategoryShape> categories, List<FunctorShape> functors,
            List<NaturalTransformationShape> naturalTransformations) {
    }

    @Provide
    Arbitrary<ProjectGraph> graphs() {
        return ProjectGraphArbitraries.graphsWithDuplicateIds();
    }

    @Property(tries = 200)
    void JSONに書いて読み戻すとグラフの中身が順も含めて残る(@ForAll("graphs") ProjectGraph graph) {
        var written = JSON.writeValueAsString(VerifierInput.from(graph));

        var tree = JSON.readTree(written);

        assertThat(tree.propertyNames()).containsExactly("categories", "functors", "naturalTransformations");
        assertThat(fromJson(tree)).isEqualTo(fromGraph(graph));
    }

    // ---- グラフの側 ----

    private static GraphShape fromGraph(ProjectGraph graph) {
        return new GraphShape(
                graph.categories().stream().map(VerifierInputProperties::fromCategory).toList(),
                graph.functors().stream().map(VerifierInputProperties::fromFunctor).toList(),
                graph.naturalTransformations().stream().map(VerifierInputProperties::fromNaturalTransformation)
                        .toList());
    }

    private static CategoryShape fromCategory(Category c) {
        return new CategoryShape(c.id(), c.name(), c.objects().stream().map(CategoryObject::id).toList(),
                c.morphisms().stream()
                        .map(m -> new MorphismShape(m.id(), m.name(), m.source(), m.target(), m.isIdentity()))
                        .toList(),
                c.compositions().stream().map(r -> new CompositionShape(r.first(), r.then(), r.result())).toList());
    }

    private static FunctorShape fromFunctor(Functor f) {
        return new FunctorShape(f.id(), f.name(), f.sourceCategory(), f.targetCategory(),
                List.copyOf(f.objectMapping().entrySet()), List.copyOf(f.morphismMapping().entrySet()));
    }

    private static NaturalTransformationShape fromNaturalTransformation(NaturalTransformation nt) {
        return new NaturalTransformationShape(nt.id(), nt.name(), nt.sourceFunctor(), nt.targetFunctor(),
                List.copyOf(nt.components().entrySet()));
    }

    // ---- JSON の側 ----

    private static GraphShape fromJson(JsonNode root) {
        return new GraphShape(list(root, "categories", VerifierInputProperties::categoryFromJson),
                list(root, "functors", VerifierInputProperties::functorFromJson),
                list(root, "naturalTransformations", VerifierInputProperties::naturalTransformationFromJson));
    }

    private static CategoryShape categoryFromJson(JsonNode c) {
        return new CategoryShape(string(c, "id"), string(c, "name"), list(c, "objects", o -> string(o, "id")),
                list(c, "morphisms", m -> new MorphismShape(string(m, "id"), string(m, "name"), string(m, "source"),
                        string(m, "target"), m.required("identity").booleanValue())),
                list(c, "compositions", r -> new CompositionShape(string(r, "first"), string(r, "then"),
                        string(r, "result"))));
    }

    private static FunctorShape functorFromJson(JsonNode f) {
        return new FunctorShape(string(f, "id"), string(f, "name"), string(f, "sourceCategory"),
                string(f, "targetCategory"), entries(f, "objectMapping"), entries(f, "morphismMapping"));
    }

    private static NaturalTransformationShape naturalTransformationFromJson(JsonNode nt) {
        return new NaturalTransformationShape(string(nt, "id"), string(nt, "name"), string(nt, "sourceFunctor"),
                string(nt, "targetFunctor"), entries(nt, "components"));
    }

    private static <T> List<T> list(JsonNode parent, String field, Function<JsonNode, T> element) {
        var result = new ArrayList<T>();
        for (var node : parent.required(field)) {
            result.add(element.apply(node));
        }
        return result;
    }

    private static List<Map.Entry<String, String>> entries(JsonNode parent, String field) {
        return parent.required(field).properties().stream()
                .map(e -> Map.entry(e.getKey(), e.getValue().stringValue()))
                .toList();
    }

    private static String string(JsonNode parent, String field) {
        return parent.required(field).stringValue();
    }
}
