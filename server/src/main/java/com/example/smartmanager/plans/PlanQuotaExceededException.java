package com.example.smartmanager.plans;

import lombok.Getter;

@Getter
public class PlanQuotaExceededException extends RuntimeException {

    private final String plan;
    private final String feature;
    private final long limit;
    private final long used;

    public PlanQuotaExceededException(String plan, String feature, long limit, long used, String message) {
        super(message);
        this.plan = plan;
        this.feature = feature;
        this.limit = limit;
        this.used = used;
    }
}
