package com.qc.template.service.impl;

import com.qc.template.config.IconifyConfig;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IconifyServiceTest {
    @Test
    void retriesIndividualKeywordsWhenCombinedSearchHasNoResults() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        List<String> queries = new ArrayList<>();
        server.createContext("/search", exchange -> {
            String query = exchange.getRequestURI().getRawQuery();
            queries.add(query);
            byte[] response = (query.contains("query=book&")
                    ? "{\"icons\":[\"mdi:book\"]}" : "{\"icons\":[]}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, response.length);
            try (var body = exchange.getResponseBody()) { body.write(response); }
        });
        server.start();
        try {
            IconifyConfig config = new IconifyConfig();
            config.setApiUrl("http://127.0.0.1:" + server.getAddress().getPort());
            String result = new IconifyService(config).searchImage("book clock graduation cap");

            assertTrue(result.contains("/mdi/book.svg"));
            assertEquals(2, queries.size());
            assertTrue(queries.get(0).contains("query=book+clock+graduation+cap"));
            assertTrue(queries.get(1).contains("query=book&"));
        } finally {
            server.stop(0);
        }
    }
}
