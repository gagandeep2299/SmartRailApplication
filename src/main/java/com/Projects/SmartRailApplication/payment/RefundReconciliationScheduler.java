package com.Projects.SmartRailApplication.payment;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.Projects.SmartRailApplication.payment.Entities.PaymentStatus;
import com.Projects.SmartRailApplication.payment.Entities.payment;
import com.Projects.SmartRailApplication.payment.mock.MockPaymentServer;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class RefundReconciliationScheduler {
    private static final Logger logger = LoggerFactory.getLogger(RefundReconciliationScheduler.class);

    private final paymentRepository paymentRepository;
    private final MockPaymentServer mockPaymentServer;
    private final RefundStatusUpdater refundStatusUpdater;

    @Scheduled(fixedDelayString = "${refund.poll-delay-ms:30000}")
    public void pollPendingRefunds() {
        for (payment refund : paymentRepository.findRefundsByStatus(PaymentStatus.REFUNDED_PENDING)) {
            try {
                // The gateway lookup happens before the short transaction that applies its result.
                var outcome = mockPaymentServer.getRefundStatus(refund.getPaymentReference());
                refundStatusUpdater.applyOutcome(refund.getId(), outcome);
            } catch (RuntimeException exception) {
                logger.warn("Could not reconcile pending refund {}: {}", refund.getId(), exception.getMessage());
            }
        }
    }
}
