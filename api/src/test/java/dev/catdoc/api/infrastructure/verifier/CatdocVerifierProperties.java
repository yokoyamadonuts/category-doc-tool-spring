package dev.catdoc.api.infrastructure.verifier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import dev.catdoc.api.ProjectGraphGenerators;
import dev.catdoc.api.application.VerificationReport.Entry;
import dev.catdoc.domain.testing.Pbt;
import dev.catdoc.domain.testing.Statistics;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** 本物の catdoc-verify に、ランダムなグラフを渡す。結果の形の約束(catdoc-verified の README「出力の形」)を確かめる。 */
class CatdocVerifierProperties {

    private final CatdocVerifier verifier = new CatdocVerifier(
            new VerifierProperties(Path.of(System.getProperty("catdoc.verifier.path")), Duration.ofSeconds(10)),
            JsonMapper.builder().build());

    @Test
    void 結果はグラフの順に並び全体のvalidは項目のvalidの論理積で項目のvalidは誤りがないこと() {
        Pbt.forAll("結果はグラフの順に並び全体のvalidは項目のvalidの論理積で項目のvalidは誤りがないこと", 100,
                ProjectGraphGenerators.graphsWithDuplicateIds(), graph -> {
                    var report = verifier.verify(graph);

                    assertThat(report.categories()).extracting(Entry::id, Entry::name)
                            .containsExactlyElementsOf(
                                    graph.categories().stream().map(c -> tuple(c.id(), c.name())).toList());
                    assertThat(report.functors()).extracting(Entry::id, Entry::name)
                            .containsExactlyElementsOf(
                                    graph.functors().stream().map(f -> tuple(f.id(), f.name())).toList());
                    assertThat(report.naturalTransformations()).extracting(Entry::id, Entry::name)
                            .containsExactlyElementsOf(graph.naturalTransformations().stream()
                                    .map(nt -> tuple(nt.id(), nt.name())).toList());

                    var entries = Stream.of(report.categories(), report.functors(), report.naturalTransformations())
                            .flatMap(List::stream).toList();
                    for (var entry : entries) {
                        assertThat(entry.valid()).as("%s の valid", entry.id()).isEqualTo(entry.errors().isEmpty());
                        assertThat(entry.warnings()).as("%s の warnings", entry.id()).isEmpty();
                    }
                    assertThat(report.valid()).isEqualTo(entries.stream().allMatch(Entry::valid));

                    Statistics.label("全体の valid").collect(report.valid());
                    Statistics.label("valid な項目があるか").collect(entries.stream().anyMatch(Entry::valid));
                });
    }
}
