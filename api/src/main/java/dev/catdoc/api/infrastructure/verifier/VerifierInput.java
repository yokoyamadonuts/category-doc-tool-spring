package dev.catdoc.api.infrastructure.verifier;

import dev.catdoc.api.application.ProjectGraph;
import dev.catdoc.domain.Category;
import dev.catdoc.domain.Functor;
import dev.catdoc.domain.NaturalTransformation;
import java.util.List;
import java.util.Map;

/** catdoc-verify の標準入力に渡す JSON の形。一覧の順と、対応の表の順はプロジェクトのまま保つ。 */
record VerifierInput(List<CategoryInput> categories, List<FunctorInput> functors,
        List<NaturalTransformationInput> naturalTransformations) {

    record CategoryInput(String id, String name, List<ObjectInput> objects, List<MorphismInput> morphisms,
            List<CompositionInput> compositions) {
    }

    record ObjectInput(String id) {
    }

    record MorphismInput(String id, String name, String source, String target, boolean identity) {
    }

    record CompositionInput(String first, String then, String result) {
    }

    record FunctorInput(String id, String name, String sourceCategory, String targetCategory,
            Map<String, String> objectMapping, Map<String, String> morphismMapping) {
    }

    record NaturalTransformationInput(String id, String name, String sourceFunctor, String targetFunctor,
            Map<String, String> components) {
    }

    static VerifierInput from(ProjectGraph graph) {
        return new VerifierInput(
                graph.categories().stream().map(VerifierInput::category).toList(),
                graph.functors().stream().map(VerifierInput::functor).toList(),
                graph.naturalTransformations().stream().map(VerifierInput::naturalTransformation).toList());
    }

    private static CategoryInput category(Category c) {
        return new CategoryInput(c.id(), c.name(),
                c.objects().stream().map(o -> new ObjectInput(o.id())).toList(),
                c.morphisms().stream()
                        .map(m -> new MorphismInput(m.id(), m.name(), m.source(), m.target(), m.isIdentity()))
                        .toList(),
                c.compositions().stream().map(r -> new CompositionInput(r.first(), r.then(), r.result())).toList());
    }

    private static FunctorInput functor(Functor f) {
        return new FunctorInput(f.id(), f.name(), f.sourceCategory(), f.targetCategory(), f.objectMapping(),
                f.morphismMapping());
    }

    private static NaturalTransformationInput naturalTransformation(NaturalTransformation nt) {
        return new NaturalTransformationInput(nt.id(), nt.name(), nt.sourceFunctor(), nt.targetFunctor(),
                nt.components());
    }
}
