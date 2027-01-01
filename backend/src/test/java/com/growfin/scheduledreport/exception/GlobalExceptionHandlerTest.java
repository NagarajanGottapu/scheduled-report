package com.growfin.scheduledreport.exception;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
    private final MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/reports");

    @Test
    void handlesAllConfiguredExceptionTypes() {
        assertThat(handler.handleBadRequest(new BadRequestException("bad"), req).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(handler.handleBadRequest(new BadRequestException("bad", Map.of("name", "req")), req).getBody().fieldErrors())
                .containsEntry("name", "req");

        assertThat(handler.handleUnreadable(
                new HttpMessageNotReadableException("bad json", new MockHttpInputMessage(new byte[0])), req).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        assertThat(handler.handleTypeMismatch(
                new MethodArgumentTypeMismatchException("abc", Long.class, "id", null, null), req).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        assertThat(handler.handleNotFound(new ResourceNotFoundException("missing"), req).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(handler.handleConflict(new ConflictException("conflict"), req).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
        assertThat(handler.handleBadCredentials(new BadCredentialsException("bad"), req).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(handler.handleAccessDenied(new AccessDeniedException("denied"), req).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(handler.handleUnexpected(new RuntimeException("boom"), req).getStatusCode())
                .isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);

        @SuppressWarnings("unchecked")
        ConstraintViolation<Object> violation = mock(ConstraintViolation.class);
        Path path = mock(Path.class);
        when(path.toString()).thenReturn("field");
        when(violation.getPropertyPath()).thenReturn(path);
        when(violation.getMessage()).thenReturn("must not be null");
        assertThat(handler.handleConstraint(new ConstraintViolationException(Set.of(violation)), req).getBody().fieldErrors())
                .containsEntry("field", "must not be null");
    }
}
