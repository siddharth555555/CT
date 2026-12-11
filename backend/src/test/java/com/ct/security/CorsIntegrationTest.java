package com.ct.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The hosted frontend calls the API from another origin; only origins in app.cors.allowed-origins may. */
@SpringBootTest
@AutoConfigureMockMvc
class CorsIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void preflightFromAllowedOriginPasses() throws Exception {
        mvc.perform(options("/projects")
                        .header(HttpHeaders.ORIGIN, "https://ct.example.com")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization,content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://ct.example.com"));
    }

    @Test
    void wildcardPatternMatchesPreviewOrigin() throws Exception {
        mvc.perform(get("/health").header(HttpHeaders.ORIGIN, "https://ct-abc123.preview.example.com"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN,
                        "https://ct-abc123.preview.example.com"));
    }

    @Test
    void otherOriginIsRejected() throws Exception {
        mvc.perform(options("/projects")
                        .header(HttpHeaders.ORIGIN, "https://evil.example.org")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/health").header(HttpHeaders.ORIGIN, "https://evil.example.org"))
                .andExpect(status().isForbidden());
    }
}
