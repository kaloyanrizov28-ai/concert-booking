package payment.integration;

import com.kaloyan.events.Topics;
import com.kaloyan.events.booking.BookingRequested;
import com.kaloyan.events.payment.PaymentFailed;
import com.kaloyan.events.payment.PaymentSucceeded;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.awaitility.Awaitility;
import org.awaitility.core.ConditionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import payment.Payment;
import payment.PaymentRepository;
import payment.PaymentStatus;
import payment.gateway.PaymentGateway;
import payment.gateway.PaymentResult;
import payment.mock.MockPaymentProperties;
import payment.outbox.OutboxEvent;
import payment.outbox.OutboxEventRepository;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Runs payment-service against real PostgreSQL and Kafka; the test plays booking-service.
 * Data is never cleaned up: every test uses its own booking id and looks only at that.
 */
@SpringBootTest(properties = {
        "payment.outbox.poll-publishing-interval=PT0.2S",
        "spring.kafka.consumer.auto-offset-reset=earliest"
})
class PaymentKafkaIntegrationTest {

    private static final BigDecimal AMOUNT = new BigDecimal("50.00");
    private static final AtomicLong BOOKING_IDS = new AtomicLong(1_000_000);

    @TestConfiguration(proxyBeanMethods = false)
    static class Containers {

        // Static: one of each per module run, even if more contexts are added later.
        private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17");
        // Same version as docker-compose.yml.
        private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.3.2");

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return POSTGRES;
        }

        @Bean
        @ServiceConnection
        KafkaContainer kafka() {
            return KAFKA;
        }

        /** Created by booking-service in production. */
        @Bean
        NewTopic bookingEventsTopic() {
            return TopicBuilder.name(Topics.BOOKING_EVENTS).partitions(3).replicas(1).build();
        }
    }

    // Mocked so that each test can choose the failure rate of the real mock gateway.
    @MockitoBean private MockPaymentProperties gatewayProperties;
    @MockitoSpyBean private PaymentGateway paymentGateway;

    @Autowired private KafkaTemplate<String, Object> kafkaTemplate;
    @Autowired private KafkaContainer kafka;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private OutboxEventRepository outboxRepository;
    @Autowired private JsonMapper jsonMapper;

    private final long bookingId = BOOKING_IDS.incrementAndGet();
    private final String key = String.valueOf(bookingId);

    @BeforeEach
    void setUp() {
        when(gatewayProperties.minDelay()).thenReturn(Duration.ZERO);
        when(gatewayProperties.maxDelay()).thenReturn(Duration.ZERO);
        failureRate(0.0);
    }

    private void failureRate(double rate) {
        when(gatewayProperties.failureRate()).thenReturn(rate);
    }

    private static ConditionFactory eventually() {
        return Awaitility.await().atMost(Duration.ofSeconds(20)).pollInterval(Duration.ofMillis(100));
    }

    private BookingRequested request() {
        return BookingRequested.of(bookingId, 7L, List.of(1L), "fan@example.com", AMOUNT);
    }

    private void publish(BookingRequested event) throws Exception {
        kafkaTemplate.send(Topics.BOOKING_EVENTS, key, event).get(10, TimeUnit.SECONDS);
    }

    private List<OutboxEvent> outboxRows() {
        return outboxRepository.findAll().stream()
                .filter(row -> row.getBookingId() == bookingId)
                .toList();
    }

    /** The unique column allows no second row, so this also proves there is exactly one. */
    private Payment payment() {
        return paymentRepository.findByBookingId(bookingId).orElseThrow();
    }

    @Test
    void bookingRequested_storesOnePaymentAndPaymentSucceeded() throws Exception {
        publish(request());

        eventually().untilAsserted(() -> assertThat(outboxRows()).hasSize(1));
        Payment payment = payment();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(payment.getAmount()).isEqualByComparingTo(AMOUNT);
        OutboxEvent row = outboxRows().getFirst();
        assertThat(row.getTopic()).isEqualTo(Topics.PAYMENT_EVENTS);
        assertThat(row.getEventType()).isEqualTo(PaymentSucceeded.class.getName());
        PaymentSucceeded event = jsonMapper.readValue(row.getPayload(), PaymentSucceeded.class);
        assertThat(event.bookingId()).isEqualTo(bookingId);
        assertThat(event.amount()).isEqualByComparingTo(AMOUNT);
        assertThat(event.paymentReference()).isEqualTo(payment.getReference());
    }

    @Test
    void bookingRequested_declined_storesOnePaymentAndPaymentFailed() throws Exception {
        failureRate(1.0);

        publish(request());

        eventually().untilAsserted(() -> assertThat(outboxRows()).hasSize(1));
        assertThat(payment().getStatus()).isEqualTo(PaymentStatus.FAILED);
        OutboxEvent row = outboxRows().getFirst();
        assertThat(row.getEventType()).isEqualTo(PaymentFailed.class.getName());
        PaymentFailed event = jsonMapper.readValue(row.getPayload(), PaymentFailed.class);
        assertThat(event.bookingId()).isEqualTo(bookingId);
        assertThat(event.reason()).isEqualTo(payment().getFailureReason());
    }

    @Test
    void sameRequestTwice_chargesOnceAndRepublishesTheStoredResult() throws Exception {
        BookingRequested request = request();
        try (KeyedTopicConsumer consumer =
                     new KeyedTopicConsumer(kafka.getBootstrapServers(), Topics.PAYMENT_EVENTS, key)) {
            publish(request);
            publish(request);

            eventually().pollInSameThread().untilAsserted(() -> assertThat(consumer.poll()).hasSize(2));

            // Both records carry the stored result, with the same event id, so consumers can skip one.
            assertThat(consumer.poll()).extracting(ConsumerRecord::value)
                    .map(value -> jsonMapper.readValue(value, PaymentSucceeded.class))
                    .allSatisfy(event -> assertThat(event.paymentReference()).isEqualTo(payment().getReference()))
                    .extracting(PaymentSucceeded::eventID).doesNotContainNull().hasSize(2)
                    .satisfies(ids -> assertThat(ids.get(0)).isEqualTo(ids.get(1)));
        }
        assertThat(outboxRows()).hasSize(2);
        assertThat(payment().getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        verify(paymentGateway, times(1)).startPayment(eq(bookingId), any(), any(), eq(key));
        verify(paymentGateway, times(1)).startPayment(eq(bookingId), any(), any(), any());
    }

    /**
     * The provider charged the customer, but its answer was lost. Kafka redelivers the request,
     * and the same idempotency key must lead back to the first charge.
     */
    @Test
    void gatewayAnswerLost_retriesWithTheSameKeyAndKeepsTheFirstCharge() throws Exception {
        AtomicReference<PaymentResult> firstCharge = new AtomicReference<>();
        doAnswer(call -> {
            PaymentResult result = (PaymentResult) call.callRealMethod();
            if (firstCharge.compareAndSet(null, result)) {
                throw new RuntimeException("Connection lost after the charge");
            }
            return result;
        }).when(paymentGateway).startPayment(eq(bookingId), any(), any(), any());

        publish(request());

        eventually().untilAsserted(() -> assertThat(outboxRows()).hasSize(1));
        verify(paymentGateway, times(2)).startPayment(eq(bookingId), any(), any(), eq(key));
        assertThat(payment().getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(payment().getReference()).isEqualTo(firstCharge.get().reference());
    }
}
