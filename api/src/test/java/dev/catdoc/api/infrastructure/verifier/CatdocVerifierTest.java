package dev.catdoc.api.infrastructure.verifier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import dev.catdoc.api.application.ProjectGraph;
import dev.catdoc.api.application.VerificationReport;
import dev.catdoc.api.application.VerificationReport.Entry;
import dev.catdoc.api.application.VerifierFailedException;
import dev.catdoc.domain.Category;
import dev.catdoc.domain.CategoryObject;
import dev.catdoc.domain.Composition;
import dev.catdoc.domain.Functor;
import dev.catdoc.domain.Morphism;
import dev.catdoc.domain.NaturalTransformation;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class CatdocVerifierTest {

    private static final Path REAL = Path.of(System.getProperty("catdoc.verifier.path"));

    private static CatdocVerifier verifier(Path path, Duration timeout) {
        return new CatdocVerifier(new VerifierProperties(path, timeout), JsonMapper.builder().build());
    }

    private static CatdocVerifier real() {
        return verifier(REAL, Duration.ofSeconds(10));
    }

    /** Gradle はテストを api のディレクトリで動かす。資源の複写では実行の権限が落ちうるので、元の場所を使う。 */
    private static CatdocVerifier fake(String script, Duration timeout) {
        return verifier(Path.of("src/test/resources/fake-verifier", script).toAbsolutePath(), timeout);
    }

    private static ProjectGraph graphOf(Category... categories) {
        return new ProjectGraph(List.of(categories), List.of(), List.of());
    }

    private static List<CategoryObject> objects(String... ids) {
        return Arrays.stream(ids).map(id -> CategoryObject.of(id, id, "d")).toList();
    }

    @Test
    void 正しいカテゴリはvalid() {
        var report = real().verify(graphOf(new Category("c", "C", objects("a"), List.of(Morphism.identity("a")))));

        assertThat(report).isEqualTo(new VerificationReport(true,
                List.of(new Entry("c", "C", true, List.of(), List.of())), List.of(), List.of()));
    }

    @Test
    void 恒等射の欠けを文言どおりに返す() {
        var report = real().verify(graphOf(new Category("c", "C", objects("a"), List.of())));

        assertThat(report.valid()).isFalse();
        assertThat(report.categories()).containsExactly(new Entry("c", "C", false,
                List.of("Object 'a' lacks an identity morphism (id: a → a)"), List.of()));
    }

    @Test
    void 合成の欠けを文言どおりに返す() {
        var report = real().verify(graphOf(new Category("c", "C", objects("a", "b", "c"), List.of(
                Morphism.identity("a"), Morphism.identity("b"), Morphism.identity("c"),
                Morphism.of("f", "f", "a", "b"), Morphism.of("g", "g", "b", "c")))));

        assertThat(report.categories().getFirst().errors()).containsExactly("Missing composition: g∘f (a → c)");
    }

    @Test
    void 日本語のIDが化けない() {
        var report = real().verify(graphOf(new Category("開発", "開発の流れ", objects("要件-認証"), List.of())));

        assertThat(report.categories()).containsExactly(new Entry("開発", "開発の流れ", false,
                List.of("Object '要件-認証' lacks an identity morphism (id: 要件-認証 → 要件-認証)"), List.of()));
    }

    @Test
    void 重複した合成の行を返す() {
        var row = new Composition("f", "g", "h");
        var report = real().verify(graphOf(new Category("c", "C", objects("a", "b", "c"), List.of(
                Morphism.identity("a"), Morphism.identity("b"), Morphism.identity("c"),
                Morphism.of("f", "f", "a", "b"), Morphism.of("g", "g", "b", "c"), Morphism.of("h", "h", "a", "c")),
                List.of(row, row))));

        assertThat(report.categories().getFirst().errors()).contains("Composition g∘f is defined more than once");
    }

    /** 呼ぶごとに違う結果になるよう、i 番目の対象 extra-i に恒等射を持たせず、関手と自然変換にも誤りを出す。 */
    private static ProjectGraph graphWithFunctors(int i) {
        var extra = "extra-" + i;
        var c = new Category("c", "C", objects("a", "b", extra), List.of(
                Morphism.identity("a"), Morphism.identity("b"), Morphism.of("f", "f", "a", "b")));
        var d = new Category("d", "D", objects("x", "y", "y2"), List.of(
                Morphism.identity("x"), Morphism.identity("y"), Morphism.identity("y2"),
                Morphism.of("u", "u", "x", "y"), Morphism.of("k", "k", "y", "y2"),
                Morphism.of("ku", "ku", "x", "y2"), Morphism.of("w", "w", "x", "y2")),
                List.of(new Composition("u", "k", "ku")));
        var f = new Functor("F", "F", "c", "d", Map.of("a", "x", "b", "y"),
                Map.of("id-a", "id-x", "id-b", "id-y", "f", "u"));
        var g = new Functor("G", "G", "c", "d", Map.of("a", "x", "b", "y2"),
                Map.of("id-a", "id-x", "id-b", "id-y2", "f", "ku"));
        var eta = new NaturalTransformation("eta-" + i, "η", "F", "G", Map.of("a", "id-x", "b", "k"));
        return new ProjectGraph(List.of(c, d), List.of(f, g), List.of(eta));
    }

    @Test
    void 同時に8本呼んでも_どれも単独の結果と同じ() throws Exception {
        var verifier = real();
        var expected = IntStream.range(0, 8).mapToObj(i -> verifier.verify(graphWithFunctors(i))).toList();
        assertThat(expected.getFirst().categories().getFirst().errors())
                .containsExactly("Object 'extra-0' lacks an identity morphism (id: extra-0 → extra-0)");
        assertThat(expected.getFirst().functors()).extracting(Entry::errors)
                .containsExactly(List.of("Object 'extra-0' is not mapped by functor 'F'"),
                        List.of("Object 'extra-0' is not mapped by functor 'G'"));
        assertThat(expected.getFirst().naturalTransformations()).extracting(Entry::id, Entry::name, Entry::errors)
                .containsExactly(tuple("eta-0", "η",
                        List.of("Natural transformation 'eta-0' is missing component for object 'extra-0'")));

        var calls = new ArrayList<Callable<VerificationReport>>();
        for (int i = 0; i < 8; i++) {
            var graph = graphWithFunctors(i);
            calls.add(() -> verifier.verify(graph));
        }
        try (var pool = Executors.newFixedThreadPool(8)) {
            var futures = pool.invokeAll(calls);
            for (int i = 0; i < 8; i++) {
                assertThat(futures.get(i).get()).isEqualTo(expected.get(i));
            }
        }
    }

    @Test
    void 返らなければタイムアウトで失敗し_プロセスを残さない() throws Exception {
        var before = ProcessHandle.current().descendants().collect(Collectors.toSet());
        // 呼んでいるあいだに現れた子孫と、そのときのコマンドを集める
        var seen = new ConcurrentHashMap<ProcessHandle, String>();
        var watching = new AtomicBoolean(true);
        var watcher = Thread.ofPlatform().start(() -> {
            while (watching.get()) {
                ProcessHandle.current().descendants().filter(h -> !before.contains(h))
                        .forEach(h -> seen.putIfAbsent(h, h.info().command().orElse("")));
                try {
                    Thread.sleep(20);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });

        long started = System.nanoTime();
        try {
            assertThatThrownBy(() -> fake("hang.sh", Duration.ofSeconds(1)).verify(graphOf()))
                    .isInstanceOf(VerifierFailedException.class)
                    .hasMessage("catdoc-verify timed out after 1s");
        } finally {
            watching.set(false);
            watcher.join();
        }

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(10));
        assertThat(seen.values()).anyMatch(command -> command.endsWith("sleep"));
        assertThat(seen.keySet()).noneMatch(ProcessHandle::isAlive);
        Set<ProcessHandle> remaining = ProcessHandle.current().descendants()
                .filter(h -> !before.contains(h)).collect(Collectors.toSet());
        assertThat(remaining).isEmpty();
    }

    @Test
    void 終了コードが0でなければ失敗() {
        assertThatThrownBy(() -> fake("crash.sh", Duration.ofSeconds(10)).verify(graphOf()))
                .isInstanceOf(VerifierFailedException.class)
                .hasMessage("catdoc-verify exited with code 3");
    }

    @Test
    void errorのキーがあれば理由つきで失敗() {
        assertThatThrownBy(() -> fake("error.sh", Duration.ofSeconds(10)).verify(graphOf()))
                .isInstanceOf(VerifierFailedException.class)
                .hasMessage("catdoc-verify rejected the input: bad input");
    }

    @Test
    void 標準出力が空なら失敗() {
        assertThatThrownBy(() -> fake("empty.sh", Duration.ofSeconds(10)).verify(graphOf()))
                .isInstanceOf(VerifierFailedException.class)
                .hasMessageContaining("nothing to standard output");
    }

    @Test
    void 標準出力がJSONでなければ失敗し_詳細は原因に持つ() {
        assertThatThrownBy(() -> fake("garbage.sh", Duration.ofSeconds(10)).verify(graphOf()))
                .isInstanceOf(VerifierFailedException.class)
                .hasMessage("catdoc-verify wrote output that is not a verification report")
                .hasCauseInstanceOf(tools.jackson.core.JacksonException.class);
    }
}
