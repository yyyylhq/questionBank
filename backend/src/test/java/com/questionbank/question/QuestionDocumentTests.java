package com.questionbank.question;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QuestionDocumentTests {
    private final JsonMapper json = new JsonMapper();

    @Test
    void indexesTextAndExtractsResourceIdsWithoutIndexingLatex() {
        var result = QuestionDocument.read(json.readTree("""
                {"type":"doc","content":[
                  {"type":"paragraph","content":[{"type":"text","text":"函数"},
                    {"type":"inlineMath","attrs":{"latex":"x^2"}},{"type":"text","text":"求解"}]},
                  {"type":"image","attrs":{"resourceId":"42"}},
                  {"type":"image","attrs":{"resourceId":"42"}}
                ]}
                """));
        assertThat(result.text()).isEqualTo("函数 求解");
        assertThat(result.images()).containsExactly(42L);
    }

    @Test
    void rejectsPrototypeImageAndForeignMarkup() {
        assertThatThrownBy(() -> QuestionDocument.read(json.readTree("""
                {"type":"doc","content":[{"type":"image","attrs":{"resourceId":"local-abc"}}]}
                """))).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> QuestionDocument.read(json.readTree("""
                {"type":"doc","content":[{"type":"paragraph","attrs":{"style":"color:red"}}]}
                """))).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void checksFileSignature() {
        byte[] png = java.util.Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jWyoAAAAASUVORK5CYII=");
        assertThat(ImageResources.detect(png)).isEqualTo("image/png");
        assertThatThrownBy(() -> ImageResources.detect("<svg/>".getBytes(java.nio.charset.StandardCharsets.UTF_8)))
                .isInstanceOf(ResponseStatusException.class);
    }
}
