package com.composerai.api.exception;

import static org.junit.jupiter.api.Assertions.*;

import ch.qos.logback.classic.Level;
import com.composerai.api.dto.ErrorResponse;
import com.composerai.api.testsupport.LogCapture;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;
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
    void handleResponseStatusException_badRequestReturnsRequestedStatusWithoutErrorLog() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/api/catalog-commands/execute");
        ResponseStatusException ex = new ResponseStatusException(HttpStatus.BAD_REQUEST, "commandKey is required");

        try (LogCapture handlerLog = LogCapture.of(GlobalExceptionHandler.class)) {
            var response = handler.handleResponseStatusException(ex, request);
            assertEquals(400, response.getStatusCode().value());
            ErrorResponse body = response.getBody();
            assertNotNull(body);
            assertEquals("bad_request", body.error());
            assertEquals("commandKey is required", body.message());
            assertEquals(400, body.status());
            assertEquals("/api/catalog-commands/execute", body.path());
            assertTrue(handlerLog.events(Level.ERROR).isEmpty());
        }
    }

    @Test
    void handleResponseStatusException_serverErrorLogsError() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/api/chat");
        ResponseStatusException ex =
                new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "upstream unavailable");

        try (LogCapture handlerLog = LogCapture.of(GlobalExceptionHandler.class)) {
            var response = handler.handleResponseStatusException(ex, request);
            assertEquals(503, response.getStatusCode().value());
            ErrorResponse body = response.getBody();
            assertNotNull(body);
            assertEquals("service_unavailable", body.error());
            assertEquals("upstream unavailable", body.message());
            assertFalse(handlerLog.events(Level.ERROR).isEmpty());
        }
    }

    @Test
    void handleResponseStatusException_withoutReasonUsesStatusPhrase() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/api/chat");
        ResponseStatusException ex = new ResponseStatusException(HttpStatus.NOT_FOUND);

        var response = handler.handleResponseStatusException(ex, request);
        assertEquals(404, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertEquals("not_found", response.getBody().error());
        assertEquals("Not Found", response.getBody().message());
    }

    @Test
    void handleGenericException_responseStatusExceptionReturnsItsStatus() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/api/test");
        ResponseStatusException ex = new ResponseStatusException(HttpStatus.BAD_REQUEST, "Custom message");

        try (LogCapture handlerLog = LogCapture.of(GlobalExceptionHandler.class)) {
            var response = handler.handleGenericException(ex, request);
            assertEquals(400, response.getStatusCode().value());
            assertNotNull(response.getBody());
            assertEquals("bad_request", response.getBody().error());
            assertEquals("Custom message", response.getBody().message());
            assertTrue(handlerLog.events(Level.ERROR).isEmpty());
        }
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
