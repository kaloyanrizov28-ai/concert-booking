package com.kaloyan.booking.common.config;

import com.kaloyan.events.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.flywaydb.core.internal.Topic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {
    @Bean
    public NewTopic bookingEventTopic() {
        return TopicBuilder.name(Topics.BOOKING_EVENTS)
                .partitions(3)
                .replicas(1)
                .build();
    }
}
