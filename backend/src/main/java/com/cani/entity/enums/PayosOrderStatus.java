package com.cani.entity.enums;

/**
 * Trạng thái đơn hàng thanh toán gói dịch vụ của EO qua cổng PayOS (UC-11).
 */
public enum PayosOrderStatus {
    PENDING,
    PAID,
    CANCELLED,
    EXPIRED,
    FAILED
}
