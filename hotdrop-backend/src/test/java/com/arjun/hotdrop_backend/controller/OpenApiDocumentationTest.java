package com.arjun.hotdrop_backend.controller;

import io.github.bucket4j.redis.lettuce.cas.LettuceBasedProxyManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.data.redis.url=redis://localhost:6379"
})
class OpenApiDocumentationTest {

    @MockitoBean
    private LettuceBasedProxyManager<byte[]> proxyManager;

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("Verify OpenAPI docs for profile update endpoints and multipart schema")
    void testProfileUpdateOpenApiDocs() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                // Verify /users/update-profile PUT exists and has NO path parameter for userIdFromParams
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.paths['/users/update-profile'].put").exists())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.paths['/users/update-profile'].put.parameters[?(@.name == 'userIdFromParams')]").doesNotExist())
                // Verify /users/update-profile/{userIdFromParams} PUT exists and has required path parameter
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.paths['/users/update-profile/{userIdFromParams}'].put").exists())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.paths['/users/update-profile/{userIdFromParams}'].put.parameters[?(@.name == 'userIdFromParams')].required").value(org.hamcrest.Matchers.hasItem(true)))
                // Verify ProfileUpdateRequestDto schema has binary profilePicture
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.components.schemas.ProfileUpdateRequestDto.properties.profilePicture.type").value("string"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.components.schemas.ProfileUpdateRequestDto.properties.profilePicture.format").value("binary"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.components.schemas.ProfileUpdateRequestDto.properties.bio.maxLength").value(250));
    }
}
