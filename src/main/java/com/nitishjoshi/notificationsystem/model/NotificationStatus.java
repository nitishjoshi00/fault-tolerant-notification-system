package com.nitishjoshi.notificationsystem.model;

public enum NotificationStatus {
    PENDING,     // saved, waiting for a consumer
    PROCESSING,  // one consumer has claimed it
    RETRYING,    // a try failed, another is coming
    SENT,
    DLQ
}
