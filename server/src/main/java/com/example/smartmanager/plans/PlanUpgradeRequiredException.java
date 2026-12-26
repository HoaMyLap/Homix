package com.example.smartmanager.plans;

import lombok.Getter;

@Getter
public class PlanUpgradeRequiredException extends RuntimeException {

    private final String requiredPlan;
    private final String feature;

    public PlanUpgradeRequiredException(String requiredPlan, String feature, String message) {
        super(message);
        this.requiredPlan = requiredPlan;
        this.feature = feature;
    }
}
