package ru.ctsg.jdf.Integration.dataconnector.jdbc;

import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

@Component("tdm_jdbcUrlProvider_postgresql")
public class PostgresJdbcUrlProvider implements JdbcUrlProvider {

    @Override
    public String get(String host, Integer port, String database, @Nullable String schema) {
        StringBuilder sb = new StringBuilder("jdbc:postgresql://")
                .append(host).append(':').append(port).append('/').append(database);
        if (schema != null) {
            sb.append("?currentSchema=").append(schema);
        }
        return sb.toString();
    }
}
