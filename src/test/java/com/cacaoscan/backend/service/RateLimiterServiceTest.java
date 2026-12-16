package com.cacaoscan.backend.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RateLimiterServiceTest {

    @Mock private StringRedisTemplate redisTemplate;
    @Mock private ValueOperations<String, String> valueOps;

    private RateLimiterService service;

    @BeforeEach
    void setUp() {
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        service = new RateLimiterService(redisTemplate);
    }

    @Test
    void primeraSolicitud_permitidaYFijaVentana() {
        when(valueOps.increment("ratelimit:forgot:email:a@b.com")).thenReturn(1L);

        assertEquals(0, service.consume("forgot:email", " A@B.com ", 3, 3600));
        verify(redisTemplate).expire("ratelimit:forgot:email:a@b.com", 3600, TimeUnit.SECONDS);
    }

    @Test
    void dentroDelLimite_permitidaSinRenovarVentana() {
        when(valueOps.increment(anyString())).thenReturn(3L);

        assertEquals(0, service.consume("forgot:email", "a@b.com", 3, 3600));
        verify(redisTemplate, never()).expire(anyString(), anyLong(), any());
    }

    @Test
    void superaLimite_devuelveSegundosRestantes() {
        when(valueOps.increment(anyString())).thenReturn(4L);
        when(redisTemplate.getExpire("ratelimit:forgot:email:a@b.com", TimeUnit.SECONDS)).thenReturn(1200L);

        assertEquals(1200, service.consume("forgot:email", "a@b.com", 3, 3600));
    }

    @Test
    void superaLimiteSinExpiracion_reponeVentanaParaNoBloquearParaSiempre() {
        when(valueOps.increment(anyString())).thenReturn(10L);
        when(redisTemplate.getExpire(anyString(), eq(TimeUnit.SECONDS))).thenReturn(-1L);

        assertEquals(60, service.consume("refresh:ip", "1.2.3.4", 5, 60));
        verify(redisTemplate).expire("ratelimit:refresh:ip:1.2.3.4", 60, TimeUnit.SECONDS);
    }
}
