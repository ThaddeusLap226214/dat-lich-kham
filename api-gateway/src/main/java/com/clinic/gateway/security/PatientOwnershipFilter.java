package com.clinic.gateway.security;

import com.clinic.gateway.composite.PatientClient;
import com.clinic.gateway.composite.RemoteData;
import com.clinic.gateway.web.CodedStatusException;
import org.springframework.cloud.client.circuitbreaker.ReactiveCircuitBreakerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpRequestDecorator;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

// Bệnh nhân chỉ giữ chỗ / đổi hồ sơ cho hồ sơ thuộc tài khoản của mình (docs/03, API Scheduling hold và PATCH).
// Gateway hỏi Patient /mine rồi mới chuyển lệnh xuống Scheduling; lễ tân đặt hộ nên không kiểm
@Component
public class PatientOwnershipFilter implements WebFilter, Ordered {

    private static final String HOLD_PATH = "/api/v1/appointments/hold";
    private static final String APPOINTMENT_PREFIX = "/api/v1/appointments/";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final Long NOT_A_PROFILE = -1L;

    private final PatientClient patientClient;
    private final ReactiveCircuitBreakerFactory<?, ?> circuitBreakerFactory;

    public PatientOwnershipFilter(PatientClient patientClient, ReactiveCircuitBreakerFactory<?, ?> circuitBreakerFactory) {
        this.patientClient = patientClient;
        this.circuitBreakerFactory = circuitBreakerFactory;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getPath().pathWithinApplication().value();
        String accountId = request.getHeaders().getFirst(TokenAuthFilter.USER_ID);
        if (!"PATIENT".equals(request.getHeaders().getFirst(TokenAuthFilter.USER_ROLE)) || accountId == null
            || !isChecked(request.getMethod(), path)) {
            return chain.filter(exchange);
        }
        return DataBufferUtils.join(request.getBody())
            .map(buffer -> {
                byte[] bytes = new byte[buffer.readableByteCount()];
                buffer.read(bytes);
                DataBufferUtils.release(buffer);
                return bytes;
            })
            .defaultIfEmpty(new byte[0])
            .flatMap(bytes -> {
                ServerWebExchange replay = exchange.mutate().request(replayBody(exchange, bytes)).build();
                Long patientId = patientIdOf(bytes);
                if (patientId == null) {
                    return chain.filter(replay);
                }
                return ownedProfiles(Long.valueOf(accountId)).flatMap(owned -> {
                    if (!owned.contains(patientId)) {
                        return Mono.<Void>error(new CodedStatusException(HttpStatus.FORBIDDEN, "PATIENT_NOT_OWNED",
                            "Hồ sơ bệnh nhân này không thuộc tài khoản của bạn"));
                    }
                    return chain.filter(replay);
                });
            });
    }

    private static boolean isChecked(HttpMethod method, String path) {
        if (HttpMethod.POST.equals(method)) {
            return HOLD_PATH.equals(path);
        }
        return HttpMethod.PATCH.equals(method) && path.startsWith(APPOINTMENT_PREFIX)
            && path.indexOf('/', APPOINTMENT_PREFIX.length()) < 0;
    }

    // Patient lỗi thì không cho qua: trả 503
    private Mono<List<Long>> ownedProfiles(Long accountId) {
        Mono<List<Long>> call = patientClient.findMine(accountId).map(RemoteData.Patient::id).distinct().collectList();
        return circuitBreakerFactory.create("patient-ownership").run(call, error -> Mono.error(
            new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Patient không phản hồi")));
    }

    // Body không phải JSON hợp lệ hoặc không có patientId thì không kiểm, để Scheduling báo lỗi như thường
    private static Long patientIdOf(byte[] body) {
        if (body.length == 0) {
            return null;
        }
        JsonNode value;
        try {
            value = JSON.readTree(body).get("patientId");
        } catch (RuntimeException e) {
            return null;
        }
        if (value == null || value.isNull()) {
            return null;
        }
        if (value.isNumber()) {
            return value.longValue();
        }
        try {
            return Long.valueOf(value.asString().trim());
        } catch (NumberFormatException e) {
            return NOT_A_PROFILE;
        }
    }

    // Body chỉ đọc được một lần: đưa lại đúng các byte đã đọc cho bước chuyển tiếp
    private static ServerHttpRequest replayBody(ServerWebExchange exchange, byte[] bytes) {
        return new ServerHttpRequestDecorator(exchange.getRequest()) {
            @Override
            public Flux<DataBuffer> getBody() {
                return bytes.length == 0 ? Flux.empty()
                    : Flux.defer(() -> Flux.just(exchange.getResponse().bufferFactory().wrap(bytes)));
            }
        };
    }

    // Sau TokenAuthFilter (đã gắn X-User-*) và RateLimitFilter
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 4;
    }
}
