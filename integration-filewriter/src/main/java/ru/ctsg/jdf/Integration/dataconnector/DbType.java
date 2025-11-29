package ru.ctsg.jdf.Integration.dataconnector;


public enum DbType {
    ORACLE("Oracle"),
    MSSQL("MSSQL"),
    MYSQL("MySQL"),
    POSTGRESQL("PostgreSQL"),
    SYBASE("Sybase"),
    SAP_HANA("SapHana"),
    IBM_DB2("ibmdb2"),
    MARIADB_ALL("MariaDB");

    private final String id;

    DbType(String id) {
        this.id = id;
    }

    public String getId() {
        return id;
    }

    public static DbType fromId(String id) {
        for (DbType dbType : DbType.values()) {
            if (dbType.getId().equals(id)) {
                return dbType;
            }
        }
        return null;
    }
}
