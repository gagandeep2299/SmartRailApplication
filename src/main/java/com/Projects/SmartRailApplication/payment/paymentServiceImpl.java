package com.Projects.SmartRailApplication.payment;

import com.Projects.SmartRailApplication.payment.Entities.PaymentStatus;
import com.Projects.SmartRailApplication.payment.Entities.payment;
import com.Projects.SmartRailApplication.payment.dto.PaymentRequest;
import com.Projects.SmartRailApplication.payment.dto.PaymentResponse;
import com.Projects.SmartRailApplication.payment.dto.MockPaymentRequest;
import com.Projects.SmartRailApplication.payment.dto.MockPaymentResponse;
import com.Projects.SmartRailApplication.payment.mock.MockPaymentOutcome;
import com.Projects.SmartRailApplication.payment.mock.MockPaymentServer;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import com.Projects.SmartRailApplication.api.exception.BusinessRuleViolationException;
import com.Projects.SmartRailApplication.api.exception.ResourceConflictException;
import com.Projects.SmartRailApplication.api.exception.ResourceNotFoundException;

import com.Projects.SmartRailApplication.booking.Entities.Booking;
import com.Projects.SmartRailApplication.booking.Entities.BookingSeat;
import com.Projects.SmartRailApplication.booking.Entities.SeatReservation;
import com.Projects.SmartRailApplication.booking.Entities.enums.BookingStatus;
import com.Projects.SmartRailApplication.booking.Entities.enums.ReservationStatus;
import com.Projects.SmartRailApplication.booking.repository.bookingRepository;
import com.Projects.SmartRailApplication.booking.repository.seatReservationRepository;

@Service
@RequiredArgsConstructor
public class paymentServiceImpl implements paymentService {
    private final paymentRepository paymentRepository;
    private final bookingRepository bookingRepository;
    private final seatReservationRepository seatReservationRepository;
    private final MockPaymentServer mockPaymentServer;

    @Value("${mock.payment.default-outcome:SUCCESS}")
    private MockPaymentOutcome defaultPaymentOutcome;

