package payment.outbox;

import com.kaloyan.events.Topics;
import com.kaloyan.events.payment.PaymentFailed;
import com.kaloyan.events.payment.PaymentSessionCreated;
import com.kaloyan.events.payment.PaymentSucceeded;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;

@Component
public class OutboxWriter {
    private final OutboxEventRepository outboxEventRepository;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    public OutboxWriter(OutboxEventRepository outboxEventRepository, JsonMapper jsonMapper, Clock clock) {
        this.outboxEventRepository = outboxEventRepository;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onPaymentSucceeded(PaymentSucceeded event) {
        save(event.bookingId(), event);
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onPaymentFailed(PaymentFailed event) {
        save(event.bookingId(), event);
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onPaymentSessionCreated(PaymentSessionCreated event) {
        save(event.bookingId(), event);
    }

    private void save(Long bookingId, Object event) {
        outboxEventRepository.save(new OutboxEvent(
                bookingId,
                Topics.PAYMENT_EVENTS,
                event.getClass().getName(),
                jsonMapper.writeValueAsString(event),
                clock.instant()
        ));
    }
}
