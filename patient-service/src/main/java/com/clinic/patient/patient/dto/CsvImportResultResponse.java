package com.clinic.patient.patient.dto;

import java.util.List;

public record CsvImportResultResponse(
    int totalRows,
    int createdActiveCount,
    int createdTemporaryCount,
    int reusedCount,
    int duplicateQueuedCount,
    int errorCount,
    List<CsvImportRowResult> rows) {

    public record CsvImportRowResult(
        int rowNumber,
        String fullName,
        String idNumber,
        String phone,
        String outcome,
        boolean duplicateQueued,
        Long patientId,
        String message) {
    }
}