    @Override 
    @Transactional 
    public PaymentResponse initiatePayment(Long userId,Long bookingId,PaymentRequest paymentRequest){
        String idempotencyKey = paymentRequest.idempotencyKey().trim();
        Booking booking = bookingRepository.findByIdAndUserIdForUpdate(bookingId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found with ID: " + bookingId));
        if (paymentRepository.existsByIdempotencyKey(idempotencyKey)) {
            throw new ResourceConflictException("Payment with same idempotency key already processed");
        };
        
        if(booking.getBookingStatus() != BookingStatus.PENDING_PAYMENT){
            throw new BusinessRuleViolationException("Payment can only be initiated for bookings with PENDING_PAYMENT status.");
        }
        
        LocalDateTime now = LocalDateTime.now();
        List<SeatReservation> seatReservations = seatReservationRepository.findByBookingId(bookingId);
        for(SeatReservation seatReservation : seatReservations){
            if(seatReservation.getStatus() != ReservationStatus.HELD ||
               seatReservation.getExpiresAt().isBefore(now)){
                throw new BusinessRuleViolationException("Payment for the seat can only be initiated if the seat is currently held and not expired.");
            }
        }

        
        BigDecimal seatAmount = BigDecimal.ZERO;
        for(BookingSeat bookingSeat : booking.getBookingSeats()){
            seatAmount = seatAmount.add(bookingSeat.getPrice());
        }
        if(seatAmount.compareTo(booking.getTotalPrice()) != 0){
            throw new BusinessRuleViolationException("Payment amount does not match the total price of the seats.");
        }
        payment payment = new payment();
        payment.setBooking_Id(booking);
        payment.setAmount(booking.getTotalPrice());
        payment.setPaymentStatus(PaymentStatus.PENDING);
        payment.setIdempotencyKey(idempotencyKey);
        payment.setCreatedAt(now);
        payment.setUpdatedAt(now);
        paymentRepository.saveAndFlush(payment);

        MockPaymentResponse gatewayResponse = mockPaymentServer.charge(
            new MockPaymentRequest(booking.getTotalPrice(), idempotencyKey, defaultPaymentOutcome));
        
        if(gatewayResponse.outcome() == MockPaymentOutcome.FAILED){
            payment.setPaymentStatus(PaymentStatus.FAILED);
            payment.setPaymentReference(gatewayResponse.transactionReference());
            payment.setUpdatedAt(now);
            for(SeatReservation seatReservation : seatReservations){
                seatReservation.release();
            }
            booking.setBookingStatus(BookingStatus.EXPIRED);
            return mapPayment(payment);
        } else if(gatewayResponse.outcome() == MockPaymentOutcome.PENDING){
            payment.setPaymentStatus(PaymentStatus.PENDING);
            payment.setPaymentReference(gatewayResponse.transactionReference());
            payment.setUpdatedAt(now);
            return mapPayment(payment);    
        }
        
        payment.setPaymentStatus(PaymentStatus.SUCCESS);
        payment.setPaymentReference(gatewayResponse.transactionReference());
        payment.setUpdatedAt(now);

        try {
            for(SeatReservation seatReservation : seatReservations){
                seatReservation.confirm();
                seatReservation.getBookingSeat().setBookingStatus(BookingStatus.CONFIRMED);
            }
        } catch (IllegalArgumentException | IllegalStateException exception) {
            return initiateRefund(payment, gatewayResponse.transactionReference());
        }

        booking.setBookingStatus(BookingStatus.CONFIRMED);
        return mapPayment(payment);
    }

    private PaymentResponse initiateRefund(payment originalPayment, String paymentReference) {
        originalPayment.setPaymentStatus(PaymentStatus.SUCCESS);
        originalPayment.setPaymentReference(paymentReference);
        originalPayment.setUpdatedAt(LocalDateTime.now());

        for (SeatReservation reservation :
            seatReservationRepository.findByBookingId(
                    originalPayment.getBooking_Id().getId())) {
            reservation.release();
            reservation.getBookingSeat().setBookingStatus(BookingStatus.CANCELLED);
        }

        Booking booking = originalPayment.getBooking_Id();
        booking.setBookingStatus(BookingStatus.REFUND_PENDING);
        String refundKey = "auto-refund:" + originalPayment.getIdempotencyKey();
        return createAndProcessRefund(booking, originalPayment, refundKey);
    }

    @Override
    @Transactional
    public PaymentResponse refundPayment(Long userId, Long bookingId, String idempotencyKey) {
        String key = idempotencyKey == null ? "" : idempotencyKey.trim();
        if (key.isEmpty()) {
            throw new BusinessRuleViolationException("Refund idempotency key is required.");
        }

        Booking booking = bookingRepository.findByIdAndUserIdForUpdate(bookingId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found with ID: " + bookingId));

        List<payment> successfulPayments = paymentRepository.findByBookingIdAndStatusForUpdate(
                bookingId, PaymentStatus.SUCCESS);
        if (successfulPayments.size() != 1) {
            throw new BusinessRuleViolationException("Expected exactly one successful payment for this booking.");
        }

        payment originalPayment = successfulPayments.get(0);
        Optional<payment> existingRefund =
                paymentRepository.findRefundByBookingPaymentAndKeyForUpdate(
                        bookingId, originalPayment.getId(), key);
        if (existingRefund.isPresent()) {
            return mapPayment(existingRefund.get());
        }

        if (paymentRepository.existsByIdempotencyKey(key)) {
            throw new ResourceConflictException("Idempotency key is already in use.");
        }

        List<payment> pendingRefunds = paymentRepository.findByOriginalPaymentIdAndStatusForUpdate(
                originalPayment.getId(), PaymentStatus.REFUNDED_PENDING);
        if (!pendingRefunds.isEmpty()) {
            throw new ResourceConflictException(
                    "A refund is already pending; reconcile it before starting another refund.");
        }

        if (booking.getBookingStatus() != BookingStatus.REFUND_PENDING) {
            throw new BusinessRuleViolationException(
                    "Refund can only be initiated for bookings with REFUND_PENDING status.");
        }
        if (booking.getTotalPrice().compareTo(originalPayment.getAmount()) != 0) {
            throw new BusinessRuleViolationException("Refund amount does not match the success payment amount.");
        }

        return createAndProcessRefund(booking, originalPayment, key);
    }

    private PaymentResponse createAndProcessRefund(
            Booking booking, payment originalPayment, String idempotencyKey) {
        LocalDateTime now = LocalDateTime.now();
        payment refund = new payment();
        refund.setBooking_Id(booking);
        refund.setOriginalPayment(originalPayment);
        refund.setAmount(originalPayment.getAmount());
        refund.setPaymentStatus(PaymentStatus.PENDING);
        refund.setIdempotencyKey(idempotencyKey);
        refund.setCreatedAt(now);
        refund.setUpdatedAt(now);
        paymentRepository.saveAndFlush(refund);

        MockPaymentResponse gatewayResponse = mockPaymentServer.refund(
                new MockPaymentRequest(
                        refund.getAmount(),
                        originalPayment.getId() + ":" + idempotencyKey,
                        null));

        refund.setPaymentReference(gatewayResponse.transactionReference());
        refund.setUpdatedAt(LocalDateTime.now());

        if (gatewayResponse.outcome() == MockPaymentOutcome.REFUNDED) {
            refund.setPaymentStatus(PaymentStatus.REFUNDED);
            booking.setBookingStatus(BookingStatus.REFUNDED);
        } else if (gatewayResponse.outcome() == MockPaymentOutcome.PENDING) {
            refund.setPaymentStatus(PaymentStatus.REFUNDED_PENDING);
            booking.setBookingStatus(BookingStatus.REFUND_PENDING);
        } else {
            refund.setPaymentStatus(PaymentStatus.FAILED);
            booking.setBookingStatus(BookingStatus.REFUND_PENDING);
        }

        paymentRepository.saveAndFlush(refund);
        return mapPayment(refund);
    }


    @Override
    @Transactional
    public PaymentResponse getPayment(Long userId, Long bookingId, String idempotencyKey) {
        Booking booking = bookingRepository.findByIdAndUser_Id(bookingId, userId);
        if (booking == null) {
            throw new ResourceNotFoundException("Booking not found with ID: " + bookingId);
        }
        payment payment = paymentRepository.findByBookingAndKeyForUpdate(bookingId, idempotencyKey)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found for the given booking ID and idempotency key."));
        if (!payment.getBooking_Id().getId().equals(booking.getId())) {
            throw new ResourceNotFoundException("Payment not found for the given booking ID and idempotency key.");
        }
        return mapPayment(payment);
    }

    private PaymentResponse mapPayment(payment payment) {
    return PaymentResponse.builder()
            .id(payment.getId())
            .bookingId(payment.getBooking_Id().getId())
            .amount(payment.getAmount())
            .paymentStatus(payment.getPaymentStatus())
            .transactionReference(payment.getPaymentReference())
            .build();
}
}
