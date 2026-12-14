package com.monei.whatsapp;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.monei.nlp.MessageParser;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Registra {@link WhatsAppClient} seleccionando el cliente oficial de Meta cuando
 * {@code monei.whatsapp.provider=meta} y una implementación falsa en memoria por defecto.
 */
@Configuration
@EnableConfigurationProperties(WhatsAppProperties.class)
public class WhatsAppConfig {

    @Bean
    @ConditionalOnProperty(name = "monei.whatsapp.provider", havingValue = "meta")
    public MetaWhatsAppClient metaWhatsAppClient(
            WhatsAppProperties properties, ObjectMapper objectMapper) {
        return new MetaWhatsAppClient(properties, objectMapper);
    }

    @Bean
    @ConditionalOnMissingBean(WhatsAppClient.class)
    public FakeWhatsAppClient fakeWhatsAppClient() {
        return new FakeWhatsAppClient();
    }

    @Bean
    @ConditionalOnMissingBean(IncomingMessageProcessor.class)
    public IncomingMessageProcessor loggingIncomingMessageProcessor() {
        return new LoggingIncomingMessageProcessor();
    }

    @Bean
    public MessageParser messageParser() {
        return new MessageParser();
    }
}
