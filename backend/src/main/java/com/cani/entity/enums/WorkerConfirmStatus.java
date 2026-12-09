package com.cani.entity.enums;

/**
 * Trạng thái xác nhận trực tiếp của Worker đối với mỗi đợt khai báo thanh toán (DBR-13, UC-86).
 */
public enum WorkerConfirmStatus {
    RECEIVED_FULL,
    RECEIVED_PARTIAL,
    NOT_RECEIVED
}
