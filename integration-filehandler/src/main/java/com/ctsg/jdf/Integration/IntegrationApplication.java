package com.ctsg.jdf.Integration;

import com.ctsg.AppUtils;
import org.springframework.amqp.core.AmqpTemplate;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.integration.amqp.dsl.Amqp;
import org.springframework.integration.dsl.IntegrationFlow;


@SpringBootApplication
public class IntegrationApplication {

	public static void main(String[] args) {
		SpringApplication.run(IntegrationApplication.class, args);
	}

	@Bean
	public IntegrationFlow processFile(AmqpTemplate amqpTemplate, ConnectionFactory connectionFactory) {
		return IntegrationFlow.from(Amqp.inboundAdapter(connectionFactory, AppUtils.PROCESS_QUEUE))
				.handle((payload, headers) -> {
					// можно добавить обработку файла
					return payload;
				})
//				.log()
				.handle(Amqp.outboundAdapter(amqpTemplate)
						.exchangeName(AppUtils.RESULT_EXCHANGE)
						.routingKey(AppUtils.RESULT_KEY))
				.get();
	}

}
