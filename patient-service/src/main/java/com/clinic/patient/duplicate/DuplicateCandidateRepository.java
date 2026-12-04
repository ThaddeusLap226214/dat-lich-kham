package com.clinic.patient.duplicate;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface DuplicateCandidateRepository extends JpaRepository<DuplicateCandidate, Long> {

    @EntityGraph(attributePaths = {"patient", "candidatePatient"})
    Page<DuplicateCandidate> findByStatusOrderByCreatedAtDesc(CandidateStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"patient", "candidatePatient"})
    Page<DuplicateCandidate> findAllByOrderByCreatedAtDesc(Pageable pageable);

    long countByStatus(CandidateStatus status);

    boolean existsByPatientIdAndCandidatePatientId(Long patientId, Long candidatePatientId);

    @EntityGraph(attributePaths = {"patient", "candidatePatient"})
    @Query("SELECT dc FROM DuplicateCandidate dc WHERE dc.status = :status "
        + "AND (dc.patient.id = :patientId OR dc.candidatePatient.id = :patientId) "
        + "ORDER BY dc.createdAt DESC")
    List<DuplicateCandidate> findByStatusAndPatientInvolvement(@Param("status") CandidateStatus status,
                                                               @Param("patientId") Long patientId);

    @Query("SELECT dc.patient.id, dc.candidatePatient.id FROM DuplicateCandidate dc "
        + "WHERE dc.status = :status AND (dc.patient.id IN :patientIds OR dc.candidatePatient.id IN :patientIds)")
    List<Object[]> findPendingPairsForPatients(@Param("status") CandidateStatus status,
                                               @Param("patientIds") Collection<Long> patientIds);
}
