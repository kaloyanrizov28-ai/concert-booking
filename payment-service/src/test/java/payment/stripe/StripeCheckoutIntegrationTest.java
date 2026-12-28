package payment.stripe;

import com.kaloyan.events.booking.BookingCanceled;
import com.kaloyan.events.booking.BookingRequested;
import com.kaloyan.events.booking.CancellationReason;
import com.kaloyan.events.payment.PaymentFailed;
import com.kaloyan.events.payment.PaymentSessionCreated;
import com.kaloyan.events.payment.PaymentSucceeded;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;
import payment.BookingEventsListener;
import payment.Payment;
import payment.PaymentProvider;
import payment.PaymentRepository;
import payment.PaymentService;
import payment.PaymentStatus;
import payment.gateway.PaymentGateway;
import payment.gateway.PaymentResult;
import payment.gateway.PendingCheckout;
import payment.outbox.OutboxEventRepository;
import payment.stripe.StripeApi.NewCheckout;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The whole Stripe flow against a real Postgres. StripeApi is mocked, so Stripe is never called. */
@SpringBootTest(properties = {
        "payment.provider=stripe",
        "payment.stripe.secret-key=sk_test_not_a_real_key",
        "payment.stripe.webhook-secret=" + StripeCheckoutIntegrationTest.SECRET,
        "payment.stripe.session-ttl=32m",
        "spring.kafka.listener.auto-startup=false",
        "spring.kafka.admin.auto-create=false",
        // keep the publisher out of the way; the test looks at the outbox rows
        "payment.outbox.poll-publishing-interval=1h"
})
@AutoConfigureMockMvc
class StripeCheckoutIntegrationTest {
    static final String SECRET = "whsec_integration_test";

    private static final long BOOKING_ID = 100L;
    private static final BigDecimal AMOUNT = new BigDecimal("50.00");
    private static final String URL = "https://checkout.stripe.com/c/pay/cs_1";

    @TestConfiguration(proxyBeanMethods = false)
    static class Containers {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgreSQLContainer() {
            return new PostgreSQLContainer("postgres:17");
        }
    }

    @MockitoBean private KafkaTemplate<String, Object> kafkaTemplate;
    @MockitoBean private StripeApi stripeApi;

    @Autowired private MockMvc mockMvc;
    @Autowired private BookingEventsListener listener;
    @Autowired private PaymentGateway paymentGateway;
    @Autowired private PaymentService paymentService;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private OutboxEventRepository outboxRepository;
    @Autowired private JsonMapper jsonMapper;

    @BeforeEach
    void setUp() {
        outboxRepository.deleteAll();
        paymentRepository.deleteAll();
        doAnswer(StripeCheckoutIntegrationTest::openSession)
                .when(stripeApi).createCheckoutSession(any(), anyString());
    }

    private static PendingCheckout openSession(InvocationOnMock call) {
        return new PendingCheckout("cs_1", URL, call.<NewCheckout>getArgument(0).expiresAt());
    }

    private static BookingRequested request() {
        return BookingRequested.of(BOOKING_ID, 7L, List.of(1L), "fan@example.com", AMOUNT);
    }

    private static BookingCanceled canceled(CancellationReason reason) {
        return BookingCanceled.of(BOOKING_ID, 7L, "fan@example.com", reason);
    }

    private Payment payment() {
        return paymentRepository.findByBookingId(BOOKING_ID).orElseThrow();
    }

    private <T> List<T> outbox(Class<T> type) {
        return outboxRepository.findAll().stream()
                .filter(row -> row.getEventType().equals(type.getName()))
                .map(row -> jsonMapper.readValue(row.getPayload(), type))
                .toList();
    }

