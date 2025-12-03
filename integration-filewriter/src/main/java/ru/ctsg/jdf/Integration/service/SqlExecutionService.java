package ru.ctsg.jdf.Integration.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.integration.annotation.ServiceActivator;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.support.ErrorMessage;
import org.springframework.stereotype.Service;

@Service
public class SqlExecutionService {
    private  static  final Logger log = LoggerFactory.getLogger(SqlExecutionService.class);

    private final JdbcTemplate jdbcTemplate;
    private final MessageChannel sqlErrorChannel;

    public SqlExecutionService(JdbcTemplate jdbcTemplate,
                               @Qualifier("sqlErrorChannel") MessageChannel sqlErrorChannel) {
        this.jdbcTemplate = jdbcTemplate;
        this.sqlErrorChannel = sqlErrorChannel;
    }


    // получаем из канала и экзекьютим
    @ServiceActivator(inputChannel = "sqlExecutionChannel")
    public void executeSql(Message<String> message) {
        String sql = message.getPayload();
        if (sql.charAt(sql.length() - 1) == ';') {
            sql = sql.substring(0, sql.length() - 1);
        }
        try {
            jdbcTemplate.execute(sql);
        } catch (Exception e) {
            // отправляем ошибку в отдельный канал вместо RuntimeException
            ErrorMessage errorMessage = new ErrorMessage(e, message);
            sqlErrorChannel.send(errorMessage);
        }
    }

    @ServiceActivator(inputChannel = "sqlErrorChannel")
    public void handleSqlError(ErrorMessage errorMessage) {
        Throwable error = errorMessage.getPayload();
        log.error("{} - {}", error.getCause().getMessage(), error.getMessage());
    }
}