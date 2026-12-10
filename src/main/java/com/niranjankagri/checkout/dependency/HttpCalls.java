package com.niranjankagri.checkout.dependency;

import java.io.IOException;
import java.net.ConnectException;
import java.net.http.HttpConnectTimeoutException;
import org.springframework.web.client.ResourceAccessException;

/** Turns a low-level HTTP failure into a {@link DependencyUnavailableException}. */
public final class HttpCalls {

    private HttpCalls() {
    }

    /**
     * Classifies an I/O failure of a call to {@code dependency}.
     *
     * <p>Only a failure to connect proves the request was never sent. Everything else (a timeout while
     * waiting for the answer, a reset or closed connection) may have happened after the dependency had
     * already done the work.
     */
    public static DependencyUnavailableException failure(String dependency, ResourceAccessException e) {
        Throwable cause = e.getCause() == null ? e : e.getCause();
        boolean notSent = cause instanceof ConnectException || cause instanceof HttpConnectTimeoutException;
        String kind = cause instanceof IOException ? cause.getClass().getSimpleName() : "I/O error";
        return new DependencyUnavailableException(dependency, !notSent, kind + ": " + cause.getMessage(), e);
    }

    /** A 5xx answer: the dependency itself says it failed. 503 promises nothing was done; others do not. */
    public static DependencyUnavailableException serverError(String dependency, int status) {
        return new DependencyUnavailableException(dependency, status != 503, "answered " + status, null);
    }
}
