package com.ctsg.jdf.Integration;

import com.ctsg.AppUtils;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.integration.aggregator.MessageCountReleaseStrategy;
import org.springframework.integration.amqp.dsl.Amqp;
import org.springframework.integration.dsl.IntegrationFlow;
import org.springframework.integration.file.aggregator.FileAggregator;
import org.springframework.integration.file.dsl.Files;
import org.springframework.integration.store.SimpleMessageGroup;
import org.springframework.integration.transformer.AbstractPayloadTransformer;

import java.io.File;
import java.util.List;

import static org.springframework.integration.file.support.FileExistsMode.APPEND;

@SpringBootApplication
public class IntegrationApplication {

	public static void main(String[] args) {
		SpringApplication.run(IntegrationApplication.class, args);
	}


	@Bean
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

}
