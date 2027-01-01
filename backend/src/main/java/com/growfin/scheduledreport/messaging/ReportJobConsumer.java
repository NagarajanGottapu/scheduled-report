package com.growfin.scheduledreport.messaging;

import com.growfin.scheduledreport.config.RabbitConfig;
import com.growfin.scheduledreport.service.ReportExecutionService;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "app.queue.mode", havingValue = "rabbit", matchIfMissing = true)
public class ReportJobConsumer {

    private static final Logger log = LoggerFactory.getLogger(ReportJobConsumer.class);

    private final ReportExecutionService executionService;

    public ReportJobConsumer(ReportExecutionService executionService) {
        this.executionService = executionService;
    }

    @RabbitListener(queues = RabbitConfig.MAIN_QUEUE)
    public void onMessage(ReportRunMessage payload, Message rawMessage, Channel channel) throws IOException {
        long deliveryTag = rawMessage.getMessageProperties().getDeliveryTag();
        try {
            if (payload == null || payload.runId() == null) {
                log.warn("Rejecting malformed message without runId");
                channel.basicNack(deliveryTag, false, false);
                return;
            }
            executionService.execute(payload.runId());
            channel.basicAck(deliveryTag, false);
        } catch (Exception ex) {
            log.error("Unhandled consumer error for deliveryTag={}, sending to DLX", deliveryTag, ex);
            channel.basicNack(deliveryTag, false, false);
        }
    }
}
