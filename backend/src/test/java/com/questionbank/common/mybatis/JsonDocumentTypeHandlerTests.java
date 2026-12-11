package com.questionbank.common.mybatis;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;

import org.apache.ibatis.type.JdbcType;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.NullNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JsonDocumentTypeHandlerTests {

    private final JsonDocumentTypeHandler handler = new JsonDocumentTypeHandler();

    @Test
    void roundTripsTiptapTreeAndLatexThroughJdbcText() throws Exception {
        String latex = "\\frac{1}{2} + \\alpha";
        var factory = JsonMapper.builder().build();
        var document = factory.createObjectNode();
        document.put("type", "doc");
        var paragraph = document.putArray("content").addObject();
        paragraph.put("type", "paragraph");
        var math = paragraph.putArray("content").addObject();
        math.put("type", "inlineMath");
        math.putObject("attrs").put("latex", latex);

        var statement = mock(PreparedStatement.class);
        var serialized = ArgumentCaptor.forClass(String.class);
        handler.setParameter(statement, 1, document, JdbcType.VARCHAR);
        verify(statement).setString(eq(1), serialized.capture());

        var result = mock(ResultSet.class);
        when(result.getString("content")).thenReturn(serialized.getValue());
        var restored = handler.getResult(result, "content");
        assertThat(restored).isEqualTo(document);
        assertThat(restored.at("/content/0/content/0/attrs/latex").asString()).isEqualTo(latex);
    }

    @Test
    void distinguishesSqlNullFromJsonNullOnWriteAndRead() throws Exception {
        var statement = mock(PreparedStatement.class);
        handler.setParameter(statement, 1, null, JdbcType.VARCHAR);
        handler.setParameter(statement, 2, NullNode.getInstance(), JdbcType.VARCHAR);
        verify(statement).setNull(1, Types.VARCHAR);
        verify(statement).setString(2, "null");

        var result = mock(ResultSet.class);
        when(result.getString(2)).thenReturn("null");
        assertThat(handler.getResult(result, 1)).isNull();
        assertThat(handler.getResult(result, 2)).isEqualTo(NullNode.getInstance());

        var callable = mock(CallableStatement.class);
        when(callable.getString(2)).thenReturn("null");
        assertThat(handler.getResult(callable, 1)).isNull();
        assertThat(handler.getResult(callable, 2)).isEqualTo(NullNode.getInstance());
    }

    @Test
    void reportsInvalidStoredJsonAsReadError() throws Exception {
        var result = mock(ResultSet.class);
        when(result.getString(1)).thenReturn("{");
        assertThatThrownBy(() -> handler.getNullableResult(result, 1))
                .isInstanceOf(SQLException.class)
                .hasMessage("Could not deserialize JSON document");
    }
}
