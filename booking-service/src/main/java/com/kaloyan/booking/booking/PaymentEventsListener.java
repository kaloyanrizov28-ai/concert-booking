package com.kaloyan.booking.booking;

import com.kaloyan.events.Topics;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component


@KafkaListener(topics = Topics.PAYMENT_EVENTS)
public class PaymentEventsListener {

}
