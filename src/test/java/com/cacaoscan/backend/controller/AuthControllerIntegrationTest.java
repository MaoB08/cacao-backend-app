package com.cacaoscan.backend.controller;

import com.cacaoscan.backend.dto.*;
import com.cacaoscan.backend.security.JwtAuthenticationFilter;
import com.cacaoscan.backend.service.AuthService;
import com.cacaoscan.backend.service.RateLimiterService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.LockedException;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@AutoConfigureMockMvc(addFilters = false)
public class AuthControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private AuthService authService;

    @MockBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    // Por defecto el mock devuelve 0 = solicitud permitida.
    @MockBean
    private RateLimiterService rateLimiterService;

    @Test
    public void testLogin_Success() throws Exception {
        LoginRequest request = new LoginRequest();
        request.setEmail("test@cacao.com");
        request.setPassword("Password123");

        UserDto userDto = new UserDto(UUID.randomUUID(), "Test User", "test@cacao.com", com.cacaoscan.backend.model.Rol.AGRICULTOR);
        LoginResponse response = new LoginResponse("access", "refresh", userDto);

        when(authService.login(any(LoginRequest.class), anyString())).thenReturn(response);

        mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("access"))
                .andExpect(jsonPath("$.refreshToken").value("refresh"))
                .andExpect(jsonPath("$.user.email").value("test@cacao.com"));
    }

    @Test
    public void testLogin_BadCredentials() throws Exception {
        LoginRequest request = new LoginRequest();
        request.setEmail("test@cacao.com");
        request.setPassword("WrongPassword");

        when(authService.login(any(LoginRequest.class), anyString())).thenThrow(new BadCredentialsException("credenciales_invalidas"));

        mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("credenciales_invalidas"));
    }

    @Test
    public void testLogin_Locked() throws Exception {
        LoginRequest request = new LoginRequest();
        request.setEmail("test@cacao.com");
        request.setPassword("Password123");

        when(authService.login(any(LoginRequest.class), anyString())).thenThrow(new LockedException("300"));

        mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.error").value("cuenta_bloqueada"))
                .andExpect(jsonPath("$.retryAfter").value(300));
    }

    @Test
    public void testRegister_Conflict() throws Exception {
        RegisterRequest request = new RegisterRequest();
        request.setNombre("Test User");
        request.setEmail("test@cacao.com");
        request.setPassword("Password123");
        request.setTelefono("3102345678");
        request.setDepartamento("Norte de Santander");
        request.setMunicipio("Ocaña");

        when(authService.register(any(RegisterRequest.class))).thenThrow(new IllegalArgumentException("email_ya_registrado"));

        mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("email_ya_registrado"));
    }

    @Test
    public void testLogin_IgnoraXForwardedForFalsificado() throws Exception {
        LoginRequest request = new LoginRequest();
        request.setEmail("test@cacao.com");
        request.setPassword("Password123");
        UserDto userDto = new UserDto(UUID.randomUUID(), "Test User", "test@cacao.com", com.cacaoscan.backend.model.Rol.AGRICULTOR);
        when(authService.login(any(LoginRequest.class), anyString()))
                .thenReturn(new LoginResponse("access", "refresh", userDto));

        mockMvc.perform(post("/api/v1/auth/login")
                .header("X-Forwarded-For", "203.0.113.99")
                .with(req -> { req.setRemoteAddr("198.51.100.7"); return req; })
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk());

        // El bloqueo de intentos debe usar la IP de la conexión, no la cabecera que controla el cliente.
        verify(authService).login(any(LoginRequest.class), eq("198.51.100.7"));
    }

    @Test
    public void testRegister_LimiteExcedido_Devuelve429() throws Exception {
        RegisterRequest request = new RegisterRequest();
        request.setNombre("Test User");
        request.setPassword("Password123");
        request.setTelefono("3102345678");
        request.setDepartamento("Norte de Santander");
        request.setMunicipio("Ocaña");
        when(rateLimiterService.consume(eq("register:ip"), anyString(), anyInt(), anyLong())).thenReturn(120L);

        mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "120"))
                .andExpect(jsonPath("$.error").value("demasiadas_solicitudes"))
                .andExpect(jsonPath("$.retryAfter").value(120));

        verify(authService, never()).register(any(RegisterRequest.class));
    }

    @Test
    public void testForgotPassword_LimitePorEmail_Devuelve429() throws Exception {
        ForgotPasswordRequest request = new ForgotPasswordRequest();
        request.setEmail("victima@cacao.com");
        when(rateLimiterService.consume(eq("forgot:email"), eq("victima@cacao.com"), anyInt(), anyLong())).thenReturn(900L);

        mockMvc.perform(post("/api/v1/auth/forgot-password")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isTooManyRequests());

        verify(authService, never()).forgotPassword(any(ForgotPasswordRequest.class));
    }

    @Test
    public void testRefresh_LimiteExcedido_Devuelve429() throws Exception {
        RefreshTokenRequest request = new RefreshTokenRequest();
        request.setRefreshToken("cualquiera");
        when(rateLimiterService.consume(eq("refresh:ip"), anyString(), anyInt(), anyLong())).thenReturn(30L);

        mockMvc.perform(post("/api/v1/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isTooManyRequests());

        verify(authService, never()).refresh(any(RefreshTokenRequest.class));
    }
}
