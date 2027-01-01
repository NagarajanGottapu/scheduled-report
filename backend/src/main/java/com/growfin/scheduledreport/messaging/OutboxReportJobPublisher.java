package com.growfin.scheduledreport.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.growfin.scheduledreport.config.RabbitConfig;
import com.growfin.scheduledreport.entity.OutboxEvent;
import com.growfin.scheduledreport.entity.OutboxStatus;
import com.growfin.scheduledreport.repository.OutboxEventRepository;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * Transactional outbox publisher: writes the job event in the SAME DB transaction as
 * report_run creation so DB-to-RabbitMQ dual writes cannot lose work on broker outages.
 */
@Component
@Primary
@ConditionalOnExpression("'${app.queue.mode:rabbit}' == 'rabbit' and ${app.outbox.enabled:true}")
public class OutboxReportJobPublisher implements ReportJobPublisher {

    public static final String AGGREGATE_REPORT_RUN = "REPORT_RUN";
    public static final String EVENT_RUN_REQUESTED = "REPORT_RUN_REQUESTED";

    private final OutboxEventRepository outboxEventRepository;
    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;

    public OutboxReportJobPublisher(
            OutboxEventRepository outboxEventRepository,
            RabbitTemplate rabbitTemplate,
            ObjectMapper objectMapper
    ) {
        this.outboxEventRepository = outboxEventRepository;
        this.rabbitTemplate = rabbitTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    public void publish(ReportRunMessage message) {
        try {
            OutboxEvent event = new OutboxEvent();
            event.setAggregateType(AGGREGATE_REPORT_RUN);
            event.setAggregateId(message.runId());
            event.setEventType(EVENT_RUN_REQUESTED);
            event.setPayload(objectMapper.writeValueAsString(message));
            event.setStatus(OutboxStatus.PENDING);
            outboxEventRepository.save(event);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize outbox payload for run " + message.runId(), ex);
        }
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
