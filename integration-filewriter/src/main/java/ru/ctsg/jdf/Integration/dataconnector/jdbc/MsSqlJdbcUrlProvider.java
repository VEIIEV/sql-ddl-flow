package ru.ctsg.jdf.Integration.dataconnector.jdbc;

import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

@Component("tdm_jdbcUrlProvider_mssql")
public class MsSqlJdbcUrlProvider implements JdbcUrlProvider {

    @Override
    public String get(String host, Integer port, String database, @Nullable String schema) {
        StringBuilder sb = new StringBuilder("jdbc:sqlserver://")
                .append(host);
        if (schema != null) {
            sb.append('\\').append(schema);
        }
        if (port != null) {
            sb.append(':').append(port);
        }
        if (database != null) {
            sb.append(";databaseName=").append(database);
        }
        return sb.toString();
    }
}
