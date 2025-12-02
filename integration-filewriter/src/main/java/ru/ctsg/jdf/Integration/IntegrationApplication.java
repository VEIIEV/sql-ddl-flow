package ru.ctsg.jdf.Integration;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.integration.channel.DirectChannel;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.messaging.MessageChannel;
import ru.ctsg.AppUtils;
import org.springframework.integration.jdbc.JdbcMessageHandler;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.integration.aggregator.MessageCountReleaseStrategy;
import org.springframework.integration.amqp.dsl.Amqp;
import org.springframework.integration.dsl.IntegrationFlow;
import org.springframework.integration.file.dsl.Files;
import org.springframework.integration.transformer.AbstractPayloadTransformer;
import ru.ctsg.jdf.Integration.dataconnector.DataSourceFactory;

import java.io.File;
import java.util.List;

import static org.springframework.integration.file.support.FileExistsMode.APPEND;

@SpringBootApplication
public class IntegrationApplication {


    public static void main(String[] args) {
		SpringApplication.run(IntegrationApplication.class, args);
	}

	@Bean
	public MessageChannel sqlExecutionChannel() {
		return new DirectChannel();
	}

    @Bean
    public MessageChannel sqlErrorChannel() {
        return new DirectChannel();
    }

	/**
	 * Новый flow для выполнения SQL DDL команд в БД.
	 * Получает команды из очереди и выполняет их через JDBC.
	 */
	@Bean
	public IntegrationFlow executeSqlFlow(ConnectionFactory connectionFactory) {
		return IntegrationFlow.from(Amqp.inboundAdapter(connectionFactory, AppUtils.RESULT_QUEUE))
				.channel(sqlExecutionChannel()) // создаем канал и передаем сообщения туда
				.get();
	}

}
