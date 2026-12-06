package com.Projects.SmartRailApplication.payment;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.Projects.SmartRailApplication.payment.Entities.PaymentStatus;
import com.Projects.SmartRailApplication.payment.Entities.payment;

import jakarta.persistence.LockModeType;

@Repository 
public interface paymentRepository extends JpaRepository<payment, Long> {
    boolean existsByIdempotencyKey(String key);


    @Query ("SELECT p FROM payment p WHERE p.originalPayment IS NOT NULL AND p.paymentStatus = :status")
    List<payment> findRefundsByStatus(@Param("status") PaymentStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM payment p WHERE p.id = :id")
    Optional<payment> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT p FROM payment p
        WHERE p.booking_Id.id = :bookingId
          AND p.idempotencyKey = :idempotencyKey
        """)
    Optional<payment> findByBookingAndKeyForUpdate(
        @Param("bookingId") Long bookingId,
        @Param("idempotencyKey") String idempotencyKey
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT p FROM payment p
        WHERE p.booking_Id.id = :bookingId
        AND p.paymentStatus = :status
        """)
    List<payment> findByBookingIdAndStatusForUpdate(
        @Param("bookingId") Long bookingId,
        @Param("status") PaymentStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
    SELECT p FROM payment p
    WHERE p.booking_Id.id = :bookingId
      AND p.originalPayment.id = :originalPaymentId
      AND p.idempotencyKey = :idempotencyKey
    """)
    Optional<payment> findRefundByBookingPaymentAndKeyForUpdate(
        @Param("bookingId") Long bookingId,
        @Param("originalPaymentId") Long originalPaymentId,
        @Param("idempotencyKey") String idempotencyKey
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT p FROM payment p
        WHERE p.originalPayment.id = :originalPaymentId
          AND p.paymentStatus = :status
        """)
    List<payment> findByOriginalPaymentIdAndStatusForUpdate(
        @Param("originalPaymentId") Long originalPaymentId,
        @Param("status") PaymentStatus status
    );
}
