package com.niranjankagri.checkout.dependency;

import com.niranjankagri.checkout.resilience.PolicySettings;
import java.net.URI;
import java.time.Duration;

/**
 * How the service talks to one dependency: where it is, and how long it may take.
 *
 * @param url            base URL
 * @param connectTimeout how long to wait for a TCP connection
 * @param timeout        how long to wait for the answer once the request is sent
 * @param policy         retry, circuit breaker and bulkhead
 */
public record DependencySettings(URI url, Duration connectTimeout, Duration timeout, PolicySettings policy) {
}
