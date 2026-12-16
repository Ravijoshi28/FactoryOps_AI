package practice.config;

import java.util.HashMap;
import java.util.Map;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMqConfig {
    @Bean DirectExchange incidentExchange(@Value("${factoryops.rabbitmq.exchange}") String name) {
        return new DirectExchange(name, true, false);
    }
    @Bean DirectExchange retryExchange(@Value("${factoryops.rabbitmq.retry-exchange}") String name) {
        return new DirectExchange(name, true, false);
    }
    @Bean Queue incidentQueue(@Value("${factoryops.rabbitmq.queue}") String name) { return new Queue(name, true); }
    @Bean Queue retryQueue(@Value("${factoryops.rabbitmq.retry-queue}") String name,
            @Value("${factoryops.rabbitmq.retry-delay-ms}") int delay,
            @Value("${factoryops.rabbitmq.exchange}") String exchange,
            @Value("${factoryops.rabbitmq.routing-key}") String routingKey) {
        Map<String, Object> args = new HashMap<>();
        args.put("x-message-ttl", delay);
        args.put("x-dead-letter-exchange", exchange);
        args.put("x-dead-letter-routing-key", routingKey);
        return new Queue(name, true, false, false, args);
    }
    @Bean Queue deadLetterQueue(@Value("${factoryops.rabbitmq.dead-letter-queue}") String name) {
        return new Queue(name, true);
    }
    @Bean Binding incidentBinding(@Qualifier("incidentQueue") Queue incidentQueue,
            @Value("${factoryops.rabbitmq.exchange}") String exchange,
            @Value("${factoryops.rabbitmq.routing-key}") String routingKey) {
        return BindingBuilder.bind(incidentQueue).to(incidentExchange(exchange)).with(routingKey);
    }
    @Bean Binding retryBinding(@Qualifier("retryQueue") Queue retryQueue,
            @Value("${factoryops.rabbitmq.retry-exchange}") String exchange,
            @Value("${factoryops.rabbitmq.routing-key}") String routingKey) {
        return BindingBuilder.bind(retryQueue).to(retryExchange(exchange)).with(routingKey);
    }
    @Bean JacksonJsonMessageConverter jacksonMessageConverter() { return new JacksonJsonMessageConverter(); }
    @Bean RabbitTemplate rabbitTemplate(ConnectionFactory factory, JacksonJsonMessageConverter converter) {
        RabbitTemplate template = new RabbitTemplate(factory);
        template.setMessageConverter(converter);
        template.setMandatory(true);
        return template;
    }
}
