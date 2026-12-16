package com.clinic.patient.patient.dto;

import java.util.List;

public record MasterPatientDetailResponse(
    MasterPatientResponse master,
    List<PatientResponse> linkedPatients,
    List<MasterHistoryItemResponse> history) {
}
