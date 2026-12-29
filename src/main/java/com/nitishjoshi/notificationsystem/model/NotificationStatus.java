package com.nitishjoshi.notificationsystem.model;

public enum NotificationStatus {
    PENDING,     // saved, waiting for a consumer
    PROCESSING,  // one consumer has claimed it
    RETRYING,    // a try failed, another is coming
    SENT,
    BOUNCED,     // the provider took it, and told us later that it never arrived
    DLQ
}
