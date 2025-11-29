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


//	@Bean
	public IntegrationFlow processFileResult(ConnectionFactory connectionFactory,
											 @Value("${input-directory:${HOME}/files/out}") File out) {
		return IntegrationFlow.from(Amqp.inboundAdapter(connectionFactory, AppUtils.RESULT_QUEUE))
				.log()
//				.aggregate(new FileAggregator()) // эта реализация копит данные в памяти, чтобы работала пачками требуется своя реализация
				//агрегатор ниже работает пачками , но не учитывает сервисные сообщения (логику сплиттера)
				.aggregate(aggregatorSpec -> aggregatorSpec
						.releaseStrategy(new MessageCountReleaseStrategy(10)) // Указываем условие завершения агрегации (например, после 10 сообщений)
						.correlationStrategy(message -> message.getHeaders().get("file_name")) // Идентификация частей файла
						.expireGroupsUponCompletion(true))  // удаление из памяти
				.transform(new AbstractPayloadTransformer<Object, String>() {
					@Override
					protected String transformPayload(Object payload) {
						return String.join("\n", (List<String>) payload);
					}
				})
				.handle(Files.outboundAdapter(out)
						.autoCreateDirectory(true)
						.appendNewLine(true)
						.fileExistsMode(APPEND)
						.fileNameGenerator(message -> {
							String fileName = (String) message.getHeaders().get("file_name");
							return fileName;
						}))
				.get();
	}

	@Bean
	public MessageChannel sqlExecutionChannel() {
		return new DirectChannel();
	}
	/**
	 * Новый flow для выполнения SQL DDL команд в БД.
	 * Получает команды из очереди и выполняет их через JDBC.
	 */
	@Bean
	public IntegrationFlow executeSqlFlow(ConnectionFactory connectionFactory) {
		return IntegrationFlow.from(Amqp.inboundAdapter(connectionFactory, AppUtils.RESULT_QUEUE))
				.log() // Логируем входящее сообщение
				.channel(sqlExecutionChannel()) // создаем канал и передаем сообщения туда
				.get();
	}

}
