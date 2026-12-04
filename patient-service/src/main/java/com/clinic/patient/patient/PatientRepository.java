package com.clinic.patient.patient;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PatientRepository extends JpaRepository<Patient, Long>, JpaSpecificationExecutor<Patient> {

    Optional<Patient> findByIdTypeAndIdNumberAndStatus(IdType idType, String idNumber, PatientStatus status);

    List<Patient> findByNormalizedNameAndDateOfBirthAndStatusNot(String normalizedName, LocalDate dateOfBirth,
                                                                 PatientStatus status);

    List<Patient> findByOwnerAccountIdAndStatusNot(Long ownerAccountId, PatientStatus status);

    List<Patient> findByIdIn(Collection<Long> ids);

    List<Patient> findByMergedIntoIdOrderByCreatedAtDesc(Long mergedIntoId);

    @Query("SELECT p.mergedIntoId, COUNT(p) FROM Patient p WHERE p.mergedIntoId IN :masterIds GROUP BY p.mergedIntoId")
    List<Object[]> countMergedByMasterIds(@Param("masterIds") Collection<Long> masterIds);

    List<Patient> findByLinkMasterIdOrderByCreatedAtDesc(Long linkMasterId);

    Optional<Patient> findFirstByLinkMasterIdOrderByCreatedAtAsc(Long linkMasterId);

    @Query("SELECT p.linkMasterId, COUNT(p) FROM Patient p WHERE p.linkMasterId IN :masterIds GROUP BY p.linkMasterId")
    List<Object[]> countLinkedByMasterIds(@Param("masterIds") Collection<Long> masterIds);
}
