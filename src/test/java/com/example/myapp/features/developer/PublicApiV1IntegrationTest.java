package com.example.myapp.features.developer;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.auth.UserRepository;
import com.example.myapp.features.auth.dto.ApiKeyCreateRequest;
import com.example.myapp.features.auth.dto.ApiKeyResponse;
import com.example.myapp.features.library.MediaAssetService;
import com.example.myapp.features.library.dto.MediaAssetResponse;
import com.example.myapp.features.workspace.WorkspaceService;
import com.example.myapp.features.workspace.dto.ProjectCreateRequest;
import com.example.myapp.features.workspace.dto.ProjectResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "app.upload.dir=${java.io.tmpdir}/leonix-api-v1-test-uploads")
@Transactional
class PublicApiV1IntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WorkspaceService workspaceService;

    @Autowired
    private MediaAssetService mediaAssetService;

    @Test
    void developerApiKeyAuthenticatesPublicV1AndEnforcesRevocation() throws Exception {
        String uniq = UUID.randomUUID().toString().substring(0, 8);
        User user = userRepository.save(User.builder()
                .email("devapi_" + uniq + "@leonix.test")
                .password("$2a$10$dummyHashedPassword000000000000000000000000000000")
                .fullName("Dev User " + uniq)
                .role("USER")
                .status("ACTIVE")
                .build());

        // Missing credentials -> 401
        mockMvc.perform(get("/v1/wallet"))
                .andExpect(status().isUnauthorized());

        // Public endpoints do not require auth
        mockMvc.perform(get("/v1/openapi.json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openapi").value("3.0.3"))
                .andExpect(jsonPath("$.paths['/v1/images']").exists());

        mockMvc.perform(get("/v1/models"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        // Create Developer API key and call authenticated endpoints
        ApiKeyResponse key = authService.createApiKey(user, ApiKeyCreateRequest.builder().name("CI Key").build());
        assertNotNull(key.getSecretKey());
        assertTrue(key.getSecretKey().startsWith("leonix_sk_"));

        mockMvc.perform(get("/v1/wallet")
                        .header("Authorization", "Bearer " + key.getSecretKey()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.balance").exists())
                .andExpect(jsonPath("$.data.reserved").exists())
                .andExpect(jsonPath("$.data.available").exists());

        // Create project + upload asset -> verify counts and library data
        ProjectResponse createdProj = workspaceService.createProject(user, ProjectCreateRequest.builder()
                .name("Project " + uniq)
                .kind("SALES_VIDEO")
                .description("Campaign desc")
                .build());
        assertEquals(0, createdProj.getAssetsCount());

        byte[] pngHeader = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        MockMultipartFile file = new MockMultipartFile("file", "sample.png", "image/png", pngHeader);
        MediaAssetResponse uploaded = mediaAssetService.uploadAsset(user, file, createdProj.getId());
        assertEquals("IMAGE", uploaded.getMediaType());
        assertEquals(createdProj.getId(), uploaded.getProjectId());

        mockMvc.perform(get("/v1/library")
                        .header("Authorization", "Bearer " + key.getSecretKey()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(uploaded.getId()))
                .andExpect(jsonPath("$.data[0].projectId").value(createdProj.getId()));

        List<ProjectResponse> projs = workspaceService.listProjects(user);
        ProjectResponse reloaded = projs.stream()
                .filter(p -> p.getId().equals(createdProj.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals(1, reloaded.getAssetsCount());
        assertNotNull(reloaded.getCoverImageUrl());

        // Voice quote works cleanly with Developer API key
        mockMvc.perform(post("/v1/voice/quote")
                        .header("Authorization", "Bearer " + key.getSecretKey())
                        .contentType("application/json")
                        .content("{\"provider\":\"leonix-free\",\"modelId\":\"leonix-free\",\"text\":\"Xin chào LeoNix\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCharacters").value(15));

        // Revoked key -> 401 Unauthorized
        authService.revokeApiKey(user, key.getId());
        mockMvc.perform(get("/v1/wallet")
                        .header("Authorization", "Bearer " + key.getSecretKey()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message", containsString("API key")));
    }
}
