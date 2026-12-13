package com.monei.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.common.error.ApiErrorResponse;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

@ExtendWith(OutputCaptureExtension.class)
@Import(WhatsAppWebhookIT.TestProcessorConfig.class)
class WhatsAppWebhookIT extends AbstractTwoUserIntegrationTest {

    private static final String TEST_APP_SECRET = "test-whatsapp-app-secret";
    private static final String TEST_VERIFY_TOKEN = "test-whatsapp-verify-token";

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private WhatsAppMessageRepository messageRepository;

    @Autowired
    private RecordingIncomingMessageProcessor recordingProcessor;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @BeforeEach
    void setUp() {
        cleanUsersAndAuthTables();
        recordingProcessor.reset();
    }

    @AfterEach
    void tearDown() {
        cleanUsersAndAuthTables();
        recordingProcessor.reset();
    }

    @Test
    void verificaDesafioGetCorrectoEIncorrecto() {
        ResponseEntity<String> valid = restTemplate.getForEntity(
                "/api/v1/webhooks/whatsapp?hub.mode=subscribe&hub.verify_token="
                        + TEST_VERIFY_TOKEN + "&hub.challenge=monei-desafio-987",
                String.class);
        assertThat(valid.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(valid.getBody()).isEqualTo("monei-desafio-987");

        ResponseEntity<ApiErrorResponse> wrongToken = restTemplate.getForEntity(
                "/api/v1/webhooks/whatsapp?hub.mode=subscribe&hub.verify_token=incorrecto&hub.challenge=abc",
                ApiErrorResponse.class);
        assertThat(wrongToken.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(wrongToken.getBody()).isNotNull();
        assertThat(wrongToken.getBody().code()).isEqualTo("INVALID_WEBHOOK_VERIFY_TOKEN");

        ResponseEntity<ApiErrorResponse> wrongMode = restTemplate.getForEntity(
                "/api/v1/webhooks/whatsapp?hub.mode=unsubscribe&hub.verify_token="
                        + TEST_VERIFY_TOKEN + "&hub.challenge=abc",
                ApiErrorResponse.class);
        assertThat(wrongMode.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void rechazaPostSinFirmaOConFirmaInvalidaSinProcesarNiRegistrarContenido(CapturedOutput output) throws Exception {
        String sensitiveText = "gasté 99999 en compra privada secreta";
        String body = buildTextWebhookJson("wamid.unauth.1", "573009998877", sensitiveText);

        HttpResponse<String> withoutSignature = postWebhook(body, null);
        assertThat(withoutSignature.statusCode()).isEqualTo(401);
        ApiErrorResponse withoutError = objectMapper.readValue(withoutSignature.body(), ApiErrorResponse.class);
        assertThat(withoutError.code()).isEqualTo("INVALID_WEBHOOK_SIGNATURE");

        HttpResponse<String> invalidSignature = postWebhook(body, "sha256=deadbeef");
        assertThat(invalidSignature.statusCode()).isEqualTo(401);
        ApiErrorResponse invalidError = objectMapper.readValue(invalidSignature.body(), ApiErrorResponse.class);
        assertThat(invalidError.code()).isEqualTo("INVALID_WEBHOOK_SIGNATURE");

        assertThat(messageRepository.count()).isZero();
        assertThat(recordingProcessor.getReceivedMessages()).isEmpty();
        assertThat(output.getAll()).doesNotContain(sensitiveText);
        assertThat(output.getAll()).doesNotContain("3009998877");
    }

    @Test
    void respondeRapidoConFirmaValidaYProcesaAsincronoSinExponerTextoNiTelefonoEnLogs(CapturedOutput output)
            throws Exception {
        String sensitiveText = "gasté 42500 en almuerzo confidencial";
        String phone = "573001234567";
        String body = buildTextWebhookJson("wamid.async.1", phone, sensitiveText);
        String signature = WhatsAppSignatureVerifier.computeSignature(
                body.getBytes(StandardCharsets.UTF_8),
                TEST_APP_SECRET);

        recordingProcessor.setDelayMs(1200);

        long startMs = System.currentTimeMillis();
        HttpResponse<String> response = postWebhook(body, signature);
        long elapsedMs = System.currentTimeMillis() - startMs;

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(elapsedMs).isLessThan(1000L);

        WhatsAppMessage saved = messageRepository.findByMessageId("wamid.async.1").orElseThrow();
        assertThat(saved.getUserId()).isNull();
        assertThat(saved.getTransactionId()).isNull();

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(recordingProcessor.getReceivedMessages()).hasSize(1));

        IncomingMessage dispatched = recordingProcessor.getReceivedMessages().getFirst();
        assertThat(dispatched.messageId()).isEqualTo("wamid.async.1");
        assertThat(dispatched.from()).isEqualTo("+573001234567");
        assertThat(dispatched.text()).isEqualTo(sensitiveText);

        // El registro no expone el texto del mensaje ni el teléfono completo sin enmascarar
        String logs = output.getAll();
        assertThat(logs).doesNotContain(sensitiveText);
        assertThat(logs).doesNotContain("3001234567");
    }

    @Test
    void aplicaIdempotenciaCuandoProveedorReenviaElMismoMensaje() throws Exception {
        String body = buildTextWebhookJson("wamid.dup.1", "573001234567", "café 7000");
        String signature = WhatsAppSignatureVerifier.computeSignature(
                body.getBytes(StandardCharsets.UTF_8),
                TEST_APP_SECRET);

        HttpResponse<String> first = postWebhook(body, signature);
        HttpResponse<String> second = postWebhook(body, signature);

        assertThat(first.statusCode()).isEqualTo(200);
        assertThat(second.statusCode()).isEqualTo(200);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(recordingProcessor.getReceivedMessages()).hasSize(1));

        Thread.sleep(200);
        assertThat(messageRepository.count()).isEqualTo(1L);
        assertThat(recordingProcessor.getReceivedMessages()).hasSize(1);
    }

    @Test
    void ignoraEventosNoTextualesYCuerpoMalFormadoConFirmaValidaRespondiendo200() throws Exception {
        String nonTextPayload = """
                {
                  "object": "whatsapp_business_account",
                  "entry": [{
                    "changes": [{
                      "field": "messages",
                      "value": {
                        "statuses": [{ "id": "wamid.st.1", "status": "read" }],
                        "messages": [
                          { "from": "573001234567", "id": "wamid.img.9", "type": "image", "image": { "id": "1" } },
                          { "from": "573001234567", "id": "wamid.aud.9", "type": "audio", "audio": { "id": "2" } }
                        ]
                      }
                    }]
                  }]
                }
                """;
        String nonTextSignature = WhatsAppSignatureVerifier.computeSignature(
                nonTextPayload.getBytes(StandardCharsets.UTF_8),
                TEST_APP_SECRET);

        HttpResponse<String> nonTextResponse = postWebhook(nonTextPayload, nonTextSignature);
        assertThat(nonTextResponse.statusCode()).isEqualTo(200);

        String malformedPayload = "{json-mal-formado";
        String malformedSignature = WhatsAppSignatureVerifier.computeSignature(
                malformedPayload.getBytes(StandardCharsets.UTF_8),
                TEST_APP_SECRET);

        HttpResponse<String> malformedResponse = postWebhook(malformedPayload, malformedSignature);
        assertThat(malformedResponse.statusCode()).isEqualTo(200);

        Thread.sleep(200);
        assertThat(messageRepository.count()).isZero();
        assertThat(recordingProcessor.getReceivedMessages()).isEmpty();
    }

    private HttpResponse<String> postWebhook(String rawBody, String signatureHeader) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/v1/webhooks/whatsapp"))
                .header(HttpHeaders.CONTENT_TYPE, "application/json")
                .header(HttpHeaders.ACCEPT, "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(rawBody));
        if (signatureHeader != null) {
            builder.header("X-Hub-Signature-256", signatureHeader);
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String buildTextWebhookJson(String messageId, String from, String textBody) {
        return """
                {
                  "object": "whatsapp_business_account",
                  "entry": [{
                    "id": "10001",
                    "changes": [{
                      "field": "messages",
                      "value": {
                        "messaging_product": "whatsapp",
                        "messages": [{
                          "from": "%s",
                          "id": "%s",
                          "timestamp": "1797184800",
                          "type": "text",
                          "text": { "body": "%s" }
                        }]
                      }
                    }]
                  }]
                }
                """.formatted(from, messageId, textBody);
    }

    @TestConfiguration
    static class TestProcessorConfig {

        @Bean
        @Primary
        RecordingIncomingMessageProcessor recordingIncomingMessageProcessor() {
            return new RecordingIncomingMessageProcessor();
        }
    }

    static class RecordingIncomingMessageProcessor implements IncomingMessageProcessor {

        private final CopyOnWriteArrayList<IncomingMessage> receivedMessages = new CopyOnWriteArrayList<>();
        private volatile long delayMs = 0L;

        @Override
        public void process(IncomingMessage message) {
            long delay = this.delayMs;
            if (delay > 0L) {
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }
            receivedMessages.add(message);
        }

        void setDelayMs(long delayMs) {
            this.delayMs = delayMs;
        }

        List<IncomingMessage> getReceivedMessages() {
            return List.copyOf(receivedMessages);
        }

        void reset() {
            delayMs = 0L;
            receivedMessages.clear();
        }
    }
}
