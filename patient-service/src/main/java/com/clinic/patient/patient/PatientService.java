package com.clinic.patient.patient;

import com.clinic.patient.common.BusinessException;
import com.clinic.patient.common.PageResponse;
import com.clinic.patient.duplicate.CandidateStatus;
import com.clinic.patient.duplicate.DuplicateCandidate;
import com.clinic.patient.duplicate.DuplicateCandidateRepository;
import com.clinic.patient.duplicate.DuplicateReason;
import com.clinic.patient.duplicate.MatchScorer;
import com.clinic.patient.master.PatientMaster;
import com.clinic.patient.master.PatientMasterRepository;
import com.clinic.patient.master.PatientMasterSpecification;
import com.clinic.patient.merge.MergeAction;
import com.clinic.patient.merge.MergeHistory;
import com.clinic.patient.merge.MergeHistoryRepository;
import com.clinic.patient.patient.dto.AddIdentityRequest;
import com.clinic.patient.patient.dto.CreatePatientResponse;
import com.clinic.patient.patient.dto.MasterHistoryItemResponse;
import com.clinic.patient.patient.dto.MasterPatientDetailResponse;
import com.clinic.patient.patient.dto.MasterPatientResponse;
import com.clinic.patient.patient.dto.PatientRequest;
import com.clinic.patient.patient.dto.PatientResponse;
import com.clinic.patient.patient.dto.PatientSummary;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class PatientService {

    private static final String ROLE_PATIENT = "PATIENT";

    private final PatientRepository patientRepository;
    private final PatientMasterRepository patientMasterRepository;
    private final DuplicateCandidateRepository duplicateCandidateRepository;
    private final MergeHistoryRepository mergeHistoryRepository;
    private final MatchScorer matchScorer;
    private final int guardianRequiredUnderAge;

    public PatientService(PatientRepository patientRepository,
                          PatientMasterRepository patientMasterRepository,
                          DuplicateCandidateRepository duplicateCandidateRepository,
                          MergeHistoryRepository mergeHistoryRepository,
                          MatchScorer matchScorer,
                          @Value("${patient.guardian-required-under-age:14}") int guardianRequiredUnderAge) {
        this.patientRepository = patientRepository;
        this.patientMasterRepository = patientMasterRepository;
        this.duplicateCandidateRepository = duplicateCandidateRepository;
        this.mergeHistoryRepository = mergeHistoryRepository;
        this.matchScorer = matchScorer;
        this.guardianRequiredUnderAge = guardianRequiredUnderAge;
    }

    @Transactional
    public CreatePatientResponse create(PatientRequest request, Long accountId, String role) {
        validateGuardian(request.dateOfBirth(), request.guardianName(), request.guardianPhone());
        validateIdentityNumber(request.idType(), request.idNumber());

        String phone = PhoneNormalizer.normalize(request.phone());
        String guardianPhone = PhoneNormalizer.normalize(request.guardianPhone());
        String normalizedName = NameNormalizer.normalize(request.fullName());
        String idNumber = request.idNumber() != null && !request.idNumber().isBlank()
            ? request.idNumber().trim()
            : null;

        Long ownerAccountId = ROLE_PATIENT.equalsIgnoreCase(role) ? accountId : null;
        Long matchedMasterId = resolveLinkMasterId(request.idType(), idNumber, normalizedName, request.dateOfBirth(), phone);

        if (request.idType() != null && idNumber != null) {
            Optional<Patient> activeExistingOpt = patientRepository.findByIdTypeAndIdNumberAndStatus(
                request.idType(), idNumber, PatientStatus.ACTIVE);

            if (activeExistingOpt.isPresent()) {
                Patient existing = activeExistingOpt.get();
                boolean sameName = existing.getNormalizedName().equals(normalizedName);
                boolean sameDob = existing.getDateOfBirth().equals(request.dateOfBirth());

                if (sameName && sameDob) {
                    // Tình huống 1: Dùng lại hồ sơ có sẵn (gắn linkMasterId nếu hồ sơ cũ chưa liên kết)
                    if (existing.getLinkMasterId() == null && matchedMasterId != null) {
                        existing.setLinkMasterId(matchedMasterId);
                        existing = patientRepository.save(existing);
                    }
                    return new CreatePatientResponse(
                        PatientResponse.from(existing),
                        CreatePatientResponse.Outcome.REUSED_EXISTING,
                        false
                    );
                } else {
                    // Tình huống 2: Giấy tờ đã thuộc hồ sơ ACTIVE khác thông tin -> Tạo hồ sơ TEMPORARY và ghi hàng chờ (chưa link hồ sơ gốc)
                    Patient patient = buildPatient(request, normalizedName, phone, guardianPhone, idNumber,
                        ownerAccountId, accountId, PatientStatus.TEMPORARY, null);
                    Patient saved = patientRepository.save(patient);

                    DuplicateCandidate candidate = new DuplicateCandidate();
                    candidate.setPatient(saved);
                    candidate.setCandidatePatient(existing);
                    candidate.setReason(DuplicateReason.SAME_ID_DIFFERENT_INFO);
                    candidate.setScore(matchScorer.score(saved, existing));
                    candidate.setStatus(CandidateStatus.PENDING);
                    duplicateCandidateRepository.save(candidate);

                    return new CreatePatientResponse(
                        PatientResponse.from(saved),
                        CreatePatientResponse.Outcome.CREATED_TEMPORARY,
                        true
                    );
                }
            } else {
                // Có giấy tờ và chưa thuộc hồ sơ ACTIVE nào -> Tạo hồ sơ ACTIVE (nếu chưa có hồ sơ gốc thì tạo mới)
                if (matchedMasterId == null) {
                    matchedMasterId = createMasterEntity(request, normalizedName, phone, idNumber).getId();
                }
                Patient patient = buildPatient(request, normalizedName, phone, guardianPhone, idNumber,
                    ownerAccountId, accountId, PatientStatus.ACTIVE, matchedMasterId);
                Patient saved = patientRepository.save(patient);

                return new CreatePatientResponse(
                    PatientResponse.from(saved),
                    CreatePatientResponse.Outcome.CREATED_ACTIVE,
                    false
                );
            }
        }

        // Tình huống 3: Không có giấy tờ -> Tạo hồ sơ TEMPORARY, kiểm tra trùng họ tên + ngày sinh + SĐT
        Patient patient = buildPatient(request, normalizedName, phone, guardianPhone, null,
            ownerAccountId, accountId, PatientStatus.TEMPORARY, null);
        Patient saved = patientRepository.save(patient);

        boolean duplicateQueued = false;
        List<Patient> sameNameDobList = patientRepository.findByNormalizedNameAndDateOfBirthAndStatusNot(
            normalizedName, request.dateOfBirth(), PatientStatus.MERGED);

        for (Patient existing : sameNameDobList) {
            if (!existing.getId().equals(saved.getId())) {
                if (phone != null && phone.equals(existing.getPhone())) {
                    DuplicateCandidate candidate = new DuplicateCandidate();
                    candidate.setPatient(saved);
                    candidate.setCandidatePatient(existing);
                    candidate.setReason(DuplicateReason.SAME_NAME_DOB_PHONE);
                    candidate.setScore(matchScorer.score(saved, existing));
                    candidate.setStatus(CandidateStatus.PENDING);
                    duplicateCandidateRepository.save(candidate);
                    duplicateQueued = true;
                }
            }
        }

        if (!duplicateQueued) {
            Long masterIdToLink = matchedMasterId != null
                ? matchedMasterId
                : createMasterEntity(request, normalizedName, phone, null).getId();
            saved.setLinkMasterId(masterIdToLink);
            saved = patientRepository.save(saved);
        }

        return new CreatePatientResponse(
            PatientResponse.from(saved),
            CreatePatientResponse.Outcome.CREATED_TEMPORARY,
            duplicateQueued
        );
    }

    // Dành riêng cho Import CSV: chỉ đối chiếu với bảng patient_masters (không quét bảng patients),
    // luôn tạo mới dòng trong patients và gắn linkMasterId về hồ sơ gốc tương ứng.
    @Transactional
    public CreatePatientResponse importFromCsvRow(PatientRequest request, Long accountId, String role) {
        validateGuardian(request.dateOfBirth(), request.guardianName(), request.guardianPhone());
        validateIdentityNumber(request.idType(), request.idNumber());

        String phone = PhoneNormalizer.normalize(request.phone());
        String guardianPhone = PhoneNormalizer.normalize(request.guardianPhone());
        String normalizedName = NameNormalizer.normalize(request.fullName());
        String idNumber = request.idNumber() != null && !request.idNumber().isBlank()
            ? request.idNumber().trim()
            : null;
        Long ownerAccountId = ROLE_PATIENT.equalsIgnoreCase(role) ? accountId : null;

        if (request.idType() != null && idNumber != null) {
            Optional<PatientMaster> masterOpt = patientMasterRepository
                .findFirstByIdTypeAndIdNumberAndStatus(request.idType(), idNumber, PatientStatus.ACTIVE);

            if (masterOpt.isPresent()) {
                PatientMaster master = masterOpt.get();
                boolean sameName = master.getNormalizedName().equals(normalizedName);
                boolean sameDob = master.getDateOfBirth().equals(request.dateOfBirth());

                if (sameName && sameDob) {
                    Patient saved = patientRepository.save(buildPatient(
                        request, normalizedName, phone, guardianPhone, idNumber,
                        ownerAccountId, accountId, PatientStatus.ACTIVE, master.getId()));
                    return new CreatePatientResponse(
                        PatientResponse.from(saved),
                        CreatePatientResponse.Outcome.CREATED_ACTIVE,
                        false
                    );
                } else {
                    // Nghi trùng giấy tờ với hồ sơ gốc -> đưa vào hàng chờ duyệt, chưa link cho đến khi bấm Gộp
                    Patient saved = patientRepository.save(buildPatient(
                        request, normalizedName, phone, guardianPhone, idNumber,
                        ownerAccountId, accountId, PatientStatus.TEMPORARY, null));
                    queueDuplicateAgainstMaster(saved, master.getId(), DuplicateReason.SAME_ID_DIFFERENT_INFO);
                    return new CreatePatientResponse(
                        PatientResponse.from(saved),
                        CreatePatientResponse.Outcome.CREATED_TEMPORARY,
                        true
                    );
                }
            } else {
                PatientMaster newMaster = createMasterEntity(request, normalizedName, phone, idNumber);
                Patient saved = patientRepository.save(buildPatient(
                    request, normalizedName, phone, guardianPhone, idNumber,
                    ownerAccountId, accountId, PatientStatus.ACTIVE, newMaster.getId()));
                return new CreatePatientResponse(
                    PatientResponse.from(saved),
                    CreatePatientResponse.Outcome.CREATED_ACTIVE,
                    false
                );
            }
        }

        List<PatientMaster> sameNameDobMasters = patientMasterRepository
            .findByNormalizedNameAndDateOfBirthAndStatus(normalizedName, request.dateOfBirth(), PatientStatus.ACTIVE);
        PatientMaster matchedMaster = null;
        for (PatientMaster m : sameNameDobMasters) {
            if (phone != null && phone.equals(m.getPhone())) {
                matchedMaster = m;
                break;
            }
        }

        if (matchedMaster != null) {
            // Nghi trùng tên + ngày sinh + SĐT với hồ sơ gốc -> đưa vào hàng chờ duyệt, chưa link cho đến khi bấm Gộp
            Patient saved = patientRepository.save(buildPatient(
                request, normalizedName, phone, guardianPhone, null,
                ownerAccountId, accountId, PatientStatus.TEMPORARY, null));
            queueDuplicateAgainstMaster(saved, matchedMaster.getId(), DuplicateReason.SAME_NAME_DOB_PHONE);
            return new CreatePatientResponse(
                PatientResponse.from(saved),
                CreatePatientResponse.Outcome.CREATED_TEMPORARY,
                true
            );
        }

        PatientMaster newMaster = createMasterEntity(request, normalizedName, phone, null);
        Patient saved = patientRepository.save(buildPatient(
            request, normalizedName, phone, guardianPhone, null,
            ownerAccountId, accountId, PatientStatus.TEMPORARY, newMaster.getId()));
        return new CreatePatientResponse(
            PatientResponse.from(saved),
            CreatePatientResponse.Outcome.CREATED_TEMPORARY,
            false
        );
    }

    private void queueDuplicateAgainstMaster(Patient saved, Long masterId, DuplicateReason reason) {
        patientRepository.findFirstByLinkMasterIdOrderByCreatedAtAsc(masterId)
            .filter(rep -> !rep.getId().equals(saved.getId()))
            .ifPresent(rep -> {
                DuplicateCandidate candidate = new DuplicateCandidate();
                candidate.setPatient(saved);
                candidate.setCandidatePatient(rep);
                candidate.setReason(reason);
                candidate.setScore(matchScorer.score(saved, rep));
                candidate.setStatus(CandidateStatus.PENDING);
                duplicateCandidateRepository.save(candidate);
            });
    }

    @Transactional(readOnly = true)
    public List<PatientResponse> listMine(Long accountId) {
        if (accountId == null) {
            return List.of();
        }
        return patientRepository.findByOwnerAccountIdAndStatusNot(accountId, PatientStatus.MERGED)
            .stream()
            .map(PatientResponse::from)
            .toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<PatientResponse> search(String keyword, PatientStatus status, int page, int size) {
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100),
            Sort.by(Sort.Direction.DESC, "createdAt"));
        return PageResponse.of(patientRepository.findAll(PatientSpecification.search(keyword, status), pageable),
            PatientResponse::from);
    }

    @Transactional(readOnly = true)
    public PageResponse<MasterPatientResponse> searchMasters(String keyword, PatientStatus status, int page, int size) {
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100),
            Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<PatientMaster> mastersPage = patientMasterRepository.findAll(
            PatientMasterSpecification.search(keyword, status), pageable);
        List<Long> masterIds = mastersPage.getContent().stream().map(PatientMaster::getId).toList();

        Map<Long, Long> linkedCounts = new HashMap<>();
        if (!masterIds.isEmpty()) {
            for (Object[] row : patientRepository.countLinkedByMasterIds(masterIds)) {
                linkedCounts.put((Long) row[0], (Long) row[1]);
            }
        }

        return PageResponse.of(mastersPage,
            m -> MasterPatientResponse.from(m, linkedCounts.getOrDefault(m.getId(), 0L)));
    }

    @Transactional(readOnly = true)
    public MasterPatientDetailResponse getMasterDetail(Long id) {
        PatientMaster master = patientMasterRepository.findById(id)
            .orElseThrow(() -> BusinessException.notFound("Hồ sơ gốc", id));

        List<Patient> linkedEntities = patientRepository.findByLinkMasterIdOrderByCreatedAtDesc(master.getId());
        List<PatientResponse> linkedPatients = linkedEntities.stream()
            .map(PatientResponse::from)
            .toList();

        List<MasterHistoryItemResponse> history = buildMasterHistory(master, linkedEntities);

        return new MasterPatientDetailResponse(
            MasterPatientResponse.from(master, linkedPatients.size()),
            linkedPatients,
            history
        );
    }

    @Transactional
    public MasterPatientResponse updateMaster(Long id, PatientRequest request) {
        PatientMaster master = patientMasterRepository.findById(id)
            .orElseThrow(() -> BusinessException.notFound("Hồ sơ gốc", id));
        validateIdentityNumber(request.idType(), request.idNumber());

        master.setFullName(request.fullName().trim());
        master.setNormalizedName(NameNormalizer.normalize(request.fullName()));
        master.setDateOfBirth(request.dateOfBirth());
        master.setGender(request.gender());
        master.setPhone(PhoneNormalizer.normalize(request.phone()));
        master.setEmail(request.email() != null && !request.email().isBlank() ? request.email().trim() : null);
        master.setAddress(request.address() != null && !request.address().isBlank() ? request.address().trim() : null);
        master.setIdType(request.idType());
        master.setIdNumber(request.idNumber() != null && !request.idNumber().isBlank() ? request.idNumber().trim() : null);

        PatientMaster saved = patientMasterRepository.save(master);
        long linkedCount = patientRepository.findByLinkMasterIdOrderByCreatedAtDesc(saved.getId()).size();
        return MasterPatientResponse.from(saved, linkedCount);
    }

    private List<MasterHistoryItemResponse> buildMasterHistory(PatientMaster master, List<Patient> linkedEntities) {
        List<MasterHistoryItemResponse> history = new ArrayList<>();

        if (master.getCreatedAt() != null) {
            history.add(new MasterHistoryItemResponse(
                "Khởi tạo hồ sơ gốc",
                "INITIAL",
                master.getCreatedAt(),
                "Hệ thống / Cán bộ tiếp nhận",
                "Khởi tạo hồ sơ gốc với mã định danh " + master.getEnterpriseId() + ".",
                "brand-primary"
            ));
        }

        if (master.getUpdatedAt() != null && master.getCreatedAt() != null
            && master.getUpdatedAt().isAfter(master.getCreatedAt().plusSeconds(2))) {
            history.add(new MasterHistoryItemResponse(
                "Cập nhật thông tin hồ sơ gốc",
                "MANUAL_EDIT",
                master.getUpdatedAt(),
                "Cán bộ y tế / Lễ tân",
                "Cập nhật thông tin hành chính của hồ sơ gốc " + master.getEnterpriseId() + ".",
                "brand-primary"
            ));
        }

        for (Patient p : linkedEntities) {
            String actor = p.getCreatedByAccountId() != null
                ? "Tài khoản #" + p.getCreatedByAccountId()
                : "Hệ thống";
            String statusText = p.getStatus() == PatientStatus.ACTIVE
                ? "Đã xác minh"
                : (p.getStatus() == PatientStatus.MERGED ? "Đã gộp" : "Hồ sơ tạm");
            history.add(new MasterHistoryItemResponse(
                "Liên kết hồ sơ bệnh nhân #" + p.getId(),
                "LINKED",
                p.getCreatedAt(),
                actor,
                String.format("Nạp hồ sơ %s (%s) và liên kết vào hồ sơ gốc %s.",
                    p.getFullName(), statusText, master.getEnterpriseId()),
                p.getStatus() == PatientStatus.ACTIVE ? "success-optimal" : "warning-high"
            ));
        }

        List<Long> linkedIds = linkedEntities.stream().map(Patient::getId).toList();
        if (!linkedIds.isEmpty()) {
            List<MergeHistory> mergeEvents = mergeHistoryRepository
                .findBySourcePatientIdInOrTargetPatientIdInOrderByPerformedAtDesc(linkedIds, linkedIds);
            for (MergeHistory mh : mergeEvents) {
                boolean isMerge = mh.getAction() == MergeAction.MERGE;
                String notePart = (mh.getNote() != null && !mh.getNote().isBlank())
                    ? " Ghi chú: " + mh.getNote()
                    : "";
                history.add(new MasterHistoryItemResponse(
                    isMerge ? "Gộp hồ sơ (Merge)" : "Tách hồ sơ (Unmerge)",
                    mh.getAction().name(),
                    mh.getPerformedAt(),
                    "Tài khoản #" + mh.getPerformedByAccountId(),
                    String.format("%s hồ sơ #%d → #%d.%s",
                        isMerge ? "Gộp" : "Tách", mh.getSourcePatientId(), mh.getTargetPatientId(), notePart),
                    isMerge ? "warning-high" : "error-optimal"
                ));
            }
        }

        history.sort(Comparator.comparing(MasterHistoryItemResponse::date,
            Comparator.nullsLast(Comparator.reverseOrder())));
        return history;
    }

    @Transactional
    public MasterPatientResponse createMaster(PatientRequest request) {
        validateIdentityNumber(request.idType(), request.idNumber());
        String phone = PhoneNormalizer.normalize(request.phone());
        String normalizedName = NameNormalizer.normalize(request.fullName());
        String idNumber = request.idNumber() != null && !request.idNumber().isBlank()
            ? request.idNumber().trim()
            : null;

        PatientMaster saved = createMasterEntity(request, normalizedName, phone, idNumber);
        return MasterPatientResponse.from(saved, 0L);
    }

    private PatientMaster createMasterEntity(PatientRequest request, String normalizedName,
                                             String phone, String idNumber) {
        PatientMaster master = new PatientMaster();
        master.setEnterpriseId("MPI-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        master.setFullName(request.fullName().trim());
        master.setNormalizedName(normalizedName);
        master.setDateOfBirth(request.dateOfBirth());
        master.setGender(request.gender());
        master.setPhone(phone);
        master.setEmail(request.email() != null && !request.email().isBlank() ? request.email().trim() : null);
        master.setAddress(request.address() != null && !request.address().isBlank() ? request.address().trim() : null);
        master.setIdType(request.idType());
        master.setIdNumber(idNumber);
        master.setStatus(PatientStatus.ACTIVE);
        return patientMasterRepository.save(master);
    }

    @Transactional
    public PatientResponse unlinkFromMaster(Long patientId) {
        Patient patient = findOrThrow(patientId);
        patient.setLinkMasterId(null);
        return PatientResponse.from(patientRepository.save(patient));
    }

    @Transactional(readOnly = true)
    public PatientResponse get(Long id, Long accountId, String role) {
        Patient patient = findOrThrow(id);
        checkOwner(patient, accountId, role);
        return PatientResponse.from(patient);
    }

    // Giấy tờ (idType, idNumber) trong request bị bỏ qua: đổi giấy tờ phải qua addIdentity để áp quy tắc chống trùng
    @Transactional
    public PatientResponse update(Long id, PatientRequest request, Long accountId, String role) {
        Patient patient = findOrThrow(id);
        checkOwner(patient, accountId, role);
        if (patient.getStatus() == PatientStatus.MERGED) {
            throw new BusinessException(HttpStatus.CONFLICT, "PATIENT_MERGED",
                "Hồ sơ đã gộp vào hồ sơ " + patient.getMergedIntoId() + ", sửa trên hồ sơ đó");
        }

        validateGuardian(request.dateOfBirth(), request.guardianName(), request.guardianPhone());

        patient.setFullName(request.fullName().trim());
        patient.setNormalizedName(NameNormalizer.normalize(request.fullName()));
        patient.setDateOfBirth(request.dateOfBirth());
        patient.setGender(request.gender());
        patient.setPhone(PhoneNormalizer.normalize(request.phone()));
        patient.setEmail(request.email() != null && !request.email().isBlank() ? request.email().trim() : null);
        patient.setAddress(request.address() != null && !request.address().isBlank() ? request.address().trim() : null);
        patient.setGuardianName(request.guardianName() != null && !request.guardianName().isBlank() ? request.guardianName().trim() : null);
        patient.setGuardianPhone(PhoneNormalizer.normalize(request.guardianPhone()));
        patient.setGuardianRelation(request.guardianRelation() != null && !request.guardianRelation().isBlank() ? request.guardianRelation().trim() : null);
        return PatientResponse.from(patientRepository.save(patient));
    }

    @Transactional
    public PatientResponse addIdentity(Long id, AddIdentityRequest request, Long accountId) {
        Patient patient = findOrThrow(id);
        if (patient.getStatus() != PatientStatus.TEMPORARY) {
            throw new BusinessException(HttpStatus.CONFLICT, "NOT_TEMPORARY", "Chỉ bổ sung giấy tờ cho hồ sơ tạm");
        }

        validateIdentityNumber(request.idType(), request.idNumber());
        String idNumber = request.idNumber().trim();

        Optional<Patient> activeExistingOpt = patientRepository.findByIdTypeAndIdNumberAndStatus(
            request.idType(), idNumber, PatientStatus.ACTIVE);

        if (activeExistingOpt.isEmpty()) {
            // Tình huống 4: Giấy tờ chưa thuộc ai -> Thành ACTIVE
            patient.setIdType(request.idType());
            patient.setIdNumber(idNumber);
            patient.setStatus(PatientStatus.ACTIVE);
            return PatientResponse.from(patientRepository.save(patient));
        } else {
            // Tình huống 5: Giấy tờ đã thuộc hồ sơ ACTIVE khác -> Giữ TEMPORARY, đưa vào hàng chờ
            Patient existing = activeExistingOpt.get();
            patient.setIdType(request.idType());
            patient.setIdNumber(idNumber);
            Patient saved = patientRepository.save(patient);

            if (!duplicateCandidateRepository.existsByPatientIdAndCandidatePatientId(saved.getId(), existing.getId())) {
                DuplicateCandidate candidate = new DuplicateCandidate();
                candidate.setPatient(saved);
                candidate.setCandidatePatient(existing);
                candidate.setReason(DuplicateReason.ID_ADDED_BELONGS_TO_OTHER);
                candidate.setScore(matchScorer.score(saved, existing));
                candidate.setStatus(CandidateStatus.PENDING);
                duplicateCandidateRepository.save(candidate);
            }

            return PatientResponse.from(saved);
        }
    }

    @Transactional(readOnly = true)
    public List<PatientSummary> findSummaries(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return patientRepository.findByIdIn(ids)
            .stream()
            .map(PatientSummary::from)
            .toList();
    }

    private Patient findOrThrow(Long id) {
        return patientRepository.findById(id).orElseThrow(() -> BusinessException.notFound("Hồ sơ bệnh nhân", id));
    }

    private void validateGuardian(LocalDate dateOfBirth, String guardianName, String guardianPhone) {
        if (dateOfBirth != null) {
            int age = Period.between(dateOfBirth, LocalDate.now()).getYears();
            if (age < guardianRequiredUnderAge) {
                if (guardianName == null || guardianName.isBlank()
                    || guardianPhone == null || guardianPhone.isBlank()) {
                    throw new BusinessException(HttpStatus.BAD_REQUEST, "GUARDIAN_REQUIRED",
                        "Bệnh nhân dưới " + guardianRequiredUnderAge + " tuổi bắt buộc có thông tin người giám hộ");
                }
            }
        }
    }

    private void validateIdentityNumber(IdType idType, String idNumber) {
        if (idType == IdType.CCCD) {
            if (idNumber == null || !idNumber.trim().matches("^\\d{12}$")) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_ID_NUMBER", "Số CCCD phải gồm đúng 12 chữ số");
            }
        }
    }

    private Long resolveLinkMasterId(IdType idType, String idNumber, String normalizedName,
                                     LocalDate dateOfBirth, String phone) {
        if (idType != null && idNumber != null) {
            Optional<PatientMaster> byIdentity = patientMasterRepository
                .findFirstByIdTypeAndIdNumberAndStatus(idType, idNumber, PatientStatus.ACTIVE);
            if (byIdentity.isPresent()) {
                return byIdentity.get().getId();
            }
        }

        if (normalizedName != null && dateOfBirth != null) {
            List<PatientMaster> sameNameDob = patientMasterRepository
                .findByNormalizedNameAndDateOfBirthAndStatus(normalizedName, dateOfBirth, PatientStatus.ACTIVE);
            for (PatientMaster master : sameNameDob) {
                if (phone != null && phone.equals(master.getPhone())) {
                    return master.getId();
                }
            }
        }
        return null;
    }

    private Patient buildPatient(PatientRequest request, String normalizedName, String phone, String guardianPhone,
                                 String idNumber, Long ownerAccountId, Long createdByAccountId, PatientStatus status,
                                 Long linkMasterId) {
        Patient p = new Patient();
        p.setOwnerAccountId(ownerAccountId);
        p.setCreatedByAccountId(createdByAccountId);
        p.setFullName(request.fullName().trim());
        p.setNormalizedName(normalizedName);
        p.setDateOfBirth(request.dateOfBirth());
        p.setGender(request.gender());
        p.setPhone(phone);
        p.setEmail(request.email() != null && !request.email().isBlank() ? request.email().trim() : null);
        p.setAddress(request.address() != null && !request.address().isBlank() ? request.address().trim() : null);
        p.setIdType(request.idType());
        p.setIdNumber(idNumber);
        p.setGuardianName(request.guardianName() != null && !request.guardianName().isBlank() ? request.guardianName().trim() : null);
        p.setGuardianPhone(guardianPhone);
        p.setGuardianRelation(request.guardianRelation() != null && !request.guardianRelation().isBlank() ? request.guardianRelation().trim() : null);
        p.setStatus(status);
        p.setLinkMasterId(linkMasterId);
        return p;
    }

    // PATIENT chỉ đụng được hồ sơ mình quản lý; lễ tân, bác sĩ được xem mọi hồ sơ
    private static void checkOwner(Patient patient, Long accountId, String role) {
        if (ROLE_PATIENT.equalsIgnoreCase(role) && (accountId == null || !accountId.equals(patient.getOwnerAccountId()))) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Không có quyền với hồ sơ này");
        }
    }
}
