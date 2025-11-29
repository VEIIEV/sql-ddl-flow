package ru.ctsg.jdf.Integration.dataconnector.jdbc;

import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

import java.util.Objects;

@Component("tdm_jdbcUrlProvider_ibm_db2")
public class IbmDb2JdbcUrlProvider implements JdbcUrlProvider {
    @Override
    public String get(String host, Integer port, String database, @Nullable String schema) {
        StringBuilder sb = new StringBuilder("jdbc:db2://")
                .append(host)
                .append(":")
                .append(port)
                .append("/")
                .append(database);
        if (Objects.nonNull(schema)) {
            sb.append(":").append("currentSchema=").append(schema).append(";");
        }
        return sb.toString();
    }
}
