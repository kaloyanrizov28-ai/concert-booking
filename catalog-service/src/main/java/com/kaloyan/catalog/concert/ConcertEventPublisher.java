package com.kaloyan.catalog.concert;

import com.kaloyan.events.catalog.ConcertCreated;
import com.kaloyan.events.Topics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class ConcertEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(ConcertEventPublisher.class);

    private final KafkaTemplate<String, Object> kafkaTemplate;

    public ConcertEventPublisher(KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    public void publish(ConcertCreated event) {
        String key = event.concertId().toString();

        kafkaTemplate.send(Topics.CATALOG_EVENTS, key, event)
                .whenComplete((result, error) -> {
                    if (error != null) {
                        log.error("Failed to publish ConcertCreated for concert {}", key, error);
                    } else {
                        log.info("Published ConcertCreated for concert {} to partition {} at offset {}",
                                key,
                                result.getRecordMetadata().partition(),
                                result.getRecordMetadata().offset());
                    }
                });
    }
}
