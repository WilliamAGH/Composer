package com.composerai.api.exception;

import static org.junit.jupiter.api.Assertions.*;

import ch.qos.logback.classic.Level;
import com.composerai.api.dto.ErrorResponse;
import com.composerai.api.testsupport.LogCapture;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.servlet.resource.NoResourceFoundException;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void handleResourceNotFound_nonApiRequestRethrows() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/favicon.ico");

        NoResourceFoundException ex =
                new NoResourceFoundException(HttpMethod.GET, request.getRequestURI(), request.getRequestURI());

        assertThrows(NoResourceFoundException.class, () -> handler.handleResourceNotFound(ex, request));
    }

    @Test
    void handleResourceNotFound_apiRequestReturnsJson() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/api/missing");

        NoResourceFoundException ex =
                new NoResourceFoundException(HttpMethod.GET, request.getRequestURI(), request.getRequestURI());

        var response = handler.handleResourceNotFound(ex, request);
        assertEquals(404, response.getStatusCode().value());
        assertNotNull(response.getBody());
        ErrorResponse body = response.getBody();
        assertEquals("not_found", body.error());
        assertEquals("/api/missing", body.path());
    }

    @Test
    void handleGenericException_nonApiRequestRethrows() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/apple-touch-icon-precomposed.png");
        RuntimeException ex = new RuntimeException("boom");

        assertThrows(RuntimeException.class, () -> handler.handleGenericException(ex, request));
    }

    @Test
    void handleGenericException_apiRequestReturnsJson() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/api/chat");
        RuntimeException ex = new RuntimeException("boom");

        try (LogCapture handlerLog = LogCapture.of(GlobalExceptionHandler.class)) {
            var response = handler.handleGenericException(ex, request);
            assertEquals(500, response.getStatusCode().value());
            assertEquals("internal_error", response.getBody().error());

            assertTrue(handlerLog.events(Level.ERROR).stream()
                    .anyMatch(event ->
                            "Unhandled exception for request to /api/chat".equals(event.getFormattedMessage())));
        }
    }
}
