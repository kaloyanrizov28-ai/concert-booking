package com.kaloyan.booking.booking;


import com.kaloyan.booking.booking.dto.CreateBookingRequest;
import com.kaloyan.booking.inventory.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.math.BigDecimal;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
@SpringBootTest(properties = {
        "spring.kafka.listener.auto-startup=false",
        "spring.kafka.admin.auto-create=false"
})
@Import(TestcontainersConfiguration.class)
public class BookingConcurrencyTest {
    private static final long CONCERT_ID = 1L;
    private static final long SEAT_ID = 42L;
    private static final int THREADS = 50;

    // No broker in tests: BookingEventPublisher sends to this mock instead of Kafka.
    @MockitoBean private KafkaTemplate<String, Object> kafkaTemplate;

    @Autowired private BookingService bookingService;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private SeatInventoryRepository seatRepository;


    @BeforeEach
    public void setUp() {
        seatRepository.deleteAll();
        bookingRepository.deleteAll();
        seatRepository.save(
                SeatInventory.available(SEAT_ID, CONCERT_ID, 1 ,1, new BigDecimal("49.99")));

    }
    @RepeatedTest(5)
    void fiftyCustomersBookTheSameSeat_ExactlyOneWins() throws Exception {
        ExecutorService executorService = Executors.newFixedThreadPool(THREADS);
        CountDownLatch ready = new CountDownLatch(THREADS);
        CountDownLatch start = new CountDownLatch(1);


        AtomicInteger success = new AtomicInteger(0);
        AtomicInteger conflicts = new AtomicInteger(0);

        ConcurrentLinkedQueue<Throwable> errors = new ConcurrentLinkedQueue<>();

        for(int i = 0; i < THREADS; i++){
            String email = "customer" + i + "@abv.com";
            executorService.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    bookingService.createBooking(
                            new CreateBookingRequest(CONCERT_ID, Set.of(SEAT_ID), email)
                    );
                    success.incrementAndGet();
                } catch (SeatAlreadyTakenException | ObjectOptimisticLockingFailureException e) {
                    conflicts.incrementAndGet();
                }
                catch (Throwable e) {
                    errors.add(e);
                }
            });
        }

        ready.await();  // wait till 50 threads are done
        start.countDown(); // realease all at same time

        executorService.shutdown();

        assertThat(executorService.awaitTermination(30, TimeUnit.SECONDS)).isTrue();

        assertThat(errors).isEmpty();
        assertThat(success.get()).isEqualTo(1);
        assertThat(conflicts.get()).isEqualTo(THREADS - 1);

        SeatInventory seat =  seatRepository.findById(SEAT_ID).orElse(null);
        assertThat(seat).isNotNull();


    }

}
