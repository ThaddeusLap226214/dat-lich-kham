package com.clinic.scheduling.event;

import com.clinic.scheduling.appointment.Appointment;
import com.clinic.scheduling.appointment.AppointmentRepository;
import com.clinic.scheduling.appointment.AppointmentStatus;
import com.clinic.scheduling.reassignment.PatientReassignment;
import com.clinic.scheduling.reassignment.PatientReassignmentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Ba repository được giả lập bằng bộ nhớ (Map / List) để chạy trọn chuỗi gộp → tách như trên database
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PatientEventHandlerTest {

    @Mock
    private ProcessedEventRepository processedEventRepository;
    @Mock
    private AppointmentRepository appointmentRepository;
    @Mock
    private PatientReassignmentRepository reassignmentRepository;

    private PatientEventHandler handler;

    private final Map<Long, Appointment> appointments = new HashMap<>();
    private final List<PatientReassignment> reassignments = new ArrayList<>();
    private final Set<String> processed = new HashSet<>();

    @BeforeEach
    void setUp() {
        handler = new PatientEventHandler(processedEventRepository, appointmentRepository, reassignmentRepository);

        // hồ sơ 3 có 2 lịch (1 đã khám, 1 sắp tới); hồ sơ 1 có 1 lịch riêng
        put(appointment(101L, 3L, AppointmentStatus.COMPLETED));
        put(appointment(102L, 3L, AppointmentStatus.CONFIRMED));
        put(appointment(103L, 1L, AppointmentStatus.CONFIRMED));

        when(processedEventRepository.existsById(anyString())).thenAnswer(i -> processed.contains(i.<String>getArgument(0)));
        when(processedEventRepository.save(any())).thenAnswer(i -> {
            processed.add(i.<ProcessedEvent>getArgument(0).getEventId());
            return i.getArgument(0);
        });
        when(appointmentRepository.findByPatientId(anyLong())).thenAnswer(i -> appointments.values().stream()
            .filter(a -> a.getPatientId().equals(i.<Long>getArgument(0))).toList());
        when(appointmentRepository.findById(anyLong())).thenAnswer(i -> Optional.ofNullable(appointments.get(i.<Long>getArgument(0))));
        when(appointmentRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(reassignmentRepository.save(any())).thenAnswer(i -> {
            PatientReassignment r = i.getArgument(0);
            if (!reassignments.contains(r)) {
                reassignments.add(r);
            }
            return r;
        });
        when(reassignmentRepository.findByMergeEventIdAndRevertedAtIsNull(anyString())).thenAnswer(i -> reassignments.stream()
            .filter(r -> r.getMergeEventId().equals(i.<String>getArgument(0)) && r.getRevertedAt() == null).toList());
    }

    private void put(Appointment a) {
        appointments.put(a.getId(), a);
    }

    private static Appointment appointment(Long id, Long patientId, AppointmentStatus status) {
        Appointment a = new Appointment();
        a.setId(id);
        a.setPatientId(patientId);
        a.setStatus(status);
        return a;
    }

    private static PatientEvent merged(String eventId, Long source, Long target) {
        return new PatientEvent(eventId, PatientEvent.PatientEventType.PATIENT_MERGED, LocalDateTime.now(),
            source, target, 11L, null, 2L);
    }

    private static PatientEvent unmerged(String eventId, String mergeEventId, Long source, Long target) {
        return new PatientEvent(eventId, PatientEvent.PatientEventType.PATIENT_UNMERGED, LocalDateTime.now(),
            source, target, 12L, mergeEventId, 2L);
    }

    private Long patientOf(Long appointmentId) {
        return appointments.get(appointmentId).getPatientId();
    }

    @Test
    void gopHoSo_ChuyenMoiLichCuaHoSoBiGopSangHoSoGiuLai_VaGhiNhatKyChuyen_CS14() {
        handler.handle(merged("ev-merge", 3L, 1L));

        assertThat(patientOf(101L)).isEqualTo(1L);
        assertThat(patientOf(102L)).isEqualTo(1L);
        assertThat(patientOf(103L)).isEqualTo(1L);
        assertThat(reassignments).hasSize(2)
            .allMatch(r -> r.getFromPatientId().equals(3L) && r.getToPatientId().equals(1L)
                && r.getMergeEventId().equals("ev-merge"));
        assertThat(processed).containsExactly("ev-merge");
    }

    @Test
    void gopRoiTach_TraLichVeDungHoSoCu_LichRiengCuaHoSoGiuLaiKhongBiDoi() {
        handler.handle(merged("ev-merge", 3L, 1L));
        handler.handle(unmerged("ev-unmerge", "ev-merge", 3L, 1L));

        assertThat(patientOf(101L)).isEqualTo(3L);
        assertThat(patientOf(102L)).isEqualTo(3L);
        assertThat(patientOf(103L)).isEqualTo(1L);
        assertThat(reassignments).allMatch(r -> r.getRevertedAt() != null);
    }

    @Test
    void suKienGopNhanLaiLanHai_BoQua_KhongChuyenLichHaiLan() {
        handler.handle(merged("ev-merge", 3L, 1L));
        handler.handle(merged("ev-merge", 3L, 1L));

        assertThat(reassignments).hasSize(2);
        verify(processedEventRepository, org.mockito.Mockito.times(1)).save(any());
    }

    @Test
    void suKienTachNhanLaiSauKhiDaTach_BoQua_KhongDoiLichLanNua() {
        handler.handle(merged("ev-merge", 3L, 1L));
        handler.handle(unmerged("ev-unmerge", "ev-merge", 3L, 1L));
        // lễ tân gộp lại lần nữa bằng một sự kiện mới, rồi sự kiện tách cũ bị gửi lại
        handler.handle(merged("ev-merge-2", 3L, 1L));
        handler.handle(unmerged("ev-unmerge", "ev-merge", 3L, 1L));

        assertThat(patientOf(101L)).isEqualTo(1L);
        assertThat(patientOf(102L)).isEqualTo(1L);
    }

    @Test
    void suKienDaXuLy_KhongDongVaoLichHen() {
        processed.add("ev-old");

        handler.handle(merged("ev-old", 3L, 1L));

        verify(appointmentRepository, never()).findByPatientId(anyLong());
        assertThat(patientOf(102L)).isEqualTo(3L);
    }
}
