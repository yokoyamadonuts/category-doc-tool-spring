package dev.catdoc.api.infrastructure.verifier;

import java.nio.file.Path;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** catdoc-verify の場所と、待つ時間の上限。 */
@ConfigurationProperties("catdoc.verifier")
record VerifierProperties(Path path, @DefaultValue("10s") Duration timeout) {
}
