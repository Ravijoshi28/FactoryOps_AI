package practice.integration;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.concurrent.TimeUnit;

@Component
public class IncidentEventPublisher {
    private static final Logger log = LoggerFactory.getLogger(IncidentEventPublisher.class);
    private final ApplicationEventPublisher events;
    private final RabbitTemplate rabbit;
    private final String exchange;
    private final String routingKey;

    public IncidentEventPublisher(ApplicationEventPublisher events, RabbitTemplate rabbit,
            @Value("${factoryops.rabbitmq.exchange}") String exchange,
            @Value("${factoryops.rabbitmq.routing-key}") String routingKey) {
        this.events = events;
        this.rabbit = rabbit;
        this.exchange = exchange;
        this.routingKey = routingKey;
    }

    public void publish(IncidentCreatedEvent event) { events.publishEvent(event); }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publishAfterCommit(IncidentCreatedEvent event) {
        try {
            CorrelationData confirmation = new CorrelationData(event.incidentId().toString());
            rabbit.convertAndSend(exchange, routingKey, event, message -> {
                message.getMessageProperties().setDeliveryMode(org.springframework.amqp.core.MessageDeliveryMode.PERSISTENT);
                message.getMessageProperties().setMessageId(event.incidentId().toString());
                message.getMessageProperties().setCorrelationId(event.incidentId().toString());
                message.getMessageProperties().setContentType("application/json");
                return message;
            }, confirmation);
            var result = confirmation.getFuture().get(5, TimeUnit.SECONDS);
            if (!result.ack() || confirmation.getReturned() != null) {
                throw new IllegalStateException("RabbitMQ did not confirm routing for incident event: " + result.reason());
            }
            log.info("Published incident-created event incidentId={} machineId={}", event.incidentId(), event.machineId());
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
            // The incident transaction is already committed; surface the delivery failure for operations.
            log.error("Could not publish incident-created event incidentId={}", event.incidentId(), ex);
        }
    }
}
