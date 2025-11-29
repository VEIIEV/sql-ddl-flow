package ru.ctsg.jdf.Integration.dataconnector.jdbc;

import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

@Component("tdm_jdbcUrlProvider_sap_hana")
public class SapHanaJdbcUrlProvider implements JdbcUrlProvider {
    @Override
    public String get(String host, Integer port, String database, @Nullable String schema) {
        StringBuilder sb = new StringBuilder("jdbc:sap://")
                .append(host).append(':').append(port).append("/?databaseName=").append(database);
        return sb.toString();
    }
}
