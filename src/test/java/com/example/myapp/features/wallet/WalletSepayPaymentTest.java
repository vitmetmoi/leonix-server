package com.example.myapp.features.wallet;

import com.example.myapp.config.jwt.JwtUtils;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.auth.UserRepository;
import com.example.myapp.features.mail.EmailService;
import com.example.myapp.features.wallet.dto.SepayWebhookRequest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "app.payment.bank-code=MBBank",
        "app.payment.account-number=9615129999",
        "app.payment.account-name=LEONIX STUDIO",
        "app.payment.sepay-api-key=test-sepay-secret-123"
})
@Transactional
class WalletSepayPaymentTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private WalletService walletService;

    @Autowired
    private WalletServiceImpl walletServiceImpl;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WalletTransactionRepository walletTransactionRepository;

    @Autowired
    private JwtUtils jwtUtils;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private EntityManager entityManager;

    @MockBean
    private EmailService emailService;

    @Test
    void extractTransferCode_parsesNoisyBankAndMomoMemos() {
        assertEquals("LN12X7K9A2B",
                walletServiceImpl.extractTransferCode("MBVCB.13970347764.099434.LN12X7K9A2B.CT tu NGUYEN VAN A"));
        assertEquals("LN45XAB12CD",
                walletServiceImpl.extractTransferCode("126828964803-ln45xab12cd-CHUYEN TIEN-MOMO1268"));
        assertEquals("LN9X1234",
                walletServiceImpl.extractTransferCode("Thanh toan LN_9X1234 QR"));
        assertNull(walletServiceImpl.extractTransferCode("Chuyen tien mua ca phe"));
    }

    @Test
    void sepayDepositAndWebhookLifecycle_enforcesSecurityIdempotencyAndValidations() throws Exception {
        String uniq = UUID.randomUUID().toString().substring(0, 8);
        User user = userRepository.save(User.builder()
                .email("payuser_" + uniq + "@leonix.test")
                .password("$2a$10$dummyHashedPassword000000000000000000000000000000")
                .fullName("Pay User " + uniq)
                .role("USER")
                .status("ACTIVE")
                .build());
        User otherUser = userRepository.save(User.builder()
                .email("otherpay_" + uniq + "@leonix.test")
                .password("$2a$10$dummyHashedPassword000000000000000000000000000000")
                .fullName("Other User " + uniq)
                .role("USER")
                .status("ACTIVE")
                .build());

        String jwt = jwtUtils.generateToken(user.getEmail(), Map.of());
        String otherJwt = jwtUtils.generateToken(otherUser.getEmail(), Map.of());

        // 1. Public bank display config is exposed safely without leaking secret API key
        mockMvc.perform(get("/wallet/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.bankCode").value("MBBank"))
                .andExpect(jsonPath("$.data.accountNumber").value("9615129999"))
                .andExpect(jsonPath("$.data.sepayWebhookConfigured").value(true));

        // 2. Create deposit accepts {"amount": 100000} and builds qr.sepay.vn URL
        MvcResult createRes = mockMvc.perform(post("/wallet/deposit")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":100000}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.qrUrl", containsString("https://qr.sepay.vn/img")))
                .andReturn();

        JsonNode createdData = objectMapper.readTree(createRes.getResponse().getContentAsString()).path("data");
        String paymentId = createdData.path("paymentId").asText();
        String transferContent = createdData.path("transferContent").asText();
        assertTrue(transferContent.startsWith("LN" + user.getId() + "X"));

        // User B cannot view User A's payment
        mockMvc.perform(get("/wallet/payments/" + paymentId)
                        .header("Authorization", "Bearer " + otherJwt))
                .andExpect(status().isNotFound());

        // 3. SePay webhook rejects missing or wrong Apikey header with 401
        SepayWebhookRequest webhookPayload = SepayWebhookRequest.builder()
                .id(778899001L)
                .gateway("MBBank")
                .transactionDate("2026-12-10 18:00:00")
                .accountNumber("9615129999")
                .code(transferContent)
                .content("MBVCB.139703." + transferContent + ".CT tu TEST USER")
                .transferType("in")
                .transferAmount(100000.0)
                .accumulated(500000.0)
                .referenceCode("FT26345123")
                .description("Bank transfer")
                .build();

        mockMvc.perform(post("/webhooks/sepay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(webhookPayload)))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/webhooks/sepay")
                        .header("Authorization", "Apikey wrong-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(webhookPayload)))
                .andExpect(status().isUnauthorized());

        // 4. Rejects underpayment without crediting wallet
        SepayWebhookRequest underpay = SepayWebhookRequest.builder()
                .id(778899000L)
                .gateway("MBBank")
                .accountNumber("9615129999")
                .content(transferContent)
                .transferType("in")
                .transferAmount(50000.0)
                .build();
        mockMvc.perform(post("/webhooks/sepay")
                        .header("Authorization", "Apikey test-sepay-secret-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(underpay)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("less than")));

        // 5. Rejects outgoing ("out") transfer
        SepayWebhookRequest outgoing = SepayWebhookRequest.builder()
                .id(778899002L)
                .gateway("MBBank")
                .accountNumber("9615129999")
                .content(transferContent)
                .transferType("out")
                .transferAmount(100000.0)
                .build();
        mockMvc.perform(post("/webhooks/sepay")
                        .header("Authorization", "Apikey test-sepay-secret-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(outgoing)))
                .andExpect(status().isBadRequest());

        // 6. Valid SePay webhook credits wallet and marks payment COMPLETED
        mockMvc.perform(post("/webhooks/sepay")
                        .header("Authorization", "Apikey test-sepay-secret-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(webhookPayload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.sepayId").value(778899001L));

        verify(emailService, times(1)).sendPaymentConfirmationEmail(
                eq(user.getEmail()),
                eq(user.getFullName()),
                any(),
                any(),
                eq(paymentId),
                eq(transferContent),
                any(),
                any());

        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(get("/wallet")
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.balance").value(100000))
                .andExpect(jsonPath("$.data.available").value(100000));

        // 7. Replaying exact same webhook is idempotent (no double credit!)
        mockMvc.perform(post("/webhooks/sepay")
                        .header("Authorization", "Apikey test-sepay-secret-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(webhookPayload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));

        verify(emailService, times(1)).sendPaymentConfirmationEmail(
                any(), any(), any(), any(), eq(paymentId), eq(transferContent), any(), any());

        entityManager.flush();
        entityManager.clear();

        Wallet afterReplay = walletService.getOrCreateWallet(user);
        assertEquals(0, BigDecimal.valueOf(100000).compareTo(afterReplay.getBalance()));

        // Verify ledger recorded exactly 1 DEPOSIT transaction
        var txList = walletService.listTransactions(user, org.springframework.data.domain.PageRequest.of(0, 10));
        assertEquals(1, txList.size());
        assertEquals("DEPOSIT", txList.get(0).getTransactionType());

        // 8. Cancel an unpaid order -> subsequent webhook fails with 400
        MvcResult cancelTargetRes = mockMvc.perform(post("/wallet/deposit")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountVnd\":50000}"))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode cancelTargetData = objectMapper.readTree(cancelTargetRes.getResponse().getContentAsString()).path("data");
        String cancelId = cancelTargetData.path("paymentId").asText();
        String cancelMemo = cancelTargetData.path("transferContent").asText();

        mockMvc.perform(post("/wallet/payments/" + cancelId + "/cancel")
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));

        SepayWebhookRequest cancelledWebhook = SepayWebhookRequest.builder()
                .id(778899099L)
                .gateway("MBBank")
                .accountNumber("9615129999")
                .content(cancelMemo)
                .transferType("in")
                .transferAmount(50000.0)
                .build();
        mockMvc.perform(post("/webhooks/sepay")
                        .header("Authorization", "Apikey test-sepay-secret-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(cancelledWebhook)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("CANCELLED")));
    }
}
