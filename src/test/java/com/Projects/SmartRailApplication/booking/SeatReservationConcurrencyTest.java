package com.Projects.SmartRailApplication.booking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.Projects.SmartRailApplication.api.exception.BusinessRuleViolationException;
import com.Projects.SmartRailApplication.auth.entities.Role;
import com.Projects.SmartRailApplication.auth.entities.User;
import com.Projects.SmartRailApplication.auth.repository.UserRepository;
import com.Projects.SmartRailApplication.booking.Entities.Booking;
import com.Projects.SmartRailApplication.booking.Entities.BookingSeat;
import com.Projects.SmartRailApplication.booking.Entities.enums.BookingStatus;
import com.Projects.SmartRailApplication.booking.Entities.enums.ReservationStatus;
import com.Projects.SmartRailApplication.booking.dto.ReservationRequest;
import com.Projects.SmartRailApplication.booking.dto.ReservationResponse;
import com.Projects.SmartRailApplication.booking.repository.bookingRepository;
import com.Projects.SmartRailApplication.booking.repository.bookingSeatRepository;
import com.Projects.SmartRailApplication.booking.repository.seatReservationRepository;
import com.Projects.SmartRailApplication.booking.service.SeatReservationService;
import com.Projects.SmartRailApplication.train.Entities.Coach;
import com.Projects.SmartRailApplication.train.Entities.RouteStop;
import com.Projects.SmartRailApplication.train.Entities.Seat;
import com.Projects.SmartRailApplication.train.Entities.Station;
import com.Projects.SmartRailApplication.train.Entities.train;
import com.Projects.SmartRailApplication.train.Entities.enums.CoachType;
import com.Projects.SmartRailApplication.train.Entities.enums.SeatType;
import com.Projects.SmartRailApplication.train.Entities.enums.TrainStatus;
import com.Projects.SmartRailApplication.train.Repository.coachRepository;
import com.Projects.SmartRailApplication.train.Repository.routeStopRepository;
import com.Projects.SmartRailApplication.train.Repository.seatRepository;
import com.Projects.SmartRailApplication.train.Repository.stationRepository;
import com.Projects.SmartRailApplication.train.Repository.trainRepository;

