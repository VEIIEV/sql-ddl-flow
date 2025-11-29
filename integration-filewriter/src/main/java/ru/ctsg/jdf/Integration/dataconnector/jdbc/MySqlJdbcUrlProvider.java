package ru.ctsg.jdf.Integration.dataconnector.jdbc;

import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

@Component("tdm_jdbcUrlProvider_mysql")
public class MySqlJdbcUrlProvider implements JdbcUrlProvider {

    @Override
    public String get(String host, Integer port, String database, @Nullable String schema) {
        StringBuilder sb = new StringBuilder("jdbc:mysql://")
                .append(host)
                .append(':')
                .append(port)
                .append('/')
                .append(database)
                .append("?zeroDateTimeBehavior=convertToNull");
        return sb.toString();
    }
}
