package com.influencer.content.core.domain.model;

/**
 * ERD enum {@code shipment_status}: pending → shipped → delivered.
 * (Lưu uppercase theo convention code — ERD ghi lowercase.)
 */
public enum ShipmentStatus {
    PENDING,
    SHIPPED,
    DELIVERED
}
