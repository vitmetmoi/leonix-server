package com.example.myapp.features.admin;

import com.example.myapp.config.jwt.JwtUtils;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.auth.UserRepository;
import com.example.myapp.features.wallet.Wallet;
import com.example.myapp.features.wallet.WalletService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdminPaymentCrudTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WalletService walletService;

    @Autowired
    private JwtUtils jwtUtils;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private EntityManager entityManager;

    @Test
    void regularUserCannotAccessAdminPayments() throws Exception {
        User user = userRepository.save(User.builder()
                .email("regular_" + UUID.randomUUID() + "@leonix.ai")
                .password("hash")
                .fullName("Regular")
                .role("USER")
                .status("ACTIVE")
                .build());
        String userJwt = jwtUtils.generateToken(user.getEmail(), Map.of());

        mockMvc.perform(get("/admin/payments")
                        .header("Authorization", "Bearer " + userJwt))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanCreateSearchUpdateApproveCancelAndDeletePayments() throws Exception {
        String uniq = UUID.randomUUID().toString().substring(0, 8);
        User admin = userRepository.save(User.builder()
                .email("payadmin_" + uniq + "@leonix.ai")
                .password("$2a$10$dummyHashedPassword000000000000000000000000000000")
                .fullName("Admin " + uniq)
                .role("ADMIN")
                .status("ACTIVE")
                .build());
        User customer = userRepository.save(User.builder()
                .email("paycust_" + uniq + "@leonix.ai")
                .password("$2a$10$dummyHashedPassword000000000000000000000000000000")
                .fullName("Customer " + uniq)
                .role("USER")
                .status("ACTIVE")
                .build());

        String adminJwt = jwtUtils.generateToken(admin.getEmail(), Map.of());

        // 1. Admin creates a PENDING payment
        MvcResult createPendingRes = mockMvc.perform(post("/admin/payments")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format(
                                "{\"userEmail\":\"%s\",\"amountVnd\":120000,\"paymentMethod\":\"SEPAY_VIETQR\",\"description\":\"Đơn tạo thử\"}",
                                customer.getEmail())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.qrUrl", containsString("https://qr.sepay.vn/img")))
                .andReturn();

        JsonNode pendingData = objectMapper.readTree(createPendingRes.getResponse().getContentAsString()).path("data");
        String pendingId = pendingData.path("paymentId").asText();

        // 2. Filter & search payments via query/status
        mockMvc.perform(get("/admin/payments?status=PENDING&query=" + customer.getEmail())
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].paymentId").value(pendingId));

        // 3. Admin updates PENDING payment amount -> transition to COMPLETED credits customer wallet
        mockMvc.perform(put("/admin/payments/" + pendingId)
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountVnd\":150000,\"credits\":150000,\"status\":\"COMPLETED\",\"gateway\":\"MBBank\",\"referenceCode\":\"FT_ADMIN_01\",\"description\":\"Khách đã CK đủ\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.gateway").value("MBBank"))
                .andExpect(jsonPath("$.data.referenceCode").value("FT_ADMIN_01"));

        entityManager.flush();
        entityManager.clear();

        Wallet walletAfter = walletService.getOrCreateWallet(customer);
        assertEquals(0, BigDecimal.valueOf(150000).compareTo(walletAfter.getBalance()));

        // 4. Attempting to modify amountVnd or revert status on COMPLETED payment returns 400
        mockMvc.perform(put("/admin/payments/" + pendingId)
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountVnd\":10000,\"status\":\"CANCELLED\"}"))
                .andExpect(status().isBadRequest());

        // Metadata-only edit on COMPLETED payment is permitted
        mockMvc.perform(put("/admin/payments/" + pendingId)
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\":\"Ghi chú đối soát xong\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.description").value("Ghi chú đối soát xong"));

        // 5. Deleting a COMPLETED record requires force=true
        mockMvc.perform(delete("/admin/payments/" + pendingId)
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isBadRequest());

        mockMvc.perform(delete("/admin/payments/" + pendingId + "?force=true")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk());

        // 6. Create second PENDING order -> cancel -> delete without force
        MvcResult secondRes = mockMvc.perform(post("/admin/payments")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"userId\":%d,\"amountVnd\":50000}", customer.getId())))
                .andExpect(status().isCreated())
                .andReturn();
        String secondId = objectMapper.readTree(secondRes.getResponse().getContentAsString())
                .path("data").path("paymentId").asText();

        mockMvc.perform(post("/admin/payments/" + secondId + "/cancel")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/admin/payments/" + secondId)
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk());
    }
}
