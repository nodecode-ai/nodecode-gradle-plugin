package ai.nodecode.gradle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EndpointSafetyTest {

    @Test
    void allowsHttpsAndLoopbackHttp() {
        assertEquals("https://api.nodecode.ai/v1", EndpointSafety.validateBaseUrl("https://api.nodecode.ai/v1/"));
        assertEquals("http://127.0.0.1:8080/v1", EndpointSafety.validateBaseUrl("http://127.0.0.1:8080/v1"));
        assertEquals("http://localhost:9000/v1", EndpointSafety.validateBaseUrl("http://localhost:9000/v1/"));
        assertEquals("http://[::1]:8080/v1", EndpointSafety.validateBaseUrl("http://[::1]:8080/v1"));
    }

    @Test
    void rejectsPlainHttpForRemoteHosts() {
        assertThrows(IllegalArgumentException.class, () -> EndpointSafety.validateBaseUrl("http://api.nodecode.ai/v1"));
        assertThrows(IllegalArgumentException.class, () -> EndpointSafety.validateBaseUrl("http://example.com/v1"));
        assertThrows(IllegalArgumentException.class, () -> EndpointSafety.validateBaseUrl("ftp://api.nodecode.ai/v1"));
        assertThrows(IllegalArgumentException.class, () -> EndpointSafety.validateBaseUrl("   "));
    }

    @Test
    void redactsBearerAndNodecodeKeys() {
        String raw = "Authorization: Bearer sk-nc-secret123456 failed with nc_abcdef987654 and sk-live999999";
        String redacted = EndpointSafety.redactSecrets(raw);
        assertFalse(redacted.contains("secret123456"));
        assertFalse(redacted.contains("abcdef987654"));
        assertFalse(redacted.contains("live999999"));
        assertTrue(redacted.contains("[REDACTED]"));
    }
}
