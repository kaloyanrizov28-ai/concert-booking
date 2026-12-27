package com.kaloyan.booking.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.TimeUnit;

@Component
public class OutboxPublisher {
    private static final Logger logger = LoggerFactory.getLogger(OutboxPublisher.class);

    private final OutboxEventRepository outboxEventRepository;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    public OutboxPublisher(OutboxEventRepository outboxEventRepository, KafkaTemplate<String, Object> kafkaTemplate, JsonMapper jsonMapper, Clock clock) {
        this.outboxEventRepository = outboxEventRepository;
        this.kafkaTemplate = kafkaTemplate;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${booking.outbox.poll-publishing-interval}")
    public void publishPendingEvents() {
        for (OutboxEvent row : outboxEventRepository.findTop100ByPublishedAtIsNullOrderByIdAsc()) {
            Object event;
            try {
                event = jsonMapper.readValue(row.getPayload(), Class.forName(row.getEvent_type()));

                kafkaTemplate.send(row.getTopic(),row.getBookingId().toString(), event)
                        .get(10, TimeUnit.SECONDS);
                row.markAsPublished(Instant.now(clock));

                outboxEventRepository.save(row);

                logger.info("Published {} for booking {} from outbox",
                        event.getClass().getSimpleName(), row.getBookingId());

            } catch (Exception e) {
                logger.warn("Could not publish outbox event {}, will retry: {}", row.getId(), e.getMessage());
                break;
            }
        }
    }
}
