package dev.catdoc.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** 外側のループ。例のデータ dev-project で、経路と追跡の表が通しで動くことを確かめる。 */
class DevProjectAcceptanceTest {

    private final Map<String, Category> categories = DevProjectExample.categories().stream()
            .collect(Collectors.toMap(Category::id, Function.identity()));

    @Test
    void インフラで認証からデータベースへの経路が短い順に見つかる() {
        var infrastructure = categories.get("infrastructure");

        assertThat(TraversalService.shortestPath(infrastructure, "infra-k8s-auth", "infra-database"))
                .extracting(Morphism::id)
                .containsExactly("infra-auth-uses-db");
        assertThat(TraversalService.allPaths(infrastructure, "infra-k8s-auth", "infra-database"))
                .map(path -> path.stream().map(Morphism::id).toList())
                .containsExactly(
                        List.of("infra-auth-uses-db"),
                        List.of("infra-auth-uses-db-via-user"),
                        List.of("infra-auth-uses-user", "infra-user-uses-db"));
    }

    @Test
    void 要件の文書がインフラまで追跡できる() {
        var table = TraceabilityService.trace(categories.get("requirements"), DevProjectExample.functors());

        assertThat(table.functorIds())
                .containsExactly("specify-functor", "design-functor", "implement-functor", "deploy-functor");
        assertThat(table.rows()).containsExactly(
                new Traceability.Row("req-user-management",
                        List.of("spec-user-api", "design-user-service", "internal-user-repository", "infra-k8s-user"),
                        true),
                new Traceability.Row("req-auth-system",
                        List.of("spec-auth-api", "design-auth-service", "internal-jwt-handler", "infra-k8s-auth"),
                        true));
    }
}
