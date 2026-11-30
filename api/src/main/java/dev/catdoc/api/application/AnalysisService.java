package dev.catdoc.api.application;

import dev.catdoc.domain.Category;
import dev.catdoc.domain.Functor;
import dev.catdoc.domain.Morphism;
import dev.catdoc.domain.Traceability;
import dev.catdoc.domain.TraceabilityService;
import dev.catdoc.domain.TraversalService;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** 保存したプロジェクトを読み、毎回計算する。検証は検証器に任せ、経路と追跡の表はドメインの関数で求める。 */
@Service
public class AnalysisService {

    private final ProjectQueryService projectQueryService;
    private final Verifier verifier;

    public AnalysisService(ProjectQueryService projectQueryService, Verifier verifier) {
        this.projectQueryService = projectQueryService;
        this.verifier = verifier;
    }

    /** @throws VerifierFailedException 検証そのものができなかったとき */
    public VerificationReport verify(UUID projectId) {
        return verifier.verify(projectQueryService.getProject(projectId).graph());
    }

    public record PathResult(String from, String to, String categoryId, List<Morphism> shortest,
            List<List<Morphism>> all) {
    }

    /** @throws InvalidRequestException 2つの文書が違うカテゴリにあるとき */
    public PathResult findPaths(UUID projectId, String from, String to) {
        var graph = projectQueryService.getProject(projectId).graph();
        var category = categoryOf(graph, from);
        if (!category.id().equals(categoryOf(graph, to).id())) {
            throw new InvalidRequestException("'%s' and '%s' are in different categories".formatted(from, to));
        }
        return new PathResult(from, to, category.id(), TraversalService.shortestPath(category, from, to),
                TraversalService.allPaths(category, from, to));
    }

    public record TraceabilityReport(List<Functor> functors, Category start, Traceability table) {
    }

    /** @throws InvalidRequestException 知らない関手があるか、関手の元と先がつながらないとき */
    public TraceabilityReport trace(UUID projectId, List<String> functorIds) {
        var graph = projectQueryService.getProject(projectId).graph();
        if (functorIds.isEmpty()) {
            throw new InvalidRequestException("At least one functor is required");
        }
        var functors = functorIds.stream()
                .map(id -> graph.functor(id)
                        .orElseThrow(() -> new InvalidRequestException("Unknown functor '%s'".formatted(id))))
                .toList();
        var start = graph.category(functors.getFirst().sourceCategory()).orElseThrow();
        try {
            return new TraceabilityReport(functors, start, TraceabilityService.trace(start, functors));
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException(e.getMessage());
        }
    }

    private static Category categoryOf(ProjectGraph graph, String objectId) {
        return graph.categoryOf(objectId)
                .orElseThrow(() -> new NotFoundException("Object '%s' was not found".formatted(objectId)));
    }
}
