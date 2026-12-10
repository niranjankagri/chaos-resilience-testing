package com.niranjankagri.checkout.dependency;

/**
 * A call to a dependency did not give an answer.
 *
 * <p>The important question after a failed call is not "what went wrong" but "could the other side have
 * done it anyway?". A refused connection or an open circuit breaker means the request never left: nothing
 * happened. A timeout or a connection lost while waiting for the response means the request may have been
 * processed and only the answer is missing. {@link #maybeProcessed()} carries that difference, and the
 * order flow treats the two cases differently.
 */
public class DependencyUnavailableException extends RuntimeException {

    private final String dependency;
    private final boolean maybeProcessed;

    public DependencyUnavailableException(String dependency, boolean maybeProcessed, String message, Throwable cause) {
        super(dependency + ": " + message, cause);
        this.dependency = dependency;
        this.maybeProcessed = maybeProcessed;
    }

    /** Which dependency failed: "inventory" or "payment". */
    public String dependency() {
        return dependency;
    }

    /** True when the request may have reached the dependency and been carried out. */
    public boolean maybeProcessed() {
        return maybeProcessed;
    }
}
