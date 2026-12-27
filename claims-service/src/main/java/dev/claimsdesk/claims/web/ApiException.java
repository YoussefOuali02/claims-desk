package dev.claimsdesk.claims.web;

import org.springframework.http.HttpStatus;

/** A request the service refuses, with the form field to blame when there is one. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String field;

    public ApiException(HttpStatus status, String detail, String field) {
        super(detail);
        this.status = status;
        this.field = field;
    }

    public static ApiException badRequest(String field, String detail) {
        return new ApiException(HttpStatus.BAD_REQUEST, detail, field);
    }

    public static ApiException notFound(String detail) {
        return new ApiException(HttpStatus.NOT_FOUND, detail, null);
    }

    public HttpStatus status() {
        return status;
    }

    public String field() {
        return field;
    }
}
