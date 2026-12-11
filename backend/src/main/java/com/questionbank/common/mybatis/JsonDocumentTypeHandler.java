package com.questionbank.common.mybatis;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedTypes;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Maps MySQL JSON to a Jackson tree. Java null is SQL NULL; NullNode is JSON null.
 * Apply explicitly to JSON columns and parameters.
 */
@MappedTypes(JsonNode.class)
public final class JsonDocumentTypeHandler extends BaseTypeHandler<JsonNode> {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    @Override
    public void setNonNullParameter(PreparedStatement statement, int index, JsonNode value, JdbcType jdbcType)
            throws SQLException {
        String json;
        try {
            json = MAPPER.writeValueAsString(value);
        } catch (JacksonException exception) {
            throw new SQLException("Could not serialize JSON document", exception);
        }
        statement.setString(index, json);
    }

    @Override
    public JsonNode getNullableResult(ResultSet resultSet, String columnName) throws SQLException {
        return read(resultSet.getString(columnName));
    }

    @Override
    public JsonNode getNullableResult(ResultSet resultSet, int columnIndex) throws SQLException {
        return read(resultSet.getString(columnIndex));
    }

    @Override
    public JsonNode getNullableResult(CallableStatement statement, int columnIndex) throws SQLException {
        return read(statement.getString(columnIndex));
    }

    private JsonNode read(String json) throws SQLException {
        if (json == null) {
            return null;
        }
        try {
            return MAPPER.readTree(json);
        } catch (JacksonException exception) {
            throw new SQLException("Could not deserialize JSON document", exception);
        }
    }
}
