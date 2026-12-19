package com.cani.entity.enums;

/**
 * Application-level status for abnormal wage review stored inside shifts.wage_review JSONB.
 * Not mapped to a PostgreSQL ENUM.
 */
public enum WageReviewStatus {
    PENDING,
    APPROVED,
    REJECTED
}
