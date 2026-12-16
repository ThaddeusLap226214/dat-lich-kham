package com.clinic.scheduling.appointment;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import jakarta.persistence.EntityManager;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// Chạy truy vấn JPQL thật trên H2 trong bộ nhớ; bảng do Hibernate tạo từ entity, không dùng schema.sql của MySQL
@DataJpaTest(properties = {"spring.sql.init.mode=never", "spring.jpa.hibernate.ddl-auto=create-drop"})
class AppointmentRepositoryTest {

    private static final List<AppointmentStatus> ACTIVE = List.of(AppointmentStatus.HELD, AppointmentStatus.CONFIRMED);

    @Autowired
    private AppointmentRepository repository;

    @Autowired
    private EntityManager entityManager;

    private final LocalDateTime t0750 = LocalDateTime.of(2030, 1, 7, 7, 50);

    @BeforeEach
    void setUp() {
        repository.save(appointment(6L, t0750, t0750.plusMinutes(20), AppointmentStatus.CONFIRMED));
        repository.save(appointment(6L, t0750.plusHours(2), t0750.plusHours(2).plusMinutes(20), AppointmentStatus.CANCELLED));
    }

    private static Appointment appointment(Long patientId, LocalDateTime start, LocalDateTime end, AppointmentStatus status) {
        Appointment a = new Appointment();
        a.setPatientId(patientId);
        a.setDoctorId(1L);
        a.setBookedByAccountId(2L);
        a.setStartTime(start);
        a.setEndTime(end);
        a.setStatus(status);
        return a;
    }

    @Test
    void khoangNuaMo_SlotLienKeTruocVaSau_KhongTinhLaChongGio_CS12() {
        // lịch có sẵn [07:50, 08:10): slot [07:30, 07:50) và [08:10, 08:30) chỉ chạm mép
        assertThat(repository.findOverlappingForPatient(6L, ACTIVE, t0750.minusMinutes(20), t0750)).isEmpty();
        assertThat(repository.findOverlappingForPatient(6L, ACTIVE, t0750.plusMinutes(20), t0750.plusMinutes(40))).isEmpty();
    }

    @Test
    void khoangNuaMo_ChongMotPhutHoacTrungHan_TinhLaChongGio_CS12() {
        assertThat(repository.findOverlappingForPatient(6L, ACTIVE, t0750, t0750.plusMinutes(20))).hasSize(1);
        assertThat(repository.findOverlappingForPatient(6L, ACTIVE, t0750.plusMinutes(19), t0750.plusMinutes(39))).hasSize(1);
        // ca 30 phút của bác sĩ khác [07:40, 08:10) chồng lên lịch 20 phút
        assertThat(repository.findOverlappingForPatient(6L, ACTIVE, t0750.minusMinutes(10), t0750.plusMinutes(20))).hasSize(1);
    }

    @Test
    void lichDaHuyHoacCuaHoSoKhac_KhongTinhLaChongGio() {
        LocalDateTime cancelledStart = t0750.plusHours(2);
        assertThat(repository.findOverlappingForPatient(6L, ACTIVE, cancelledStart, cancelledStart.plusMinutes(20))).isEmpty();
        assertThat(repository.findOverlappingForPatient(7L, ACTIVE, t0750, t0750.plusMinutes(20))).isEmpty();
    }

    @Test
    void nhaChoQuaHan_ChiLichHeldDaQuaHanThanhExpired_CS02() {
        LocalDateTime now = LocalDateTime.of(2030, 1, 1, 9, 0);
        Appointment late = appointment(8L, t0750.plusDays(1), t0750.plusDays(1).plusMinutes(20), AppointmentStatus.HELD);
        late.setHoldExpiresAt(now.minusSeconds(1));
        Appointment fresh = appointment(9L, t0750.plusDays(2), t0750.plusDays(2).plusMinutes(20), AppointmentStatus.HELD);
        fresh.setHoldExpiresAt(now.plusMinutes(3));
        Long lateId = repository.save(late).getId();
        Long freshId = repository.save(fresh).getId();

        int changed = repository.expireHolds(now);

        assertThat(changed).isEqualTo(1);
        entityManager.clear();
        assertThat(repository.findById(lateId)).get().extracting(Appointment::getStatus).isEqualTo(AppointmentStatus.EXPIRED);
        assertThat(repository.findById(freshId)).get().extracting(Appointment::getStatus).isEqualTo(AppointmentStatus.HELD);
    }
}
