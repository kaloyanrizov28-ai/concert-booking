package payment;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    Optional<Payment> findByBookingId(Long bookingId);

    /** Locks the row, so that the same webhook delivered twice at once is handled one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Payment> findByProviderSessionId(String providerSessionId);

    /**
     * Atomically claims the booking for payment.
     *
     * @return 1 if this call created the payment, 0 if the booking already has one
     */
    @Modifying
    @Query(value = """
            INSERT INTO payment (booking_id, amount, status, created_at, version)
            VALUES (:bookingId, :amount, 'PROCESSING', :createdAt, 0)
            ON CONFLICT (booking_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("bookingId") Long bookingId,
                       @Param("amount") BigDecimal amount,
                       @Param("createdAt") Instant createdAt);
}
