package com.niranjankagri.checkout.dependency;

import java.net.URI;
import java.time.Duration;

/**
 * How the service talks to one dependency: where it is, and how long it may take.
 *
 * @param url            base URL
 * @param connectTimeout how long to wait for a TCP connection
 * @param timeout        how long to wait for the answer once the request is sent
 */
public record DependencySettings(URI url, Duration connectTimeout, Duration timeout) {
}
