package ru.ctsg.jdf.Integration.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.integration.annotation.ServiceActivator;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.support.ErrorMessage;
import org.springframework.stereotype.Service;
import ru.ctsg.jdf.Integration.dataconnector.DataSourceFactory;

@Service
public class SqlExecutionService {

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
        Logger log = LoggerFactory.getLogger("SQL_ERROR_LOGGER");

        Throwable error = errorMessage.getPayload();
        Message<?> failedMessage = null;

        if (error instanceof MessagingException) {
            failedMessage = ((MessagingException) error).getFailedMessage();
        }

        String sql = failedMessage != null && failedMessage.getPayload() instanceof String
                ? (String) failedMessage.getPayload()
                : "<unknown SQL>";

        // Здесь просто логируем — дальше исключение не пробрасываем
        log.error("Failed to execute SQL: {}", sql, error);
    }
}