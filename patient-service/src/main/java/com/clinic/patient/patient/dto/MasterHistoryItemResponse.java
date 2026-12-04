package com.clinic.patient.patient.dto;

import java.time.LocalDateTime;

public record MasterHistoryItemResponse(
    String action,
    String actionType,
    LocalDateTime date,
    String performedBy,
    String detail,
    String colorCode) {
}
