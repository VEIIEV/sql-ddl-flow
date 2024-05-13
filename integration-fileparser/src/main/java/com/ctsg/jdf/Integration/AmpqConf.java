package com.ctsg.jdf.Integration;

import com.ctsg.AppUtils;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.annotation.EnableRabbit;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@EnableRabbit
@Configuration
public class AmpqConf {
    @Bean
    Queue queueProcess() {
        return new Queue(AppUtils.PROCESS_QUEUE);
    }
    @Bean
    DirectExchange exchange() {
        return new DirectExchange(AppUtils.PROCESS_EXCHANGE);
    }
    @Bean
    Binding taskMaskingRequestBinding() {
        return BindingBuilder
                .bind(queueProcess())
                .to( exchange())
                .with(AppUtils.PROCESS_KEY);
    }
}
