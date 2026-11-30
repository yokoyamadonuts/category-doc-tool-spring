package dev.catdoc.api.application;

import static org.assertj.core.api.Assertions.assertThat;

import dev.catdoc.domain.Category;
import dev.catdoc.domain.CategoryObject;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProjectGraphTest {

    private final ProjectGraph graph = new ProjectGraph(List.of(
            new Category("c", "C", List.of(CategoryObject.of("a", "A", "d")), List.of()),
            new Category("d", "D", List.of(CategoryObject.of("x", "X", "d")), List.of())),
            List.of(), List.of());

    @Test
    void 文書はどのカテゴリにあってもIDで引ける() {
        assertThat(graph.object("a")).map(CategoryObject::title).hasValue("A");
        assertThat(graph.object("x")).map(CategoryObject::title).hasValue("X");
        assertThat(graph.object("nope")).isEmpty();
    }

    @Test
    void 文書を含むカテゴリを引ける() {
        assertThat(graph.categoryOf("x")).map(Category::id).hasValue("d");
        assertThat(graph.categoryOf("nope")).isEmpty();
    }
}
