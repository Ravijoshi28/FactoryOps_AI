package practice.config;

import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.integration.annotation.ServiceActivator;
import org.springframework.integration.channel.DirectChannel;
import org.springframework.integration.core.MessageProducer;
import org.springframework.integration.mqtt.core.DefaultMqttPahoClientFactory;
import org.springframework.integration.mqtt.inbound.MqttPahoMessageDrivenChannelAdapter;
import org.springframework.integration.mqtt.support.DefaultPahoMessageConverter;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageHandler;
import practice.services.MqttTelemetryHandler;

@Configuration
public class MqttTelemetryConfig {
    @Bean
    DefaultMqttPahoClientFactory mqttClientFactory(
            @Value("${factoryops.mqtt.broker-url}") String brokerUrl,
            @Value("${factoryops.mqtt.username:}") String username,
            @Value("${factoryops.mqtt.password:}") String password) {
        var options = new MqttConnectOptions();
        options.setServerURIs(new String[]{brokerUrl});
        options.setAutomaticReconnect(true);
        options.setCleanSession(false);
        if (!username.isBlank()) { options.setUserName(username); options.setPassword(password.toCharArray()); }
        var factory = new DefaultMqttPahoClientFactory();
        factory.setConnectionOptions(options);
        return factory;
    }

    @Bean MessageChannel mqttTelemetryChannel() { return new DirectChannel(); }

    @Bean
    MessageProducer mqttTelemetryInbound(DefaultMqttPahoClientFactory mqttClientFactory,
            MessageChannel mqttTelemetryChannel,
            @Value("${factoryops.mqtt.client-id}") String clientId,
            @Value("${factoryops.mqtt.topic-filter}") String topicFilter,
            @Value("${factoryops.mqtt.enabled:true}") boolean enabled) {
        var adapter = new MqttPahoMessageDrivenChannelAdapter(clientId, mqttClientFactory, topicFilter);
        adapter.setCompletionTimeout(5000);
        adapter.setConverter(new DefaultPahoMessageConverter());
        adapter.setQos(1);
        adapter.setOutputChannel(mqttTelemetryChannel);
        adapter.setAutoStartup(enabled);
        return adapter;
    }

    @Bean
    @ServiceActivator(inputChannel = "mqttTelemetryChannel")
    MessageHandler mqttTelemetryMessageHandler(MqttTelemetryHandler handler) {
        return message -> handler.handle((String) message.getPayload(),
                String.valueOf(message.getHeaders().get("mqtt_receivedTopic")));
    }
}
