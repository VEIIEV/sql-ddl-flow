package ru.ctsg.jdf.Integration;

import ru.ctsg.AppUtils;
import org.springframework.amqp.core.AmqpTemplate;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.core.task.TaskExecutor;
import org.springframework.integration.amqp.dsl.Amqp;
import org.springframework.integration.core.GenericTransformer;
import org.springframework.integration.dsl.IntegrationFlow;
import org.springframework.integration.dsl.MessageChannels;
import org.springframework.integration.file.dsl.Files;
import org.springframework.integration.file.transformer.FileToStringTransformer;
import org.springframework.messaging.MessageChannel;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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

//    @Bean
//    public IntegrationFlow fileParser(@Value("${input-directory:${HOME}/files/in}") File in,
//                                      @Value("${inbound.file.poller.fixed.rate:1000}") long period,
//                                      @Value("${inbound.file.poller.max.messages.per.poll:10}") int maxMessagesPerPoll,
//                                      @Qualifier("taskExecutor") TaskExecutor taskExecutor) {
//        return IntegrationFlow
//                .from(Files
//                        .inboundAdapter(in)
//                        .autoCreateDirectory(true)
//                        .preventDuplicates(true)
//                        .patternFilter("*."),
//                        poller -> poller.poller(pollerFactory -> pollerFactory
//                                .fixedRate(period)
//                                .taskExecutor(taskExecutor)
//                                .maxMessagesPerPoll(maxMessagesPerPoll)))
//                .split(Files.splitter()
//                    .markers(true)
//                    .charset(StandardCharsets.UTF_8)
//                    .firstLineAsHeader("fileHeader")
//                    .applySequence(true)
//                )
//                .log()
//                .channel(AppUtils.AMPQ_OUT_CHANNEL)
//                .get();
//    }

//    @Bean
//    public IntegrationFlow fileParser2(@Value("${input-directory:${HOME}/files/in}") File in,
//                                      @Value("${inbound.file.poller.fixed.rate:1000}") long period,
//                                      @Value("${inbound.file.poller.max.messages.per.poll:1}") int maxMessagesPerPoll,
//                                      @Qualifier("taskExecutor") TaskExecutor taskExecutor) {
//        return IntegrationFlow
//                .from(Files
//                                .inboundAdapter(in)
//                                .autoCreateDirectory(true)
//                                .preventDuplicates(true)
//                                .patternFilter("*.log"),
//                        poller -> poller.poller(pollerFactory -> pollerFactory.fixedRate(period).taskExecutor(taskExecutor)))
//                .split(Files.splitter()
//                        .markers(true)
//                        .charset(StandardCharsets.UTF_8)
//                        .firstLineAsHeader("fileHeader")
//                        .applySequence(true)
//                )
//                .log()
////                .transform(Files.toStringTransformer())
////                .transform(new ObjectToJsonTransformer())
//                .channel(AppUtils.AMPQ_OUT_CHANNEL)
//                .get();
//    }


    @Bean
    public IntegrationFlow sqlParserFlow(@Value("${sql.file.directory:${HOME}/files/in}") File sqlDirectory,
                                         @Qualifier("taskExecutor") TaskExecutor taskExecutor) {
        return IntegrationFlow
                .from(Files.inboundAdapter(sqlDirectory)
                                .autoCreateDirectory(true)
                                .patternFilter("*.txt"),
                        poller -> poller.poller(p -> p.fixedRate(1000).taskExecutor(taskExecutor)))
                .transform(new FileToStringTransformer())
                .transform((GenericTransformer<String, List<String>>) payload -> {
                    // Удаляем комментарии
                    payload = payload.replaceAll("--.*", "")
                            .replaceAll("/\\*.*?\\*/", "");

                    // Разделяем команды с учетом вложенных блоков
                    return splitSqlCommands(payload);
                })
                .split()
                .channel(AppUtils.AMPQ_OUT_CHANNEL)
                .get();
    }

    private List<String> splitSqlCommands(String sql) {
        List<String> commands = new ArrayList<>();
        StringBuilder currentCommand = new StringBuilder();

        // Регулярное выражение для поиска ключевых слов DDL
        Pattern ddlPattern = Pattern.compile("\\b(CREATE|ALTER|DROP|TRUNCATE|RENAME|COMMENT)\\b", Pattern.CASE_INSENSITIVE);

        // Разделяем SQL на строки
        String[] lines = sql.split("\n");

        for (String line : lines) {
            Matcher matcher = ddlPattern.matcher(line);

            // Если находим ключевое слово DDL и текущая команда не пуста, добавляем её в список
            if (matcher.find() && currentCommand.length() > 0) {
                commands.add(currentCommand.toString().trim());
                currentCommand.setLength(0); // Сбрасываем текущую команду
            }

            currentCommand.append(line).append("\n");
        }

        // Добавляем последнюю команду, если она есть
        if (currentCommand.length() > 0) {
            commands.add(currentCommand.toString().trim());
        }

        return commands;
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
