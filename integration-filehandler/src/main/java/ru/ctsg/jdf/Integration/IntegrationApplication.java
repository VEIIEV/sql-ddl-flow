package ru.ctsg.jdf.Integration;

import ru.ctsg.AppUtils;
import org.springframework.amqp.core.AmqpTemplate;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.integration.amqp.dsl.Amqp;
import org.springframework.integration.dsl.IntegrationFlow;

import java.util.regex.Pattern;


@SpringBootApplication
public class IntegrationApplication {

    private static final Pattern EXCLUDE_PATTERN = Pattern.compile(
            "\\b(" +
                    // PL/SQL и программные объекты
                    "FUNCTION|PROCEDURE|PACKAGE|TRIGGER|TYPE\\s+BODY|" +

                    // Пользователи/роли/профили/права
//                    "USER|ROLE|PROFILE|GRANT|REVOKE|" +

                    // Репликация и внешние БД
                    "MATERIALIZED\\s+VIEW|SNAPSHOT|" +
                    "DATABASE\\s+LINK|DBLINK|" +

                    // Внешние ресурсы
                    "DIRECTORY|LIBRARY|JAVA|" +

                    // Системное/хранилище
//                    "TABLESPACE|UNDO\\s+TABLESPACE|TEMPORARY\\s+TABLESPACE|" +
                    "ALTER\\s+DATABASE|" +
                    // синонимыми на ссылки к внешним базам

                    "\\bCREATE\\b\\s+(OR\\s+REPLACE\\s+)?(EDITIONABLE\\s+)?SYNONYM\\b" +
                    ")\\b",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

	public static void main(String[] args) {
		SpringApplication.run(IntegrationApplication.class, args);
	}

	@Bean
	public IntegrationFlow processFile(AmqpTemplate amqpTemplate, ConnectionFactory connectionFactory) {
		return IntegrationFlow.from(Amqp.inboundAdapter(connectionFactory, AppUtils.PROCESS_QUEUE))
				.<String>filter(message ->
                        !EXCLUDE_PATTERN.matcher(message).find())
				.handle(Amqp.outboundAdapter(amqpTemplate)
						.exchangeName(AppUtils.RESULT_EXCHANGE)
						.routingKey(AppUtils.RESULT_KEY))
				.get();
	}

}
