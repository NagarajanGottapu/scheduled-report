package com.growfin.scheduledreport.messaging;

import com.growfin.scheduledreport.config.RabbitConfig;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Direct RabbitMQ publisher used when app.outbox.enabled=false.
 */
@Component
@org.springframework.boot.autoconfigure.condition.ConditionalOnExpression("'${app.queue.mode:rabbit}' == 'rabbit' and !${app.outbox.enabled:true}")
public class DirectRabbitPublisher implements ReportJobPublisher {

    private final RabbitTemplate rabbitTemplate;

    public DirectRabbitPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    @Override
    public void publish(ReportRunMessage message) {
        rabbitTemplate.convertAndSend(RabbitConfig.MAIN_EXCHANGE, RabbitConfig.MAIN_ROUTING_KEY, message);
    }

    @Override
    public void publishRetry(ReportRunMessage message, long delayMs) {
        rabbitTemplate.convertAndSend(
                RabbitConfig.RETRY_EXCHANGE,
                RabbitConfig.RETRY_ROUTING_KEY,
                message,
                msg -> {
                    msg.getMessageProperties().setExpiration(String.valueOf(Math.max(1000L, delayMs)));
                    return msg;
                }
        );
    }

    @Override
    public void publishDeadLetter(ReportRunMessage message, String reason) {
        rabbitTemplate.convertAndSend(
                RabbitConfig.DLX_EXCHANGE,
                RabbitConfig.DLQ_ROUTING_KEY,
                message,
                msg -> {
                    msg.getMessageProperties().setHeader("x-dlq-reason", reason == null ? "Exhausted retries" : reason);
                    return msg;
                }
        );
    }
}
