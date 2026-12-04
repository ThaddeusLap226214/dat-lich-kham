package com.clinic.patient.patient;

import com.clinic.patient.common.BusinessException;
import com.clinic.patient.patient.dto.CreatePatientResponse;
import com.clinic.patient.patient.dto.CsvImportResultResponse;
import com.clinic.patient.patient.dto.CsvImportResultResponse.CsvImportRowResult;
import com.clinic.patient.patient.dto.PatientRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class PatientCsvImportService {

    private static final List<DateTimeFormatter> DATE_FORMATTERS = List.of(
        DateTimeFormatter.ISO_LOCAL_DATE,
        DateTimeFormatter.ofPattern("d/M/yyyy"),
        DateTimeFormatter.ofPattern("d-M-yyyy")
    );

    private final PatientService patientService;
    private final Validator validator;

    public PatientCsvImportService(PatientService patientService, Validator validator) {
        this.patientService = patientService;
        this.validator = validator;
    }

    public CsvImportResultResponse importCsv(MultipartFile file, Long accountId, String role) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "EMPTY_FILE", "Vui lòng chọn file CSV có dữ liệu");
        }

        List<String> lines = readNonEmptyLines(file);
        if (lines.size() < 2) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_CSV",
                "File CSV phải có dòng tiêu đề và ít nhất 1 dòng dữ liệu");
        }

        char delimiter = detectDelimiter(lines.get(0));
        List<String> headers = parseCsvLine(lines.get(0), delimiter);
        Map<String, Integer> colIndex = buildColumnIndex(headers);

        if (!colIndex.containsKey("fullName") || !colIndex.containsKey("dateOfBirth") || !colIndex.containsKey("gender")) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "MISSING_HEADERS",
                "File CSV thiếu cột bắt buộc (fullName, dateOfBirth, gender)");
        }

        int createdActiveCount = 0;
        int createdTemporaryCount = 0;
        int reusedCount = 0;
        int duplicateQueuedCount = 0;
        int errorCount = 0;
        List<CsvImportRowResult> rowResults = new ArrayList<>();

        for (int i = 1; i < lines.size(); i++) {
            int rowNumber = i + 1;
            List<String> values = parseCsvLine(lines.get(i), delimiter);
            String fullName = valueAt(values, colIndex.get("fullName"));
            String phone = valueAt(values, colIndex.get("phone"));
            String rawIdNumber = resolveRawIdNumber(values, colIndex);

            try {
                PatientRequest request = toPatientRequest(values, colIndex);
                Set<ConstraintViolation<PatientRequest>> violations = validator.validate(request);
                if (!violations.isEmpty()) {
                    String msg = violations.stream()
                        .map(v -> v.getPropertyPath() + " " + v.getMessage())
                        .collect(Collectors.joining("; "));
                    throw new IllegalArgumentException(msg);
                }

                CreatePatientResponse created = patientService.importFromCsvRow(request, accountId, role);
                switch (created.outcome()) {
                    case CREATED_ACTIVE -> createdActiveCount++;
                    case CREATED_TEMPORARY -> createdTemporaryCount++;
                    case REUSED_EXISTING -> reusedCount++;
                }
                if (created.duplicateQueued()) {
                    duplicateQueuedCount++;
                }

                String message = switch (created.outcome()) {
                    case REUSED_EXISTING -> "Tái sử dụng hồ sơ hiện có";
                    case CREATED_ACTIVE -> "Hồ sơ đã xác minh";
                    case CREATED_TEMPORARY -> created.duplicateQueued()
                        ? "Tạo hồ sơ tạm & phát hiện nghi trùng (đã đưa vào hàng chờ duyệt)"
                        : "Tạo hồ sơ tạm (chưa có giấy tờ)";
                };

                rowResults.add(new CsvImportRowResult(
                    rowNumber,
                    created.patient().fullName(),
                    created.patient().idNumber(),
                    created.patient().phone(),
                    created.outcome().name(),
                    created.duplicateQueued(),
                    created.patient().id(),
                    message
                ));
            } catch (BusinessException ex) {
                errorCount++;
                rowResults.add(new CsvImportRowResult(
                    rowNumber, fullName, rawIdNumber, phone, "ERROR", false, null, ex.getMessage()
                ));
            } catch (DataIntegrityViolationException ex) {
                errorCount++;
                rowResults.add(new CsvImportRowResult(
                    rowNumber, fullName, rawIdNumber, phone, "ERROR", false, null, "Dữ liệu trùng khóa hoặc không hợp lệ"
                ));
            } catch (Exception ex) {
                errorCount++;
                rowResults.add(new CsvImportRowResult(
                    rowNumber, fullName, rawIdNumber, phone, "ERROR", false, null, ex.getMessage()
                ));
            }
        }

        return new CsvImportResultResponse(
            lines.size() - 1,
            createdActiveCount,
            createdTemporaryCount,
            reusedCount,
            duplicateQueuedCount,
            errorCount,
            rowResults
        );
    }

    private PatientRequest toPatientRequest(List<String> values, Map<String, Integer> colIndex) {
        String fullName = required(values, colIndex.get("fullName"), "fullName");
        LocalDate dob = parseDate(required(values, colIndex.get("dateOfBirth"), "dateOfBirth"));
        Gender gender = parseGender(required(values, colIndex.get("gender"), "gender"));

        String phone = blankToNull(valueAt(values, colIndex.get("phone")));
        String email = blankToNull(valueAt(values, colIndex.get("email")));
        String address = blankToNull(valueAt(values, colIndex.get("address")));

        IdType idType = parseIdType(valueAt(values, colIndex.get("idType")));
        String idNumber = blankToNull(valueAt(values, colIndex.get("idNumber")));
        String nationalId = blankToNull(valueAt(values, colIndex.get("nationalId")));
        String bhyt = blankToNull(valueAt(values, colIndex.get("healthInsuranceNo")));

        if (idNumber == null && nationalId != null) {
            idType = IdType.CCCD;
            idNumber = nationalId;
        } else if (idNumber == null && bhyt != null) {
            idType = IdType.BHYT;
            idNumber = bhyt;
        } else if (idNumber != null && idType == null) {
            idType = IdType.CCCD;
        }

        String guardianName = blankToNull(valueAt(values, colIndex.get("guardianName")));
        String guardianPhone = blankToNull(valueAt(values, colIndex.get("guardianPhone")));
        String guardianRelation = blankToNull(valueAt(values, colIndex.get("guardianRelation")));

        return new PatientRequest(
            fullName, dob, gender, phone, email, address,
            idType, idNumber, guardianName, guardianPhone, guardianRelation
        );
    }

    private String resolveRawIdNumber(List<String> values, Map<String, Integer> colIndex) {
        String idNum = blankToNull(valueAt(values, colIndex.get("idNumber")));
        if (idNum != null) return idNum;
        String nationalId = blankToNull(valueAt(values, colIndex.get("nationalId")));
        if (nationalId != null) return nationalId;
        return blankToNull(valueAt(values, colIndex.get("healthInsuranceNo")));
    }

    private List<String> readNonEmptyLines(MultipartFile file) {
        List<String> lines = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            boolean first = true;
            while ((line = reader.readLine()) != null) {
                if (first) {
                    line = line.replace("\uFEFF", "");
                    first = false;
                }
                if (!line.isBlank()) {
                    lines.add(line);
                }
            }
        } catch (IOException ex) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "FILE_READ_ERROR", "Không đọc được nội dung file CSV");
        }
        return lines;
    }

    private char detectDelimiter(String headerLine) {
        int commas = headerLine.split(",", -1).length;
        int semicolons = headerLine.split(";", -1).length;
        return semicolons > commas ? ';' : ',';
    }

    private List<String> parseCsvLine(String line, char delimiter) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (ch == delimiter && !inQuotes) {
                result.add(current.toString().trim());
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }
        result.add(current.toString().trim());
        return result;
    }

    private Map<String, Integer> buildColumnIndex(List<String> headers) {
        Map<String, Integer> map = new HashMap<>();
        for (int i = 0; i < headers.size(); i++) {
            String key = normalizeHeader(headers.get(i));
            switch (key) {
                case "fullname", "hoten" -> map.put("fullName", i);
                case "dateofbirth", "dob", "ngaysinh" -> map.put("dateOfBirth", i);
                case "gender", "gioitinh" -> map.put("gender", i);
                case "phone", "phonenumber", "sdt", "sodienthoai" -> map.put("phone", i);
                case "email" -> map.put("email", i);
                case "address", "diachi" -> map.put("address", i);
                case "idtype", "loaigiayto" -> map.put("idType", i);
                case "idnumber", "sogiayto" -> map.put("idNumber", i);
                case "nationalid", "cccd", "cmnd" -> map.put("nationalId", i);
                case "healthinsuranceno", "bhyt", "sobhyt" -> map.put("healthInsuranceNo", i);
                case "guardianname", "nguoigiamho" -> map.put("guardianName", i);
                case "guardianphone", "sdtgiamho" -> map.put("guardianPhone", i);
                case "guardianrelation", "quanhegiamho" -> map.put("guardianRelation", i);
                default -> { /* bỏ qua cột mở rộng như localPatientCode */ }
            }
        }
        return map;
    }

    private String normalizeHeader(String h) {
        return NameNormalizer.normalize(h == null ? "" : h).replaceAll("[^a-z0-9]", "");
    }

    private String valueAt(List<String> values, Integer index) {
        if (index == null || index < 0 || index >= values.size()) {
            return null;
        }
        return values.get(index);
    }

    private String required(List<String> values, Integer index, String field) {
        String val = blankToNull(valueAt(values, index));
        if (val == null) {
            throw new IllegalArgumentException("Thiếu giá trị bắt buộc: " + field);
        }
        return val;
    }

    private String blankToNull(String val) {
        return val == null || val.isBlank() ? null : val.trim();
    }

    private LocalDate parseDate(String raw) {
        for (DateTimeFormatter fmt : DATE_FORMATTERS) {
            try {
                return LocalDate.parse(raw.trim(), fmt);
            } catch (DateTimeParseException ignored) {
            }
        }
        throw new IllegalArgumentException("Ngày sinh không đúng định dạng (hỗ trợ yyyy-MM-dd hoặc dd/MM/yyyy): " + raw);
    }

    private Gender parseGender(String raw) {
        String norm = NameNormalizer.normalize(raw).toUpperCase(Locale.ROOT);
        return switch (norm) {
            case "MALE", "M", "NAM" -> Gender.MALE;
            case "FEMALE", "F", "NU" -> Gender.FEMALE;
            case "OTHER", "O", "KHAC" -> Gender.OTHER;
            default -> throw new IllegalArgumentException("Giới tính không hợp lệ (MALE/FEMALE/OTHER): " + raw);
        };
    }

    private IdType parseIdType(String raw) {
        String val = blankToNull(raw);
        if (val == null) {
            return null;
        }
        try {
            return IdType.valueOf(val.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Loại giấy tờ không hợp lệ (CCCD/PASSPORT/BHYT): " + val);
        }
    }
}
