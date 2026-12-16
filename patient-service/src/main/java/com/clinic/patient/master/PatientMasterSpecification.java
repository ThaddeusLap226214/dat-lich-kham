package com.clinic.patient.master;

import com.clinic.patient.patient.NameNormalizer;
import com.clinic.patient.patient.PatientStatus;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class PatientMasterSpecification {

    private PatientMasterSpecification() {
    }

    public static Specification<PatientMaster> search(String keyword, PatientStatus status) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (keyword != null && !keyword.isBlank()) {
                String text = "%" + keyword.trim().toLowerCase(Locale.ROOT) + "%";
                String normalized = "%" + NameNormalizer.normalize(keyword) + "%";
                String compact = "%" + keyword.replaceAll("\\s+", "") + "%";
                predicates.add(cb.or(
                    cb.like(cb.lower(root.get("fullName")), text),
                    cb.like(root.get("normalizedName"), normalized),
                    cb.like(root.get("idNumber"), compact),
                    cb.like(root.get("phone"), compact),
                    cb.like(cb.lower(root.get("enterpriseId")), text)));
            }

            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
