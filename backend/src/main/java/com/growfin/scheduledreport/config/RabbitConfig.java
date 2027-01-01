package com.growfin.scheduledreport.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "app.queue.mode", havingValue = "rabbit", matchIfMissing = true)
public class RabbitConfig {

    public static final String MAIN_EXCHANGE = "reports.exchange";
    public static final String MAIN_QUEUE = "reports.run.queue";
    public static final String MAIN_ROUTING_KEY = "reports.run";

    public static final String RETRY_EXCHANGE = "reports.retry.exchange";
    public static final String RETRY_QUEUE = "reports.retry.queue";
    public static final String RETRY_ROUTING_KEY = "reports.retry";

    public static final String DLX_EXCHANGE = "reports.dlx";
    public static final String DLQ_QUEUE = "reports.dlq";
    public static final String DLQ_ROUTING_KEY = "reports.dlq";

    @Bean
    public DirectExchange reportsExchange() {
        return new DirectExchange(MAIN_EXCHANGE, true, false);
    }

    @Bean
    public DirectExchange retryExchange() {
        return new DirectExchange(RETRY_EXCHANGE, true, false);
    }

    @Bean
    public DirectExchange deadLetterExchange() {
        return new DirectExchange(DLX_EXCHANGE, true, false);
    }

    @Bean
    public Queue reportsRunQueue() {
        return QueueBuilder.durable(MAIN_QUEUE)
                .withArgument("x-dead-letter-exchange", DLX_EXCHANGE)
                .withArgument("x-dead-letter-routing-key", DLQ_ROUTING_KEY)
                .build();
    }

    @Bean
    public Queue reportsRetryQueue() {
        return QueueBuilder.durable(RETRY_QUEUE)
                .withArgument("x-dead-letter-exchange", MAIN_EXCHANGE)
                .withArgument("x-dead-letter-routing-key", MAIN_ROUTING_KEY)
                .build();
    }

    @Bean
    public Queue reportsDlq() {
        return QueueBuilder.durable(DLQ_QUEUE).build();
    }

    @Bean
    public Binding mainBinding(Queue reportsRunQueue, DirectExchange reportsExchange) {
        return BindingBuilder.bind(reportsRunQueue).to(reportsExchange).with(MAIN_ROUTING_KEY);
    }

    @Bean
    public Binding retryBinding(Queue reportsRetryQueue, DirectExchange retryExchange) {
        return BindingBuilder.bind(reportsRetryQueue).to(retryExchange).with(RETRY_ROUTING_KEY);
    }

    @Bean
    public Binding dlqBinding(Queue reportsDlq, DirectExchange deadLetterExchange) {
        return BindingBuilder.bind(reportsDlq).to(deadLetterExchange).with(DLQ_ROUTING_KEY);
    }

    @Bean
    public MessageConverter jacksonMessageConverter(ObjectMapper objectMapper) {
        return new Jackson2JsonMessageConverter(objectMapper);
    }

    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory, MessageConverter messageConverter) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(messageConverter);
        return template;
    }
}
