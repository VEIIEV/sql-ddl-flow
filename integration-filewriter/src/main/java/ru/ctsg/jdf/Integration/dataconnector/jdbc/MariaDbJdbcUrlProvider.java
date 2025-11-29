package ru.ctsg.jdf.Integration.dataconnector.jdbc;

import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

@Component("tdm_jdbcUrlProvider_mariadb")
public class MariaDbJdbcUrlProvider implements JdbcUrlProvider {

        @Override
        public String get(String host, Integer port, String database,@Nullable String schema) {
                StringBuilder sb = new StringBuilder("jdbc:mariadb://")
                        .append(host)
                        .append(':')
                        .append(port)
                        .append('/')
                        .append(database);
                return sb.toString();
        }
}
