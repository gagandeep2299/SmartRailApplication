package com.Projects.SmartRailApplication.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.Projects.SmartRailApplication.booking.Entities.Booking;
import com.Projects.SmartRailApplication.booking.Entities.enums.BookingStatus;
import com.Projects.SmartRailApplication.booking.repository.bookingRepository;
import com.Projects.SmartRailApplication.booking.repository.seatReservationRepository;
import com.Projects.SmartRailApplication.payment.Entities.PaymentStatus;
import com.Projects.SmartRailApplication.payment.Entities.payment;
import com.Projects.SmartRailApplication.payment.dto.MockPaymentResponse;
import com.Projects.SmartRailApplication.payment.mock.MockPaymentOutcome;
import com.Projects.SmartRailApplication.payment.mock.MockPaymentServer;

import static org.mockito.Mockito.mock;

class PaymentRefundServiceTest {
    private static final Long USER_ID = 10L;
    private static final Long BOOKING_ID = 20L;
    private static final BigDecimal AMOUNT = new BigDecimal("52.50");

    private final paymentRepository paymentRepository = mock(paymentRepository.class);
    private final bookingRepository bookingRepository = mock(bookingRepository.class);
    private final seatReservationRepository seatReservationRepository = mock(seatReservationRepository.class);
    private final MockPaymentServer mockPaymentServer = mock(MockPaymentServer.class);

    private paymentServiceImpl paymentService;
    private Booking booking;
    private payment originalPayment;

    @BeforeEach
    void setUp() {
        paymentService = new paymentServiceImpl(
                paymentRepository,
                bookingRepository,
                seatReservationRepository,
                mockPaymentServer);

        booking = new Booking();
        booking.setId(BOOKING_ID);
        booking.setTotalPrice(AMOUNT);
        booking.setBookingStatus(BookingStatus.REFUND_PENDING);

        originalPayment = new payment();
        originalPayment.setId(30L);
        originalPayment.setBooking_Id(booking);
        originalPayment.setAmount(AMOUNT);
        originalPayment.setPaymentStatus(PaymentStatus.SUCCESS);

        when(bookingRepository.findByIdAndUserIdForUpdate(BOOKING_ID, USER_ID))
                .thenReturn(Optional.of(booking));
        when(paymentRepository.findByBookingIdAndStatusForUpdate(BOOKING_ID, PaymentStatus.SUCCESS))
                .thenReturn(List.of(originalPayment));
    }

    @Test
    void successfulRefundLinksToOriginalPaymentAndMarksBookingRefunded() {
        when(paymentRepository.findRefundByBookingPaymentAndKeyForUpdate(
                BOOKING_ID, originalPayment.getId(), "refund-key"))
                .thenReturn(Optional.empty());
        when(paymentRepository.existsByIdempotencyKey("refund-key")).thenReturn(false);
        when(paymentRepository.findByOriginalPaymentIdAndStatusForUpdate(
                originalPayment.getId(), PaymentStatus.REFUNDED_PENDING))
                .thenReturn(List.of());
        when(mockPaymentServer.refund(any()))
                .thenReturn(new MockPaymentResponse(AMOUNT, MockPaymentOutcome.REFUNDED, "refund-reference"));

        var response = paymentService.refundPayment(USER_ID, BOOKING_ID, " refund-key ");

        ArgumentCaptor<payment> savedRefund = ArgumentCaptor.forClass(payment.class);
        verify(paymentRepository, org.mockito.Mockito.times(2)).saveAndFlush(savedRefund.capture());
        payment refund = savedRefund.getValue();
        assertEquals(PaymentStatus.REFUNDED, response.getPaymentStatus());
        assertSame(originalPayment, refund.getOriginalPayment());
        assertEquals("refund-key", refund.getIdempotencyKey());
        assertEquals(BookingStatus.REFUNDED, booking.getBookingStatus());
    }

    @Test
    void repeatedRefundKeyReturnsExistingAttemptWithoutCallingGatewayAgain() {
        payment existingRefund = new payment();
        existingRefund.setId(31L);
        existingRefund.setBooking_Id(booking);
        existingRefund.setOriginalPayment(originalPayment);
        existingRefund.setAmount(AMOUNT);
        existingRefund.setPaymentStatus(PaymentStatus.REFUNDED_PENDING);
        existingRefund.setIdempotencyKey("refund-key");

        when(paymentRepository.findRefundByBookingPaymentAndKeyForUpdate(
                BOOKING_ID, originalPayment.getId(), "refund-key"))
                .thenReturn(Optional.of(existingRefund));

        var response = paymentService.refundPayment(USER_ID, BOOKING_ID, "refund-key");

        assertEquals(PaymentStatus.REFUNDED_PENDING, response.getPaymentStatus());
        verify(mockPaymentServer, never()).refund(any());
        verify(paymentRepository, never()).saveAndFlush(any(payment.class));
    }

    @Test
    void pendingRefundLeavesBookingRefundPending() {
        when(paymentRepository.findRefundByBookingPaymentAndKeyForUpdate(
                BOOKING_ID, originalPayment.getId(), "refund-key"))
                .thenReturn(Optional.empty());
        when(paymentRepository.existsByIdempotencyKey("refund-key")).thenReturn(false);
        when(paymentRepository.findByOriginalPaymentIdAndStatusForUpdate(
                originalPayment.getId(), PaymentStatus.REFUNDED_PENDING))
                .thenReturn(List.of());
        when(mockPaymentServer.refund(any()))
                .thenReturn(new MockPaymentResponse(AMOUNT, MockPaymentOutcome.PENDING, "refund-reference"));

        var response = paymentService.refundPayment(USER_ID, BOOKING_ID, "refund-key");

        assertEquals(PaymentStatus.REFUNDED_PENDING, response.getPaymentStatus());
        assertEquals(BookingStatus.REFUND_PENDING, booking.getBookingStatus());
    }
}
