package com.Projects.SmartRailApplication.payment.mock;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.Projects.SmartRailApplication.api.exception.ResourceConflictException;
import com.Projects.SmartRailApplication.api.exception.ResourceNotFoundException;
import com.Projects.SmartRailApplication.payment.dto.MockPaymentRequest;
import com.Projects.SmartRailApplication.payment.dto.MockPaymentResponse;

@Service
public class MockPaymentServer {
    private final ConcurrentMap<String, MockPaymentResponse> transactions = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, String> refundTransactionKeys = new ConcurrentHashMap<>();

    @Value("${mock.payment.default-outcome:SUCCESS}")
    private MockPaymentOutcome defaultOutcome;

    @Value("${mock.payment.default-refund-outcome:REFUNDED}")
    private MockPaymentOutcome defaultRefundOutcome;

    public MockPaymentResponse charge(MockPaymentRequest request) {
        return transactions.compute("charge:" + request.idempotencyKey(), (key, existing) -> {
            if (existing != null) {
                if (existing.amount().compareTo(request.amount()) != 0) {
                    throw new ResourceConflictException("Idempotency key was already used with a different amount");
                }
                return existing;
            }

            MockPaymentOutcome outcome = request.outcome() == null ? defaultOutcome : request.outcome();
            return new MockPaymentResponse(request.amount(), outcome, "mock-" + UUID.randomUUID());
        });
    }

    public MockPaymentResponse refund(MockPaymentRequest request) {
        String transactionKey = "refund:" + request.idempotencyKey();
        MockPaymentResponse response = transactions.compute(transactionKey, (key, existing) -> {
            if (existing != null) {
                if (existing.amount().compareTo(request.amount()) != 0) {
                    throw new ResourceConflictException("Idempotency key was already used with a different amount");
                }
                return existing;
            }

            MockPaymentOutcome outcome = request.outcome() == null ? defaultRefundOutcome : request.outcome();
            return new MockPaymentResponse(request.amount(), outcome, "mock-" + UUID.randomUUID());
        });
        refundTransactionKeys.put(response.transactionReference(), transactionKey);
        return response;
    }

    public MockPaymentOutcome getRefundStatus(String transactionReference) {
        String transactionKey = refundTransactionKeys.get(transactionReference);
        if (transactionKey == null) {
            throw new ResourceNotFoundException("Unknown mock refund reference");
        }
        MockPaymentResponse response = transactions.get(transactionKey);
        if (response == null) {
            throw new ResourceNotFoundException("Mock refund transaction was not found");
        }
        return response.outcome();
    }

    public MockPaymentResponse setRefundOutcome(String transactionReference, MockPaymentOutcome outcome) {
        if (outcome == null || outcome == MockPaymentOutcome.SUCCESS) {
            throw new IllegalArgumentException("A refund outcome must be PENDING, REFUNDED, or FAILED");
        }

        String transactionKey = refundTransactionKeys.get(transactionReference);
        if (transactionKey == null) {
            throw new ResourceNotFoundException("Unknown mock refund reference");
        }

        return transactions.compute(transactionKey, (key, existing) -> {
            if (existing == null) {
                throw new ResourceNotFoundException("Mock refund transaction was not found");
            }
            return new MockPaymentResponse(existing.amount(), outcome, existing.transactionReference());
        });
    }
}
