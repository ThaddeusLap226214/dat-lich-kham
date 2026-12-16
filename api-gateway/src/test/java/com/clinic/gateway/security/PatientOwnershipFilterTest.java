package com.clinic.gateway.security;

import com.clinic.gateway.composite.PatientClient;
import com.clinic.gateway.composite.RemoteData;
import com.clinic.gateway.web.CodedStatusException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.client.circuitbreaker.ReactiveCircuitBreaker;
import org.springframework.cloud.client.circuitbreaker.ReactiveCircuitBreakerFactory;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SuppressWarnings({"unchecked", "rawtypes"})
class PatientOwnershipFilterTest {

    private static final String BODY = "{\"doctorId\":1,\"patientId\":7,\"startTime\":\"2026-12-20T08:00:00\",\"reason\":\"Đau răng\"}";

    private PatientClient patient;
    private PatientOwnershipFilter filter;
    private final AtomicReference<ServerWebExchange> reached = new AtomicReference<>();
    private final AtomicReference<String> forwardedBody = new AtomicReference<>();
    private final WebFilterChain chain = exchange -> {
        reached.set(exchange);
        return DataBufferUtils.join(exchange.getRequest().getBody())
            .map(b -> {
                String text = b.toString(StandardCharsets.UTF_8);
                DataBufferUtils.release(b);
                return text;
            })
            .defaultIfEmpty("")
            .doOnNext(forwardedBody::set)
            .then();
    };

    @BeforeEach
    void setUp() {
        patient = mock(PatientClient.class);
        ReactiveCircuitBreaker passThrough = new ReactiveCircuitBreaker() {
            @Override
            public <T> Mono<T> run(Mono<T> toRun, Function<Throwable, Mono<T>> fallback) {
                return toRun.onErrorResume(fallback);
            }

            @Override
            public <T> Flux<T> run(Flux<T> toRun, Function<Throwable, Flux<T>> fallback) {
                return toRun.onErrorResume(fallback);
            }
        };
        ReactiveCircuitBreakerFactory factory = mock(ReactiveCircuitBreakerFactory.class);
        when(factory.create(anyString())).thenReturn(passThrough);
        filter = new PatientOwnershipFilter(patient, factory);
    }

    private static RemoteData.Patient profile(long id) {
        return new RemoteData.Patient(id, "Hồ sơ " + id, null);
    }

    private MockServerWebExchange exchange(HttpMethod method, String uri, String role, String body) {
        MockServerHttpRequest.BodyBuilder builder = MockServerHttpRequest.method(method, uri)
            .header(TokenAuthFilter.USER_ID, "5").header(TokenAuthFilter.USER_ROLE, role)
            .contentType(MediaType.APPLICATION_JSON);
        return MockServerWebExchange.from(builder.body(body));
    }

    @Test
    void holdForOwnProfilePassesAndBodyIsForwardedIntact() {
        when(patient.findMine(5L)).thenReturn(Flux.just(profile(7), profile(8)));

        StepVerifier.create(filter.filter(exchange(HttpMethod.POST, "/api/v1/appointments/hold", "PATIENT", BODY), chain))
            .verifyComplete();

        assertThat(reached.get()).isNotNull();
        assertThat(forwardedBody.get()).isEqualTo(BODY);
    }

    @Test
    void holdForSomeoneElsesProfileIsForbiddenWithCode() {
        when(patient.findMine(5L)).thenReturn(Flux.just(profile(8)));

        StepVerifier.create(filter.filter(exchange(HttpMethod.POST, "/api/v1/appointments/hold", "PATIENT", BODY), chain))
            .expectErrorSatisfies(e -> {
                assertThat(e).isInstanceOf(CodedStatusException.class);
                assertThat(((CodedStatusException) e).code()).isEqualTo("PATIENT_NOT_OWNED");
                assertThat(((CodedStatusException) e).getStatusCode().value()).isEqualTo(403);
            })
            .verify();
        assertThat(reached.get()).isNull();
    }

    @Test
    void patchToSomeoneElsesProfileIsForbidden() {
        when(patient.findMine(5L)).thenReturn(Flux.just(profile(8)));

        StepVerifier.create(filter.filter(exchange(HttpMethod.PATCH, "/api/v1/appointments/12", "PATIENT", "{\"patientId\":7}"), chain))
            .expectError(CodedStatusException.class)
            .verify();
    }

    @Test
    void patientServiceFailureGives503() {
        when(patient.findMine(5L)).thenReturn(Flux.error(new RuntimeException("down")));

        StepVerifier.create(filter.filter(exchange(HttpMethod.POST, "/api/v1/appointments/hold", "PATIENT", BODY), chain))
            .expectErrorSatisfies(e -> {
                assertThat(e).isInstanceOf(ResponseStatusException.class);
                assertThat(((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
            })
            .verify();
        assertThat(reached.get()).isNull();
    }

    @Test
    void receptionistIsNotChecked() {
        StepVerifier.create(filter.filter(exchange(HttpMethod.POST, "/api/v1/appointments/hold", "RECEPTIONIST", BODY), chain))
            .verifyComplete();

        verify(patient, never()).findMine(anyLong());
        assertThat(forwardedBody.get()).isEqualTo(BODY);
    }

    @Test
    void patchWithoutPatientIdIsNotChecked() {
        String body = "{\"reason\":\"Đổi lý do\"}";
        StepVerifier.create(filter.filter(exchange(HttpMethod.PATCH, "/api/v1/appointments/12", "PATIENT", body), chain))
            .verifyComplete();

        verify(patient, never()).findMine(anyLong());
        assertThat(forwardedBody.get()).isEqualTo(body);
    }

    @Test
    void otherPathsAreNotChecked() {
        StepVerifier.create(filter.filter(exchange(HttpMethod.POST, "/api/v1/appointments/12/confirm", "PATIENT", BODY), chain))
            .verifyComplete();

        verify(patient, never()).findMine(anyLong());
    }
}
