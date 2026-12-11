package edu.vishvaya.portal.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import java.io.ByteArrayOutputStream;
import java.io.ObjectOutputStream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegistrationCaptchaTest {
    @Test
    void challengeSurvivesSessionSerializationAndIsConsumedByAnIncorrectAnswer() throws Exception {
        var captcha = new RegistrationCaptcha();
        var session = new MockHttpSession();

        assertTrue(captcha.create(session).startsWith("data:image/png;base64,"));
        var saved = session.serializeState();
        try (var output = new ObjectOutputStream(new ByteArrayOutputStream())) {
            output.writeObject(saved);
        }

        var restored = new MockHttpSession();
        restored.deserializeState(saved);
        assertTrue(restored.getAttributeNames().hasMoreElements());
        assertFalse(captcha.consume(restored, "!"));
        assertFalse(restored.getAttributeNames().hasMoreElements());
    }
}