@SpringBootTest
@Testcontainers
class SeatReservationConcurrencyTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired private SeatReservationService seatReservationService;
    @Autowired private UserRepository userRepository;
    @Autowired private trainRepository trainRepository;
    @Autowired private coachRepository coachRepository;
    @Autowired private stationRepository stationRepository;
    @Autowired private routeStopRepository routeStopRepository;
    @Autowired private seatRepository seatRepository;
    @Autowired private bookingRepository bookingRepository;
    @Autowired private bookingSeatRepository bookingSeatRepository;
    @Autowired private seatReservationRepository seatReservationRepository;

    private Long userId;
    private Long firstBookingSeatId;
    private Long secondBookingSeatId;
    private final LocalDate journeyDate = LocalDate.now().plusDays(1);

    @BeforeEach
    void createTwoBookingsForTheSameSeat() {
        seatReservationRepository.deleteAll();
        bookingSeatRepository.deleteAll();
        bookingRepository.deleteAll();
        seatRepository.deleteAll();
        coachRepository.deleteAll();
        routeStopRepository.deleteAll();
        trainRepository.deleteAll();
        stationRepository.deleteAll();
        userRepository.deleteAll();

        User user = new User();
        user.setName("Reservation concurrency user");
        user.setEmail(UUID.randomUUID() + "@example.com");
        user.setPassword("encoded-test-password");
        user.setRole(Role.USER);
        user.setCreatedAt(LocalDateTime.now());
        user.setUpdatedAt(LocalDateTime.now());
        userId = userRepository.saveAndFlush(user).getId();

        train train = new train();
        train.setTrainNumber("TEST-" + UUID.randomUUID());
        train.setName("Reservation concurrency train");
        train.setStatus(TrainStatus.ACTIVE);
        train = trainRepository.saveAndFlush(train);

        Station source = station("SRC-" + UUID.randomUUID());
        Station destination = station("DST-" + UUID.randomUUID());
        addStop(train, source, 1L);
        addStop(train, destination, 3L);

        Coach coach = new Coach();
        coach.setTrainId(train);
        coach.setCoachNumber("C-" + UUID.randomUUID());
        coach.setCoachType(CoachType.SLEEPER);
        coach = coachRepository.saveAndFlush(coach);

        Seat seat = new Seat();
        seat.setCoachId(coach);
        seat.setSeatNumber("S-1");
        seat.setSeatType(SeatType.WINDOW);
        seat.setSeatStatus("AVAILABLE");
        seat = seatRepository.saveAndFlush(seat);

        firstBookingSeatId = bookingSeatFor(user, train, seat, source, destination);
        secondBookingSeatId = bookingSeatFor(user, train, seat, source, destination);
    }

    @Test
    void rejectsAnotherReservationForTheSameBookingSeatEvenAfterPreviousHoldExpired() {
        ReservationResponse first = seatReservationService.reserveSeat(userId,
                new ReservationRequest(firstBookingSeatId, journeyDate, 1L, 3L));

        com.Projects.SmartRailApplication.booking.Entities.SeatReservation previous =
                seatReservationRepository.findById(first.reservationId()).orElseThrow();
        previous.setStatus(ReservationStatus.EXPIRED);
        previous.setExpiresAt(null);
        seatReservationRepository.saveAndFlush(previous);

        assertThrows(BusinessRuleViolationException.class,
                () -> seatReservationService.reserveSeat(userId,
                        new ReservationRequest(firstBookingSeatId, journeyDate, 1L, 3L)));
        assertEquals(1, seatReservationRepository.count(),
                "A second reservation row must not be created for the same booking seat.");
    }

    @Test
    void rejectsJourneyDateThatDoesNotMatchTheBooking() {
        assertThrows(BusinessRuleViolationException.class,
                () -> seatReservationService.reserveSeat(userId,
                        new ReservationRequest(firstBookingSeatId, journeyDate.plusDays(1), 1L, 3L)));
        assertEquals(0, seatReservationRepository.count());
    }

    @Test
    void rejectsStopSequencesThatDoNotMatchTheBookingRoute() {
        assertThrows(BusinessRuleViolationException.class,
                () -> seatReservationService.reserveSeat(userId,
                        new ReservationRequest(firstBookingSeatId, journeyDate, 1L, 2L)));
        assertEquals(0, seatReservationRepository.count());
    }

    @Test
    void rejectsReservationForBookingThatIsNoLongerPendingPayment() {
        BookingSeat bookingSeat = bookingSeatRepository.findById(firstBookingSeatId).orElseThrow();
        Booking booking = bookingRepository.findById(bookingSeat.getBookingId().getId()).orElseThrow();
        booking.setBookingStatus(BookingStatus.CONFIRMED);
        bookingRepository.saveAndFlush(booking);

        assertThrows(BusinessRuleViolationException.class,
                () -> seatReservationService.reserveSeat(userId,
                        new ReservationRequest(firstBookingSeatId, journeyDate, 1L, 3L)));
        assertEquals(0, seatReservationRepository.count());
    }

    @Test
    void onlyOneConcurrentRequestCanHoldTheSameSeatSegment() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<ReservationAttempt> first = executor.submit(() -> reserve(firstBookingSeatId, ready, start));
            Future<ReservationAttempt> second = executor.submit(() -> reserve(secondBookingSeatId, ready, start));

            assertTrue(ready.await(10, TimeUnit.SECONDS), "Both reservation tasks should be ready.");
            start.countDown();

            ReservationAttempt firstAttempt = first.get(30, TimeUnit.SECONDS);
            ReservationAttempt secondAttempt = second.get(30, TimeUnit.SECONDS);
            List<ReservationAttempt> attempts = List.of(firstAttempt, secondAttempt);
            long successes = attempts.stream().filter(attempt -> attempt.response() != null).count();
            long rejected = attempts.stream().filter(attempt -> attempt.failure() != null).count();

            assertEquals(1, successes, "Exactly one concurrent request should reserve the seat.");
            assertEquals(1, rejected, "The competing request should be rejected.");
            assertInstanceOf(BusinessRuleViolationException.class,
                    attempts.stream().filter(attempt -> attempt.failure() != null).findFirst().orElseThrow().failure());

            List<com.Projects.SmartRailApplication.booking.Entities.SeatReservation> reservations =
                    seatReservationRepository.findAll();
            assertEquals(1, reservations.size(), "Only the winning reservation should be persisted.");
            assertEquals(ReservationStatus.HELD, reservations.get(0).getStatus());
            assertEquals(journeyDate, reservations.get(0).getJourneyDate());
            assertEquals(1L, reservations.get(0).getFromStopSequence());
            assertEquals(3L, reservations.get(0).getToStopSequence());
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    private ReservationAttempt reserve(Long bookingSeatId, CountDownLatch ready, CountDownLatch start)
            throws InterruptedException {
        ready.countDown();
        if (!start.await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Timed out waiting to start reservation request.");
        }
        try {
            ReservationResponse response = seatReservationService.reserveSeat(userId,
                    new ReservationRequest(bookingSeatId, journeyDate, 1L, 3L));
            return new ReservationAttempt(response, null);
        } catch (RuntimeException exception) {
            return new ReservationAttempt(null, exception);
        }
    }

    private Long bookingSeatFor(User user, train train, Seat seat, Station source, Station destination) {
        Booking booking = new Booking();
        booking.setUser(user);
        booking.setTrain(train);
        booking.setSourceStation(source);
        booking.setDestinationStation(destination);
        booking.setTravelDateTime(journeyDate);
        booking.setBookingStatus(BookingStatus.PENDING_PAYMENT);
        booking.setTotalPrice(new BigDecimal("100.00"));
        booking = bookingRepository.saveAndFlush(booking);

        BookingSeat bookingSeat = new BookingSeat();
        bookingSeat.setBookingId(booking);
        bookingSeat.setSeatId(seat);
        bookingSeat.setBookingStatus(BookingStatus.PENDING_PAYMENT);
        bookingSeat.setPrice(new BigDecimal("100.00"));
        return bookingSeatRepository.saveAndFlush(bookingSeat).getId();
    }

    private Station station(String code) {
        Station station = new Station();
        station.setCode(code);
        station.setName(code);
        station.setState("Test State");
        station.setCity("Test City");
        station.setActive(true);
        return stationRepository.saveAndFlush(station);
    }

    private void addStop(train train, Station station, Long sequence) {
        RouteStop stop = new RouteStop();
        stop.setTrain(train);
        stop.setStation(station);
        stop.setStopSequence(sequence);
        routeStopRepository.saveAndFlush(stop);
    }

    private record ReservationAttempt(ReservationResponse response, RuntimeException failure) { }
}
