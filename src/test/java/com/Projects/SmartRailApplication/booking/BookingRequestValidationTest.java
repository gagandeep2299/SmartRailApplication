package com.Projects.SmartRailApplication.booking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.Projects.SmartRailApplication.auth.entities.Role;
import com.Projects.SmartRailApplication.auth.entities.User;
import com.Projects.SmartRailApplication.auth.repository.UserRepository;
import com.Projects.SmartRailApplication.booking.Entities.enums.ReservationStatus;
import com.Projects.SmartRailApplication.booking.repository.bookingRepository;
import com.Projects.SmartRailApplication.booking.repository.bookingSeatRepository;
import com.Projects.SmartRailApplication.booking.repository.seatReservationRepository;
import com.Projects.SmartRailApplication.train.Entities.Coach;
import com.Projects.SmartRailApplication.train.Entities.Fare;
import com.Projects.SmartRailApplication.train.Entities.RouteStop;
import com.Projects.SmartRailApplication.train.Entities.Seat;
import com.Projects.SmartRailApplication.train.Entities.Station;
import com.Projects.SmartRailApplication.train.Entities.train;
import com.Projects.SmartRailApplication.train.Entities.enums.CoachType;
import com.Projects.SmartRailApplication.train.Entities.enums.SeatType;
import com.Projects.SmartRailApplication.train.Entities.enums.TrainStatus;
import com.Projects.SmartRailApplication.train.Repository.coachRepository;
import com.Projects.SmartRailApplication.train.Repository.fareRepository;
import com.Projects.SmartRailApplication.train.Repository.routeStopRepository;
import com.Projects.SmartRailApplication.train.Repository.seatRepository;
import com.Projects.SmartRailApplication.train.Repository.stationRepository;
import com.Projects.SmartRailApplication.train.Repository.trainRepository;
import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class BookingRequestValidationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private trainRepository trainRepository;
    @Autowired private stationRepository stationRepository;
    @Autowired private routeStopRepository routeStopRepository;
    @Autowired private coachRepository coachRepository;
    @Autowired private seatRepository seatRepository;
    @Autowired private fareRepository fareRepository;
    @Autowired private bookingRepository bookingRepository;
    @Autowired private bookingSeatRepository bookingSeatRepository;
    @Autowired private seatReservationRepository seatReservationRepository;

    @Value("${jwt.secret}")
    private String jwtSecret;

    private User user;
    private Long trainId;
    private Long sourceId;
    private Long destinationId;
    private Long seatId;
    private Long secondSeatId;

    @BeforeEach
    void prepareValidBookingFixture() {
        seatReservationRepository.deleteAll();
        bookingSeatRepository.deleteAll();
        bookingRepository.deleteAll();
        fareRepository.deleteAll();
        routeStopRepository.deleteAll();
        seatRepository.deleteAll();
        coachRepository.deleteAll();
        trainRepository.deleteAll();
        stationRepository.deleteAll();
        userRepository.deleteAll();

        user = new User();
        user.setName("Booking validation user");
        user.setEmail(UUID.randomUUID() + "@example.com");
        user.setPassword("encoded-test-password");
        user.setRole(Role.USER);
        user.setCreatedAt(LocalDateTime.now());
        user.setUpdatedAt(LocalDateTime.now());
        user = userRepository.saveAndFlush(user);

        train train = new train();
        train.setTrainNumber("TEST-" + UUID.randomUUID());
        train.setName("Booking validation train");
        train.setStatus(TrainStatus.ACTIVE);
        train = trainRepository.saveAndFlush(train);
        trainId = train.getId();

        Station source = station("SRC-" + UUID.randomUUID());
        Station destination = station("DST-" + UUID.randomUUID());
        sourceId = source.getId();
        destinationId = destination.getId();

        addStop(train, source, 1L);
        addStop(train, destination, 2L);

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
        seatId = seat.getId();

        Seat secondSeat = new Seat();
        secondSeat.setCoachId(coach);
        secondSeat.setSeatNumber("S-2");
        secondSeat.setSeatType(SeatType.AISLE);
        secondSeat.setSeatStatus("AVAILABLE");
        secondSeatId = seatRepository.saveAndFlush(secondSeat).getId();

        Fare fare = new Fare();
        fare.setTrainId(train);
        fare.setCoachType(CoachType.SLEEPER);
        fare.setSourceStationid(source);
        fare.setDestinationStationid(destination);
        fare.setFareAmount(new BigDecimal("100.00"));
        fareRepository.saveAndFlush(fare);
    }

    @Test
    void missingSourceStationReturns400WithoutPersistingBookingGraph() throws Exception {
        assertInvalid(String.format("{\"train_id\":%d,\"destination_station_id\":%d,\"travelDateTime\":\"%s\",\"seatIds\":[%d]}",
                trainId, destinationId, tomorrow(), seatId));
    }

    @Test
    void missingDestinationStationReturns400WithoutPersistingBookingGraph() throws Exception {
        assertInvalid(String.format("{\"train_id\":%d,\"source_station_id\":%d,\"travelDateTime\":\"%s\",\"seatIds\":[%d]}",
                trainId, sourceId, tomorrow(), seatId));
    }

    @Test
    void sameSourceAndDestinationReturns400WithoutPersistingBookingGraph() throws Exception {
        assertInvalid(validBody(sourceId, sourceId, tomorrow(), "[" + seatId + "]"));
    }

    @Test
    void missingTravelDateReturns400WithoutPersistingBookingGraph() throws Exception {
        assertInvalid(String.format("{\"train_id\":%d,\"source_station_id\":%d,\"destination_station_id\":%d,\"seatIds\":[%d]}",
                trainId, sourceId, destinationId, seatId));
    }

    @Test
    void pastTravelDateReturns400WithoutPersistingBookingGraph() throws Exception {
        assertInvalid(validBody(sourceId, destinationId, LocalDate.now().minusDays(1), "[" + seatId + "]"));
    }

    @Test
    void sourceMustPrecedeDestinationOnTrainRoute() throws Exception {
        RouteStop sourceStop = routeStopRepository
                .findByTrain_IdAndStation_Id(trainId, sourceId).orElseThrow();
        sourceStop.setStopSequence(3L);
        routeStopRepository.saveAndFlush(sourceStop);

        assertInvalid(validBody(sourceId, destinationId, tomorrow(), "[" + seatId + "]"));
    }

    @Test
    void emptySeatListReturns400WithoutPersistingBookingGraph() throws Exception {
        assertInvalid(validBody(sourceId, destinationId, tomorrow(), "[]"));
    }

    @Test
    void nullSeatIdReturns400WithoutPersistingBookingGraph() throws Exception {
        assertInvalid(validBody(sourceId, destinationId, tomorrow(), "[null]"));
    }

    @Test
    void duplicateSeatIdsAreRejectedWithoutPersistingBookingGraph() throws Exception {
        assertInvalid(validBody(sourceId, destinationId, tomorrow(), "[" + seatId + "," + seatId + "]"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"UNAVAILABLE", "MAINTENANCE"})
    void nonAvailableSeatStatusIsRejectedWithoutPersistingBookingGraph(String seatStatus) throws Exception {
        Seat seat = seatRepository.findById(seatId).orElseThrow();
        seat.setSeatStatus(seatStatus);
        seatRepository.saveAndFlush(seat);

        assertConflict(validBody(sourceId, destinationId, tomorrow(), "[" + seatId + "]"));
    }

    @Test
    void validBookingRequestCreatesBookingSeatsAndReservation() throws Exception {
        mockMvc.perform(post("/api/v1/bookings")
                        .header("Authorization", "Bearer " + tokenFor(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody(sourceId, destinationId, tomorrow(), "[" + seatId + "," + secondSeatId + "]")))
                .andExpect(status().isCreated());

        assertEquals(1, bookingRepository.count());
        assertEquals(2, bookingSeatRepository.count());
        assertEquals(2, seatReservationRepository.count());
        assertEquals(new BigDecimal("200.00"), bookingRepository.findAll().get(0).getTotalPrice());
        assertEquals(ReservationStatus.HELD,
                seatReservationRepository.findAll().get(0).getStatus());
    }

    private void assertInvalid(String body) throws Exception {
        mockMvc.perform(post("/api/v1/bookings")
                        .header("Authorization", "Bearer " + tokenFor(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        assertEquals(0, bookingRepository.count(), "Invalid input must not persist a booking");
        assertEquals(0, bookingSeatRepository.count(), "Invalid input must not persist booking seats");
        assertEquals(0, seatReservationRepository.count(), "Invalid input must not persist reservations");
    }

    private void assertConflict(String body) throws Exception {
        mockMvc.perform(post("/api/v1/bookings")
                        .header("Authorization", "Bearer " + tokenFor(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict());

        assertEquals(0, bookingRepository.count(), "Rejected booking must not persist a booking");
        assertEquals(0, bookingSeatRepository.count(), "Rejected booking must not persist booking seats");
        assertEquals(0, seatReservationRepository.count(), "Rejected booking must not persist reservations");
    }

    private String validBody(Long sourceStationId, Long destinationStationId,
            LocalDate travelDate, String seatIds) {
        return String.format("{\"train_id\":%d,\"source_station_id\":%d,\"destination_station_id\":%d,\"travelDateTime\":\"%s\",\"seatIds\":%s}",
                trainId, sourceStationId, destinationStationId, travelDate, seatIds);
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

    private LocalDate tomorrow() {
        return LocalDate.now().plusDays(1);
    }

    private String tokenFor(User user) {
        return JWT.create()
                .withSubject(user.getEmail())
                .withExpiresAt(new Date(System.currentTimeMillis() + 60_000))
                .sign(Algorithm.HMAC512(jwtSecret));
    }
}
