package com.Projects.SmartRailApplication.payment;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.Projects.SmartRailApplication.payment.Entities.PaymentStatus;
import com.Projects.SmartRailApplication.payment.Entities.payment;
import com.Projects.SmartRailApplication.payment.mock.MockPaymentOutcome;
import com.Projects.SmartRailApplication.payment.mock.MockPaymentServer;

class RefundReconciliationSchedulerTest {
    private final paymentRepository paymentRepository = mock(paymentRepository.class);
    private final MockPaymentServer mockPaymentServer = mock(MockPaymentServer.class);
    private final RefundStatusUpdater refundStatusUpdater = mock(RefundStatusUpdater.class);
    private final RefundReconciliationScheduler scheduler = new RefundReconciliationScheduler(
            paymentRepository, mockPaymentServer, refundStatusUpdater);

    @Test
    void pollsPendingRefundAndForwardsGatewayOutcomeToUpdater() {
        payment refund = new payment();
        refund.setId(31L);
        refund.setPaymentReference("mock-refund-31");
        when(paymentRepository.findRefundsByStatus(PaymentStatus.REFUNDED_PENDING))
                .thenReturn(List.of(refund));
        when(mockPaymentServer.getRefundStatus("mock-refund-31"))
                .thenReturn(MockPaymentOutcome.REFUNDED);

        scheduler.pollPendingRefunds();

        verify(refundStatusUpdater).applyOutcome(31L, MockPaymentOutcome.REFUNDED);
    }
}
