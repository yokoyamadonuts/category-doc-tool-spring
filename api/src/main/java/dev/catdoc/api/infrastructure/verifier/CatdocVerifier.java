package dev.catdoc.api.infrastructure.verifier;

import static java.util.concurrent.TimeUnit.NANOSECONDS;

import dev.catdoc.api.application.ProjectGraph;
import dev.catdoc.api.application.VerificationReport;
import dev.catdoc.api.application.VerificationReport.Entry;
import dev.catdoc.api.application.Verifier;
import dev.catdoc.api.application.VerifierFailedException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * catdoc-verify をプロセスとして起動し、標準入力に JSON を渡して、標準出力の結果を読む。
 * 判定と誤りの文言は catdoc-verify が決める(証明つき)。ここでは形を移すだけで、足さず、変えず、並べ替えない。
 * 呼ぶごとに別のプロセスを起動するので、同時に呼んでもよい。
 */
@Component
@EnableConfigurationProperties(VerifierProperties.class)
class CatdocVerifier implements Verifier {

    private static final Logger log = LoggerFactory.getLogger(CatdocVerifier.class);

    /** 強制終了したあと、プロセスが終わり、標準入出力のスレッドが抜けるのを待つ上限。 */
    private static final Duration CLEANUP_LIMIT = Duration.ofSeconds(5);

    private final VerifierProperties properties;
    private final JsonMapper json;

    CatdocVerifier(VerifierProperties properties, JsonMapper json) {
        this.properties = properties;
        this.json = json;
    }

    @Override
    public VerificationReport verify(ProjectGraph graph) {
        byte[] input = json.writeValueAsString(VerifierInput.from(graph)).getBytes(StandardCharsets.UTF_8);
        return parse(run(input));
    }

    // ---- プロセス ----

