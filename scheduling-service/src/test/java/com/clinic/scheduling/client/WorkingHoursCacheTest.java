package com.clinic.scheduling.client;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.web.client.RestClient;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// Dựng ProviderClient thật trong Spring (để @Cacheable / @CachePut / @CacheEvict có hiệu lực), chỉ giả lập lời gọi HTTP
@SpringJUnitConfig(WorkingHoursCacheTest.Config.class)
class WorkingHoursCacheTest {

    static final RestClient REST = mock(RestClient.class, RETURNS_DEEP_STUBS);

    @Configuration
    @EnableCaching
    static class Config {
        @Bean
        CacheManager cacheManager() {
            return new ConcurrentMapCacheManager(ProviderClient.WORKING_HOURS_CACHE);
        }

        @Bean
        ProviderClient providerClient() {
            RestClient.Builder builder = mock(RestClient.Builder.class);
            when(builder.baseUrl(anyString())).thenReturn(builder);
            when(builder.build()).thenReturn(REST);
            return new ProviderClient(builder);
        }

        @Bean
        WorkingHoursCacheEvictor evictor() {
            return new WorkingHoursCacheEvictor();
        }
    }

    @Autowired
    private ProviderClient providerClient;
    @Autowired
    private WorkingHoursCacheEvictor evictor;

    private final LocalDate day = LocalDate.now().plusDays(2);

    @BeforeEach
    void setUp() {
        evictor.evictAll();
        clearInvocations(REST);
        when(REST.get().uri(anyString(), any(), any()).retrieve().body(WorkingHours.class)).thenReturn(
            new WorkingHours(1L, day, List.of(new WorkingHours.Shift(3L, 7L, LocalTime.of(7, 30), LocalTime.of(11, 30), 20))));
        clearInvocations(REST);
    }

    private int providerCalls() {
        return (int) org.mockito.Mockito.mockingDetails(REST).getInvocations().stream()
            .filter(i -> i.getMethod().getName().equals("get")).count();
    }

    @Test
    void xemSlotLanHai_LayTuBoNhoDem_KhongGoiLaiProvider_P2_8() {
        providerClient.getWorkingHours(1L, day);
        providerClient.getWorkingHours(1L, day);

        assertThat(providerCalls()).isEqualTo(1);
    }

    @Test
    void sauMotChuKyXoaBoNhoDem_GoiLaiProviderDeLayCaMoi() {
        providerClient.getWorkingHours(1L, day);
        evictor.evictAll();
        providerClient.getWorkingHours(1L, day);

        assertThat(providerCalls()).isEqualTo(2);
    }

    @Test
    void giuCho_LuonGoiProviderLayCaMoiNhat_VaLamMoiBoNhoDem() {
        providerClient.getWorkingHours(1L, day);
        providerClient.getWorkingHoursFresh(1L, day);
        providerClient.getWorkingHours(1L, day);

        assertThat(providerCalls()).isEqualTo(2);
    }

    @Test
    void chuKyXoaBoNhoDemMacDinh30Giay() throws NoSuchMethodException {
        Scheduled scheduled = WorkingHoursCacheEvictor.class.getMethod("evictAll").getAnnotation(Scheduled.class);

        assertThat(scheduled.fixedRateString()).isEqualTo("${clinic.cache.working-hours-ttl:30s}");
    }
}
