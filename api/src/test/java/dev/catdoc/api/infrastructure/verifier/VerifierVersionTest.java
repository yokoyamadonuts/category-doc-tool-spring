package dev.catdoc.api.infrastructure.verifier;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

class VerifierVersionTest {

    /** 実行ファイルは catdoc-verified/build/bin/catdoc-verify にあるので、3つ上が submodule になる。 */
    private static final Path EXECUTABLE = Path.of(System.getProperty("catdoc.verifier.path"));
    private static final Path SUBMODULE = EXECUTABLE.getParent().getParent().getParent();

    @Test
    void catdoc_verify_commitがsubmoduleのcommitと同じ() throws Exception {
        // Docker の中など、.git がないときは確かめられない
        Assumptions.assumeTrue(Files.exists(SUBMODULE.resolve(".git")), "catdoc-verified/.git がない");

        var submoduleCommit = run(new ProcessBuilder("git", "-C", SUBMODULE.toString(), "rev-parse", "HEAD")).strip();
        var builtCommit = run(new ProcessBuilder(EXECUTABLE.toString(), "--commit"));
        // 親が固定している commit(gitlink)。pin を上げたのに submodule が古いままなら、ここで落ちる
        var pinnedCommit = run(new ProcessBuilder("git", "-C", SUBMODULE.getParent().toString(), "ls-tree", "HEAD",
                SUBMODULE.getFileName().toString())).strip().split("\\s+")[2];

        assertThat(submoduleCommit).isEqualTo(pinnedCommit);
        assertThat(builtCommit).isEqualTo(submoduleCommit);
    }

    private static String run(ProcessBuilder builder) throws IOException, InterruptedException {
        var process = builder.redirectError(ProcessBuilder.Redirect.INHERIT).start();
        process.getOutputStream().close();
        var out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.waitFor(10, TimeUnit.SECONDS)).isTrue();
        assertThat(process.exitValue()).isZero();
        return out;
    }
}