    private int webhook(String type, String paymentStatus, String secret) throws Exception {
        String payload = """
                {"id": "evt_1", "object": "event", "type": "%s", "data": {"object": {
                  "id": "cs_1", "object": "checkout.session", "payment_intent": "pi_1", "payment_status": "%s"}}}
                """.formatted(type, paymentStatus);
        return mockMvc.perform(post("/webhooks/stripe")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload)
                        .header("Stripe-Signature", StripeWebhookControllerTest.sign(payload, secret, Instant.now())))
                .andReturn().getResponse().getStatus();
    }

    private void paidPayment() throws Exception {
        listener.onBookingRequested(request());
        assertThat(webhook("checkout.session.completed", "paid", SECRET)).isEqualTo(200);
    }

    @Test
    void bookingRequested_storesTheSessionAndPublishesIt() {
        listener.onBookingRequested(request());

        ArgumentCaptor<NewCheckout> checkout = ArgumentCaptor.forClass(NewCheckout.class);
        verify(stripeApi).createCheckoutSession(checkout.capture(), anyString());
        assertThat(checkout.getValue().bookingId()).isEqualTo(BOOKING_ID);
        assertThat(checkout.getValue().amountInCents()).isEqualTo(5000);
        assertThat(checkout.getValue().customerEmail()).isEqualTo("fan@example.com");
        Payment payment = payment();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.AWAITING_CUSTOMER);
        assertThat(payment.getProvider()).isEqualTo(PaymentProvider.STRIPE);
        assertThat(payment.getProviderSessionId()).isEqualTo("cs_1");
        assertThat(payment.getCheckoutUrl()).isEqualTo(URL);
        assertThat(payment.getExpiresAt())
                .isCloseTo(Instant.now().plus(Duration.ofMinutes(32)), within(Duration.ofSeconds(30)));
        assertThat(outboxRepository.count()).isEqualTo(1);
        assertThat(outbox(PaymentSessionCreated.class)).singleElement().satisfies(event -> {
            assertThat(event.bookingId()).isEqualTo(BOOKING_ID);
            assertThat(event.checkoutUrl()).isEqualTo(URL);
            assertThat(event.expiresAt()).isEqualTo(payment.getExpiresAt());
        });
    }

    @Test
    void sameRequestTwice_createsOneSessionAndRepublishesTheSameEvent() {
        BookingRequested request = request();

        listener.onBookingRequested(request);
        listener.onBookingRequested(request);

        verify(stripeApi, times(1)).createCheckoutSession(any(), anyString());
        assertThat(outbox(PaymentSessionCreated.class)).hasSize(2)
                .extracting(PaymentSessionCreated::eventId).containsOnly(outbox(PaymentSessionCreated.class).getFirst().eventId());
    }

    /** Stripe rejects a repeated key whose parameters changed, so the expiry must not move either. */
    @Test
    void stripeAnswerLost_retrySendsExactlyTheSameRequest() throws Exception {
        doThrow(new StripeCallException("timeout", null))
                .doAnswer(StripeCheckoutIntegrationTest::openSession)
                .when(stripeApi).createCheckoutSession(any(), anyString());
        assertThatThrownBy(() -> listener.onBookingRequested(request())).hasMessage("timeout");
        assertThat(payment().getStatus()).isEqualTo(PaymentStatus.PROCESSING);
        assertThat(outboxRepository.count()).isZero();
        // Into the next second, where a newly calculated expiry would differ.
        Thread.sleep(1_100);

        listener.onBookingRequested(request());

        ArgumentCaptor<NewCheckout> checkouts = ArgumentCaptor.forClass(NewCheckout.class);
        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        verify(stripeApi, times(2)).createCheckoutSession(checkouts.capture(), keys.capture());
        assertThat(checkouts.getAllValues().get(1)).isEqualTo(checkouts.getAllValues().get(0));
        assertThat(keys.getAllValues().get(1)).isEqualTo(keys.getAllValues().get(0));
        assertThat(payment().getStatus()).isEqualTo(PaymentStatus.AWAITING_CUSTOMER);
    }

    @Test
    void plannedExpiryTooClose_isReplaced() {
        paymentService.claim(BOOKING_ID, AMOUNT);
        // As if the previous run had stopped 12 minutes ago.
        Instant old = paymentService.planCheckout(BOOKING_ID, Duration.ofMinutes(20), Duration.ofMinutes(1));

        listener.onBookingRequested(request());

        assertThat(payment().getExpiresAt()).isAfter(old.plus(Duration.ofMinutes(11)));
    }

    @Test
    void paidWebhook_completesThePayment() throws Exception {
        paidPayment();

        Payment payment = payment();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(payment.getPaymentIntentId()).isEqualTo("pi_1");
        assertThat(outbox(PaymentSucceeded.class)).singleElement().satisfies(event -> {
            assertThat(event.bookingId()).isEqualTo(BOOKING_ID);
            assertThat(event.amount()).isEqualByComparingTo(AMOUNT);
            assertThat(event.paymentReference()).isEqualTo("pi_1");
        });
    }

    @Test
    void invalidSignature_changesNothing() throws Exception {
        listener.onBookingRequested(request());

        assertThat(webhook("checkout.session.completed", "paid", "whsec_other")).isEqualTo(400);

        assertThat(payment().getStatus()).isEqualTo(PaymentStatus.AWAITING_CUSTOMER);
        assertThat(outbox(PaymentSucceeded.class)).isEmpty();
    }

    @Test
    void samePaidWebhookConcurrently_takesEffectOnce() throws Exception {
        listener.onBookingRequested(request());
        int threads = 8;
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> statuses = new ArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                statuses.add(executor.submit(() -> {
                    start.await();
                    return webhook("checkout.session.completed", "paid", SECRET);
                }));
            }
            start.countDown();
            for (Future<Integer> status : statuses) {
                assertThat(status.get(30, TimeUnit.SECONDS)).isEqualTo(200);
            }
        }

        assertThat(outbox(PaymentSucceeded.class)).hasSize(1);
    }

    @Test
    void expiredWebhook_failsThePaymentOnce() throws Exception {
        listener.onBookingRequested(request());

        assertThat(webhook("checkout.session.expired", "unpaid", SECRET)).isEqualTo(200);
        assertThat(webhook("checkout.session.expired", "unpaid", SECRET)).isEqualTo(200);

        assertThat(payment().getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(outbox(PaymentFailed.class)).singleElement()
                .satisfies(event -> assertThat(event.reason()).isEqualTo("Checkout expired"));
    }

    @Test
    void webhookOfAnUnknownSession_isAcknowledged() throws Exception {
        assertThat(webhook("checkout.session.completed", "paid", SECRET)).isEqualTo(200);

        assertThat(outboxRepository.count()).isZero();
    }

    @Test
    void paidAfterExpiry_isRefundedOnce() throws Exception {
        paidPayment();
        BookingCanceled event = canceled(CancellationReason.PAID_AFTER_EXPIRY);

        listener.onBookingCanceled(event);
        listener.onBookingCanceled(event);

        verify(stripeApi, times(1)).refund("pi_1", "refund-100-pi_1");
        assertThat(payment().getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(payment().getRefundedAt()).isNotNull();
    }

    @Test
    void refundAnswerLost_isRepeatedWithTheSameKey() throws Exception {
        paidPayment();
        doThrow(new StripeCallException("timeout", null)).doNothing().when(stripeApi).refund(any(), any());
        BookingCanceled event = canceled(CancellationReason.PAID_AFTER_EXPIRY);

        assertThatThrownBy(() -> listener.onBookingCanceled(event)).hasMessage("timeout");
        assertThat(payment().getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        listener.onBookingCanceled(event);

        verify(stripeApi, times(2)).refund("pi_1", "refund-100-pi_1");
        assertThat(payment().getStatus()).isEqualTo(PaymentStatus.REFUNDED);
    }

    @Test
    void otherCancellation_isNotRefunded() throws Exception {
        paidPayment();

        listener.onBookingCanceled(canceled(CancellationReason.PAYMENT_FAILED));

        verify(stripeApi, never()).refund(any(), any());
        assertThat(payment().getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
    }

    @Test
    void mockPayment_isNotRefunded() {
        paymentService.claim(BOOKING_ID, AMOUNT);
        paymentService.complete(BOOKING_ID, PaymentResult.success("MOCK-1"));

        listener.onBookingCanceled(canceled(CancellationReason.PAID_AFTER_EXPIRY));

        verify(stripeApi, never()).refund(any(), any());
    }

    @Test
    void stripeGatewayIsSelected() {
        assertThat(paymentGateway).isInstanceOf(StripePaymentGateway.class);
    }
}
