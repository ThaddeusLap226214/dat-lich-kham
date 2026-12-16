package com.clinic.patient.master;

import com.clinic.patient.patient.IdType;
import com.clinic.patient.patient.PatientStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface PatientMasterRepository extends JpaRepository<PatientMaster, Long>, JpaSpecificationExecutor<PatientMaster> {

    Optional<PatientMaster> findFirstByIdTypeAndIdNumberAndStatus(IdType idType, String idNumber, PatientStatus status);

    List<PatientMaster> findByNormalizedNameAndDateOfBirthAndStatus(String normalizedName, LocalDate dateOfBirth,
                                                                    PatientStatus status);
}
