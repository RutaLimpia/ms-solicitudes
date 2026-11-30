package com.rutalimpia.solicitudes.service;


import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

@Component
public class SqsPublisher {

    private static final Logger log = LoggerFactory.getLogger(SqsPublisher.class);

    @Value("${sqs.queue.url:}")
    private String queueUrl;

    // Un solo cliente para toda la vida del servicio (antes se creaba por mensaje).
    private final SqsClient sqs = SqsClient.builder().region(Region.US_EAST_1).build();

    public void publicar(String mensaje) {
        if (queueUrl == null || queueUrl.isBlank()) {
            // Sin AWS configurado (ejecución local): solo se registra en consola
            log.info("[SQS-SIMULADO] Mensaje encolado: {}", mensaje);
            return;
        }
        sqs.sendMessage(SendMessageRequest.builder()
                .queueUrl(queueUrl)
                .messageBody(mensaje)
                .build());
    }
}