    /**
     * 標準入力への書き込みと、標準出力と標準エラーの読み込みは、それぞれ別のスレッドで行う。
     * どちらかの管が詰まっても、待つのは呼んだスレッドの timeout までになる。
     */
    private String run(byte[] input) {
        Process process = start();
        Future<Void> stdin = inBackground("stdin", () -> {
            try (OutputStream out = process.getOutputStream()) {
                out.write(input);
            }
            return null;
        });
        Future<String> stdout = inBackground("stdout", () -> readUtf8(process.getInputStream()));
        Future<String> stderr = inBackground("stderr", () -> readUtf8(process.getErrorStream()));
        try {
            return communicate(process, stdin, stdout);
        } finally {
            // 割り込まれていても後始末は待ち切り、割り込みの印は残す
            boolean interrupted = Thread.interrupted();
            try {
                if (process.isAlive()) {
                    destroy(process);
                }
                awaitQuietly(stdin);
                awaitQuietly(stdout);
                String errors = awaitQuietly(stderr);
                if (errors != null && !errors.isBlank()) {
                    log.warn("catdoc-verify wrote to standard error: {}", errors.strip());
                }
            } finally {
                if (interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    private Process start() {
        try {
            return new ProcessBuilder(properties.path().toString()).start();
        } catch (IOException e) {
            throw new VerifierFailedException("catdoc-verify could not be started", e);
        }
    }

    /** 終了コード、標準出力の空、標準入力への書き込みの順に確かめる。どれかが駄目なら検証の失敗にする。 */
    private String communicate(Process process, Future<Void> stdin, Future<String> stdout) {
        Duration timeout = properties.timeout();
        long deadline = System.nanoTime() + timeout.toNanos();
        try {
            if (!process.waitFor(timeout.toNanos(), NANOSECONDS)) {
                throw timedOut(timeout);
            }
            if (process.exitValue() != 0) {
                throw new VerifierFailedException("catdoc-verify exited with code " + process.exitValue());
            }
            String out = stdout.get(remaining(deadline), NANOSECONDS);
            if (out.isEmpty()) {
                throw new VerifierFailedException("catdoc-verify wrote nothing to standard output");
            }
            stdin.get(remaining(deadline), NANOSECONDS);
            return out;
        } catch (TimeoutException e) {
            throw timedOut(timeout);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new VerifierFailedException("catdoc-verify was interrupted", e);
        } catch (ExecutionException e) {
            throw new VerifierFailedException("catdoc-verify could not be communicated with", e.getCause());
        }
    }

    private static VerifierFailedException timedOut(Duration timeout) {
        return new VerifierFailedException("catdoc-verify timed out after " + timeout.toSeconds() + "s");
    }

    private static long remaining(long deadline) {
        return deadline - System.nanoTime();
    }

    /**
     * 子孫を先に止め、それぞれの親に回収させてから、本体を止めて回収する。
     * 本体を先に止めると、孫は PID 1 に引き取られ、PID 1 が回収しないコンテナではゾンビとして残る。
     */
    private static void destroy(Process process) {
        long deadline = System.nanoTime() + CLEANUP_LIMIT.toNanos();
        List<ProcessHandle> descendants = process.descendants().toList();
        descendants.forEach(ProcessHandle::destroyForcibly);
        for (ProcessHandle descendant : descendants) {
            awaitQuietly(descendant.onExit(), deadline);
        }
        process.destroyForcibly();
        awaitQuietly(process.onExit(), deadline);
    }

    private static <T> T awaitQuietly(Future<T> future) {
        return awaitQuietly(future, System.nanoTime() + CLEANUP_LIMIT.toNanos());
    }

    /** 後始末で待つ。結果が得られなければ null を返し、失敗はここではもう扱わない。 */
    private static <T> T awaitQuietly(Future<T> future, long deadline) {
        try {
            return future.get(remaining(deadline), NANOSECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (ExecutionException e) {
            return null;
        } catch (TimeoutException e) {
            log.warn("Gave up waiting for catdoc-verify to clean up");
            return null;
        }
    }

    private static <T> Future<T> inBackground(String name, Callable<T> task) {
        var future = new FutureTask<>(task);
        Thread.ofVirtual().name("catdoc-verify-" + name).start(future);
        return future;
    }

    private static String readUtf8(InputStream in) throws IOException {
        try (in) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    // ---- 出力 ----

    /** 最上位に error のキーがあれば読めない入力、なければ結果(catdoc-verified の README「出力の形」)。 */
    private VerificationReport parse(String out) {
        JsonNode root;
        try {
            root = json.readTree(out);
        } catch (JacksonException e) {
            throw new VerifierFailedException("catdoc-verify wrote output that is not a verification report", e);
        }
        if (root == null || !root.isObject()) {
            throw malformed("the output is not a JSON object");
        }
        if (root.has("error")) {
            JsonNode reason = root.get("error");
            throw new VerifierFailedException("catdoc-verify rejected the input: "
                    + (reason.isString() ? reason.stringValue() : reason.toString()));
        }
        return new VerificationReport(bool(root, "valid"), entries(root, "categories"), entries(root, "functors"),
                entries(root, "naturalTransformations"));
    }

    private static List<Entry> entries(JsonNode parent, String field) {
        var entries = new ArrayList<Entry>();
        for (JsonNode node : array(parent, field)) {
            if (!node.isObject()) {
                throw malformed("'" + field + "' has an entry that is not an object");
            }
            entries.add(new Entry(string(node, "id"), string(node, "name"), bool(node, "valid"),
                    strings(node, "errors"), strings(node, "warnings")));
        }
        return entries;
    }

    private static List<String> strings(JsonNode parent, String field) {
        var values = new ArrayList<String>();
        for (JsonNode node : array(parent, field)) {
            if (!node.isString()) {
                throw malformed("'" + field + "' has a value that is not a string");
            }
            values.add(node.stringValue());
        }
        return values;
    }

    private static JsonNode array(JsonNode parent, String field) {
        JsonNode node = parent.get(field);
        if (node == null || !node.isArray()) {
            throw malformed("'" + field + "' is not an array");
        }
        return node;
    }

    private static String string(JsonNode parent, String field) {
        JsonNode node = parent.get(field);
        if (node == null || !node.isString()) {
            throw malformed("'" + field + "' is not a string");
        }
        return node.stringValue();
    }

    private static boolean bool(JsonNode parent, String field) {
        JsonNode node = parent.get(field);
        if (node == null || !node.isBoolean()) {
            throw malformed("'" + field + "' is not a boolean");
        }
        return node.booleanValue();
    }

    /** 理由はメッセージに入れず(応答の detail になる)、ログに残るよう原因として渡す。 */
    private static VerifierFailedException malformed(String reason) {
        return new VerifierFailedException("catdoc-verify wrote output that is not a verification report",
                new IllegalStateException(reason));
    }
}
