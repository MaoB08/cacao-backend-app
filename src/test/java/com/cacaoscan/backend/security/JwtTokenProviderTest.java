package com.cacaoscan.backend.security;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtTokenProviderTest {

    @Test
    void rejectsMissingSecret() {
        JwtTokenProvider provider = new JwtTokenProvider();
        ReflectionTestUtils.setField(provider, "jwtSecret", " ");

        assertThrows(IllegalStateException.class, provider::validateSecret);
    }

    @Test
    void rejectsSecretShorterThan256Bits() {
        JwtTokenProvider provider = new JwtTokenProvider();
        ReflectionTestUtils.setField(provider, "jwtSecret", "short-secret");

        assertThrows(IllegalStateException.class, provider::validateSecret);
    }

    @Test
    void rejectsPreviouslyExposedExampleSecrets() {
        JwtTokenProvider provider = new JwtTokenProvider();
        ReflectionTestUtils.setField(provider, "jwtSecret",
                "cacaoscan_super_secret_jwt_key_that_is_at_least_256_bits_long_for_hmac_sha256");

        assertThrows(IllegalStateException.class, provider::validateSecret);

        ReflectionTestUtils.setField(provider, "jwtSecret",
                "9a67471b79e1b212356c9a3d4f828a2a89047fd20c9aa1b3c9f28d8b8e01de11");
        assertThrows(IllegalStateException.class, provider::validateSecret);

        ReflectionTestUtils.setField(provider, "jwtSecret",
                "cacaoscan_local_dev_jwt_secret_token_key_2026_min_32_chars");
        assertThrows(IllegalStateException.class, provider::validateSecret);
    }

    @Test
    void acceptsConfiguredSecretOfAtLeast256Bits() {
        JwtTokenProvider provider = new JwtTokenProvider();
        ReflectionTestUtils.setField(provider, "jwtSecret", "test-only-secret-with-at-least-256-bits-0123456789abcdef");

        assertDoesNotThrow(provider::validateSecret);
    }

    private JwtTokenProvider conClave(String clave, long duracionMs) {
        JwtTokenProvider provider = new JwtTokenProvider();
        ReflectionTestUtils.setField(provider, "jwtSecret", clave);
        ReflectionTestUtils.setField(provider, "jwtAccessExpirationMs", duracionMs);
        provider.validateSecret();
        return provider;
    }

    @Test
    void soloAceptaSesionesPropiasVigentesYSinManipular() {
        String clave = "test-only-secret-with-at-least-256-bits-0123456789abcdef";
        JwtTokenProvider provider = conClave(clave, 60_000);
        String token = provider.generateAccessTokenFromUsername("ana@cacao.test");

        assertTrue(provider.validateToken(token));
        assertEquals("ana@cacao.test", provider.getUsernameFromJwt(token));
        assertTrue(provider.getExpirationRemainingMs(token) > 0);

        String[] partes = token.split("\\.");
        String otro = provider.generateAccessTokenFromUsername("luis@cacao.test").split("\\.")[1];
        assertFalse(provider.validateToken(partes[0] + "." + otro + "." + partes[2]));
        assertFalse(provider.validateToken(conClave(clave, -1_000).generateAccessTokenFromUsername("ana@cacao.test")));
        assertFalse(provider.validateToken(conClave("otra-" + clave, 60_000).generateAccessTokenFromUsername("ana@cacao.test")));
        // "alg": "none" no exige firma
        assertFalse(provider.validateToken("eyJhbGciOiJub25lIn0." + partes[1] + "."));
    }

    @Test
    void muchasPeticionesALaVezNoMezclanSesiones() {
        JwtTokenProvider provider = conClave("test-only-secret-with-at-least-256-bits-0123456789abcdef", 60_000);
        assertTrue(java.util.stream.IntStream.range(0, 5_000).parallel().allMatch(i -> {
            String correo = "persona" + i + "@cacao.test";
            return correo.equals(provider.getUsernameFromJwt(provider.generateAccessTokenFromUsername(correo)));
        }));
    }
}
