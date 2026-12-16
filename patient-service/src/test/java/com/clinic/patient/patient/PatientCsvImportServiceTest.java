package com.clinic.patient.patient;

import com.clinic.patient.patient.dto.CreatePatientResponse;
import com.clinic.patient.patient.dto.CsvImportResultResponse;
import com.clinic.patient.patient.dto.PatientRequest;
import com.clinic.patient.patient.dto.PatientResponse;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PatientCsvImportServiceTest {

    @Mock
    private PatientService patientService;

    private PatientCsvImportService csvImportService;

    @BeforeEach
    void setUp() {
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        csvImportService = new PatientCsvImportService(patientService, validator);
    }

    @Test
    void importCsv_parsesMpiTemplateAndReportsDeduplicationOutcomes() {
        String csv = "\uFEFFlocalPatientCode,fullName,dateOfBirth,gender,nationalId,healthInsuranceNo,phoneNumber,address\n"
            + "BN_001,Nguyễn Văn An,12/03/1985,MALE,079085001234,DN479085001234,0901111111,\"12 Lê Lợi, Q1\"\n"
            + "BN_002,Trần Thị Bích,24/07/1992,FEMALE,,,0901111112,Hà Nội\n"
            + "BN_003,,24/07/1992,FEMALE,,,0901111113,Đà Nẵng\n";

        MockMultipartFile file = new MockMultipartFile(
            "file", "patients.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));

        PatientResponse p1 = new PatientResponse(
            1L, null, "Nguyễn Văn An", LocalDate.of(1985, 3, 12), Gender.MALE,
            "0901111111", null, "12 Lê Lợi, Q1", IdType.CCCD, "079085001234",
            null, null, null, PatientStatus.ACTIVE, null, null, LocalDateTime.now());
        PatientResponse p2 = new PatientResponse(
            2L, null, "Trần Thị Bích", LocalDate.of(1992, 7, 24), Gender.FEMALE,
            "0901111112", null, "Hà Nội", null, null,
            null, null, null, PatientStatus.TEMPORARY, null, null, LocalDateTime.now());

        when(patientService.importFromCsvRow(any(PatientRequest.class), eq(10L), eq("RECEPTIONIST")))
            .thenReturn(new CreatePatientResponse(p1, CreatePatientResponse.Outcome.CREATED_ACTIVE, false))
            .thenReturn(new CreatePatientResponse(p2, CreatePatientResponse.Outcome.CREATED_TEMPORARY, true));

        CsvImportResultResponse result = csvImportService.importCsv(file, 10L, "RECEPTIONIST");

        assertThat(result.totalRows()).isEqualTo(3);
        assertThat(result.createdActiveCount()).isEqualTo(1);
        assertThat(result.createdTemporaryCount()).isEqualTo(1);
        assertThat(result.duplicateQueuedCount()).isEqualTo(1);
        assertThat(result.errorCount()).isEqualTo(1);
        assertThat(result.rows()).hasSize(3);
        assertThat(result.rows().get(0).outcome()).isEqualTo("CREATED_ACTIVE");
        assertThat(result.rows().get(1).duplicateQueued()).isTrue();
        assertThat(result.rows().get(2).outcome()).isEqualTo("ERROR");
    }
}
