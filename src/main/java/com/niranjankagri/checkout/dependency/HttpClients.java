package com.niranjankagri.checkout.dependency;

import java.net.http.HttpClient;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Builds the RestClient for one dependency, with its own timeouts. */
public final class HttpClients {

    private HttpClients() {
    }

    /**
     * A client on the JDK HttpClient. HTTP/1.1 on purpose: each request is its own exchange on a
     * connection, which is what the network faults act on.
     */
    public static RestClient restClient(DependencySettings settings) {
        HttpClient http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(settings.connectTimeout())
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        // The read timeout of the factory is the JDK request timeout: from sending to the response headers
        factory.setReadTimeout(settings.timeout());
        return RestClient.builder().baseUrl(settings.url().toString()).requestFactory(factory).build();
    }
}
