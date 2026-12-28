package payment;

import com.kaloyan.events.booking.BookingRequested;
import com.kaloyan.events.payment.PaymentFailed;
import com.kaloyan.events.payment.PaymentSucceeded;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;
import payment.gateway.PaymentGateway;
import payment.gateway.PaymentResult;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The handler flow: the real listener and service, with the database and gateway mocked. */
@ExtendWith(MockitoExtension.class)
class BookingEventsListenerTest {

    private static final Instant NOW = Instant.parse("2027-07-01T10:00:00Z");
    private static final long BOOKING_ID = 100L;
    private static final String KEY = "100";
    private static final String EMAIL = "fan@example.com";
    private static final BigDecimal AMOUNT = new BigDecimal("50.00");
    private static final BookingRequested REQUEST =
            BookingRequested.of(BOOKING_ID, 7L, List.of(1L), EMAIL, AMOUNT);

    @Mock private PaymentRepository paymentRepository;
    @Mock private ApplicationEventPublisher applicationEventPublisher;
    @Mock private PaymentGateway paymentGateway;

    private BookingEventsListener listener;

    @BeforeEach
    void setUp() {
        PaymentService paymentService = new PaymentService(
                paymentRepository, applicationEventPublisher, Clock.fixed(NOW, ZoneOffset.UTC));
        listener = new BookingEventsListener(paymentService, paymentGateway);
    }

    private Payment existingPayment(boolean createdByThisCall) {
        Payment payment = new Payment();
        ReflectionTestUtils.setField(payment, "bookingId", BOOKING_ID);
        ReflectionTestUtils.setField(payment, "amount", AMOUNT);
        ReflectionTestUtils.setField(payment, "status", PaymentStatus.PROCESSING);
        when(paymentRepository.insertIfAbsent(BOOKING_ID, AMOUNT, NOW)).thenReturn(createdByThisCall ? 1 : 0);
        when(paymentRepository.findByBookingId(BOOKING_ID)).thenReturn(Optional.of(payment));
        return payment;
    }

    private Object publishedEvent() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(applicationEventPublisher).publishEvent(captor.capture());
        return captor.getValue();
    }

    @Test
    void firstDelivery_chargesOnceAndStoresSuccess() {
        Payment payment = existingPayment(true);
        when(paymentGateway.startPayment(BOOKING_ID, AMOUNT, EMAIL, KEY)).thenReturn(PaymentResult.success("REF-1"));

        listener.onBookingRequested(REQUEST);

        verify(paymentGateway, times(1)).startPayment(BOOKING_ID, AMOUNT, EMAIL, KEY);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(payment.getReference()).isEqualTo("REF-1");
        assertThat(payment.getCompletedAt()).isEqualTo(NOW);
        assertThat(publishedEvent()).isInstanceOfSatisfying(PaymentSucceeded.class, event -> {
            assertThat(event.bookingId()).isEqualTo(BOOKING_ID);
            assertThat(event.amount()).isEqualByComparingTo(AMOUNT);
            assertThat(event.paymentReference()).isEqualTo("REF-1");
        });
    }

    @Test
    void firstDelivery_declined_storesFailure() {
        Payment payment = existingPayment(true);
        when(paymentGateway.startPayment(BOOKING_ID, AMOUNT, EMAIL, KEY)).thenReturn(PaymentResult.failure("Declined"));

        listener.onBookingRequested(REQUEST);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(payment.getFailureReason()).isEqualTo("Declined");
        assertThat(payment.getCompletedAt()).isEqualTo(NOW);
        assertThat(publishedEvent()).isInstanceOfSatisfying(PaymentFailed.class, event -> {
            assertThat(event.bookingId()).isEqualTo(BOOKING_ID);
            assertThat(event.reason()).isEqualTo("Declined");
        });
    }

    @Test
    void duplicateOfSucceededPayment_republishesWithoutCharging() {
        existingPayment(false).complete(PaymentResult.success("REF-1"), NOW);

        listener.onBookingRequested(REQUEST);

        verifyNoInteractions(paymentGateway);
        assertThat(publishedEvent()).isInstanceOfSatisfying(PaymentSucceeded.class,
                event -> assertThat(event.paymentReference()).isEqualTo("REF-1"));
    }

    @Test
    void duplicateOfFailedPayment_republishesWithoutCharging() {
        existingPayment(false).complete(PaymentResult.failure("Declined"), NOW);

        listener.onBookingRequested(REQUEST);

        verifyNoInteractions(paymentGateway);
        assertThat(publishedEvent()).isInstanceOfSatisfying(PaymentFailed.class,
                event -> assertThat(event.reason()).isEqualTo("Declined"));
    }

    @Test
    void duplicateOfProcessingPayment_chargesAgainWithTheSameKey() {
        Payment payment = existingPayment(false);
        when(paymentGateway.startPayment(BOOKING_ID, AMOUNT, EMAIL, KEY)).thenReturn(PaymentResult.success("REF-1"));

        listener.onBookingRequested(REQUEST);

        verify(paymentGateway).startPayment(BOOKING_ID, AMOUNT, EMAIL, KEY);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(publishedEvent()).isInstanceOf(PaymentSucceeded.class);
    }

    @Test
    void gatewayError_leavesPaymentProcessingAndPublishesNothing() {
        Payment payment = existingPayment(true);
        when(paymentGateway.startPayment(BOOKING_ID, AMOUNT, EMAIL, KEY)).thenThrow(new RuntimeException("timeout"));

        assertThatThrownBy(() -> listener.onBookingRequested(REQUEST)).hasMessage("timeout");

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PROCESSING);
        verify(applicationEventPublisher, never()).publishEvent(any(Object.class));
    }
}
