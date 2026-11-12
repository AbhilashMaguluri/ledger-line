package com.ledgerline.deposits.dto;

import jakarta.validation.constraints.Size;

public class ReviewDepositRequest {

    @Size(max = 500, message = "Rejection reason must not exceed 500 characters")
    private String rejectionReason;

    public ReviewDepositRequest() {
    }

    public ReviewDepositRequest(String rejectionReason) {
        this.rejectionReason = rejectionReason;
    }

    public String getRejectionReason() {
        return rejectionReason;
    }

    public void setRejectionReason(String rejectionReason) {
        this.rejectionReason = rejectionReason;
    }
}

