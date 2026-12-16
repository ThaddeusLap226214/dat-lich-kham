package com.clinic.scheduling.appointment;

import com.clinic.scheduling.appointment.dto.AppointmentResponse;
import com.clinic.scheduling.appointment.dto.HoldRequest;
import com.clinic.scheduling.client.ProviderClient;
import com.clinic.scheduling.client.WorkingHours;
import com.clinic.scheduling.common.BusinessException;
import com.clinic.scheduling.event.AppointmentEventPublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AppointmentServiceTest {

    @Mock
    private AppointmentRepository appointmentRepository;
    @Mock
    private ProviderClient providerClient;
    @Mock
    private AppointmentEventPublisher eventPublisher;

    private AppointmentService service;

    private final LocalDate day = LocalDate.now().plusDays(3);
    private final LocalDateTime slot0750 = day.atTime(7, 50);

    @BeforeEach
    void setUp() {
        // hold 5 phút · hủy trước 2 giờ · giữ tối đa 3 chỗ · 5 lịch sắp tới · đặt trước 30 ngày · bệnh nhân đặt trước 2 giờ
        service = new AppointmentService(appointmentRepository, providerClient, eventPublisher, 5, 2, 3, 5, 30, 2);
    }

    private void givenShift0730To0830() {
        WorkingHours wh = new WorkingHours(1L, day,
            List.of(new WorkingHours.Shift(3L, 7L, LocalTime.of(7, 30), LocalTime.of(8, 30), 20)));
        when(providerClient.getWorkingHoursFresh(1L, day)).thenReturn(wh);
    }

    private static void assertCode(Throwable t, HttpStatus status, String code) {
        assertThat(t).isInstanceOf(BusinessException.class);
        BusinessException ex = (BusinessException) t;
        assertThat(ex.getStatus()).isEqualTo(status);
        assertThat(ex.getCode()).isEqualTo(code);
    }

    private Appointment confirmed(LocalDateTime start, long bookedBy) {
        Appointment a = new Appointment();
        a.setId(20L);
        a.setPatientId(6L);
        a.setDoctorId(1L);
        a.setRoomId(7L);
        a.setBookedByAccountId(bookedBy);
        a.setStartTime(start);
        a.setEndTime(start.plusMinutes(20));
        a.setStatus(AppointmentStatus.CONFIRMED);
        return a;
    }

    // ---------- Giữ chỗ ----------

    @Test
    void hold_ThanhCong_TaoLichHeldHetHanSau5Phut() {
        givenShift0730To0830();
        when(appointmentRepository.saveAndFlush(any())).thenAnswer(i -> {
            Appointment a = i.getArgument(0);
            a.setId(30L);
            return a;
        });

        LocalDateTime before = LocalDateTime.now();
        AppointmentResponse r = service.hold(new HoldRequest(1L, 6L, slot0750, "Khám tổng quát"), 2L, "RECEPTIONIST");

        assertThat(r.status()).isEqualTo(AppointmentStatus.HELD);
        assertThat(r.endTime()).isEqualTo(day.atTime(8, 10));
        assertThat(r.roomId()).isEqualTo(7L);
        assertThat(r.workScheduleId()).isEqualTo(3L);
        assertThat(r.holdExpiresAt()).isBetween(before.plusMinutes(5), LocalDateTime.now().plusMinutes(5));
    }

    @Test
    void hold_HaiNguoiTranhMotSlot_NguoiSauNhan409SlotAlreadyHeld_CS01() {
        givenShift0730To0830();
        when(appointmentRepository.saveAndFlush(any()))
            .thenThrow(new DataIntegrityViolationException("Duplicate entry for key uk_appointments_slot_lock"));

        assertThatThrownBy(() -> service.hold(new HoldRequest(1L, 6L, slot0750, null), 2L, "RECEPTIONIST"))
            .satisfies(t -> assertCode(t, HttpStatus.CONFLICT, "SLOT_ALREADY_HELD"));
    }

    @Test
    void hold_HoSoDaCoLichChongGio_409PatientTimeConflict_KiemTrenKhoangStartDenEnd_CS12() {
        givenShift0730To0830();
        when(appointmentRepository.findOverlappingForPatient(eq(6L), anyCollection(), eq(slot0750), eq(day.atTime(8, 10))))
            .thenReturn(List.of(confirmed(slot0750, 2L)));

        assertThatThrownBy(() -> service.hold(new HoldRequest(1L, 6L, slot0750, null), 2L, "RECEPTIONIST"))
            .satisfies(t -> assertCode(t, HttpStatus.CONFLICT, "PATIENT_TIME_CONFLICT"));
        verify(appointmentRepository, never()).saveAndFlush(any());
    }

    @Test
    void hold_DangGiuDu3Cho_409TooManyHolds_CS03() {
        when(appointmentRepository.countByBookedByAccountIdAndStatus(5L, AppointmentStatus.HELD)).thenReturn(3);

        assertThatThrownBy(() -> service.hold(new HoldRequest(1L, 1L, slot0750, null), 5L, "PATIENT"))
            .satisfies(t -> assertCode(t, HttpStatus.CONFLICT, "TOO_MANY_HOLDS"));
        verifyNoInteractions(providerClient);
    }

    @Test
    void hold_HoSoDaCo5LichSapToi_409TooManyAppointments_CS04() {
        when(appointmentRepository.countByPatientIdAndStatusInAndStartTimeAfter(eq(1L), anyCollection(), any()))
            .thenReturn(5);

        assertThatThrownBy(() -> service.hold(new HoldRequest(1L, 1L, slot0750, null), 5L, "PATIENT"))
            .satisfies(t -> assertCode(t, HttpStatus.CONFLICT, "TOO_MANY_APPOINTMENTS"));
    }

    @Test
    void hold_QuaBaMuoiNgay_400TooFarInAdvance_CS05() {
        LocalDateTime far = LocalDate.now().plusDays(31).atTime(7, 30);

        assertThatThrownBy(() -> service.hold(new HoldRequest(1L, 1L, far, null), 2L, "RECEPTIONIST"))
            .satisfies(t -> assertCode(t, HttpStatus.BAD_REQUEST, "TOO_FAR_IN_ADVANCE"));
    }

    @Test
    void hold_BenhNhanDatDuoiHaiGio_400TooLateToBook_CS06() {
        LocalDateTime soon = LocalDateTime.now().plusMinutes(90);

        assertThatThrownBy(() -> service.hold(new HoldRequest(1L, 1L, soon, null), 5L, "PATIENT"))
            .satisfies(t -> assertCode(t, HttpStatus.BAD_REQUEST, "TOO_LATE_TO_BOOK"));
    }

    @Test
    void hold_GioKhongNamTrenLuoiSlot_400SlotNotInSchedule() {
        givenShift0730To0830();

        assertThatThrownBy(() -> service.hold(new HoldRequest(1L, 6L, day.atTime(7, 40), null), 2L, "RECEPTIONIST"))
            .satisfies(t -> assertCode(t, HttpStatus.BAD_REQUEST, "SLOT_NOT_IN_SCHEDULE"));
    }

    // ---------- Sửa khi đang giữ chỗ ----------

    private Appointment held(long bookedBy, LocalDateTime expires) {
        Appointment a = confirmed(slot0750, bookedBy);
        a.setStatus(AppointmentStatus.HELD);
        a.setHoldExpiresAt(expires);
        return a;
    }

    @Test
    void updateHeld_DoiHoSoVaLyDo_ThanhCong() {
        Appointment a = held(2L, LocalDateTime.now().plusMinutes(3));
        when(appointmentRepository.findById(20L)).thenReturn(Optional.of(a));
        when(appointmentRepository.save(a)).thenReturn(a);

        AppointmentResponse r = service.updateHeld(20L, new com.clinic.scheduling.appointment.dto.UpdateHeldRequest(9L, "Đau đầu"), 2L);

        assertThat(r.patientId()).isEqualTo(9L);
        assertThat(a.getReason()).isEqualTo("Đau đầu");
    }

    @Test
    void updateHeld_HoSoMoiDaCo5LichSapToi_409TooManyAppointments() {
        Appointment a = held(2L, LocalDateTime.now().plusMinutes(3));
        when(appointmentRepository.findById(20L)).thenReturn(Optional.of(a));
        when(appointmentRepository.countByPatientIdAndStatusInAndStartTimeAfter(eq(9L), anyCollection(), any())).thenReturn(5);

        assertThatThrownBy(() -> service.updateHeld(20L, new com.clinic.scheduling.appointment.dto.UpdateHeldRequest(9L, null), 2L))
            .satisfies(t -> assertCode(t, HttpStatus.CONFLICT, "TOO_MANY_APPOINTMENTS"));
    }

    @Test
    void updateHeld_HoSoMoiChongGio_409PatientTimeConflict() {
        Appointment a = held(2L, LocalDateTime.now().plusMinutes(3));
        when(appointmentRepository.findById(20L)).thenReturn(Optional.of(a));
        when(appointmentRepository.findOverlappingForPatient(eq(9L), anyCollection(), eq(slot0750), eq(slot0750.plusMinutes(20))))
            .thenReturn(List.of(confirmed(slot0750, 2L)));

        assertThatThrownBy(() -> service.updateHeld(20L, new com.clinic.scheduling.appointment.dto.UpdateHeldRequest(9L, null), 2L))
            .satisfies(t -> assertCode(t, HttpStatus.CONFLICT, "PATIENT_TIME_CONFLICT"));
    }

    @Test
    void updateHeld_QuaHan_409HoldExpired() {
        Appointment a = held(2L, LocalDateTime.now().minusSeconds(1));
        when(appointmentRepository.findById(20L)).thenReturn(Optional.of(a));

        assertThatThrownBy(() -> service.updateHeld(20L, new com.clinic.scheduling.appointment.dto.UpdateHeldRequest(null, "x"), 2L))
            .satisfies(t -> assertCode(t, HttpStatus.CONFLICT, "HOLD_EXPIRED"));
    }

    @Test
    void updateHeld_KhongPhaiHeld_409InvalidStatus() {
        when(appointmentRepository.findById(20L)).thenReturn(Optional.of(confirmed(slot0750, 2L)));

        assertThatThrownBy(() -> service.updateHeld(20L, new com.clinic.scheduling.appointment.dto.UpdateHeldRequest(null, "x"), 2L))
            .satisfies(t -> assertCode(t, HttpStatus.CONFLICT, "INVALID_STATUS"));
    }

    @Test
    void updateHeld_NguoiKhac_403() {
        when(appointmentRepository.findById(20L)).thenReturn(Optional.of(held(2L, LocalDateTime.now().plusMinutes(3))));

        assertThatThrownBy(() -> service.updateHeld(20L, new com.clinic.scheduling.appointment.dto.UpdateHeldRequest(null, "x"), 3L))
            .satisfies(t -> assertCode(t, HttpStatus.FORBIDDEN, "FORBIDDEN"));
    }

    // ---------- Xác nhận ----------

    @Test
    void confirm_QuaHanGiuCho_409HoldExpired_ChuyenExpiredKhongPhatSuKien_CS02() {
        Appointment a = confirmed(slot0750, 2L);
        a.setStatus(AppointmentStatus.HELD);
        a.setHoldExpiresAt(LocalDateTime.now().minusSeconds(1));
        when(appointmentRepository.findById(20L)).thenReturn(Optional.of(a));

        assertThatThrownBy(() -> service.confirm(20L, 2L))
            .satisfies(t -> assertCode(t, HttpStatus.CONFLICT, "HOLD_EXPIRED"));
        assertThat(a.getStatus()).isEqualTo(AppointmentStatus.EXPIRED);
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void confirm_TrongHan_ChuyenConfirmedVaPhatSuKien() {
        Appointment a = confirmed(slot0750, 2L);
        a.setStatus(AppointmentStatus.HELD);
        a.setHoldExpiresAt(LocalDateTime.now().plusMinutes(4));
        when(appointmentRepository.findById(20L)).thenReturn(Optional.of(a));
        when(appointmentRepository.save(a)).thenReturn(a);

        AppointmentResponse r = service.confirm(20L, 2L);

        assertThat(r.status()).isEqualTo(AppointmentStatus.CONFIRMED);
        assertThat(a.getHoldExpiresAt()).isNull();
        verify(eventPublisher).publishConfirmed(20L, 6L, 1L, 7L, slot0750, slot0750.plusMinutes(20), 2L);
    }

    @Test
    void confirm_KhongPhaiNguoiGiuCho_403() {
        Appointment a = confirmed(slot0750, 2L);
        a.setStatus(AppointmentStatus.HELD);
        when(appointmentRepository.findById(20L)).thenReturn(Optional.of(a));

        assertThatThrownBy(() -> service.confirm(20L, 5L))
            .satisfies(t -> assertCode(t, HttpStatus.FORBIDDEN, "FORBIDDEN"));
    }

    // ---------- Hủy (CS07, CS08) ----------

    @Test
    void cancel_BenhNhanHuyKhiConDuoiHaiGio_409TooLateToCancel_CS07() {
        Appointment a = confirmed(LocalDateTime.now().plusMinutes(90), 5L);
        when(appointmentRepository.findById(20L)).thenReturn(Optional.of(a));

        assertThatThrownBy(() -> service.cancel(20L, "ban viec", 5L, "PATIENT"))
            .satisfies(t -> assertCode(t, HttpStatus.CONFLICT, "TOO_LATE_TO_CANCEL"));
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void cancel_LeTanHuyTruocGioKham_ThanhCongVaPhatSuKien_CS07() {
        Appointment a = confirmed(LocalDateTime.now().plusMinutes(30), 5L);
        when(appointmentRepository.findById(20L)).thenReturn(Optional.of(a));
        when(appointmentRepository.save(a)).thenReturn(a);

        AppointmentResponse r = service.cancel(20L, "Bac si nghi", 2L, "RECEPTIONIST");

        assertThat(r.status()).isEqualTo(AppointmentStatus.CANCELLED);
        assertThat(a.getCancelledByAccountId()).isEqualTo(2L);
        verify(eventPublisher).publishCancelled(eq(20L), eq(6L), eq(1L), eq(7L), any(), any(), eq("Bac si nghi"), eq(2L));
    }

    @Test
    void cancel_BacSiKhongDuocHuy_403_CS08() {
        when(appointmentRepository.findById(20L)).thenReturn(Optional.of(confirmed(slot0750, 5L)));

        assertThatThrownBy(() -> service.cancel(20L, "x", 3L, "DOCTOR"))
            .satisfies(t -> assertCode(t, HttpStatus.FORBIDDEN, "FORBIDDEN"));
    }

    // ---------- Đã khám, không đến (CS09, CS10) ----------

    @Test
    void complete_TruocGioBatDau_409TooEarlyToComplete_CS09() {
        when(appointmentRepository.findById(20L)).thenReturn(Optional.of(confirmed(LocalDateTime.now().plusMinutes(10), 5L)));

        assertThatThrownBy(() -> service.complete(20L, 3L, 1L, "DOCTOR"))
            .satisfies(t -> assertCode(t, HttpStatus.CONFLICT, "TOO_EARLY_TO_COMPLETE"));
    }

    @Test
    void complete_TuGioBatDau_ThanhCompleted_CS09() {
        Appointment a = confirmed(LocalDateTime.now().minusMinutes(5), 5L);
        when(appointmentRepository.findById(20L)).thenReturn(Optional.of(a));
        when(appointmentRepository.save(a)).thenReturn(a);

        assertThat(service.complete(20L, 3L, 1L, "DOCTOR").status()).isEqualTo(AppointmentStatus.COMPLETED);
        assertThat(a.getCompletedByAccountId()).isEqualTo(3L);
    }

    @Test
    void complete_BacSiKhacDanhDau_403() {
        when(appointmentRepository.findById(20L)).thenReturn(Optional.of(confirmed(LocalDateTime.now().minusMinutes(5), 5L)));

        assertThatThrownBy(() -> service.complete(20L, 4L, 2L, "DOCTOR"))
            .satisfies(t -> assertCode(t, HttpStatus.FORBIDDEN, "FORBIDDEN"));
    }

    @Test
    void noShow_TruocGioBatDau_409TooEarlyForNoShow_CS10() {
        when(appointmentRepository.findById(20L)).thenReturn(Optional.of(confirmed(LocalDateTime.now().plusMinutes(10), 5L)));

        assertThatThrownBy(() -> service.noShow(20L, 2L, null, "RECEPTIONIST"))
            .satisfies(t -> assertCode(t, HttpStatus.CONFLICT, "TOO_EARLY_FOR_NO_SHOW"));
    }

    @Test
    void noShow_SauGioBatDau_ThanhNoShow_CS10() {
        Appointment a = confirmed(LocalDateTime.now().minusMinutes(25), 5L);
        when(appointmentRepository.findById(20L)).thenReturn(Optional.of(a));
        when(appointmentRepository.save(a)).thenReturn(a);

        assertThat(service.noShow(20L, 2L, null, "RECEPTIONIST").status()).isEqualTo(AppointmentStatus.NO_SHOW);
        assertThat(a.getNoShowByAccountId()).isEqualTo(2L);
    }
}
