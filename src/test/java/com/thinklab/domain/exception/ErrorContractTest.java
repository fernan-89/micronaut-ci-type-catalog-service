package com.thinklab.domain.exception;

import com.thinklab.kit.web.GlobalExceptionHandler;
import io.micronaut.http.HttpHeaders;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ErrorContractTest {

    private GlobalExceptionHandler exceptionHandler;
    private HttpRequest<?> request;
    private HttpHeaders headers;

    @BeforeEach
    void setUp() {
        exceptionHandler = new GlobalExceptionHandler(List.of());
        request = Mockito.mock(HttpRequest.class);
        headers = Mockito.mock(HttpHeaders.class);
        Mockito.when(request.getPath()).thenReturn("/ci-type-catalog/v1/test");
        Mockito.when(request.getAttribute(Mockito.eq("traceId"), Mockito.eq(String.class))).thenReturn(Optional.empty());
        Mockito.when(request.getHeaders()).thenReturn(headers);
        Mockito.when(headers.get("X-Trace-Id")).thenReturn(null);
    }

    private Map<String, Object> assertProblem(HttpResponse<Map<String, Object>> response, HttpStatus status, String code) {
        assertNotNull(response);
        assertEquals(status, response.getStatus());
        Map<String, Object> body = response.body();
        assertNotNull(body);
        assertEquals(status.getCode(), body.get("status"));
        assertEquals(code, body.get("error_code"));
        assertEquals("/ci-type-catalog/v1/test", body.get("instance"));
        assertNotNull(body.get("timestamp"));
        assertNotNull(body.get("title"));
        assertNotNull(body.get("type"));
        return body;
    }

    @Test
    @DisplayName("TypeDefinitionNotFoundException maps to 404 with ERR-CTC-00404")
    void notFound() {
        UUID id = UUID.randomUUID();

        Map<String, Object> body = assertProblem(exceptionHandler.handle(request, new TypeDefinitionNotFoundException(id)),
                HttpStatus.NOT_FOUND, "ERR-CTC-00404");

        assertTrue(body.get("detail").toString().contains(id.toString()));
        assertEquals("https://api.thinklab.com/errors/err-ctc-00404", body.get("type"));
    }

    @Test
    @DisplayName("DuplicateTypeDefinitionException maps to 409 with ERR-CTC-00409")
    void conflict() {
        assertProblem(exceptionHandler.handle(request, new DuplicateTypeDefinitionException("dup")), HttpStatus.CONFLICT, "ERR-CTC-00409");
    }

    @Test
    @DisplayName("InvalidTypeDefinitionStatusException maps to 409 Conflict with ERR-CTC-00409 (AST-03)")
    void stateConflictIs409() {
        Map<String, Object> body = assertProblem(exceptionHandler.handle(request, new InvalidTypeDefinitionStatusException("Illegal transition")),
                HttpStatus.CONFLICT, "ERR-CTC-00409");

        assertEquals("Illegal transition", body.get("detail"));
    }

    @Test
    @DisplayName("InvalidJsonSchemaDefinitionException maps to 400 with ERR-CTC-00400 (malformed content, not a state conflict)")
    void malformedSchema() {
        assertProblem(exceptionHandler.handle(request,
                        new InvalidJsonSchemaDefinitionException("not valid JSON", new RuntimeException("cause"))),
                HttpStatus.BAD_REQUEST, "ERR-CTC-00400");
    }

    @Test
    @DisplayName("TypeDefinitionNotFoundException also accepts a message of its own")
    void withItsOwnMessage() {
        assertProblem(exceptionHandler.handle(request, new TypeDefinitionNotFoundException("x")), HttpStatus.NOT_FOUND, "ERR-CTC-00404");
    }
}
