package ru.ctsg.jdf.Integration.dataconnector.jdbc;

import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

@Component("tdm_jdbcUrlProvider_oracle")
public class OracleJdbcUrlProvider implements JdbcUrlProvider {

    @Override
    public String get(String host, Integer port, String database, @Nullable String schema) {
        StringBuilder sb = new StringBuilder();
        String prefix = "jdbc:oracle:thin:@";
        sb
                .append(prefix)
                .append("//")
                .append(host).append(':')
                .append(port).append('/')
                .append(database);
        return sb.toString();
    }
}
