package payment;

import com.kaloyan.events.booking.BookingRequested;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.postgresql.PostgreSQLContainer;
import payment.gateway.PaymentGateway;
import payment.outbox.OutboxEvent;
import payment.outbox.OutboxEventRepository;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/** Runs the handler against a real Postgres: a booking gets one payment and one outcome. */
@SpringBootTest(properties = {
        "spring.kafka.listener.auto-startup=false",
        "spring.kafka.admin.auto-create=false",
        // keep the publisher out of the way; the test looks at the outbox rows
        "payment.outbox.poll-publishing-interval=1h",
        "payment.mock.failure-rate=0.5",
        "payment.mock.min-delay=0s",
        "payment.mock.max-delay=0s"
})
class PaymentIdempotencyIntegrationTest {

    private static final long BOOKING_ID = 100L;
    private static final BigDecimal AMOUNT = new BigDecimal("50.00");

    @TestConfiguration(proxyBeanMethods = false)
    static class Containers {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgreSQLContainer() {
            return new PostgreSQLContainer("postgres:17");
        }
    }

    // No broker in tests: OutboxPublisher sends to this mock instead of Kafka.
    @MockitoBean private KafkaTemplate<String, Object> kafkaTemplate;
    @MockitoSpyBean private PaymentGateway paymentGateway;

    @Autowired private BookingEventsListener listener;
    @Autowired private PaymentService paymentService;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private OutboxEventRepository outboxRepository;

    @BeforeEach
    void setUp() {
        outboxRepository.deleteAll();
        paymentRepository.deleteAll();
    }

    private static BookingRequested request() {
        return BookingRequested.of(BOOKING_ID, 7L, List.of(1L), "fan@example.com", AMOUNT);
    }

    @Test
    void sameRequestTwice_createsOnePaymentWithOneOutcome() {
        BookingRequested request = request();

        listener.onBookingRequested(request);
        Payment afterFirst = paymentRepository.findByBookingId(BOOKING_ID).orElseThrow();
        listener.onBookingRequested(request);

        verify(paymentGateway, times(1)).startPayment(any(), any(), any(), any());
        assertThat(paymentRepository.findAll()).singleElement().satisfies(payment -> {
            assertThat(payment.getStatus()).isIn(PaymentStatus.SUCCEEDED, PaymentStatus.FAILED);
            assertThat(payment.getStatus()).isEqualTo(afterFirst.getStatus());
            assertThat(payment.getReference()).isEqualTo(afterFirst.getReference());
        });
        // The result is published again, but as the same event with the same event id.
        List<OutboxEvent> events = outboxRepository.findAll();
        assertThat(events).hasSize(2);
        assertThat(events.get(1).getEventType()).isEqualTo(events.get(0).getEventType());
        assertThat(events.get(1).getPayload()).isEqualTo(events.get(0).getPayload());
    }

    @Test
    void previousRunStoppedAfterClaiming_paymentIsFinished() {
        paymentService.claim(BOOKING_ID, AMOUNT);

        listener.onBookingRequested(request());

        verify(paymentGateway).startPayment(BOOKING_ID, AMOUNT, "fan@example.com", "100");
        assertThat(paymentRepository.findAll()).singleElement()
                .satisfies(payment -> assertThat(payment.isCompleted()).isTrue());
        assertThat(outboxRepository.count()).isEqualTo(1);
    }

    @Test
    void gatewayIsCalledWithoutAnOpenTransaction() {
        AtomicBoolean inTransaction = new AtomicBoolean(true);
        doAnswer(call -> {
            inTransaction.set(TransactionSynchronizationManager.isActualTransactionActive());
            return call.callRealMethod();
        }).when(paymentGateway).startPayment(any(), any(), any(), any());

        listener.onBookingRequested(request());

        assertThat(inTransaction).isFalse();
    }
}
