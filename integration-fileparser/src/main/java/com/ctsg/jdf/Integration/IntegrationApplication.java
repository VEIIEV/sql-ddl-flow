package com.ctsg.jdf.Integration;

import com.ctsg.AppUtils;
import org.springframework.amqp.core.AmqpTemplate;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.core.task.TaskExecutor;
import org.springframework.integration.amqp.dsl.Amqp;
import org.springframework.integration.annotation.ServiceActivator;
import org.springframework.integration.dsl.IntegrationFlow;
import org.springframework.integration.dsl.MessageChannels;
import org.springframework.integration.dsl.Transformers;
import org.springframework.integration.file.dsl.Files;
import org.springframework.integration.file.transformer.FileToByteArrayTransformer;
import org.springframework.integration.file.transformer.FileToStringTransformer;
import org.springframework.integration.ftp.dsl.Ftp;
import org.springframework.integration.json.ObjectToJsonTransformer;
import org.springframework.integration.transformer.ToProtobufTransformer;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.io.File;
import java.nio.charset.StandardCharsets;

@SpringBootApplication
public class IntegrationApplication {

    public static void main(String[] args) {
        SpringApplication.run(IntegrationApplication.class, args);
    }

    @Bean
    public MessageChannel fileHandler() {
        return MessageChannels.direct(AppUtils.AMPQ_OUT_CHANNEL).getObject();
    }

//	variant 2
//	@Bean(name = ChannelUtils.HANDLER_CHANNEL)
//	public MessageChannel fileHandler() {
//		return  MessageChannels.direct().getObject();
//	}

    @Bean(name = "taskExecutor")
    TaskExecutor taskExecutor(@Value("${inbound.file.poller.thread.pool.size:10}") int poolSize) {
        ThreadPoolTaskExecutor taskExecutor = new ThreadPoolTaskExecutor();
        taskExecutor.setCorePoolSize(poolSize);
        return taskExecutor;
    }

    @Bean
    public IntegrationFlow fileParser(@Value("${input-directory:${HOME}/files/in}") File in,
                                      @Value("${inbound.file.poller.fixed.rate:1000}") long period,
                                      @Value("${inbound.file.poller.max.messages.per.poll:10}") int maxMessagesPerPoll,
                                      @Qualifier("taskExecutor") TaskExecutor taskExecutor) {
        return IntegrationFlow
                .from(Files
                        .inboundAdapter(in)
                        .autoCreateDirectory(true)
                        .preventDuplicates(true)
                        .patternFilter("*.txt"),
                        poller -> poller.poller(pollerFactory -> pollerFactory
                                .fixedRate(period)
                                .taskExecutor(taskExecutor)
                                .maxMessagesPerPoll(maxMessagesPerPoll)))
                .split(Files.splitter()
                    .markers(true)
                    .charset(StandardCharsets.UTF_8)
                    .firstLineAsHeader("fileHeader")
                    .applySequence(true)
                )
                .log()
                .channel(AppUtils.AMPQ_OUT_CHANNEL)
                .get();
    }

    @Bean
    public IntegrationFlow fileParser2(@Value("${input-directory:${HOME}/files/in}") File in,
                                      @Value("${inbound.file.poller.fixed.rate:1000}") long period,
                                      @Value("${inbound.file.poller.max.messages.per.poll:1}") int maxMessagesPerPoll,
                                      @Qualifier("taskExecutor") TaskExecutor taskExecutor) {
        return IntegrationFlow
                .from(Files
                                .inboundAdapter(in)
                                .autoCreateDirectory(true)
                                .preventDuplicates(true)
                                .patternFilter("*.log"),
                        poller -> poller.poller(pollerFactory -> pollerFactory.fixedRate(period).taskExecutor(taskExecutor)))
                .split(Files.splitter()
                        .markers(true)
                        .charset(StandardCharsets.UTF_8)
                        .firstLineAsHeader("fileHeader")
                        .applySequence(true)
                )
                .log()
//                .transform(Files.toStringTransformer())
//                .transform(new ObjectToJsonTransformer())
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
