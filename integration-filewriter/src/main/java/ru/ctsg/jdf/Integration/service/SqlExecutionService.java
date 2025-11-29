package ru.ctsg.jdf.Integration.service;

import org.springframework.integration.annotation.ServiceActivator;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.Message;
import org.springframework.stereotype.Service;
import ru.ctsg.jdf.Integration.dataconnector.DataSourceFactory;

@Service
public class SqlExecutionService {

    private final DataSourceFactory dataSourceFactory;
    private final JdbcTemplate jdbcTemplate;

    public SqlExecutionService(DataSourceFactory dataSourceFactory) {
        this.jdbcTemplate = new JdbcTemplate(dataSourceFactory.getHikariDataSource());
        this.dataSourceFactory = dataSourceFactory;
    }

// получаем из канала и экзекьютим
    @ServiceActivator(inputChannel = "sqlExecutionChannel")
    public void executeSql(Message<String> message) {
        String sql = message.getPayload();
        try {
            jdbcTemplate.execute(sql);
        } catch (Exception e) {

            // Логирование ошибки или отправка в канал ошибок, если создать канал с ошибками ошибки посыпяться туда
            throw new RuntimeException("Failed to execute SQL: " + sql, e);
        }
    }
}