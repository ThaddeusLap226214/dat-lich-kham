package com.clinic.scheduling.slot;

import com.clinic.scheduling.appointment.Appointment;
import com.clinic.scheduling.appointment.AppointmentRepository;
import com.clinic.scheduling.client.ProviderClient;
import com.clinic.scheduling.client.WorkingHours;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SlotServiceTest {

    @Mock
    private ProviderClient providerClient;
    @Mock
    private AppointmentRepository appointmentRepository;

    private SlotService slotService;

    private final LocalDate inFiveDays = LocalDate.now().plusDays(5);

    @BeforeEach
    void setUp() {
        slotService = new SlotService(providerClient, appointmentRepository, 30, 2);
    }

    private void givenShift(LocalDate date, LocalTime start, LocalTime end) {
        WorkingHours wh = new WorkingHours(1L, date, List.of(new WorkingHours.Shift(3L, 7L, start, end, 20)));
        when(providerClient.getWorkingHours(1L, date)).thenReturn(wh);
    }

    private void givenOccupied(LocalDateTime... starts) {
        List<Appointment> list = java.util.Arrays.stream(starts).map(s -> {
            Appointment a = new Appointment();
            a.setStartTime(s);
            return a;
        }).toList();
        when(appointmentRepository.findByDoctorIdAndStatusInAndStartTimeBetween(eq(1L), anyCollection(), any(), any()))
            .thenReturn(list);
    }

    @Test
    void catCaTheoSlot20Phut_BoPhanLeCuoiCa_CS11() {
        givenShift(inFiveDays, LocalTime.of(7, 30), LocalTime.of(8, 15));
        givenOccupied();

        List<SlotResponse> slots = slotService.findSlots(1L, inFiveDays, "RECEPTIONIST");

        assertThat(slots).extracting(s -> s.startTime().toLocalTime())
            .containsExactly(LocalTime.of(7, 30), LocalTime.of(7, 50));
        assertThat(slots.get(1).endTime().toLocalTime()).isEqualTo(LocalTime.of(8, 10));
        assertThat(slots).allMatch(SlotResponse::available);
        assertThat(slots.get(0).roomId()).isEqualTo(7L);
        assertThat(slots.get(0).workScheduleId()).isEqualTo(3L);
    }

    @Test
    void slotDaCoNguoiGiuHoacDat_KhongTrong() {
        givenShift(inFiveDays, LocalTime.of(7, 30), LocalTime.of(8, 30));
        givenOccupied(inFiveDays.atTime(7, 50));

        List<SlotResponse> slots = slotService.findSlots(1L, inFiveDays, "PATIENT");

        assertThat(slots).extracting(SlotResponse::available).containsExactly(true, false, true);
    }

    @Test
    void ngayQua30NgayTinhTuHomNay_MoiSlotKhongTrong_CS05() {
        LocalDate day31 = LocalDate.now().plusDays(31);
        givenShift(day31, LocalTime.of(7, 30), LocalTime.of(8, 30));
        givenOccupied();

        List<SlotResponse> slots = slotService.findSlots(1L, day31, "RECEPTIONIST");

        assertThat(slots).hasSize(3).noneMatch(SlotResponse::available);
    }

    @Test
    void ngayThu30_VanDatDuoc_CS05() {
        LocalDate day30 = LocalDate.now().plusDays(30);
        givenShift(day30, LocalTime.of(7, 30), LocalTime.of(8, 30));
        givenOccupied();

        assertThat(slotService.findSlots(1L, day30, "PATIENT")).allMatch(SlotResponse::available);
    }

    @Test
    void benhNhanKhongDatDuoiHaiGio_LeTanVanDatDuoc_CS06() {
        LocalDateTime start = LocalDateTime.now().plusMinutes(60).truncatedTo(ChronoUnit.MINUTES);
        LocalDateTime end = start.plusMinutes(40);
        assumeTrue(start.toLocalDate().equals(end.toLocalDate()), "ca thử không được vắt qua nửa đêm");
        givenShift(start.toLocalDate(), start.toLocalTime(), end.toLocalTime());
        givenOccupied();

        List<SlotResponse> patient = slotService.findSlots(1L, start.toLocalDate(), "PATIENT");
        List<SlotResponse> receptionist = slotService.findSlots(1L, start.toLocalDate(), "RECEPTIONIST");

        assertThat(patient).hasSize(2).noneMatch(SlotResponse::available);
        assertThat(receptionist).hasSize(2).allMatch(SlotResponse::available);
    }

    @Test
    void khachKhongVaiTro_nhuBenhNhan_CS06() {
        LocalDateTime start = LocalDateTime.now().plusMinutes(60).truncatedTo(ChronoUnit.MINUTES);
        LocalDateTime end = start.plusMinutes(40);
        assumeTrue(start.toLocalDate().equals(end.toLocalDate()), "ca thử không được vắt qua nửa đêm");
        givenShift(start.toLocalDate(), start.toLocalTime(), end.toLocalTime());
        givenOccupied();

        assertThat(slotService.findSlots(1L, start.toLocalDate(), null)).hasSize(2).noneMatch(SlotResponse::available);
    }

    @Test
    void slotDaQua_KhongTrong() {
        LocalDate yesterday = LocalDate.now().minusDays(1);
        givenShift(yesterday, LocalTime.of(7, 30), LocalTime.of(8, 30));
        givenOccupied();

        assertThat(slotService.findSlots(1L, yesterday, "RECEPTIONIST")).noneMatch(SlotResponse::available);
    }

    @Test
    void bacSiKhongCoCa_TraDanhSachRong() {
        when(providerClient.getWorkingHours(1L, inFiveDays)).thenReturn(new WorkingHours(1L, inFiveDays, List.of()));

        assertThat(slotService.findSlots(1L, inFiveDays, "PATIENT")).isEmpty();
    }
}
