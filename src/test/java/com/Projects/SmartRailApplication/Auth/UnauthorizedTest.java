package com.Projects.SmartRailApplication.Auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.Projects.SmartRailApplication.auth.entities.Role;
import com.Projects.SmartRailApplication.auth.entities.User;
import com.Projects.SmartRailApplication.auth.repository.UserRepository;
import com.Projects.SmartRailApplication.booking.Entities.Booking;
import com.Projects.SmartRailApplication.booking.Entities.BookingSeat;
import com.Projects.SmartRailApplication.booking.Entities.enums.BookingStatus;
import com.Projects.SmartRailApplication.booking.repository.bookingRepository;
import com.Projects.SmartRailApplication.booking.repository.bookingSeatRepository;
import com.Projects.SmartRailApplication.booking.repository.seatReservationRepository;
import com.Projects.SmartRailApplication.payment.paymentRepository;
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
import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class UnauthorizedTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private trainRepository trainRepository;
    @Autowired private coachRepository coachRepository;
    @Autowired private stationRepository stationRepository;
    @Autowired private routeStopRepository routeStopRepository;
    @Autowired private seatRepository seatRepository;
    @Autowired private bookingRepository bookingRepository;
    @Autowired private bookingSeatRepository bookingSeatRepository;
    @Autowired private seatReservationRepository seatReservationRepository;
    @Autowired private paymentRepository paymentRepository;

    @Value("${jwt.secret}")
    private String jwtSecret;

    private User normalUser;
    private User adminUser;

    @BeforeEach
    void createUsers() {
        paymentRepository.deleteAll();
        seatReservationRepository.deleteAll();
        bookingSeatRepository.deleteAll();
        bookingRepository.deleteAll();
        seatRepository.deleteAll();
        coachRepository.deleteAll();
        routeStopRepository.deleteAll();
        trainRepository.deleteAll();
        stationRepository.deleteAll();
        userRepository.deleteAll();

        normalUser = saveUser(Role.USER);
        adminUser = saveUser(Role.ADMIN);
    }

    @Test
    void missingCredentialsAreRejectedForAuthenticatedRoutes() throws Exception {
        assertProtected(HttpMethod.GET, "/api/v1/users", "");
        assertProtected(HttpMethod.POST, "/api/v1/reservations", "{}");
        assertProtected(HttpMethod.POST, "/api/v1/bookings", "{}");
        assertProtected(HttpMethod.GET, "/api/v1/bookings/1", "");
        assertProtected(HttpMethod.POST, "/api/v1/bookings/1/payments",
                "{\"idempotencyKey\":\"unauth-key\"}");
        assertProtected(HttpMethod.POST, "/api/v1/mock-payment/charges", "{}");
    }

    @Test
    void invalidJwtIsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/users")
                        .header("Authorization", "Bearer invalid-token"))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "USER cannot call {0} {1}")
    @MethodSource("adminWriteRequests")
    void normalUserIsForbiddenFromAdminWrites(HttpMethod method, String path)
            throws Exception {
        MockHttpServletRequestBuilder builder = request(method, path)
                .header("Authorization", "Bearer " + tokenFor(normalUser));

        if (method == HttpMethod.POST || method == HttpMethod.PUT
                || method == HttpMethod.PATCH) {
            builder.contentType(MediaType.APPLICATION_JSON).content("{}");
        }

        mockMvc.perform(builder).andExpect(status().isForbidden());
    }

    @ParameterizedTest(name = "unauthenticated caller cannot call {0} {1}")
    @MethodSource("adminWriteRequests")
    void unauthenticatedCallerIsRejectedFromAdminWrites(HttpMethod method, String path)
            throws Exception {
        MockHttpServletRequestBuilder builder = request(method, path);

        if (method == HttpMethod.POST || method == HttpMethod.PUT
                || method == HttpMethod.PATCH) {
            builder.contentType(MediaType.APPLICATION_JSON).content("{}");
        }

        mockMvc.perform(builder).andExpect(status().is4xxClientError());
    }

    @Test
    void adminCanPassAdminAuthorizationRule() throws Exception {
        mockMvc.perform(withBearer(post("/api/v1/stations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Admin station\",\"code\":\"ADM-1\",\"city\":\"Test City\",\"state\":\"Test State\",\"active\":true}"), adminUser))
                .andExpect(status().isCreated());
        assertEquals(1, stationRepository.count());
    }

    @Test
    void userCanReadOwnProfile() throws Exception {
        mockMvc.perform(withBearer(get("/api/v1/users"), normalUser))
                .andExpect(status().isOk());
    }

    @Test
    void userCannotReadAnotherUsersProfileByEmail() throws Exception {
        User otherUser = saveUser(Role.USER);

        mockMvc.perform(withBearer(
                        get("/api/v1/users/email/{email}", otherUser.getEmail()), normalUser))
                .andExpect(status().is4xxClientError());
    }

    @Test
    void profileUpdateUsesAuthenticatedUsersId() throws Exception {
        User otherUser = saveUser(Role.USER);
        String body = "{\"name\":\"Updated caller name\"}";

        // The current route is PUT /api/v1/users (no user ID in the path).
        mockMvc.perform(withBearer(put("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body), normalUser))
                .andExpect(status().isOk());

        assertEquals("Updated caller name",
                userRepository.findById(normalUser.getId()).orElseThrow().getName());
        assertEquals(otherUser.getName(),
                userRepository.findById(otherUser.getId()).orElseThrow().getName());
    }

    @Test
    void userCannotReadAnotherUsersBooking() throws Exception {
        BookingSeatFixture fixture = createBookingSeatFor(adminUser);

        mockMvc.perform(withBearer(
                        get("/api/v1/bookings/{id}", fixture.booking().getId()), normalUser))
                .andExpect(status().isNotFound());
    }

    @Test
    void userCannotInitiatePaymentForAnotherUsersBooking() throws Exception {
        BookingSeatFixture fixture = createBookingSeatFor(adminUser);
        String body = "{\"idempotencyKey\":\"" + UUID.randomUUID() + "\"}";

        mockMvc.perform(withBearer(post("/api/v1/bookings/{id}/payments",
                                fixture.booking().getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body), normalUser))
                .andExpect(status().isNotFound());

        assertEquals(0, paymentRepository.count());
    }

    @Test
    void userCannotReserveAnotherUsersBookingSeat() throws Exception {
        BookingSeatFixture fixture = createBookingSeatFor(adminUser);
        String body = reservationBody(fixture.bookingSeat().getId());

        mockMvc.perform(withBearer(post("/api/v1/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body), normalUser))
                .andExpect(status().isConflict());

        assertEquals(0, seatReservationRepository.count());
    }

    @Test
    void userCanReserveOwnBookingSeat() throws Exception {
        BookingSeatFixture fixture = createBookingSeatFor(normalUser);

        mockMvc.perform(withBearer(post("/api/v1/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reservationBody(fixture.bookingSeat().getId())), normalUser))
                .andExpect(status().isCreated());

        assertEquals(1, seatReservationRepository.count());
    }

    private static Stream<Arguments> adminWriteRequests() {
        return Stream.of(
                Arguments.of(HttpMethod.POST, "/api/v1/trains"),
                Arguments.of(HttpMethod.PUT, "/api/v1/trains/1"),
                Arguments.of(HttpMethod.PATCH, "/api/v1/trains/1/status?status=ACTIVE"),
                Arguments.of(HttpMethod.POST, "/api/v1/stations"),
                Arguments.of(HttpMethod.POST, "/api/v1/users"),
                Arguments.of(HttpMethod.POST, "/api/v1/mock-payment/charges"),
                Arguments.of(HttpMethod.POST, "/api/v1/mock-payment/refunds/mock-ref/outcome?outcome=FAILED"),
                Arguments.of(HttpMethod.PUT, "/api/v1/stations/1"),
                Arguments.of(HttpMethod.PATCH, "/api/v1/stations/1/status?status=true"),
                Arguments.of(HttpMethod.POST, "/api/v1/trains/coaches"),
                Arguments.of(HttpMethod.POST, "/api/v1/coaches/1/seats"),
                Arguments.of(HttpMethod.POST, "/api/v1/coaches/1/seats"),
                Arguments.of(HttpMethod.PUT, "/api/v1/coaches/1"),
                Arguments.of(HttpMethod.DELETE, "/api/v1/coaches/1"),
                Arguments.of(HttpMethod.PUT, "/api/v1/seats/1"),
                Arguments.of(HttpMethod.DELETE, "/api/v1/seats/1"),
                Arguments.of(HttpMethod.POST, "/api/v1/trains/1/fares"),
                Arguments.of(HttpMethod.PUT, "/api/v1/fares/1"),
                Arguments.of(HttpMethod.DELETE, "/api/v1/fares/1"),
                Arguments.of(HttpMethod.POST, "/api/v1/trains/1/route-stops"),
                Arguments.of(HttpMethod.PUT, "/api/v1/route-stops/1"),
                Arguments.of(HttpMethod.DELETE, "/api/v1/route-stops/1")
        );
    }

    private void assertProtected(HttpMethod method, String path, String body)
            throws Exception {
        MockHttpServletRequestBuilder builder = request(method, path);
        if (!body.isEmpty()) {
            builder.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        // This application has no explicit 401 entry point, so accept a 4xx here.
        mockMvc.perform(builder).andExpect(status().is4xxClientError());
    }

    private User saveUser(Role role) {
        User user = new User();
        user.setName("Test user");
        user.setEmail(UUID.randomUUID() + "@example.com");
        user.setPassword(new BCryptPasswordEncoder().encode("Test-password-123"));
        user.setRole(role);
        user.setCreatedAt(LocalDateTime.now());
        user.setUpdatedAt(LocalDateTime.now());
        return userRepository.saveAndFlush(user);
    }

    private String tokenFor(User user) {
        return JWT.create()
                .withSubject(user.getEmail())
                .withExpiresAt(new Date(System.currentTimeMillis() + 60_000))
                .sign(Algorithm.HMAC512(jwtSecret));
    }

    private MockHttpServletRequestBuilder withBearer(
            MockHttpServletRequestBuilder builder, User user) {
        return builder.header("Authorization", "Bearer " + tokenFor(user));
    }

    private BookingSeatFixture createBookingSeatFor(User owner) {
        train train = new train();
        train.setTrainNumber("TEST-" + UUID.randomUUID());
        train.setName("Authorization test train");
        train.setStatus(TrainStatus.ACTIVE);
        train = trainRepository.saveAndFlush(train);

        Station source = createStation("SOURCE-" + UUID.randomUUID());
        Station destination = createStation("DEST-" + UUID.randomUUID());
        createRouteStop(train, source, 1L);
        createRouteStop(train, destination, 3L);

        Coach coach = new Coach();
        coach.setTrainId(train);
        coach.setCoachNumber("C-" + UUID.randomUUID());
        coach.setCoachType(CoachType.SLEEPER);
        coach = coachRepository.saveAndFlush(coach);

        Seat seat = new Seat();
        seat.setCoachId(coach);
        seat.setSeatNumber("S-" + UUID.randomUUID());
        seat.setSeatType(SeatType.LOWER);
        seat.setSeatStatus("AVAILABLE");
        seat = seatRepository.saveAndFlush(seat);

        Booking booking = new Booking();
        booking.setUser(owner);
        booking.setTrain(train);
        booking.setSourceStation(source);
        booking.setDestinationStation(destination);
        booking.setTravelDateTime(LocalDate.now().plusDays(2));
        booking.setBookingStatus(BookingStatus.PENDING_PAYMENT);
        booking.setTotalPrice(new BigDecimal("100.00"));

        BookingSeat bookingSeat = new BookingSeat();
        bookingSeat.setSeatId(seat);
        bookingSeat.setBookingStatus(BookingStatus.PENDING_PAYMENT);
        bookingSeat.setPrice(new BigDecimal("100.00"));
        booking.addBookingSeat(bookingSeat);

        booking = bookingRepository.saveAndFlush(booking);
        BookingSeat savedBookingSeat = bookingSeatRepository
                .findById(booking.getBookingSeats().get(0).getId())
                .orElseThrow();
        return new BookingSeatFixture(booking, savedBookingSeat);
    }

    private Station createStation(String code) {
        Station station = new Station();
        station.setCode(code);
        station.setName(code);
        station.setState("Test State");
        station.setCity("Test City");
        station.setActive(true);
        return stationRepository.saveAndFlush(station);
    }

    private void createRouteStop(train train, Station station, Long sequence) {
        RouteStop stop = new RouteStop();
        stop.setTrain(train);
        stop.setStation(station);
        stop.setStopSequence(sequence);
        routeStopRepository.saveAndFlush(stop);
    }

    private String reservationBody(Long bookingSeatId) {
        return """
                {"bookingSeatId": %d,
                 "journeyDate": "%s",
                 "fromStopSequence": 1,
                 "toStopSequence": 3}
                """.formatted(bookingSeatId, LocalDate.now().plusDays(2));
    }

    private record BookingSeatFixture(Booking booking, BookingSeat bookingSeat) { }
}
