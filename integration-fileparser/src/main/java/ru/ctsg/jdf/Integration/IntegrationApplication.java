package ru.ctsg.jdf.Integration;

import org.springframework.amqp.core.AmqpTemplate;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.core.task.TaskExecutor;
import org.springframework.integration.amqp.dsl.Amqp;
import org.springframework.integration.dsl.IntegrationFlow;
import org.springframework.integration.dsl.MessageChannels;
import org.springframework.integration.file.dsl.Files;
import org.springframework.messaging.MessageChannel;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import ru.ctsg.AppUtils;

import java.io.File;

@SpringBootApplication
public class IntegrationApplication {

    public static void main(String[] args) {
        SpringApplication.run(IntegrationApplication.class, args);
    }

    @Bean
    public MessageChannel fileHandler() {
        return MessageChannels.direct(AppUtils.AMPQ_OUT_CHANNEL).getObject();
    }


    @Bean(name = "taskExecutor")
    TaskExecutor taskExecutor(@Value("${inbound.file.poller.thread.pool.size:1}") int poolSize) {
        ThreadPoolTaskExecutor taskExecutor = new ThreadPoolTaskExecutor();
        taskExecutor.setCorePoolSize(poolSize);
        return taskExecutor;
    }

    @Bean
    public IntegrationFlow sqlParserFlow(@Qualifier("taskExecutor") TaskExecutor taskExecutor,
                                         StreamingSqlFileSplitter streamingSqlFileSplitter) {

        File sqlDirectory = new File("C:\\");

        return IntegrationFlow
                .from(
                        Files.inboundAdapter(sqlDirectory)
                                .autoCreateDirectory(false)
                                .patternFilter("*.sql"),
                        poller -> poller.poller(p -> p.fixedRate(1000).taskExecutor(taskExecutor))
                )
                .split(streamingSqlFileSplitter)   // тут уже бин
                .channel(AppUtils.AMPQ_OUT_CHANNEL)
                .get();
    }


    @Bean
    public IntegrationFlow fileProducer(AmqpTemplate amqpTemplate) {
        return IntegrationFlow
                .from(AppUtils.AMPQ_OUT_CHANNEL)
                .handle(Amqp.outboundAdapter(amqpTemplate)
                        .exchangeName(AppUtils.PROCESS_EXCHANGE)
                        .routingKey(AppUtils.PROCESS_KEY))
                .get();
    }

}
