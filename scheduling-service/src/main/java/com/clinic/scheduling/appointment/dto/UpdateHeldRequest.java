package com.clinic.scheduling.appointment.dto;

import jakarta.validation.constraints.Size;

public record UpdateHeldRequest(Long patientId, @Size(max = 500) String reason) {
}
