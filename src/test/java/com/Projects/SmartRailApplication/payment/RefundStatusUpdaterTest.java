package com.Projects.SmartRailApplication.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.Projects.SmartRailApplication.booking.Entities.Booking;
import com.Projects.SmartRailApplication.booking.Entities.enums.BookingStatus;
import com.Projects.SmartRailApplication.payment.Entities.PaymentStatus;
import com.Projects.SmartRailApplication.payment.Entities.payment;
import com.Projects.SmartRailApplication.payment.mock.MockPaymentOutcome;

class RefundStatusUpdaterTest {
    private final paymentRepository paymentRepository = mock(paymentRepository.class);
    private final RefundStatusUpdater updater = new RefundStatusUpdater(paymentRepository);
    private final Booking booking = new Booking();
    private final payment refund = new payment();

    @BeforeEach
    void setUp() {
        booking.setId(20L);
        booking.setBookingStatus(BookingStatus.REFUND_PENDING);

        payment originalPayment = new payment();
        originalPayment.setId(30L);
        originalPayment.setPaymentStatus(PaymentStatus.SUCCESS);
        originalPayment.setAmount(new BigDecimal("40.00"));

        refund.setId(31L);
        refund.setBooking_Id(booking);
        refund.setOriginalPayment(originalPayment);
        refund.setAmount(new BigDecimal("40.00"));
        refund.setPaymentStatus(PaymentStatus.REFUNDED_PENDING);
        when(paymentRepository.findByIdForUpdate(31L)).thenReturn(Optional.of(refund));
    }

    @Test
    void successfulPollMarksRefundAndBookingRefunded() {
        updater.applyOutcome(31L, MockPaymentOutcome.REFUNDED);

        assertEquals(PaymentStatus.REFUNDED, refund.getPaymentStatus());
        assertEquals(BookingStatus.REFUNDED, booking.getBookingStatus());
    }

    @Test
    void failedPollKeepsBookingEligibleForRefundReview() {
        updater.applyOutcome(31L, MockPaymentOutcome.FAILED);

        assertEquals(PaymentStatus.FAILED, refund.getPaymentStatus());
        assertEquals(BookingStatus.REFUND_PENDING, booking.getBookingStatus());
    }

    @Test
    void pendingPollDoesNotChangeState() {
        updater.applyOutcome(31L, MockPaymentOutcome.PENDING);

        assertEquals(PaymentStatus.REFUNDED_PENDING, refund.getPaymentStatus());
        assertEquals(BookingStatus.REFUND_PENDING, booking.getBookingStatus());
    }

    @Test
    void terminalRefundDoesNotTransitionAgain() {
        refund.setPaymentStatus(PaymentStatus.REFUNDED);
        booking.setBookingStatus(BookingStatus.REFUNDED);

        updater.applyOutcome(31L, MockPaymentOutcome.FAILED);

        assertEquals(PaymentStatus.REFUNDED, refund.getPaymentStatus());
        assertEquals(BookingStatus.REFUNDED, booking.getBookingStatus());
    }
}
