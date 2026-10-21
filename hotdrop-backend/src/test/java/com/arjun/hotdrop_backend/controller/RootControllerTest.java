package com.arjun.hotdrop_backend.controller;

import io.github.bucket4j.redis.lettuce.cas.LettuceBasedProxyManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.data.redis.url=redis://localhost:6379"
})
class RootControllerTest {

    @MockitoBean
    private LettuceBasedProxyManager<byte[]> proxyManager;

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("GET / returns 200 OK with application name, status UP, and version")
    void testRootEndpoint_Get_Returns200WithExpectedJson() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.name").value("HotDrop API"))
                .andExpect(jsonPath("$.version").value("2.0"));
    }

    @Test
    @DisplayName("HEAD / returns 200 OK without a response body")
    void testRootEndpoint_Head_Returns200WithoutBody() throws Exception {
        mockMvc.perform(head("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(""));
    }

    @Test
    @DisplayName("GET /health returns 200 OK with status UP without authentication")
    void testHealthEndpoint_Get_Returns200WithStatusUp() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    @DisplayName("HEAD /health returns 200 OK without a response body without authentication")
    void testHealthEndpoint_Head_Returns200WithoutBody() throws Exception {
        mockMvc.perform(head("/health"))
                .andExpect(status().isOk())
                .andExpect(content().string(""));
    }
}
