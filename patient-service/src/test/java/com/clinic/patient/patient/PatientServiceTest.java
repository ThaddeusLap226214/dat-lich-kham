package com.clinic.patient.patient;

import com.clinic.patient.common.BusinessException;
import com.clinic.patient.duplicate.CandidateStatus;
import com.clinic.patient.duplicate.DuplicateCandidate;
import com.clinic.patient.duplicate.DuplicateCandidateRepository;
import com.clinic.patient.duplicate.DuplicateReason;
import com.clinic.patient.duplicate.MatchScorer;
import com.clinic.patient.master.PatientMaster;
import com.clinic.patient.master.PatientMasterRepository;
import com.clinic.patient.merge.MergeHistoryRepository;
import com.clinic.patient.patient.dto.AddIdentityRequest;
import com.clinic.patient.patient.dto.CreatePatientResponse;
import com.clinic.patient.patient.dto.PatientRequest;
import com.clinic.patient.patient.dto.PatientResponse;
import com.clinic.patient.patient.dto.PatientSummary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PatientServiceTest {

    @Mock
    private PatientRepository patientRepository;

    @Mock
    private PatientMasterRepository patientMasterRepository;

    @Mock
    private DuplicateCandidateRepository duplicateCandidateRepository;

    @Mock
    private MergeHistoryRepository mergeHistoryRepository;

    @Mock
    private MatchScorer matchScorer;

    private PatientService patientService;

    @BeforeEach
    void setUp() {
        lenient().when(patientMasterRepository.save(any(PatientMaster.class))).thenAnswer(inv -> {
            PatientMaster m = inv.getArgument(0);
            if (m.getId() == null) {
                m.setId(100L);
            }
            return m;
        });
        patientService = new PatientService(
            patientRepository, patientMasterRepository, duplicateCandidateRepository,
            mergeHistoryRepository, matchScorer, 14);
    }

    @Test
    void create_ganLinkMasterIdKhiTrungHoSoGocVaDeNullKhiKhongTrung() {
        PatientMaster master = new PatientMaster();
        master.setId(99L);
        when(patientMasterRepository.findFirstByIdTypeAndIdNumberAndStatus(
            IdType.CCCD, "079085001234", PatientStatus.ACTIVE))
            .thenReturn(Optional.of(master));
        when(patientRepository.findByIdTypeAndIdNumberAndStatus(
            IdType.CCCD, "079085001234", PatientStatus.ACTIVE))
            .thenReturn(Optional.empty());
        when(patientRepository.save(any(Patient.class))).thenAnswer(inv -> {
            Patient p = inv.getArgument(0);
            p.setId(10L);
            return p;
        });

        PatientRequest matchedReq = new PatientRequest(
            "Nguyễn Văn An", LocalDate.of(1985, 3, 12), Gender.MALE,
            "0901111111", null, null, IdType.CCCD, "079085001234", null, null, null);
        CreatePatientResponse matchedRes = patientService.create(matchedReq, 1L, "RECEPTIONIST");
        assertThat(matchedRes.patient().linkMasterId()).isEqualTo(99L);

        when(patientMasterRepository.findByNormalizedNameAndDateOfBirthAndStatus(any(), any(), eq(PatientStatus.ACTIVE)))
            .thenReturn(List.of());
        when(patientMasterRepository.save(any(PatientMaster.class))).thenAnswer(inv -> {
            PatientMaster m = inv.getArgument(0);
            m.setId(100L);
            return m;
        });
        PatientRequest unmatchedReq = new PatientRequest(
            "Trần Văn Mới", LocalDate.of(1995, 1, 1), Gender.MALE,
            "0909999999", null, null, null, null, null, null, null);
        CreatePatientResponse unmatchedRes = patientService.create(unmatchedReq, 1L, "RECEPTIONIST");
        assertThat(unmatchedRes.patient().linkMasterId()).isEqualTo(100L);
    }

    @Test
    void tinhHuong1_DungLaiHoSoCoSanKhiKhopGiayToVaHoTenNgaySinh() {
        Patient existing = new Patient();
        existing.setId(1L);
        existing.setFullName("Lê Thị Hoa");
        existing.setNormalizedName("le thi hoa");
        existing.setDateOfBirth(LocalDate.of(1990, 5, 12));
        existing.setStatus(PatientStatus.ACTIVE);
        existing.setIdType(IdType.CCCD);
        existing.setIdNumber("048190001234");

        when(patientRepository.findByIdTypeAndIdNumberAndStatus(IdType.CCCD, "048190001234", PatientStatus.ACTIVE))
            .thenReturn(Optional.of(existing));

        PatientRequest request = new PatientRequest(
            "Lê Thị Hoa",
            LocalDate.of(1990, 5, 12),
            Gender.FEMALE,
            "0905123456",
            "hoa@gmail.com",
            "Đà Nẵng",
            IdType.CCCD,
            "048190001234",
            null,
            null,
            null
        );

        CreatePatientResponse response = patientService.create(request, 5L, "PATIENT");

        assertThat(response.outcome()).isEqualTo(CreatePatientResponse.Outcome.REUSED_EXISTING);
        assertThat(response.duplicateQueued()).isFalse();
        assertThat(response.patient().id()).isEqualTo(1L);
        verify(patientRepository, never()).save(any());
    }

    @Test
    void importCsv_NapLaiHoSoDaCo_DungLaiKhongTaoThemHoSoActive() {
        Patient existing = new Patient();
        existing.setId(1L);
        existing.setFullName("Lê Thị Hoa");
        existing.setNormalizedName("le thi hoa");
        existing.setDateOfBirth(LocalDate.of(1990, 5, 12));
        existing.setStatus(PatientStatus.ACTIVE);
        existing.setIdType(IdType.CCCD);
        existing.setIdNumber("048190001234");
        existing.setLinkMasterId(1L);

        when(patientRepository.findByIdTypeAndIdNumberAndStatus(IdType.CCCD, "048190001234", PatientStatus.ACTIVE))
            .thenReturn(Optional.of(existing));

        PatientRequest request = new PatientRequest(
            "Lê Thị Hoa", LocalDate.of(1990, 5, 12), Gender.FEMALE, "0905123456", null, null,
            IdType.CCCD, "048190001234", null, null, null);

        CreatePatientResponse response = patientService.importFromCsvRow(request, 2L, "RECEPTIONIST");

        assertThat(response.outcome()).isEqualTo(CreatePatientResponse.Outcome.REUSED_EXISTING);
        assertThat(response.patient().id()).isEqualTo(1L);
        verify(patientRepository, never()).save(any());
    }

    @Test
    void tinhHuong2_TaoHoSoTamVaGhiHangChoKhiGiayToKhacTen() {
        Patient existing = new Patient();
        existing.setId(1L);
        existing.setFullName("Lê Thị Hoa");
        existing.setNormalizedName("le thi hoa");
        existing.setDateOfBirth(LocalDate.of(1990, 5, 12));
        existing.setStatus(PatientStatus.ACTIVE);
        existing.setIdType(IdType.CCCD);
        existing.setIdNumber("048190001234");

        when(patientRepository.findByIdTypeAndIdNumberAndStatus(IdType.CCCD, "048190001234", PatientStatus.ACTIVE))
            .thenReturn(Optional.of(existing));
        when(matchScorer.score(any(), any())).thenReturn(new BigDecimal("80.00"));
        when(patientRepository.save(any(Patient.class))).thenAnswer(invocation -> {
            Patient p = invocation.getArgument(0);
            p.setId(2L);
            return p;
        });

        PatientRequest request = new PatientRequest(
            "Lê Văn Nam",
            LocalDate.of(1995, 3, 20),
            Gender.MALE,
            "0905999888",
            "nam@gmail.com",
            "Đà Nẵng",
            IdType.CCCD,
            "048190001234",
            null,
            null,
            null
        );

        CreatePatientResponse response = patientService.create(request, 5L, "PATIENT");

        assertThat(response.outcome()).isEqualTo(CreatePatientResponse.Outcome.CREATED_TEMPORARY);
        assertThat(response.duplicateQueued()).isTrue();
        assertThat(response.patient().id()).isEqualTo(2L);
        assertThat(response.patient().status()).isEqualTo(PatientStatus.TEMPORARY);

        ArgumentCaptor<DuplicateCandidate> candidateCaptor = ArgumentCaptor.forClass(DuplicateCandidate.class);
        verify(duplicateCandidateRepository).save(candidateCaptor.capture());
        DuplicateCandidate candidate = candidateCaptor.getValue();
        assertThat(candidate.getReason()).isEqualTo(DuplicateReason.SAME_ID_DIFFERENT_INFO);
        assertThat(candidate.getStatus()).isEqualTo(CandidateStatus.PENDING);
    }

    @Test
    void tinhHuong3_KhongGiayTo_TrungTenNgaySinhSdt_VaoHangCho() {
        Patient existing = new Patient();
        existing.setId(10L);
        existing.setFullName("Nguyễn Văn A");
        existing.setNormalizedName("nguyen van a");
        existing.setDateOfBirth(LocalDate.of(1992, 10, 15));
        existing.setPhone("0912345678");
        existing.setStatus(PatientStatus.ACTIVE);

        when(patientRepository.save(any(Patient.class))).thenAnswer(invocation -> {
            Patient p = invocation.getArgument(0);
            p.setId(20L);
            return p;
        });
        when(patientRepository.findByNormalizedNameAndDateOfBirthAndStatusNot("nguyen van a", LocalDate.of(1992, 10, 15), PatientStatus.MERGED))
            .thenReturn(List.of(existing));
        when(matchScorer.score(any(), any())).thenReturn(new BigDecimal("60.00"));

        PatientRequest request = new PatientRequest(
            "Nguyễn Văn A",
            LocalDate.of(1992, 10, 15),
            Gender.MALE,
            "0912345678",
            "nva@example.com",
            "Hà Nội",
            null,
            null,
            null,
            null,
            null
        );

        CreatePatientResponse response = patientService.create(request, 5L, "PATIENT");

        assertThat(response.outcome()).isEqualTo(CreatePatientResponse.Outcome.CREATED_TEMPORARY);
        assertThat(response.duplicateQueued()).isTrue();
        assertThat(response.patient().id()).isEqualTo(20L);
        verify(duplicateCandidateRepository).save(any(DuplicateCandidate.class));
    }

    @Test
    void tinhHuong3_KhongGiayTo_KhacSdt_KhongVaoHangCho() {
        Patient existing = new Patient();
        existing.setId(10L);
        existing.setFullName("Nguyễn Văn A");
        existing.setNormalizedName("nguyen van a");
        existing.setDateOfBirth(LocalDate.of(1992, 10, 15));
        existing.setPhone("0999999999");
        existing.setStatus(PatientStatus.ACTIVE);

        when(patientRepository.save(any(Patient.class))).thenAnswer(invocation -> {
            Patient p = invocation.getArgument(0);
            p.setId(20L);
            return p;
        });
        when(patientRepository.findByNormalizedNameAndDateOfBirthAndStatusNot("nguyen van a", LocalDate.of(1992, 10, 15), PatientStatus.MERGED))
            .thenReturn(List.of(existing));

        PatientRequest request = new PatientRequest(
            "Nguyễn Văn A",
            LocalDate.of(1992, 10, 15),
            Gender.MALE,
            "0912345678",
            "nva@example.com",
            "Hà Nội",
            null,
            null,
            null,
            null,
            null
        );

        CreatePatientResponse response = patientService.create(request, 5L, "PATIENT");

        assertThat(response.outcome()).isEqualTo(CreatePatientResponse.Outcome.CREATED_TEMPORARY);
        assertThat(response.duplicateQueued()).isFalse();
        verify(duplicateCandidateRepository, never()).save(any(DuplicateCandidate.class));
    }

    @Test
    void treDuoi14TuoiThieuNguoiGiamHo_BaoLoi400() {
        PatientRequest request = new PatientRequest(
            "Em Bé 5 Tuổi",
            LocalDate.now().minusYears(5),
            Gender.MALE,
            "0905123456",
            null,
            null,
            null,
            null,
            null,
            null,
            null
        );

        assertThatThrownBy(() -> patientService.create(request, 5L, "PATIENT"))
            .isInstanceOf(BusinessException.class)
            .hasFieldOrPropertyWithValue("status", HttpStatus.BAD_REQUEST)
            .hasFieldOrPropertyWithValue("code", "GUARDIAN_REQUIRED");
    }

    @Test
    void cccdKhongDu12So_BaoLoi400() {
        PatientRequest request = new PatientRequest(
            "Nguyễn Văn A",
            LocalDate.of(1990, 1, 1),
            Gender.MALE,
            "0905123456",
            null,
            null,
            IdType.CCCD,
            "12345",
            null,
            null,
            null
        );

        assertThatThrownBy(() -> patientService.create(request, 5L, "PATIENT"))
            .isInstanceOf(BusinessException.class)
            .hasFieldOrPropertyWithValue("status", HttpStatus.BAD_REQUEST)
            .hasFieldOrPropertyWithValue("code", "INVALID_ID_NUMBER");
    }

    @Test
    void tinhHuong4_BoSungGiayToMoiChuyenThanhActive() {
        Patient temporary = new Patient();
        temporary.setId(2L);
        temporary.setStatus(PatientStatus.TEMPORARY);

        when(patientRepository.findById(2L)).thenReturn(Optional.of(temporary));
        when(patientRepository.findByIdTypeAndIdNumberAndStatus(IdType.CCCD, "048190009999", PatientStatus.ACTIVE))
            .thenReturn(Optional.empty());
        when(patientRepository.save(any(Patient.class))).thenAnswer(i -> i.getArgument(0));

        AddIdentityRequest request = new AddIdentityRequest(IdType.CCCD, "048190009999");
        PatientResponse response = patientService.addIdentity(2L, request, 2L);

        assertThat(response.status()).isEqualTo(PatientStatus.ACTIVE);
        assertThat(response.idNumber()).isEqualTo("048190009999");
    }

    @Test
    void tinhHuong5_BoSungGiayToDaThuocHoSoKhacGiuTemporaryVaVaoHangCho() {
        Patient temporary = new Patient();
        temporary.setId(2L);
        temporary.setStatus(PatientStatus.TEMPORARY);

        Patient active = new Patient();
        active.setId(1L);
        active.setStatus(PatientStatus.ACTIVE);

        when(patientRepository.findById(2L)).thenReturn(Optional.of(temporary));
        when(patientRepository.findByIdTypeAndIdNumberAndStatus(IdType.CCCD, "048190001234", PatientStatus.ACTIVE))
            .thenReturn(Optional.of(active));
        when(patientRepository.save(any(Patient.class))).thenAnswer(i -> i.getArgument(0));

        AddIdentityRequest request = new AddIdentityRequest(IdType.CCCD, "048190001234");
        PatientResponse response = patientService.addIdentity(2L, request, 2L);

        assertThat(response.status()).isEqualTo(PatientStatus.TEMPORARY);
        verify(duplicateCandidateRepository).save(any(DuplicateCandidate.class));
    }

    @Test
    void update_HoSoMerged_BaoLoi409() {
        Patient merged = new Patient();
        merged.setId(3L);
        merged.setStatus(PatientStatus.MERGED);
        merged.setMergedIntoId(1L);
        merged.setOwnerAccountId(5L);

        when(patientRepository.findById(3L)).thenReturn(Optional.of(merged));

        PatientRequest req = new PatientRequest("Lê Văn Nam", LocalDate.of(1995, 3, 20), Gender.MALE, "0905123456", null, null, null, null, null, null, null);

        assertThatThrownBy(() -> patientService.update(3L, req, 5L, "PATIENT"))
            .isInstanceOf(BusinessException.class)
            .hasFieldOrPropertyWithValue("status", HttpStatus.CONFLICT)
            .hasFieldOrPropertyWithValue("code", "PATIENT_MERGED");
    }

    @Test
    void update_KhongPhaiChuHoSo_BaoLoi403() {
        Patient p = new Patient();
        p.setId(1L);
        p.setOwnerAccountId(5L);
        p.setStatus(PatientStatus.ACTIVE);

        when(patientRepository.findById(1L)).thenReturn(Optional.of(p));

        PatientRequest req = new PatientRequest("Lê Thị Hoa", LocalDate.of(1990, 5, 12), Gender.FEMALE, "0905123456", null, null, null, null, null, null, null);

        assertThatThrownBy(() -> patientService.update(1L, req, 99L, "PATIENT"))
            .isInstanceOf(BusinessException.class)
            .hasFieldOrPropertyWithValue("status", HttpStatus.FORBIDDEN)
            .hasFieldOrPropertyWithValue("code", "FORBIDDEN");
    }

    @Test
    void update_TreDuoi14KhongNguoiGiamHo_BaoLoi400() {
        Patient p = new Patient();
        p.setId(1L);
        p.setOwnerAccountId(5L);
        p.setStatus(PatientStatus.ACTIVE);

        when(patientRepository.findById(1L)).thenReturn(Optional.of(p));

        PatientRequest req = new PatientRequest("Em Bé", LocalDate.now().minusYears(8), Gender.MALE, "0905123456", null, null, null, null, null, null, null);

        assertThatThrownBy(() -> patientService.update(1L, req, 5L, "PATIENT"))
            .isInstanceOf(BusinessException.class)
            .hasFieldOrPropertyWithValue("status", HttpStatus.BAD_REQUEST)
            .hasFieldOrPropertyWithValue("code", "GUARDIAN_REQUIRED");
    }

    @Test
    void update_ThanhCongCapNhatThongTin() {
        Patient p = new Patient();
        p.setId(1L);
        p.setOwnerAccountId(5L);
        p.setStatus(PatientStatus.ACTIVE);
        p.setFullName("Lê Thị Hoa");

        when(patientRepository.findById(1L)).thenReturn(Optional.of(p));
        when(patientRepository.save(any(Patient.class))).thenAnswer(i -> i.getArgument(0));

        PatientRequest req = new PatientRequest("Lê Thị Hoa Mai", LocalDate.of(1990, 5, 12), Gender.FEMALE, "0905123456", "mai@example.com", "Đà Nẵng", null, null, null, null, null);

        PatientResponse res = patientService.update(1L, req, 5L, "PATIENT");

        assertThat(res.fullName()).isEqualTo("Lê Thị Hoa Mai");
        assertThat(res.email()).isEqualTo("mai@example.com");
    }

    @Test
    void get_KhongTimThay_BaoLoi404() {
        when(patientRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> patientService.get(999L, 5L, "PATIENT"))
            .isInstanceOf(BusinessException.class)
            .hasFieldOrPropertyWithValue("status", HttpStatus.NOT_FOUND)
            .hasFieldOrPropertyWithValue("code", "NOT_FOUND");
    }

    @Test
    void get_KhongPhaiChuHoSo_BaoLoi403() {
        Patient p = new Patient();
        p.setId(1L);
        p.setOwnerAccountId(5L);

        when(patientRepository.findById(1L)).thenReturn(Optional.of(p));

        assertThatThrownBy(() -> patientService.get(1L, 99L, "PATIENT"))
            .isInstanceOf(BusinessException.class)
            .hasFieldOrPropertyWithValue("status", HttpStatus.FORBIDDEN)
            .hasFieldOrPropertyWithValue("code", "FORBIDDEN");
    }

    @Test
    void get_NhanVienYTe_XemDuocMoiHoSo() {
        Patient p = new Patient();
        p.setId(1L);
        p.setOwnerAccountId(5L);
        p.setStatus(PatientStatus.ACTIVE);
        p.setFullName("Lê Thị Hoa");

        when(patientRepository.findById(1L)).thenReturn(Optional.of(p));

        PatientResponse res = patientService.get(1L, 99L, "RECEPTIONIST");
        assertThat(res.id()).isEqualTo(1L);
    }

    @Test
    void listMineVaFindSummaries() {
        Patient p1 = new Patient();
        p1.setId(1L);
        p1.setOwnerAccountId(5L);
        p1.setStatus(PatientStatus.ACTIVE);
        p1.setFullName("Lê Thị Hoa");
        p1.setEmail("hoa@gmail.com");

        when(patientRepository.findByOwnerAccountIdAndStatusNot(5L, PatientStatus.MERGED))
            .thenReturn(List.of(p1));
        when(patientRepository.findByIdIn(List.of(1L)))
            .thenReturn(List.of(p1));

        List<PatientResponse> mine = patientService.listMine(5L);
        assertThat(mine).hasSize(1);
        assertThat(mine.get(0).fullName()).isEqualTo("Lê Thị Hoa");

        List<PatientSummary> summaries = patientService.findSummaries(List.of(1L));
        assertThat(summaries).hasSize(1);
        assertThat(summaries.get(0).email()).isEqualTo("hoa@gmail.com");
    }
}
