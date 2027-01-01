package com.growfin.scheduledreport.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growfin.scheduledreport.config.RabbitConfig;
import com.growfin.scheduledreport.entity.OutboxEvent;
import com.growfin.scheduledreport.entity.OutboxStatus;
import com.growfin.scheduledreport.repository.OutboxEventRepository;
import com.growfin.scheduledreport.service.ReportExecutionService;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MessagingLayerTest {

    @Test
    void outboxPublisherPersistsEventAndPublishesRetryAndDlq() {
        OutboxEventRepository repo = mock(OutboxEventRepository.class);
        RabbitTemplate rabbit = mock(RabbitTemplate.class);
        OutboxReportJobPublisher publisher = new OutboxReportJobPublisher(repo, rabbit, new ObjectMapper());

        ReportRunMessage msg = new ReportRunMessage(10L, 2L, 1);
        publisher.publish(msg);

        ArgumentCaptor<OutboxEvent> cap = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(repo).save(cap.capture());
        assertThat(cap.getValue().getAggregateType()).isEqualTo(OutboxReportJobPublisher.AGGREGATE_REPORT_RUN);
        assertThat(cap.getValue().getAggregateId()).isEqualTo(10L);
        assertThat(cap.getValue().getStatus()).isEqualTo(OutboxStatus.PENDING);

        publisher.publishRetry(msg, 2500L);
        publisher.publishDeadLetter(msg, "exhausted");
        publisher.publishDeadLetter(msg, null);

        ArgumentCaptor<MessagePostProcessor> mppCap = ArgumentCaptor.forClass(MessagePostProcessor.class);
        verify(rabbit).convertAndSend(eq(RabbitConfig.RETRY_EXCHANGE), eq(RabbitConfig.RETRY_ROUTING_KEY), eq(msg), mppCap.capture());
        MessageProperties retryProps = new MessageProperties();
        mppCap.getValue().postProcessMessage(new Message(new byte[0], retryProps));
        assertThat(retryProps.getExpiration()).isEqualTo("2500");

        verify(rabbit, times(2)).convertAndSend(eq(RabbitConfig.DLX_EXCHANGE), eq(RabbitConfig.DLQ_ROUTING_KEY), eq(msg), any(MessagePostProcessor.class));
    }

    @Test
    void directRabbitPublisherSendsMainRetryAndDlq() {
        RabbitTemplate rabbit = mock(RabbitTemplate.class);
        DirectRabbitPublisher publisher = new DirectRabbitPublisher(rabbit);
        ReportRunMessage msg = new ReportRunMessage(11L, 3L, 0);

        publisher.publish(msg);
        publisher.publishRetry(msg, 500L);
        publisher.publishDeadLetter(msg, "bad");
        publisher.publishDeadLetter(msg, null);

        verify(rabbit).convertAndSend(RabbitConfig.MAIN_EXCHANGE, RabbitConfig.MAIN_ROUTING_KEY, msg);
        verify(rabbit).convertAndSend(eq(RabbitConfig.RETRY_EXCHANGE), eq(RabbitConfig.RETRY_ROUTING_KEY), eq(msg), any(MessagePostProcessor.class));
        verify(rabbit, times(2)).convertAndSend(eq(RabbitConfig.DLX_EXCHANGE), eq(RabbitConfig.DLQ_ROUTING_KEY), eq(msg), any(MessagePostProcessor.class));
    }

    @Test
    void consumerAcksValidAndNacksMalformedOrErroredMessages() throws Exception {
        ReportExecutionService exec = mock(ReportExecutionService.class);
        ReportJobConsumer consumer = new ReportJobConsumer(exec);
        Channel channel = mock(Channel.class);

        MessageProperties props = new MessageProperties();
        props.setDeliveryTag(7L);
        Message raw = new Message(new byte[0], props);

        consumer.onMessage(new ReportRunMessage(5L, 1L, 0), raw, channel);
        verify(exec).execute(5L);
        verify(channel).basicAck(7L, false);

        consumer.onMessage(null, raw, channel);
        consumer.onMessage(new ReportRunMessage(null, 1L, 0), raw, channel);
        verify(channel, times(2)).basicNack(7L, false, false);

        doThrow(new RuntimeException("boom")).when(exec).execute(9L);
        consumer.onMessage(new ReportRunMessage(9L, 1L, 0), raw, channel);
        verify(channel, times(3)).basicNack(7L, false, false);
    }

    @Test
    void inProcessPublisherSchedulesAndShutsDown() {
        ReportExecutionService exec = mock(ReportExecutionService.class);
        InProcessReportJobPublisher publisher = new InProcessReportJobPublisher(exec);
        ReportRunMessage msg = new ReportRunMessage(12L, 1L, 0);

        publisher.publish(msg);
        publisher.publishRetry(msg, 100L);
        publisher.publishDeadLetter(msg, "sample");
        assertThatCode(publisher::shutdown).doesNotThrowAnyException();
    }
}
