package com.musictransfer.security;

import com.musictransfer.config.AppProperties;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TokenEncryptionServiceTest {

    @Test
    void encryptsWithUniqueIvAndDetectsTampering() {
        AppProperties properties = new AppProperties();
        properties.getSecurity().setTokenEncryptionKey("MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=");
        TokenEncryptionService service = new TokenEncryptionService(properties);

        String cipher1 = service.encrypt("secret-spotify-access-token");
        String cipher2 = service.encrypt("secret-spotify-access-token");

        assertNotEquals(cipher1, cipher2);
        assertEquals("secret-spotify-access-token", service.decrypt(cipher1));
        assertEquals("secret-spotify-access-token", service.decrypt(cipher2));

        String tampered = cipher1.substring(0, cipher1.length() - 2) + "AA";
        assertThrows(IllegalStateException.class, () -> service.decrypt(tampered));
    }
}
