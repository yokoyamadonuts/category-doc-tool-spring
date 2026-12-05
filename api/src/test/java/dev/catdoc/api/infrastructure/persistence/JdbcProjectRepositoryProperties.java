package dev.catdoc.api.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import dev.catdoc.api.ProjectGraphGenerators;
import dev.catdoc.api.TestcontainersConfiguration;
import dev.catdoc.api.application.Project;
import dev.catdoc.api.application.ProjectGraph;
import dev.catdoc.api.application.ProjectRepository;
import dev.catdoc.domain.testing.Pbt;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * ランダムなグラフを保存して読み戻すと、元と同じになる。
 * 設定は JdbcProjectRepositoryTest と同じなので、Spring のテストの文脈と MySQL のコンテナを使い回す。
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class JdbcProjectRepositoryProperties {

    @Autowired
    ProjectRepository repository;

    @Test
    void 保存して読み戻すと順も含めて元のグラフと同じになる() {
        Pbt.forAll("保存して読み戻すと順も含めて元のグラフと同じになる", 50, ProjectGraphGenerators.graphs(), graph -> {
            var project = new Project(UUID.randomUUID(), "pbt", Instant.parse("2026-11-30T01:02:03.123456Z"), graph);
            repository.save(project);
            try {
                var loaded = repository.findById(project.id()).orElseThrow();

                assertThat(loaded).isEqualTo(project);
                // Map の equals は順を見ないので、対応の表とメタデータの鍵の順は別に比べる
                assertThat(keyOrders(loaded.graph())).isEqualTo(keyOrders(graph));
            } finally {
                repository.deleteById(project.id());
            }
        });
    }

    private static List<List<String>> keyOrders(ProjectGraph graph) {
        var maps = new ArrayList<Map<String, ?>>();
        for (var c : graph.categories()) {
            c.objects().forEach(o -> maps.add(o.metadata()));
            c.morphisms().forEach(m -> maps.add(m.metadata()));
        }
        for (var f : graph.functors()) {
            maps.add(f.objectMapping());
            maps.add(f.morphismMapping());
        }
        graph.naturalTransformations().forEach(nt -> maps.add(nt.components()));
        return maps.stream().map(m -> List.copyOf(m.keySet())).toList();
    }
}
