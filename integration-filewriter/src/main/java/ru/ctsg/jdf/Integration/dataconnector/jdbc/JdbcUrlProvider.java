package ru.ctsg.jdf.Integration.dataconnector.jdbc;

import org.springframework.lang.Nullable;

public interface JdbcUrlProvider {

    String get(String host, Integer port, String database, @Nullable String schema);
}
