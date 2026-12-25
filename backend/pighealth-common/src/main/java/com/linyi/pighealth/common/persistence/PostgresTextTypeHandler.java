package com.linyi.pighealth.common.persistence;
import java.sql.*;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedJdbcTypes;

/** PostgreSQL JSONB/vector text representation; only JDBC OTHER, never global VARCHAR. */
@MappedJdbcTypes(JdbcType.OTHER)
public final class PostgresTextTypeHandler extends BaseTypeHandler<String> {
    @Override public void setNonNullParameter(PreparedStatement ps, int i, String value, JdbcType jdbcType) throws SQLException {
        ps.setObject(i, value, Types.OTHER);
    }
    @Override public String getNullableResult(ResultSet rs, String name) throws SQLException { return rs.getString(name); }
    @Override public String getNullableResult(ResultSet rs, int i) throws SQLException { return rs.getString(i); }
    @Override public String getNullableResult(CallableStatement cs, int i) throws SQLException { return cs.getString(i); }
}
