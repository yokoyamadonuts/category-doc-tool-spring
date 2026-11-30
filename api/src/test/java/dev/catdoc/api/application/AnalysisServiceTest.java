package dev.catdoc.api.application;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.catdoc.domain.Category;
import dev.catdoc.domain.CategoryObject;
import dev.catdoc.domain.Morphism;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AnalysisServiceTest {

    private static final UUID ID = UUID.randomUUID();

    private static final Project PROJECT = new Project(ID, "p", Instant.EPOCH, new ProjectGraph(
            List.of(new Category("c", "C", List.of(CategoryObject.of("a", "A", "d"), CategoryObject.of("b", "B", "d")),
                    List.of(Morphism.of("f", "f", "a", "b")))),
            List.of(), List.of()));

    /** 1つのプロジェクトだけを持つ保存先。 */
    private static final ProjectRepository REPOSITORY = new ProjectRepository() {
        @Override
        public List<ProjectSummary> findAllSummaries() {
            return List.of(PROJECT.summary());
        }

        @Override
        public Optional<Project> findById(UUID id) {
            return Optional.of(PROJECT).filter(p -> p.id().equals(id));
        }

        @Override
        public void save(Project project) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean deleteById(UUID id) {
            throw new UnsupportedOperationException();
        }
    };

    private final AnalysisService service = new AnalysisService(new ProjectQueryService(REPOSITORY), graph -> {
        throw new AssertionError("検証器は呼ばない");
    });

    @ParameterizedTest(name = "{0} から {1}")
    @CsvSource({"nope, b", "a, nope"})
    void 経路の端の文書がなければ見つからない(String from, String to) {
        assertThatThrownBy(() -> service.findPaths(ID, from, to))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Object 'nope' was not found");
    }
}
