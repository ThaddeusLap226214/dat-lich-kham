package com.clinic.gateway.web;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

// Lỗi do Gateway tự trả kèm mã nghiệp vụ riêng (trường error của ApiError), vd. PATIENT_NOT_OWNED
public class CodedStatusException extends ResponseStatusException {

    private final String code;

    public CodedStatusException(HttpStatus status, String code, String reason) {
        super(status, reason);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
