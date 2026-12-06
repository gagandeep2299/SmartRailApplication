package com.Projects.SmartRailApplication.payment;

import java.time.LocalDateTime;

import org.springframework.stereotype.Service;

import com.Projects.SmartRailApplication.api.exception.ResourceNotFoundException;
import com.Projects.SmartRailApplication.booking.Entities.enums.BookingStatus;
import com.Projects.SmartRailApplication.payment.Entities.PaymentStatus;
import com.Projects.SmartRailApplication.payment.Entities.payment;
import com.Projects.SmartRailApplication.payment.mock.MockPaymentOutcome;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class RefundStatusUpdater {
    private final paymentRepository paymentRepository;

    @Transactional
    public void applyOutcome(Long refundId, MockPaymentOutcome outcome) {
        payment refund = paymentRepository.findByIdForUpdate(refundId)
                .orElseThrow(() -> new ResourceNotFoundException("Refund not found with ID: " + refundId));

        if (refund.getOriginalPayment() == null
                || refund.getPaymentStatus() != PaymentStatus.REFUNDED_PENDING) {
            return;
        }

        if (outcome == MockPaymentOutcome.PENDING) {
            return;
        }
        if (outcome == MockPaymentOutcome.REFUNDED) {
            refund.setPaymentStatus(PaymentStatus.REFUNDED);
            refund.getBooking_Id().setBookingStatus(BookingStatus.REFUNDED);
        } else if (outcome == MockPaymentOutcome.FAILED) {
            refund.setPaymentStatus(PaymentStatus.FAILED);
            refund.getBooking_Id().setBookingStatus(BookingStatus.REFUND_PENDING);
        } else {
            throw new IllegalArgumentException("Invalid outcome for a refund transaction: " + outcome);
        }

        refund.setUpdatedAt(LocalDateTime.now());
    }
}
