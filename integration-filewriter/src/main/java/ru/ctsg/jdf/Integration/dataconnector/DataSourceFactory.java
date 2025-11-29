package ru.ctsg.jdf.Integration.dataconnector;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.stereotype.Service;
import ru.ctsg.jdf.Integration.dataconnector.jdbc.JdbcUrlProviderFactory;

import java.util.Map;

@Service
public class DataSourceFactory {
    private static final Map<DbType, String> DB_DRIVERS = Map.of(
            DbType.POSTGRESQL, "org.postgresql.Driver",
            DbType.ORACLE, "oracle.jdbc.OracleDriver",
            DbType.MSSQL, "com.microsoft.sqlserver.jdbc.SQLServerDriver",
            DbType.MYSQL, "com.mysql.cj.jdbc.Driver",
            DbType.SYBASE, "net.sourceforge.jtds.jdbc.Driver",
            DbType.SAP_HANA, "com.sap.db.jdbc.Driver",
            DbType.IBM_DB2, "com.ibm.db2.jcc.DB2Driver",
            DbType.MARIADB_ALL, "org.mariadb.jdbc.Driver"
    );
    private final JdbcUrlProviderFactory jdbcUrlProviderFactory;
    private final DatabaseProperties databaseProperties;

    public DataSourceFactory(JdbcUrlProviderFactory jdbcUrlProviderFactory, DatabaseProperties databaseProperties) {
        this.jdbcUrlProviderFactory = jdbcUrlProviderFactory;
        this.databaseProperties = databaseProperties;
    }

    public HikariDataSource getHikariDataSource() {
        final DbType dbType = DbType.fromId(databaseProperties.getType());
        final String driverClassName = getDriverClass(dbType);
        final String url = jdbcUrlProviderFactory.getJdbcUrlProvider(dbType)
                .get(databaseProperties.getHost(), databaseProperties.getPort(), databaseProperties.getDbName(), databaseProperties.getSchema().getName());
        final String username = databaseProperties.getUser().getName();
        String password = databaseProperties.getUser().getPassword();
        HikariConfig hikariConfig = new HikariConfig();
        hikariConfig.setDriverClassName(driverClassName);
        hikariConfig.setJdbcUrl(url);
        hikariConfig.setUsername(username);
        hikariConfig.setPassword(password);
        hikariConfig.setMaximumPoolSize(20);
        hikariConfig.setPoolName("springHikariCP_" + driverClassName);
        if (DbType.SYBASE == dbType) {
            hikariConfig.setConnectionTestQuery("SELECT 1");
        }
        return new HikariDataSource(hikariConfig);
    }

    private static String getDriverClass(DbType dbType) {
        if (DB_DRIVERS.containsKey(dbType)) {
            return DB_DRIVERS.get(dbType);
        }
        throw new IllegalArgumentException(String.format("JDBC driver " +
                "for database type: %s is not supported", dbType.getId()));
    }
}
