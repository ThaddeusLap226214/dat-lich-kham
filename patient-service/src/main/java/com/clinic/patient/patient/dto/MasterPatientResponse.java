package com.clinic.patient.patient.dto;

import com.clinic.patient.master.PatientMaster;
import com.clinic.patient.patient.Gender;
import com.clinic.patient.patient.IdType;
import com.clinic.patient.patient.PatientStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record MasterPatientResponse(
    Long id,
    String enterpriseId,
    String fullName,
    LocalDate dateOfBirth,
    Gender gender,
    String phone,
    String email,
    String address,
    IdType idType,
    String idNumber,
    PatientStatus status,
    LocalDateTime createdAt,
    long linkedPatientCount) {

    public static MasterPatientResponse from(PatientMaster m, long linkedPatientCount) {
        return new MasterPatientResponse(
            m.getId(),
            m.getEnterpriseId(),
            m.getFullName(),
            m.getDateOfBirth(),
            m.getGender(),
            m.getPhone(),
            m.getEmail(),
            m.getAddress(),
            m.getIdType(),
            m.getIdNumber(),
            m.getStatus(),
            m.getCreatedAt(),
            linkedPatientCount
        );
    }
}
