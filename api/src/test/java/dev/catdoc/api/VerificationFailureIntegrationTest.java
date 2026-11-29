package dev.catdoc.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

import dev.catdoc.api.application.Verifier;
import dev.catdoc.api.application.VerifierFailedException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.annotation.Transactional;

/**
 * 検証器が失敗したときの応答。検証器を差し替えるので、ほかの結合テストとは別の文脈にする。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class VerificationFailureIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    @MockitoBean
    Verifier verifier;

    @Test
    void 検証が失敗したら500のProblem_Details() {
        given(verifier.verify(any())).willThrow(new VerifierFailedException("boom"));
        var file = new MockMultipartFile("file", "dev-project.zip", "application/zip", ExampleArchives.zip("dev-project"));
        var imported = mvc.post().uri("/api/projects").multipart().file(file).exchange();
        assertThat(imported).hasStatus(HttpStatus.CREATED);
        var location = imported.getResponse().getHeader("Location");

        assertThat(mvc.get().uri(location + "/verification"))
                .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson().isLenientlyEqualTo("""
                        {"status": 500, "title": "Verification failed", "detail": "boom"}
                        """);
    }
}
