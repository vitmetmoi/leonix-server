package com.example.myapp.features.admin;

import com.example.myapp.config.OutboundUrlValidator;
import com.example.myapp.exception.ResourceNotFoundException;
import com.example.myapp.features.admin.dto.*;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.auth.UserRepository;
import com.example.myapp.features.gateway.*;
import com.example.myapp.features.mail.EmailService;
import com.example.myapp.features.generator.AiJob;
import com.example.myapp.features.generator.AiJobRepository;
import com.example.myapp.features.voice.AiVoiceRepository;
import com.example.myapp.features.wallet.*;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class AdminServiceImpl implements AdminService {

    private final UserRepository userRepository;
    private final WalletRepository walletRepository;
    private final PaymentRepository paymentRepository;
    private final WalletTransactionRepository walletTransactionRepository;
    private final AiJobRepository aiJobRepository;
    private final AiModelRepository aiModelRepository;
    private final AiProviderRepository aiProviderRepository;
    private final AiVoiceRepository aiVoiceRepository;
    private final AiCapabilityRepository capabilityRepository;
    private final AiDispatchGroupRepository dispatchGroupRepository;
    private final AiUpstreamEndpointRepository upstreamEndpointRepository;
    private final AiModelPricingRepository pricingRepository;
    private final WalletService walletService;
    private final EmailService emailService;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final OutboundUrlValidator outboundUrlValidator;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional(readOnly = true)
    public AdminOverviewResponse getOverview() {
        log.info("Fetching admin system overview metrics");

        long totalUsers = userRepository.count();
        long totalJobs = aiJobRepository.count();
        BigDecimal totalRevenue = paymentRepository.sumTotalSuccessfulPayments();

        long activeUpstreams = upstreamEndpointRepository.countByIsActiveTrue();
        long healthyUpstreams = upstreamEndpointRepository.countByHealthStatus("HEALTHY");

        Map<String, Long> jobsByService = new LinkedHashMap<>();
        jobsByService.put("VIDEO", aiJobRepository.countByServiceType("VIDEO"));
        jobsByService.put("IMAGE", aiJobRepository.countByServiceType("IMAGE"));
        jobsByService.put("VOICE", aiJobRepository.countByServiceType("VOICE"));

        Map<String, Long> jobsByStatus = new LinkedHashMap<>();
        jobsByStatus.put("QUEUED", aiJobRepository.countByStatus("QUEUED"));
        jobsByStatus.put("PROCESSING", aiJobRepository.countByStatus("PROCESSING"));
        jobsByStatus.put("COMPLETED", aiJobRepository.countByStatus("COMPLETED"));
        jobsByStatus.put("FAILED", aiJobRepository.countByStatus("FAILED"));

        List<AdminJobResponse> recentJobs = aiJobRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, 10))
                .stream().map(this::mapToAdminJob).collect(Collectors.toList());

        List<AdminPaymentResponse> recentPayments = paymentRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, 10))
                .stream().map(this::mapToAdminPayment).collect(Collectors.toList());

        return AdminOverviewResponse.builder()
                .totalUsers(totalUsers)
                .totalJobs(totalJobs)
                .totalRevenueVnd(totalRevenue)
                .activeUpstreamsCount(activeUpstreams)
                .healthyUpstreamsCount(healthyUpstreams)
                .jobsByService(jobsByService)
                .jobsByStatus(jobsByStatus)
                .recentJobs(recentJobs)
                .recentPayments(recentPayments)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdminUserResponse> listUsers(String query, String role, int page, int size) {
        log.info("Listing users for admin: query={}, role={}, page={}, size={}", query, role, page, size);
        return userRepository.findAll(PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt")))
                .stream()
                .filter(u -> query == null || query.isBlank() || u.getEmail().toLowerCase().contains(query.toLowerCase()) || u.getFullName().toLowerCase().contains(query.toLowerCase()))
                .filter(u -> role == null || role.isBlank() || u.getRole().equalsIgnoreCase(role))
                .map(u -> {
                    Wallet w = walletRepository.findByUserId(u.getId()).orElse(null);
                    long userJobs = aiJobRepository.countByUserId(u.getId());
                    return AdminUserResponse.builder()
                            .id(u.getId())
                            .email(u.getEmail())
                            .fullName(u.getFullName())
                            .role(u.getRole())
                            .status(u.getStatus())
                            .balance(w != null ? w.getBalance() : BigDecimal.ZERO)
                            .reservedBalance(w != null ? w.getReserved() : BigDecimal.ZERO)
                            .totalJobs(userJobs)
                            .createdAt(u.getCreatedAt())
                            .build();
                })
                .collect(Collectors.toList());
    }

    @Override
    public AdminSendEmailResponse sendEmail(AdminSendEmailRequest request) {
        if (request == null || request.getUserIds() == null || request.getUserIds().isEmpty()) {
            throw new IllegalArgumentException("Vui lòng chọn ít nhất một người dùng");
        }

        List<Long> userIds = new ArrayList<>(new LinkedHashSet<>(request.getUserIds()));
        if (userIds.size() > 200) {
            throw new IllegalArgumentException("Mỗi lần chỉ có thể gửi tối đa 200 người dùng");
        }

        Map<Long, User> usersById = userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, user -> user));
        List<String> failedRecipients = new ArrayList<>();
        int sentCount = 0;

        for (Long userId : userIds) {
            User user = usersById.get(userId);
            if (user == null) {
                failedRecipients.add("userId=" + userId);
                continue;
            }
            try {
                emailService.sendCustomEmail(user.getEmail(), user.getFullName(), request.getSubject(), request.getBody());
                sentCount++;
            } catch (Exception ex) {
                log.warn("Custom admin email failed for user {} ({}): {}", user.getId(), user.getEmail(), ex.getMessage());
                failedRecipients.add(user.getEmail());
            }
        }

        return AdminSendEmailResponse.builder()
                .requestedCount(userIds.size())
                .sentCount(sentCount)
                .failedCount(failedRecipients.size())
                .failedRecipients(failedRecipients)
                .build();
    }

    @Override
    @Transactional
    public void adjustUserBalance(Long userId, BigDecimal amount, String reason) {
        log.info("Admin adjusting balance for userId: {}, amount: {}, reason: {}", userId, amount, reason);
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId));
        Wallet wallet = walletService.getOrCreateWallet(user);

        BigDecimal newBalance = wallet.getBalance().add(amount);
        if (newBalance.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Số dư ví không thể âm sau khi điều chỉnh");
        }
        wallet.setBalance(newBalance);
        walletRepository.save(wallet);

        walletTransactionRepository.save(WalletTransaction.builder()
                .wallet(wallet)
                .transactionType(amount.compareTo(BigDecimal.ZERO) >= 0 ? "DEPOSIT" : "WITHDRAW")
                .amount(amount.abs())
                .balanceAfter(newBalance)
                .referenceType("ADMIN_ADJUST")
                .referenceId("adj_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12))
                .description("Admin điều chỉnh: " + (reason != null ? reason : "Thay đổi số dư thủ công"))
                .build());
    }

    @Override
    @Transactional
    public void updateUserRole(Long userId, String role) {
        log.info("Admin updating role for userId: {} to {}", userId, role);
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId));
        user.setRole(normalizeRole(role));
        userRepository.save(user);
    }

    @Override
    @Transactional
    public AdminUserResponse updateUser(Long userId, AdminUpdateUserRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId));

        String email = request.getEmail().trim().toLowerCase(Locale.ROOT);
        userRepository.findByEmail(email)
                .filter(existing -> !existing.getId().equals(userId))
                .ifPresent(existing -> { throw new IllegalArgumentException("Email đã được sử dụng"); });

        user.setEmail(email);
        user.setFullName(request.getFullName().trim());
        user.setRole(normalizeRole(request.getRole()));
        user.setStatus(normalizeStatus(request.getStatus()));
        if (request.getPassword() != null && !request.getPassword().isBlank()) {
            user.setPassword(passwordEncoder.encode(request.getPassword()));
        }
        User saved = userRepository.save(user);
        Wallet wallet = walletRepository.findByUserId(saved.getId()).orElse(null);
        return toAdminUserResponse(saved, wallet);
    }

    private String normalizeRole(String role) {
        String normalized = role == null ? "" : role.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("USER", "ADMIN", "SUPER_ADMIN").contains(normalized)) {
            throw new IllegalArgumentException("Quyền không hợp lệ");
        }
        return normalized;
    }

    private String normalizeStatus(String status) {
        String normalized = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("ACTIVE", "INACTIVE", "DISABLED").contains(normalized)) {
            throw new IllegalArgumentException("Trạng thái không hợp lệ");
        }
        return normalized;
    }

    private AdminUserResponse toAdminUserResponse(User user, Wallet wallet) {
        return AdminUserResponse.builder()
                .id(user.getId())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .role(user.getRole())
                .status(user.getStatus())
                .balance(wallet != null ? wallet.getBalance() : BigDecimal.ZERO)
                .reservedBalance(wallet != null ? wallet.getReserved() : BigDecimal.ZERO)
                .totalJobs(aiJobRepository.countByUserId(user.getId()))
                .createdAt(user.getCreatedAt())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdminJobResponse> listJobs(String serviceType, String status, int page, int size) {
        return aiJobRepository.findAdminJobs(serviceType, status, PageRequest.of(page, size))
                .stream().map(this::mapToAdminJob).collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void cancelAndRefundJob(String jobUuid) {
        log.info("Admin cancelling and refunding jobUuid: {}", jobUuid);
        AiJob job = aiJobRepository.findByJobUuid(jobUuid)
                .orElseThrow(() -> new ResourceNotFoundException("AiJob", "jobUuid", jobUuid));

        if ("COMPLETED".equals(job.getStatus())) {
            throw new IllegalStateException("Không thể hủy job đã hoàn thành");
        }

        job.setStatus("FAILED");
        job.setErrorMessage("Đã hủy bởi Quản trị viên");
        aiJobRepository.save(job);

        walletService.refundCredits(job.getUser(), job.getCostCredits(), job.getJobUuid());
    }

    @Override
    @Transactional
    public void retryJob(String jobUuid) {
        log.info("Admin retrying jobUuid: {}", jobUuid);
        AiJob job = aiJobRepository.findByJobUuid(jobUuid)
                .orElseThrow(() -> new ResourceNotFoundException("AiJob", "jobUuid", jobUuid));

        job.setStatus("QUEUED");
        job.setProgress(0);
        job.setErrorMessage(null);
        aiJobRepository.save(job);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdminModelResponse> listModels() {
        List<AiModel> models = aiModelRepository.findAll(Sort.by(Sort.Direction.ASC, "displayOrder"));
        Map<String, List<AiCapability>> activeCapsByModel = capabilityRepository.findAll().stream()
                .filter(c -> Boolean.TRUE.equals(c.getIsActive()) && c.getModel() != null)
                .collect(Collectors.groupingBy(c -> c.getModel().getId()));
        Map<String, Long> pricingCountByModel = pricingRepository.findAll().stream()
                .filter(p -> p.getModel() != null)
                .collect(Collectors.groupingBy(p -> p.getModel().getId(), Collectors.counting()));

        List<AdminModelResponse> responses = new ArrayList<>(models.size());
        for (AiModel m : models) {
            List<AiCapability> caps = activeCapsByModel.getOrDefault(m.getId(), Collections.emptyList());

            Long dgId = null;
            String dgCode = null;
            String dgName = null;
            for (AiCapability cap : caps) {
                if (cap.getDispatchGroup() != null) {
                    dgId = cap.getDispatchGroup().getId();
                    dgCode = cap.getDispatchGroup().getGroupCode();
                    dgName = cap.getDispatchGroup().getName();
                    break;
                }
            }

            responses.add(AdminModelResponse.builder()
                    .id(m.getId())
                    .name(m.getName())
                    .provider(m.getProvider())
                    .providerName(m.getProviderName())
                    .providerAvatarUrl(m.getAiProvider() != null ? m.getAiProvider().getEffectiveAvatarUrl() : null)
                    .serviceType(m.getServiceType())
                    .capabilities(m.getCapabilities())
                    .avatarUrl(m.getAvatarUrl())
                    .isActive(m.getIsActive())
                    .isMaintenance(m.getIsMaintenance())
                    .displayOrder(m.getDisplayOrder())
                    .dispatchGroupId(dgId)
                    .dispatchGroupCode(dgCode)
                    .dispatchGroupName(dgName)
                    .pricingCount(pricingCountByModel.getOrDefault(m.getId(), 0L).intValue())
                    .createdAt(m.getCreatedAt())
                    .updatedAt(m.getUpdatedAt())
                    .build());
        }
        return responses;
    }

    @Override
    @Transactional
    public AdminModelResponse saveModel(AdminModelRequest request) {
        String modelId = request.getId().trim();
        AiModel model = aiModelRepository.findById(modelId).orElseGet(AiModel::new);
        model.setId(modelId);
        model.setName(request.getName().trim());
        String serviceType = request.getServiceType().trim().toUpperCase();
        model.setServiceType(serviceType);
        model.setAiProvider(resolveOrCreateProvider(request.getProvider(), serviceType));
        model.setCapabilities(request.getCapabilities() != null && !request.getCapabilities().isBlank() ? request.getCapabilities().trim() : "{}");
        if (request.getAvatarUrl() != null) {
            model.setAvatarUrl(truncateNullable(trimOrNull(request.getAvatarUrl()), 500));
        }
        model.setIsActive(request.getIsActive() != null ? request.getIsActive() : true);
        model.setIsMaintenance(request.getIsMaintenance() != null ? request.getIsMaintenance() : false);
        model.setDisplayOrder(request.getDisplayOrder() != null ? request.getDisplayOrder() : 0);

        AiModel saved = aiModelRepository.save(model);

        if (request.getDispatchGroupId() != null) {
            attachModelToCluster(saved.getId(), request.getDispatchGroupId());
        }

        return listModels().stream()
                .filter(m -> m.getId().equals(saved.getId()))
                .findFirst()
                .orElse(null);
    }

    @Override
    @Transactional
    public void deleteModel(String id) {
        if (!aiModelRepository.existsById(id)) {
            throw new ResourceNotFoundException("AiModel", "id", id);
        }
        List<AiCapability> caps = capabilityRepository.findByModelIdAndIsActiveTrue(id);
        capabilityRepository.deleteAll(caps);

        List<AiModelPricing> pricings = pricingRepository.findByModelId(id);
        pricingRepository.deleteAll(pricings);

        aiModelRepository.deleteById(id);
    }

    @Override
    @Transactional
    public void attachModelToCluster(String modelId, Long dispatchGroupId) {
        AiModel model = aiModelRepository.findById(modelId)
                .orElseThrow(() -> new ResourceNotFoundException("AiModel", "id", modelId));
        AiDispatchGroup dg = dispatchGroupRepository.findById(dispatchGroupId)
                .orElseThrow(() -> new ResourceNotFoundException("AiDispatchGroup", "id", dispatchGroupId));

        List<AiCapability> caps = capabilityRepository.findByModelIdAndIsActiveTrue(modelId);
        if (caps.isEmpty()) {
            String defaultCap = "VOICE".equalsIgnoreCase(model.getServiceType()) ? "tts"
                    : "IMAGE".equalsIgnoreCase(model.getServiceType()) ? "t2i"
                    : ("SCRIPT".equalsIgnoreCase(model.getServiceType()) || "TEXT".equalsIgnoreCase(model.getServiceType())) ? "script"
                    : "t2v";
            AiCapability newCap = AiCapability.builder()
                    .model(model)
                    .capabilityCode(defaultCap)
                    .name(model.getName() + " Standard")
                    .dispatchGroup(dg)
                    .isActive(true)
                    .build();
            capabilityRepository.save(newCap);
        } else {
            for (AiCapability cap : caps) {
                cap.setDispatchGroup(dg);
                capabilityRepository.save(cap);
            }
        }
    }

    @Override
    @Transactional
    public void toggleModelStatus(String modelId, Boolean isActive, Boolean isMaintenance) {
        AiModel model = aiModelRepository.findById(modelId)
                .orElseThrow(() -> new ResourceNotFoundException("AiModel", "id", modelId));
        if (isActive != null) model.setIsActive(isActive);
        if (isMaintenance != null) model.setIsMaintenance(isMaintenance);
        aiModelRepository.save(model);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AiDispatchGroup> listDispatchGroups() {
        return dispatchGroupRepository.findAll();
    }

    @Override
    @Transactional
    public AiDispatchGroup saveDispatchGroup(AdminDispatchGroupRequest request) {
        AiDispatchGroup group;
        if (request.getId() != null) {
            group = dispatchGroupRepository.findById(request.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("AiDispatchGroup", "id", request.getId()));
        } else {
            group = new AiDispatchGroup();
        }

        group.setGroupCode(request.getGroupCode().trim());
        group.setName(request.getName().trim());
        group.setStrategy(request.getStrategy() != null ? request.getStrategy() : "PRIORITY_FAILOVER");
        group.setFailoverStatusCodes(request.getFailoverStatusCodes() != null ? request.getFailoverStatusCodes() : "429,500,502,503,504");
        group.setMaxRetriesPerUpstream(request.getMaxRetriesPerUpstream() != null ? request.getMaxRetriesPerUpstream() : 1);
        group.setTimeoutMs(request.getTimeoutMs() != null ? request.getTimeoutMs() : 30000);

        return dispatchGroupRepository.save(group);
    }

    @Override
    @Transactional
    public void deleteDispatchGroup(Long id) {
        AiDispatchGroup group = dispatchGroupRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("AiDispatchGroup", "id", id));

        // Unbind any model capabilities referencing this dispatch group before deleting
        // (V1 schema defines ai_capabilities.dispatch_group_id ON DELETE RESTRICT)
        List<AiCapability> linkedCaps = capabilityRepository.findByDispatchGroupId(id);
        if (!linkedCaps.isEmpty()) {
            capabilityRepository.deleteAll(linkedCaps);
            capabilityRepository.flush();
        }

        List<AiUpstreamEndpoint> endpoints = upstreamEndpointRepository.findByDispatchGroupIdOrderByPriorityAsc(id);
        if (!endpoints.isEmpty()) {
            if (group.getUpstreamEndpoints() != null) {
                group.getUpstreamEndpoints().clear();
            }
            upstreamEndpointRepository.deleteAll(endpoints);
            upstreamEndpointRepository.flush();
        }

        dispatchGroupRepository.delete(group);
        dispatchGroupRepository.flush();
    }

    @Override
    @Transactional
    public AiUpstreamEndpoint saveUpstreamEndpoint(AdminUpstreamEndpointRequest request) {
        AiDispatchGroup dg = dispatchGroupRepository.findById(request.getDispatchGroupId())
                .orElseThrow(() -> new ResourceNotFoundException("AiDispatchGroup", "id", request.getDispatchGroupId()));

        AiUpstreamEndpoint endpoint;
        if (request.getId() != null) {
            endpoint = upstreamEndpointRepository.findById(request.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("AiUpstreamEndpoint", "id", request.getId()));
        } else {
            endpoint = new AiUpstreamEndpoint();
            endpoint.setDispatchGroup(dg);
        }

        endpoint.setName(request.getName());
        endpoint.setPriority(request.getPriority() != null ? request.getPriority() : 1);
        endpoint.setWeight(request.getWeight() != null ? request.getWeight() : 100);
        endpoint.setEndpointUrl(request.getEndpointUrl());
        endpoint.setPollingUrlTemplate(request.getPollingUrlTemplate());
        String cleanMediaUploadUrl = trimOrNull(request.getMediaUploadUrl());
        if (cleanMediaUploadUrl != null) {
            validateHttpUrl(cleanMediaUploadUrl, "Media Upload URL không hợp lệ");
        }
        endpoint.setMediaUploadUrl(truncateNullable(cleanMediaUploadUrl, 500));
        endpoint.setHttpMethod(request.getHttpMethod() != null ? request.getHttpMethod() : "POST");
        endpoint.setHeadersTemplate(request.getHeadersTemplate() != null ? request.getHeadersTemplate() : "{}");
        if (request.getApiKey() != null && !request.getApiKey().isBlank()) {
            endpoint.setApiKeyEncrypted(request.getApiKey());
        }
        endpoint.setRequestBodyTemplate(request.getRequestBodyTemplate() != null ? request.getRequestBodyTemplate() : "{}");
        endpoint.setResponseMapping(request.getResponseMapping() != null ? request.getResponseMapping() : "{}");
        endpoint.setPollResponseMapping(request.getPollResponseMapping() != null ? request.getPollResponseMapping() : "{}");
        endpoint.setIsActive(request.getIsActive() != null ? request.getIsActive() : true);
        endpoint.setHealthStatus("HEALTHY");

        return upstreamEndpointRepository.save(endpoint);
    }

    @Override
    @Transactional
    public void toggleUpstreamStatus(Long endpointId, Boolean isActive) {
        AiUpstreamEndpoint endpoint = upstreamEndpointRepository.findById(endpointId)
                .orElseThrow(() -> new ResourceNotFoundException("AiUpstreamEndpoint", "id", endpointId));
        endpoint.setIsActive(isActive);
        upstreamEndpointRepository.save(endpoint);
    }

    @Override
    @Transactional
    public void deleteUpstreamEndpoint(Long id) {
        if (!upstreamEndpointRepository.existsById(id)) {
            throw new ResourceNotFoundException("AiUpstreamEndpoint", "id", id);
        }
        upstreamEndpointRepository.deleteById(id);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdminPaymentResponse> listPayments(int page, int size) {
        return listPayments(null, null, page, size);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdminPaymentResponse> listPayments(String query, String status, int page, int size) {
        String cleanStatus = (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status.trim()))
                ? status.trim().toUpperCase(Locale.ROOT)
                : null;
        int safeSize = Math.max(1, Math.min(200, size));
        PageRequest pageRequest = PageRequest.of(Math.max(0, page), safeSize);
        List<Payment> rows = cleanStatus == null
                ? paymentRepository.findAllByOrderByCreatedAtDesc(pageRequest)
                : paymentRepository.findAdminPaymentsByStatus(cleanStatus, pageRequest);
        String q = (query != null && !query.isBlank()) ? query.trim().toLowerCase(Locale.ROOT) : null;
        return rows.stream()
                .map(this::mapToAdminPayment)
                .filter(item -> {
                    if (q == null) return true;
                    String hay = (safeStr(item.getPaymentId()) + " "
                            + safeStr(item.getUserEmail()) + " "
                            + safeStr(item.getTransferContent()) + " "
                            + safeStr(item.getGateway()) + " "
                            + safeStr(item.getReferenceCode()) + " "
                            + (item.getSepayId() != null ? item.getSepayId() : "")).toLowerCase(Locale.ROOT);
                    return hay.contains(q);
                })
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public AdminPaymentResponse getPayment(String paymentId) {
        Payment payment = paymentRepository.findByPaymentId(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment", "paymentId", paymentId));
        return mapToAdminPayment(payment);
    }

    @Override
    @Transactional
    public AdminPaymentResponse createPayment(AdminCreatePaymentRequest request) {
        User user;
        if (request.getUserId() != null) {
            user = userRepository.findById(request.getUserId())
                    .orElseThrow(() -> new ResourceNotFoundException("User", "id", request.getUserId()));
        } else if (request.getUserEmail() != null && !request.getUserEmail().isBlank()) {
            user = userRepository.findByEmail(request.getUserEmail().trim())
                    .orElseThrow(() -> new ResourceNotFoundException("User", "email", request.getUserEmail()));
        } else {
            throw new IllegalArgumentException("Vui lòng chọn người dùng hoặc nhập email tài khoản.");
        }

        if (request.getSepayId() != null && paymentRepository.findBySepayId(request.getSepayId()).isPresent()) {
            throw new IllegalArgumentException("SePay ID #" + request.getSepayId() + " đã tồn tại trong hệ thống.");
        }

        Wallet wallet = walletService.getOrCreateWallet(user);
        var cfg = walletService.getPaymentConfig();
        String bankCode = (request.getBankCode() != null && !request.getBankCode().isBlank())
                ? request.getBankCode().trim() : cfg.getBankCode();
        String accNum = (request.getAccountNumber() != null && !request.getAccountNumber().isBlank())
                ? request.getAccountNumber().trim().replace(" ", "") : cfg.getAccountNumber();
        String accName = (request.getAccountName() != null && !request.getAccountName().isBlank())
                ? request.getAccountName().trim() : cfg.getAccountName();

        String transferContent;
        if (request.getTransferContent() != null && !request.getTransferContent().isBlank()) {
            transferContent = request.getTransferContent().trim().toUpperCase(Locale.ROOT);
            if (paymentRepository.findByTransferContentIgnoreCase(transferContent).isPresent()) {
                throw new IllegalArgumentException("Nội dung chuyển khoản '" + transferContent + "' đã được sử dụng.");
            }
        } else {
            transferContent = "LN" + user.getId() + "X"
                    + UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase(Locale.ROOT);
        }

        BigDecimal amount = request.getAmountVnd().setScale(0, RoundingMode.HALF_UP);
        BigDecimal credits = request.getCredits() != null && request.getCredits().signum() > 0
                ? request.getCredits().setScale(0, RoundingMode.HALF_UP)
                : amount;
        String method = (request.getPaymentMethod() != null && !request.getPaymentMethod().isBlank())
                ? request.getPaymentMethod().trim() : "SEPAY_VIETQR";
        String requestedStatus = (request.getStatus() != null && !request.getStatus().isBlank())
                ? request.getStatus().trim().toUpperCase(Locale.ROOT) : "PENDING";
        boolean markPaidNow = "COMPLETED".equals(requestedStatus) || "SUCCESS".equals(requestedStatus);
        String finalStatus = markPaidNow ? "COMPLETED" : requestedStatus;

        String paymentId = "pay_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        String qrUrl = WalletServiceImpl.buildSepayQrUrl(bankCode, accNum, amount, transferContent);

        LocalDateTime now = LocalDateTime.now();
        Payment payment = Payment.builder()
                .paymentId(paymentId)
                .user(user)
                .wallet(wallet)
                .amountVnd(amount)
                .credits(credits)
                .paymentMethod(method)
                .transferContent(transferContent)
                .bankCode(bankCode)
                .accountNumber(accNum)
                .accountName(accName)
                .qrUrl(qrUrl)
                .status(finalStatus)
                .sepayId(request.getSepayId())
                .gateway(request.getGateway())
                .referenceCode(request.getReferenceCode())
                .gatewayTransactionId(request.getReferenceCode())
                .description(request.getDescription())
                .paidAt(markPaidNow ? now : null)
                .expiredAt(markPaidNow ? null : now.plusMinutes(Math.max(5, cfg.getExpireMinutes())))
                .build();

        Payment saved = paymentRepository.saveAndFlush(payment);
        if (markPaidNow) {
            creditWalletForAdminPayment(saved, "Admin tạo và ghi có đơn nạp tiền " + saved.getTransferContent());
        }
        log.info("Admin created payment {} for user {} (status={}, amount={})",
                saved.getPaymentId(), user.getEmail(), saved.getStatus(), amount);
        return mapToAdminPayment(saved);
    }

    @Override
    @Transactional
    public AdminPaymentResponse updatePayment(String paymentId, AdminUpdatePaymentRequest request) {
        Payment payment = paymentRepository.findByPaymentId(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment", "paymentId", paymentId));

        String oldStatus = payment.getStatus() != null ? payment.getStatus().toUpperCase(Locale.ROOT) : "PENDING";
        boolean wasPaid = "COMPLETED".equals(oldStatus) || "SUCCESS".equals(oldStatus);

        if (request.getSepayId() != null && !request.getSepayId().equals(payment.getSepayId())) {
            if (paymentRepository.findBySepayId(request.getSepayId()).isPresent()) {
                throw new IllegalArgumentException("SePay ID #" + request.getSepayId() + " đã thuộc giao dịch khác.");
            }
            payment.setSepayId(request.getSepayId());
        }
        if (request.getTransferContent() != null && !request.getTransferContent().isBlank()) {
            String nextMemo = request.getTransferContent().trim().toUpperCase(Locale.ROOT);
            if (!nextMemo.equalsIgnoreCase(payment.getTransferContent())) {
                if (paymentRepository.findByTransferContentIgnoreCase(nextMemo).isPresent()) {
                    throw new IllegalArgumentException("Nội dung chuyển khoản '" + nextMemo + "' đã tồn tại.");
                }
                payment.setTransferContent(nextMemo);
            }
        }
        if (request.getGateway() != null) payment.setGateway(request.getGateway().trim());
        if (request.getReferenceCode() != null) {
            payment.setReferenceCode(request.getReferenceCode().trim());
            payment.setGatewayTransactionId(request.getReferenceCode().trim());
        }
        if (request.getDescription() != null) payment.setDescription(request.getDescription().trim());
        if (request.getBankCode() != null && !request.getBankCode().isBlank()) {
            payment.setBankCode(request.getBankCode().trim());
        }
        if (request.getAccountNumber() != null && !request.getAccountNumber().isBlank()) {
            payment.setAccountNumber(request.getAccountNumber().trim().replace(" ", ""));
        }
        if (request.getAccountName() != null && !request.getAccountName().isBlank()) {
            payment.setAccountName(request.getAccountName().trim());
        }
        if (request.getPaymentMethod() != null && !request.getPaymentMethod().isBlank()) {
            payment.setPaymentMethod(request.getPaymentMethod().trim());
        }

        String requestedStatus = (request.getStatus() != null && !request.getStatus().isBlank())
                ? request.getStatus().trim().toUpperCase(Locale.ROOT)
                : oldStatus;

        if (wasPaid) {
            boolean amountChanged = request.getAmountVnd() != null
                    && request.getAmountVnd().compareTo(payment.getAmountVnd()) != 0;
            boolean creditsChanged = request.getCredits() != null
                    && request.getCredits().compareTo(payment.getCredits()) != 0;
            boolean revertingStatus = !"COMPLETED".equals(requestedStatus) && !"SUCCESS".equals(requestedStatus);
            if (amountChanged || creditsChanged || revertingStatus) {
                throw new IllegalArgumentException(
                        "Đơn đã hoàn tất cộng credit vào ví; không thể đổi số tiền hoặc hoàn tác trạng thái tại đây — hãy điều chỉnh tại mục Người dùng & Số dư.");
            }
        } else {
            if (request.getAmountVnd() != null && request.getAmountVnd().signum() > 0) {
                payment.setAmountVnd(request.getAmountVnd().setScale(0, RoundingMode.HALF_UP));
            }
            if (request.getCredits() != null && request.getCredits().signum() > 0) {
                payment.setCredits(request.getCredits().setScale(0, RoundingMode.HALF_UP));
            }
            boolean becomingPaid = "COMPLETED".equals(requestedStatus) || "SUCCESS".equals(requestedStatus);
            payment.setStatus(becomingPaid ? "COMPLETED" : requestedStatus);
            payment.setQrUrl(WalletServiceImpl.buildSepayQrUrl(
                    payment.getBankCode(), payment.getAccountNumber(), payment.getAmountVnd(), payment.getTransferContent()
            ));
            if (becomingPaid) {
                payment.setPaidAt(LocalDateTime.now());
                payment = paymentRepository.saveAndFlush(payment);
                creditWalletForAdminPayment(payment, "Admin cập nhật thanh toán hoàn tất: " + payment.getTransferContent());
                return mapToAdminPayment(payment);
            }
        }

        Payment saved = paymentRepository.save(payment);
        return mapToAdminPayment(saved);
    }

    @Override
    @Transactional
    public void cancelPayment(String paymentId) {
        Payment payment = paymentRepository.findByPaymentId(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment", "paymentId", paymentId));
        if ("COMPLETED".equals(payment.getStatus()) || "SUCCESS".equals(payment.getStatus())) {
            throw new IllegalArgumentException("Không thể hủy giao dịch đã hoàn tất.");
        }
        payment.setStatus("CANCELLED");
        paymentRepository.save(payment);
        log.info("Admin cancelled payment {}", paymentId);
    }

    @Override
    @Transactional
    public void deletePayment(String paymentId, boolean force) {
        Payment payment = paymentRepository.findByPaymentId(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment", "paymentId", paymentId));
        boolean paid = "COMPLETED".equals(payment.getStatus()) || "SUCCESS".equals(payment.getStatus());
        if (paid && !force) {
            throw new IllegalArgumentException("Đơn đã hoàn tất cộng credit vào ví; xác nhận force=true để xóa bản ghi lịch sử.");
        }
        paymentRepository.delete(payment);
        log.info("Admin deleted payment {} (force={})", paymentId, force);
    }

    private void creditWalletForAdminPayment(Payment payment, String description) {
        Long walletId = payment.getWallet().getId();
        walletRepository.atomicCreditBalance(walletId, payment.getCredits(), LocalDateTime.now());
        BigDecimal newBalance = walletRepository.findBalanceById(walletId).orElse(BigDecimal.ZERO);

        walletTransactionRepository.save(WalletTransaction.builder()
                .wallet(walletRepository.getReferenceById(walletId))
                .transactionType("DEPOSIT")
                .amount(payment.getCredits())
                .balanceAfter(newBalance)
                .referenceType("PAYMENT")
                .referenceId(payment.getPaymentId())
                .description(description)
                .build());

        emailService.sendPaymentConfirmationEmail(
                payment.getUser().getEmail(),
                payment.getUser().getFullName(),
                payment.getAmountVnd(),
                payment.getCredits(),
                payment.getPaymentId(),
                payment.getTransferContent(),
                payment.getPaidAt(),
                newBalance);
    }

    private static String safeStr(String s) {
        return s != null ? s : "";
    }

    @Override
    @Transactional
    public void manualApprovePayment(String paymentId) {
        log.info("Admin manually approving paymentId: {}", paymentId);
        Payment payment = paymentRepository.findByPaymentId(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment", "paymentId", paymentId));

        if ("COMPLETED".equals(payment.getStatus()) || "SUCCESS".equals(payment.getStatus())) {
            log.info("Payment already approved: {}", paymentId);
            return;
        }

        int transitioned = paymentRepository.markCompletedIfPending(payment.getId());
        if (transitioned == 0 && "PENDING".equals(payment.getStatus())) {
            return;
        }
        payment.setStatus("COMPLETED");
        payment.setPaidAt(LocalDateTime.now());
        paymentRepository.save(payment);

        creditWalletForAdminPayment(payment, "Admin duyệt nạp tiền thủ công qua VietQR");
    }

    @Override
    @Transactional(readOnly = true)
    public List<AiModelPricing> listPricing() {
        return pricingRepository.findAll();
    }

    @Override
    @Transactional
    public AiModelPricing savePricing(AdminPricingRequest request) {
        AiModel model = aiModelRepository.findById(request.getModelId().trim())
                .orElseThrow(() -> new ResourceNotFoundException("AiModel", "id", request.getModelId()));

        AiModelPricing pricing;
        if (request.getId() != null) {
            pricing = pricingRepository.findById(request.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("AiModelPricing", "id", request.getId()));
        } else {
            pricing = new AiModelPricing();
        }

        pricing.setModel(model);
        pricing.setCapabilityCode(request.getCapabilityCode().trim());
        pricing.setResolution(request.getResolution() != null && !request.getResolution().isBlank() ? request.getResolution().trim() : null);
        pricing.setDuration(request.getDuration() != null && !request.getDuration().isBlank() ? request.getDuration().trim() : null);
        pricing.setPriceUnit(request.getPriceUnit() != null ? request.getPriceUnit().trim() : "PER_CALL");
        pricing.setSellPrice(request.getSellPrice());
        pricing.setCostPrice(request.getCostPrice());

        return pricingRepository.save(pricing);
    }

    @Override
    @Transactional
    public AiModelPricing updatePricing(Long id, BigDecimal sellPrice, BigDecimal costPrice) {
        AiModelPricing pricing = pricingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("AiModelPricing", "id", id));
        if (sellPrice != null) pricing.setSellPrice(sellPrice);
        if (costPrice != null) pricing.setCostPrice(costPrice);
        return pricingRepository.save(pricing);
    }

    @Override
    @Transactional
    public void deletePricing(Long id) {
        if (!pricingRepository.existsById(id)) {
            throw new ResourceNotFoundException("AiModelPricing", "id", id);
        }
        pricingRepository.deleteById(id);
    }

    private AdminJobResponse mapToAdminJob(AiJob j) {
        return AdminJobResponse.builder()
                .id(j.getId())
                .jobUuid(j.getJobUuid())
                .userEmail(j.getUser() != null ? j.getUser().getEmail() : "system")
                .serviceType(j.getServiceType())
                .model(j.getModel() != null ? j.getModel().getName() : "Unknown")
                .status(j.getStatus())
                .progress(j.getProgress())
                .costCredits(j.getCostCredits())
                .prompt(j.getPrompt())
                .outputUrl(j.getOutputMediaUrl())
                .errorMessage(j.getErrorMessage())
                .executionNode(j.getWorkerTaskId())
                .createdAt(j.getCreatedAt())
                .build();
    }

    private AdminPaymentResponse mapToAdminPayment(Payment p) {
        return AdminPaymentResponse.builder()
                .id(p.getId())
                .paymentId(p.getPaymentId())
                .userId(p.getUser() != null ? p.getUser().getId() : null)
                .userEmail(p.getUser() != null ? p.getUser().getEmail() : "user")
                .amountVnd(p.getAmountVnd())
                .credits(p.getCredits())
                .paymentMethod(p.getPaymentMethod())
                .transferContent(p.getTransferContent())
                .bankCode(p.getBankCode())
                .accountNumber(p.getAccountNumber())
                .accountName(p.getAccountName())
                .qrUrl(p.getQrUrl())
                .status(p.getStatus())
                .sepayId(p.getSepayId())
                .gateway(p.getGateway())
                .code(p.getCode())
                .referenceCode(p.getReferenceCode())
                .transferType(p.getTransferType())
                .accumulated(p.getAccumulated())
                .subAccount(p.getSubAccount())
                .transactionDate(p.getTransactionDate())
                .gatewayTransactionId(p.getGatewayTransactionId())
                .rawContent(p.getRawContent())
                .description(p.getDescription())
                .paidAt(p.getPaidAt())
                .expiredAt(p.getExpiredAt())
                .createdAt(p.getCreatedAt())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public AdminUpstreamFetchResponse fetchUpstreamModels(AdminUpstreamFetchRequest request) {
        URI uri;
        try {
            uri = URI.create(request.getUrl().trim());
        } catch (Exception ex) {
            throw new IllegalArgumentException("URL API upstream không hợp lệ: " + ex.getMessage());
        }
        String scheme = uri.getScheme();
        if (scheme == null
                || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))
                || uri.getHost() == null
                || uri.getHost().isBlank()) {
            throw new IllegalArgumentException("URL API upstream phải sử dụng http:// hoặc https:// và có host hợp lệ");
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        headers.set("User-Agent", "LeoNix-Admin/1.0");
        if (request.getApiKey() != null && !request.getApiKey().isBlank()) {
            headers.setBearerAuth(request.getApiKey().trim());
        }

        String rawBody;
        try {
            ResponseEntity<String> upstreamRes = restTemplate.exchange(
                    uri,
                    HttpMethod.GET,
                    new HttpEntity<>(headers),
                    String.class
            );
            rawBody = upstreamRes.getBody();
        } catch (Exception ex) {
            log.warn("Failed to fetch upstream /models from {}: {}", uri, ex.getMessage());
            throw new IllegalArgumentException("Không thể kết nối tới API upstream: " + ex.getMessage());
        }

        if (rawBody == null || rawBody.isBlank()) {
            throw new IllegalArgumentException("Upstream API trả về dữ liệu trống");
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(rawBody);
        } catch (Exception ex) {
            throw new IllegalArgumentException("Phản hồi từ upstream không phải JSON hợp lệ: " + ex.getMessage());
        }

        JsonNode payload = root;
        if (root.isObject() && root.has("data") && root.get("data").isObject()
                && !root.has("models") && !root.has("pricing")) {
            payload = root.get("data");
        }

        List<UpstreamModelItem> models = new ArrayList<>();
        List<UpstreamPricingItem> pricing = new ArrayList<>();

        if (payload.isArray()) {
            models = objectMapper.convertValue(payload, new TypeReference<List<UpstreamModelItem>>() {});
        } else if (payload.isObject()) {
            if (!payload.has("models") && !payload.has("pricing")) {
                throw new IllegalArgumentException("Payload JSON từ upstream thiếu trường 'models' hoặc 'pricing'");
            }
            if (payload.has("models") && payload.get("models").isArray()) {
                models = objectMapper.convertValue(payload.get("models"), new TypeReference<List<UpstreamModelItem>>() {});
            }
            if (payload.has("pricing") && payload.get("pricing").isArray()) {
                pricing = objectMapper.convertValue(payload.get("pricing"), new TypeReference<List<UpstreamPricingItem>>() {});
            }
        } else {
            throw new IllegalArgumentException("Định dạng JSON từ upstream không được hỗ trợ");
        }

        Set<String> existingIds = aiModelRepository.findAll().stream()
                .map(AiModel::getId)
                .collect(Collectors.toSet());

        int newModelsCount = 0;
        int existingModelsCount = 0;
        Map<String, Integer> modelsByType = new LinkedHashMap<>();
        Set<String> seenModelIds = new HashSet<>();

        for (UpstreamModelItem item : models) {
            if (item == null || item.getId() == null || item.getId().isBlank()) {
                continue;
            }
            String cleanId = item.getId().trim();
            if (!seenModelIds.add(cleanId)) {
                continue;
            }
            if ((item.getType() == null || item.getType().isBlank())
                    && (VoiceModelHelper.isVoiceProvider(item.getProvider())
                    || uri.toString().toLowerCase(Locale.ROOT).contains("/v1/voice/"))) {
                item.setType("VOICE");
            }
            if (existingIds.contains(cleanId)) {
                existingModelsCount++;
            } else {
                newModelsCount++;
            }
            String normalizedType = normalizeServiceType(item.getType(), VoiceModelHelper.isVoiceProvider(item.getProvider()) ? "VOICE" : "IMAGE");
            modelsByType.merge(normalizedType, 1, Integer::sum);
        }

        return AdminUpstreamFetchResponse.builder()
                .sourceUrl(uri.toString())
                .modelsCount(models.size())
                .pricingCount(pricing.size())
                .newModelsCount(newModelsCount)
                .existingModelsCount(existingModelsCount)
                .modelsByType(modelsByType)
                .models(models)
                .pricing(pricing)
                .build();
    }

    @Override
    @Transactional
    public AdminBulkSyncModelsResponse bulkSyncModels(AdminBulkSyncModelsRequest request) {
        List<UpstreamModelItem> incomingModels = request.getModels() != null ? request.getModels() : Collections.emptyList();
        List<UpstreamPricingItem> incomingPricing = request.getPricing() != null ? request.getPricing() : Collections.emptyList();

        if (incomingModels.isEmpty() && incomingPricing.isEmpty()) {
            throw new IllegalArgumentException("Danh sách models và pricing đều trống");
        }

        AiDispatchGroup targetGroup = null;
        if (request.getDefaultDispatchGroupId() != null) {
            targetGroup = dispatchGroupRepository.findById(request.getDefaultDispatchGroupId())
                    .orElseThrow(() -> new ResourceNotFoundException("AiDispatchGroup", "id", request.getDefaultDispatchGroupId()));
        }

        String defaultProvider = trimOrDefault(request.getDefaultProvider(), "jencastudio");
        BigDecimal multiplier = request.getSellPriceMultiplier() != null
                && request.getSellPriceMultiplier().compareTo(BigDecimal.ZERO) > 0
                ? request.getSellPriceMultiplier()
                : BigDecimal.ONE;
        boolean storeSellAsCost = !Boolean.FALSE.equals(request.getStoreUpstreamSellAsCostPrice());
        boolean updateExistingModels = !Boolean.FALSE.equals(request.getUpdateExistingModels());
        boolean updateExistingPricing = !Boolean.FALSE.equals(request.getUpdateExistingPricing());
        boolean replaceModelPricing = Boolean.TRUE.equals(request.getReplaceModelPricing());

        Map<String, AiModel> modelMap = new LinkedHashMap<>();
        int nextDisplayOrder = 0;
        for (AiModel m : aiModelRepository.findAll()) {
            modelMap.put(m.getId(), m);
            if (m.getDisplayOrder() != null && m.getDisplayOrder() >= nextDisplayOrder) {
                nextDisplayOrder = m.getDisplayOrder() + 1;
            }
        }

        Map<String, List<String>> modelModesMap = new LinkedHashMap<>();
        for (AiModel m : modelMap.values()) {
            List<String> modes = extractModesFromCapsString(m.getCapabilities());
            if (!modes.isEmpty()) {
                modelModesMap.put(m.getId(), modes);
            }
        }

        int modelsCreated = 0;
        int modelsUpdated = 0;
        int modelsSkipped = 0;
        Set<String> touchedModelIds = new LinkedHashSet<>();
        Map<String, AiModel> modelsToSaveById = new LinkedHashMap<>();
        Map<String, AiProvider> providerCache = new LinkedHashMap<>();

        for (UpstreamModelItem item : incomingModels) {
            if (item == null || item.getId() == null || item.getId().isBlank()) {
                modelsSkipped++;
                continue;
            }
            String modelId = truncate(item.getId().trim(), 100);
            touchedModelIds.add(modelId);

            List<String> itemModes = extractModesFromJsonNode(item.getCaps());
            if (!itemModes.isEmpty()) {
                modelModesMap.put(modelId, itemModes);
            }

            AiModel existing = modelMap.get(modelId);
            if (existing != null && !updateExistingModels) {
                modelsSkipped++;
                continue;
            }

            boolean isNew = (existing == null);
            AiModel entity = isNew ? new AiModel() : existing;
            if (isNew) {
                entity.setId(modelId);
                modelsCreated++;
            } else if (!modelsToSaveById.containsKey(modelId)) {
                modelsUpdated++;
            }

            entity.setName(truncate(trimOrDefault(item.getName(), modelId), 150));
            String resolvedProvider = deriveProvider(modelId, item.getProvider(), defaultProvider);
            String fallbackType = entity.getServiceType() != null
                    ? entity.getServiceType()
                    : (VoiceModelHelper.isVoiceProvider(resolvedProvider) ? "VOICE" : "IMAGE");
            String normServiceType = truncate(normalizeServiceType(item.getType(), fallbackType), 20);
            entity.setServiceType(normServiceType);
            String provKey = truncate(resolvedProvider.toLowerCase(Locale.ROOT), 64);
            AiProvider provEntity = providerCache.computeIfAbsent(
                    provKey, k -> resolveOrCreateProvider(resolvedProvider, normServiceType));
            entity.setAiProvider(provEntity);
            entity.setCapabilities(serializeCaps(item.getCaps(), entity.getCapabilities() != null ? entity.getCapabilities() : "{}"));
            String upstreamAvatar = trimOrNull(item.getAvatarUrl());
            if (upstreamAvatar != null) {
                entity.setAvatarUrl(truncateNullable(upstreamAvatar, 500));
            }
            entity.setIsActive(parseFlexibleBoolean(item.getIsActive(), entity.getIsActive() != null ? entity.getIsActive() : true));
            entity.setIsMaintenance(parseFlexibleBoolean(item.getIsMaintenance(), entity.getIsMaintenance() != null ? entity.getIsMaintenance() : false));
            if (item.getDisplayOrder() != null) {
                entity.setDisplayOrder(item.getDisplayOrder());
            } else if (isNew) {
                entity.setDisplayOrder(nextDisplayOrder++);
            }

            modelMap.put(modelId, entity);
            modelsToSaveById.put(modelId, entity);
        }

        if (!modelsToSaveById.isEmpty()) {
            List<AiModel> savedModels = aiModelRepository.saveAll(modelsToSaveById.values());
            for (AiModel saved : savedModels) {
                modelMap.put(saved.getId(), saved);
            }
        }

        List<AiModelPricing> allExistingPricing = pricingRepository.findAll();
        if (replaceModelPricing && !incomingPricing.isEmpty()) {
            Set<String> pricingTargetModelIds = incomingPricing.stream()
                    .filter(p -> p != null && p.getModel() != null && !p.getModel().isBlank())
                    .map(p -> truncate(p.getModel().trim(), 100))
                    .filter(modelMap::containsKey)
                    .collect(Collectors.toSet());

            if (!pricingTargetModelIds.isEmpty()) {
                List<AiModelPricing> toDelete = allExistingPricing.stream()
                        .filter(p -> p.getModel() != null && pricingTargetModelIds.contains(p.getModel().getId()))
                        .toList();
                if (!toDelete.isEmpty()) {
                    pricingRepository.deleteAll(toDelete);
                    pricingRepository.flush();
                    Set<Long> deletedIds = toDelete.stream().map(AiModelPricing::getId).collect(Collectors.toSet());
                    allExistingPricing = allExistingPricing.stream()
                            .filter(p -> !deletedIds.contains(p.getId()))
                            .toList();
                }
            }
        }

        Map<String, AiModelPricing> existingPricingByKey = new LinkedHashMap<>();
        for (AiModelPricing p : allExistingPricing) {
            if (p.getModel() == null) continue;
            existingPricingByKey.put(
                    pricingKey(p.getModel().getId(), p.getCapabilityCode(), p.getResolution(), p.getDuration()),
                    p
            );
        }

        int pricingCreated = 0;
        int pricingUpdated = 0;
        int pricingSkipped = 0;
        Map<String, Set<String>> modelPricingCaps = new LinkedHashMap<>();
        Map<String, AiModelPricing> pricingToSaveByKey = new LinkedHashMap<>();

        for (UpstreamPricingItem pItem : incomingPricing) {
            if (pItem == null || pItem.getModel() == null || pItem.getModel().isBlank() || pItem.getSellPrice() == null) {
                pricingSkipped++;
                continue;
            }
            if (pItem.getSellPrice().compareTo(BigDecimal.ZERO) < 0) {
                pricingSkipped++;
                continue;
            }
            String modelId = truncate(pItem.getModel().trim(), 100);
            AiModel targetModel = modelMap.get(modelId);
            if (targetModel == null) {
                pricingSkipped++;
                continue;
            }
            touchedModelIds.add(modelId);

            String resolvedCap = resolveCapabilityCode(
                    pItem.getInputMode(),
                    modelModesMap.get(modelId),
                    pItem.getServiceType(),
                    targetModel.getServiceType()
            );
            modelPricingCaps.computeIfAbsent(modelId, k -> new LinkedHashSet<>()).add(resolvedCap);

            String resolution = truncateNullable(trimOrNull(pItem.getResolution()), 20);
            String duration = truncateNullable(trimOrNull(pItem.getDuration()), 20);
            String priceUnit = truncate(trimOrDefault(pItem.getPriceUnit(), "PER_GENERATION").toUpperCase(Locale.ROOT), 30);

            BigDecimal upstreamSell = pItem.getSellPrice().setScale(4, RoundingMode.HALF_UP);
            BigDecimal computedSell = pItem.getSellPrice().multiply(multiplier).setScale(4, RoundingMode.HALF_UP);
            BigDecimal computedCost = pItem.getCostPrice() != null
                    ? pItem.getCostPrice().setScale(4, RoundingMode.HALF_UP)
                    : (storeSellAsCost ? upstreamSell : null);

            String key = pricingKey(modelId, resolvedCap, resolution, duration);
            AiModelPricing existingPrice = existingPricingByKey.get(key);
            if (existingPrice != null && !updateExistingPricing) {
                pricingSkipped++;
                continue;
            }

            boolean isNewPrice = (existingPrice == null);
            AiModelPricing pricingEntity = isNewPrice ? new AiModelPricing() : existingPrice;
            if (isNewPrice) {
                pricingCreated++;
            } else if (!pricingToSaveByKey.containsKey(key)) {
                pricingUpdated++;
            }

            pricingEntity.setModel(targetModel);
            pricingEntity.setCapabilityCode(resolvedCap);
            pricingEntity.setResolution(resolution);
            pricingEntity.setDuration(duration);
            pricingEntity.setPriceUnit(priceUnit);
            pricingEntity.setSellPrice(computedSell);
            if (computedCost != null || isNewPrice) {
                pricingEntity.setCostPrice(computedCost);
            }

            existingPricingByKey.put(key, pricingEntity);
            pricingToSaveByKey.put(key, pricingEntity);
        }

        if (!pricingToSaveByKey.isEmpty()) {
            pricingRepository.saveAll(pricingToSaveByKey.values());
        }

        int capabilitiesSynced = 0;
        if (targetGroup != null && !touchedModelIds.isEmpty()) {
            Map<String, AiCapability> existingCapByKey = new LinkedHashMap<>();
            Map<String, List<AiCapability>> capsByModel = new LinkedHashMap<>();
            for (AiCapability cap : capabilityRepository.findAll()) {
                if (cap.getModel() == null || cap.getCapabilityCode() == null) continue;
                String mId = cap.getModel().getId();
                existingCapByKey.put(capKey(mId, cap.getCapabilityCode()), cap);
                capsByModel.computeIfAbsent(mId, k -> new ArrayList<>()).add(cap);
            }

            List<AiCapability> capsToSave = new ArrayList<>();
            for (String modelId : touchedModelIds) {
                AiModel targetModel = modelMap.get(modelId);
                if (targetModel == null) continue;

                Set<String> desiredCaps = new LinkedHashSet<>();
                List<String> jsonModes = modelModesMap.get(modelId);
                if (jsonModes != null) {
                    desiredCaps.addAll(jsonModes);
                }
                Set<String> pricingCaps = modelPricingCaps.get(modelId);
                if (pricingCaps != null) {
                    desiredCaps.addAll(pricingCaps);
                }
                if (desiredCaps.isEmpty()) {
                    desiredCaps.add(defaultCapabilityForService(targetModel.getServiceType()));
                }

                for (String capCode : desiredCaps) {
                    String cleanCap = truncate(capCode.trim().toLowerCase(Locale.ROOT), 30);
                    String cKey = capKey(modelId, cleanCap);
                    AiCapability cap = existingCapByKey.get(cKey);
                    if (cap == null) {
                        cap = AiCapability.builder()
                                .model(targetModel)
                                .capabilityCode(cleanCap)
                                .name(truncate(targetModel.getName() + " (" + cleanCap.toUpperCase(Locale.ROOT) + ")", 150))
                                .dispatchGroup(targetGroup)
                                .isActive(true)
                                .build();
                    } else {
                        cap.setDispatchGroup(targetGroup);
                        cap.setIsActive(true);
                    }
                    capsToSave.add(cap);
                }

                for (AiCapability existingCap : capsByModel.getOrDefault(modelId, Collections.emptyList())) {
                    String normalized = existingCap.getCapabilityCode().trim().toLowerCase(Locale.ROOT);
                    if (!desiredCaps.contains(normalized)) {
                        existingCap.setDispatchGroup(targetGroup);
                        existingCap.setIsActive(true);
                        capsToSave.add(existingCap);
                    }
                }
            }

            if (!capsToSave.isEmpty()) {
                capabilityRepository.saveAll(capsToSave);
                capabilitiesSynced = capsToSave.size();
            }
        }

        return AdminBulkSyncModelsResponse.builder()
                .modelsCreated(modelsCreated)
                .modelsUpdated(modelsUpdated)
                .modelsSkipped(modelsSkipped)
                .capabilitiesSynced(capabilitiesSynced)
                .pricingCreated(pricingCreated)
                .pricingUpdated(pricingUpdated)
                .pricingSkipped(pricingSkipped)
                .totalModelsProcessed(incomingModels.size())
                .totalPricingProcessed(incomingPricing.size())
                .build();
    }

    private String pricingKey(String modelId, String capabilityCode, String resolution, String duration) {
        return modelId.toLowerCase(Locale.ROOT)
                + "|" + trimOrDefault(capabilityCode, "default").toLowerCase(Locale.ROOT)
                + "|" + trimOrDefault(resolution, "")
                + "|" + trimOrDefault(duration, "");
    }

    private String capKey(String modelId, String capabilityCode) {
        return modelId.toLowerCase(Locale.ROOT) + "::" + capabilityCode.trim().toLowerCase(Locale.ROOT);
    }

    private String resolveCapabilityCode(String inputMode, List<String> modelModes, String pricingServiceType, String modelServiceType) {
        String cleanMode = trimOrNull(inputMode);
        if (cleanMode != null) {
            return truncate(cleanMode.toLowerCase(Locale.ROOT), 30);
        }
        if (modelModes != null && !modelModes.isEmpty()) {
            return truncate(modelModes.get(0).toLowerCase(Locale.ROOT), 30);
        }
        String type = trimOrNull(pricingServiceType) != null ? pricingServiceType : modelServiceType;
        return defaultCapabilityForService(type);
    }

    private String defaultCapabilityForService(String serviceType) {
        if (serviceType == null) return "t2i";
        String upper = serviceType.trim().toUpperCase(Locale.ROOT);
        if ("VOICE".equals(upper) || "AUDIO".equals(upper) || "TTS".equals(upper)) return "tts";
        if ("VIDEO".equals(upper)) return "t2v";
        if ("SCRIPT".equals(upper) || "TEXT".equals(upper) || "LLM".equals(upper)) return "script";
        return "t2i";
    }

    private String normalizeServiceType(String rawType, String fallback) {
        String clean = trimOrNull(rawType);
        if (clean == null) {
            return fallback != null ? fallback.trim().toUpperCase(Locale.ROOT) : "IMAGE";
        }
        String upper = clean.toUpperCase(Locale.ROOT);
        if ("TEXT".equals(upper) || "CHAT".equals(upper) || "LLM".equals(upper)) return "SCRIPT";
        if ("AUDIO".equals(upper) || "SPEECH".equals(upper) || "TTS".equals(upper)) return "VOICE";
        return upper;
    }

    private String deriveProvider(String modelId, String itemProvider, String defaultProvider) {
        String cleanProvider = trimOrNull(itemProvider);
        if (cleanProvider != null) {
            return cleanProvider;
        }
        int slashIdx = modelId.indexOf('/');
        if (slashIdx > 0 && slashIdx <= 35) {
            return modelId.substring(0, slashIdx).trim();
        }
        return trimOrDefault(defaultProvider, "jencastudio");
    }

    private String serializeCaps(JsonNode caps, String fallback) {
        if (caps == null || caps.isNull()) {
            return fallback != null && !fallback.isBlank() ? fallback : "{}";
        }
        if (caps.isTextual()) {
            String text = caps.asText().trim();
            return text.isBlank() ? "{}" : text;
        }
        try {
            return objectMapper.writeValueAsString(caps);
        } catch (Exception ex) {
            return "{}";
        }
    }

    private List<String> extractModesFromJsonNode(JsonNode caps) {
        if (caps == null || caps.isNull()) {
            return Collections.emptyList();
        }
        if (caps.isTextual()) {
            return extractModesFromCapsString(caps.asText());
        }
        if (caps.isObject() && caps.has("modes") && caps.get("modes").isArray()) {
            List<String> modes = new ArrayList<>();
            for (JsonNode m : caps.get("modes")) {
                if (m != null && !m.asText("").isBlank()) {
                    modes.add(m.asText().trim().toLowerCase(Locale.ROOT));
                }
            }
            return modes;
        }
        return Collections.emptyList();
    }

    private List<String> extractModesFromCapsString(String capsJson) {
        if (capsJson == null || capsJson.isBlank()) {
            return Collections.emptyList();
        }
        try {
            JsonNode node = objectMapper.readTree(capsJson);
            if (node != null && node.isObject() && node.has("modes") && node.get("modes").isArray()) {
                List<String> modes = new ArrayList<>();
                for (JsonNode m : node.get("modes")) {
                    if (m != null && !m.asText("").isBlank()) {
                        modes.add(m.asText().trim().toLowerCase(Locale.ROOT));
                    }
                }
                return modes;
            }
        } catch (Exception ignored) {
        }
        return Collections.emptyList();
    }

    private boolean parseFlexibleBoolean(Object value, boolean defaultValue) {
        if (value == null) return defaultValue;
        if (value instanceof Boolean b) return b;
        if (value instanceof Number n) return n.intValue() != 0;
        String s = value.toString().trim();
        if (s.isEmpty()) return defaultValue;
        return "1".equals(s) || "true".equalsIgnoreCase(s) || "yes".equalsIgnoreCase(s);
    }

    private String trimOrNull(String val) {
        if (val == null) return null;
        String trimmed = val.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String trimOrDefault(String val, String fallback) {
        String trimmed = trimOrNull(val);
        return trimmed != null ? trimmed : fallback;
    }

    private String truncate(String val, int maxLength) {
        if (val == null) return "";
        return val.length() <= maxLength ? val : val.substring(0, maxLength);
    }

    private String truncateNullable(String val, int maxLength) {
        if (val == null) return null;
        return val.length() <= maxLength ? val : val.substring(0, maxLength);
    }

    @Override
    @Transactional
    public AdminBulkCreateDispatchGroupsResponse bulkCreateDispatchGroups(AdminBulkCreateDispatchGroupsRequest request) {
        if (request.getClusters() == null || request.getClusters().isEmpty()) {
            throw new IllegalArgumentException("Danh sách cụm điều phối cần tạo không được để trống");
        }

        boolean skipExisting = !Boolean.FALSE.equals(request.getSkipExisting());
        String defaultStrategy = truncate(trimOrDefault(request.getStrategy(), "PRIORITY_FAILOVER").toUpperCase(Locale.ROOT), 30);
        String failoverCodes = truncate(trimOrDefault(request.getFailoverStatusCodes(), "429,500,502,503,504"), 100);
        int maxRetries = request.getMaxRetriesPerUpstream() != null && request.getMaxRetriesPerUpstream() > 0
                ? request.getMaxRetriesPerUpstream()
                : 1;
        int timeoutMs = request.getTimeoutMs() != null && request.getTimeoutMs() >= 1000
                ? request.getTimeoutMs()
                : 30000;

        Set<String> existingCodesLower = dispatchGroupRepository.findAll().stream()
                .map(AiDispatchGroup::getGroupCode)
                .filter(Objects::nonNull)
                .map(c -> c.trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toCollection(HashSet::new));

        AdminBulkCreateDispatchGroupsRequest.InitialNodeTemplate nodeTpl = request.getInitialNode();
        boolean hasInitialNode = nodeTpl != null && trimOrNull(nodeTpl.getEndpointUrl()) != null;

        int clustersCreated = 0;
        int clustersSkipped = 0;
        int nodesCreated = 0;
        List<String> createdGroupCodes = new ArrayList<>();
        List<String> skippedGroupCodes = new ArrayList<>();
        List<AiDispatchGroup> createdGroups = new ArrayList<>();

        for (AdminBulkCreateDispatchGroupsRequest.ClusterItem item : request.getClusters()) {
            if (item == null) continue;
            String rawName = trimOrNull(item.getName());
            String rawCode = trimOrNull(item.getGroupCode());
            if (rawName == null && rawCode == null) continue;

            String finalName = truncate(rawName != null ? rawName : rawCode, 150);
            String finalCode = rawCode != null
                    ? truncate(rawCode, 100)
                    : generateClusterCode(finalName, existingCodesLower);

            String lowerCode = finalCode.toLowerCase(Locale.ROOT);
            if (existingCodesLower.contains(lowerCode)) {
                if (!skipExisting) {
                    throw new IllegalArgumentException("Mã cụm điều phối đã tồn tại: " + finalCode);
                }
                clustersSkipped++;
                skippedGroupCodes.add(finalCode);
                continue;
            }
            existingCodesLower.add(lowerCode);

            String itemStrategy = trimOrNull(item.getStrategy()) != null
                    ? truncate(item.getStrategy().trim().toUpperCase(Locale.ROOT), 30)
                    : defaultStrategy;

            AiDispatchGroup group = AiDispatchGroup.builder()
                    .groupCode(finalCode)
                    .name(finalName)
                    .strategy(itemStrategy)
                    .failoverStatusCodes(failoverCodes)
                    .maxRetriesPerUpstream(maxRetries)
                    .timeoutMs(timeoutMs)
                    .upstreamEndpoints(new ArrayList<>())
                    .build();

            AiDispatchGroup savedGroup = dispatchGroupRepository.save(group);
            clustersCreated++;
            createdGroupCodes.add(finalCode);

            if (hasInitialNode) {
                AiUpstreamEndpoint endpoint = buildEndpointForGroup(
                        savedGroup,
                        nodeTpl.getName(),
                        nodeTpl.getPriority(),
                        nodeTpl.getWeight(),
                        nodeTpl.getEndpointUrl(),
                        nodeTpl.getPollingUrlTemplate(),
                        nodeTpl.getMediaUploadUrl(),
                        nodeTpl.getHttpMethod(),
                        nodeTpl.getHeadersTemplate(),
                        nodeTpl.getApiKey(),
                        nodeTpl.getRequestBodyTemplate(),
                        nodeTpl.getResponseMapping(),
                        nodeTpl.getPollResponseMapping(),
                        nodeTpl.getIsActive()
                );

                AiUpstreamEndpoint savedEndpoint = upstreamEndpointRepository.save(endpoint);
                if (savedGroup.getUpstreamEndpoints() == null) {
                    savedGroup.setUpstreamEndpoints(new ArrayList<>());
                }
                savedGroup.getUpstreamEndpoints().add(savedEndpoint);
                nodesCreated++;
            }

            createdGroups.add(savedGroup);
        }

        return AdminBulkCreateDispatchGroupsResponse.builder()
                .clustersCreated(clustersCreated)
                .clustersSkipped(clustersSkipped)
                .nodesCreated(nodesCreated)
                .createdGroupCodes(createdGroupCodes)
                .skippedGroupCodes(skippedGroupCodes)
                .groups(createdGroups)
                .build();
    }

    @Override
    @Transactional
    public AdminBulkUpdateModelsResponse bulkUpdateModels(AdminBulkUpdateModelsRequest request) {
        if (request.getModelIds() == null || request.getModelIds().isEmpty()) {
            throw new IllegalArgumentException("Danh sách modelIds không được để trống");
        }

        boolean clearCluster = Boolean.TRUE.equals(request.getClearDispatchGroup());
        AiDispatchGroup targetGroup = null;
        if (!clearCluster && request.getDispatchGroupId() != null) {
            targetGroup = dispatchGroupRepository.findById(request.getDispatchGroupId())
                    .orElseThrow(() -> new ResourceNotFoundException("AiDispatchGroup", "id", request.getDispatchGroupId()));
        }

        Set<String> uniqueIds = new LinkedHashSet<>();
        for (String id : request.getModelIds()) {
            if (id != null && !id.isBlank()) {
                uniqueIds.add(id.trim());
            }
        }
        if (uniqueIds.isEmpty()) {
            throw new IllegalArgumentException("Không có Model ID hợp lệ để cập nhật");
        }

        Map<String, AiModel> foundModels = new LinkedHashMap<>();
        for (AiModel model : aiModelRepository.findAllById(uniqueIds)) {
            foundModels.put(model.getId(), model);
        }

        Map<String, List<AiCapability>> capsByModel = new LinkedHashMap<>();
        if (clearCluster || targetGroup != null) {
            for (AiCapability cap : capabilityRepository.findAll()) {
                if (cap.getModel() == null) continue;
                capsByModel.computeIfAbsent(cap.getModel().getId(), k -> new ArrayList<>()).add(cap);
            }
        }

        String newProvider = trimOrNull(request.getProvider());
        String newServiceType = trimOrNull(request.getServiceType());
        boolean clearAvatar = Boolean.TRUE.equals(request.getClearAvatarUrl());
        String newAvatarUrl = trimOrNull(request.getAvatarUrl());
        BigDecimal markup = request.getSellPriceMarkup();

        List<String> notFoundIds = new ArrayList<>();
        List<AiModel> modelsToSave = new ArrayList<>();
        List<AiCapability> capsToSave = new ArrayList<>();
        List<AiCapability> capsToDelete = new ArrayList<>();
        List<AiModelPricing> pricingToSave = new ArrayList<>();
        int pricingUpdated = 0;

        for (String modelId : uniqueIds) {
            AiModel model = foundModels.get(modelId);
            if (model == null) {
                notFoundIds.add(modelId);
                continue;
            }

            if (newServiceType != null) {
                model.setServiceType(truncate(normalizeServiceType(newServiceType, model.getServiceType()), 20));
            }
            if (newProvider != null) {
                model.setAiProvider(resolveOrCreateProvider(newProvider, model.getServiceType()));
            }
            if (clearAvatar) {
                model.setAvatarUrl(null);
            } else if (newAvatarUrl != null) {
                model.setAvatarUrl(truncateNullable(newAvatarUrl, 500));
            }
            if (request.getIsActive() != null) {
                model.setIsActive(request.getIsActive());
            }
            if (request.getIsMaintenance() != null) {
                model.setIsMaintenance(request.getIsMaintenance());
            }
            modelsToSave.add(model);

            if (markup != null) {
                for (AiModelPricing pricing : pricingRepository.findByModelId(model.getId())) {
                    if (pricing.getCostPrice() != null) {
                        pricing.setSellPrice(pricing.getCostPrice().multiply(markup).setScale(2, RoundingMode.HALF_UP));
                        pricingToSave.add(pricing);
                        pricingUpdated++;
                    }
                }
            }

            List<AiCapability> existingCaps = capsByModel.getOrDefault(model.getId(), Collections.emptyList());
            if (clearCluster) {
                capsToDelete.addAll(existingCaps);
            } else if (targetGroup != null) {
                if (existingCaps.isEmpty()) {
                    List<String> modes = extractModesFromCapsString(model.getCapabilities());
                    Set<String> codesToCreate = new LinkedHashSet<>(modes);
                    if (codesToCreate.isEmpty()) {
                        codesToCreate.add(defaultCapabilityForService(model.getServiceType()));
                    }
                    for (String capCode : codesToCreate) {
                        String cleanCap = truncate(capCode.trim().toLowerCase(Locale.ROOT), 30);
                        capsToSave.add(AiCapability.builder()
                                .model(model)
                                .capabilityCode(cleanCap)
                                .name(truncate(model.getName() + " (" + cleanCap.toUpperCase(Locale.ROOT) + ")", 150))
                                .dispatchGroup(targetGroup)
                                .isActive(true)
                                .build());
                    }
                } else {
                    for (AiCapability cap : existingCaps) {
                        cap.setDispatchGroup(targetGroup);
                        cap.setIsActive(true);
                        capsToSave.add(cap);
                    }
                }
            }
        }

        if (!modelsToSave.isEmpty()) {
            aiModelRepository.saveAll(modelsToSave);
        }
        if (!capsToDelete.isEmpty()) {
            capabilityRepository.deleteAll(capsToDelete);
        }
        if (!capsToSave.isEmpty()) {
            capabilityRepository.saveAll(capsToSave);
        }
        if (!pricingToSave.isEmpty()) {
            pricingRepository.saveAll(pricingToSave);
        }

        return AdminBulkUpdateModelsResponse.builder()
                .modelsUpdated(modelsToSave.size())
                .modelsNotFound(notFoundIds.size())
                .capabilitiesUpdated(clearCluster ? capsToDelete.size() : capsToSave.size())
                .pricingUpdated(pricingUpdated)
                .notFoundIds(notFoundIds)
                .build();
    }

    @Override
    @Transactional
    public AdminBulkDeleteDispatchGroupsResponse bulkDeleteDispatchGroups(AdminBulkDeleteDispatchGroupsRequest request) {
        if (request.getDispatchGroupIds() == null || request.getDispatchGroupIds().isEmpty()) {
            throw new IllegalArgumentException("Danh sách cụm cần xóa không được để trống");
        }

        Set<Long> requestedIds = new LinkedHashSet<>();
        for (Long id : request.getDispatchGroupIds()) {
            if (id != null) requestedIds.add(id);
        }

        Map<Long, AiDispatchGroup> foundById = dispatchGroupRepository.findAllById(requestedIds).stream()
                .collect(Collectors.toMap(AiDispatchGroup::getId, g -> g, (a, b) -> a, LinkedHashMap::new));

        List<Long> notFoundIds = new ArrayList<>();
        for (Long id : requestedIds) {
            if (!foundById.containsKey(id)) {
                notFoundIds.add(id);
            }
        }

        if (foundById.isEmpty()) {
            return AdminBulkDeleteDispatchGroupsResponse.builder()
                    .clustersDeleted(0)
                    .nodesDeleted(0)
                    .capabilitiesUnbound(0)
                    .notFoundIds(notFoundIds)
                    .build();
        }

        Set<Long> foundIds = foundById.keySet();
        List<AiCapability> linkedCaps = capabilityRepository.findAll().stream()
                .filter(c -> c.getDispatchGroup() != null && foundIds.contains(c.getDispatchGroup().getId()))
                .toList();
        if (!linkedCaps.isEmpty()) {
            capabilityRepository.deleteAll(linkedCaps);
            capabilityRepository.flush();
        }

        List<AiUpstreamEndpoint> linkedEndpoints = upstreamEndpointRepository.findAll().stream()
                .filter(ep -> ep.getDispatchGroup() != null && foundIds.contains(ep.getDispatchGroup().getId()))
                .toList();
        int nodesDeleted = linkedEndpoints.size();
        if (!linkedEndpoints.isEmpty()) {
            for (AiDispatchGroup group : foundById.values()) {
                if (group.getUpstreamEndpoints() != null) {
                    group.getUpstreamEndpoints().clear();
                }
            }
            upstreamEndpointRepository.deleteAll(linkedEndpoints);
            upstreamEndpointRepository.flush();
        }

        dispatchGroupRepository.deleteAll(foundById.values());
        dispatchGroupRepository.flush();

        return AdminBulkDeleteDispatchGroupsResponse.builder()
                .clustersDeleted(foundById.size())
                .nodesDeleted(nodesDeleted)
                .capabilitiesUnbound(linkedCaps.size())
                .notFoundIds(notFoundIds)
                .build();
    }

    @Override
    @Transactional
    public AdminBulkUpstreamEndpointsResponse bulkCreateUpstreamEndpoints(AdminBulkCreateUpstreamEndpointsRequest request) {
        if (request.getDispatchGroupIds() == null || request.getDispatchGroupIds().isEmpty()) {
            throw new IllegalArgumentException("Vui lòng chọn ít nhất 1 cụm điều phối");
        }
        if (trimOrNull(request.getEndpointUrl()) == null) {
            throw new IllegalArgumentException("Endpoint URL không được để trống");
        }

        Set<Long> requestedGroupIds = new LinkedHashSet<>();
        for (Long id : request.getDispatchGroupIds()) {
            if (id != null) requestedGroupIds.add(id);
        }

        Map<Long, AiDispatchGroup> groupsById = dispatchGroupRepository.findAllById(requestedGroupIds).stream()
                .collect(Collectors.toMap(AiDispatchGroup::getId, g -> g, (a, b) -> a, LinkedHashMap::new));

        List<Long> notFoundIds = new ArrayList<>();
        List<AiUpstreamEndpoint> toSave = new ArrayList<>();

        for (Long groupId : requestedGroupIds) {
            AiDispatchGroup group = groupsById.get(groupId);
            if (group == null) {
                notFoundIds.add(groupId);
                continue;
            }
            AiUpstreamEndpoint ep = buildEndpointForGroup(
                    group,
                    request.getName(),
                    request.getPriority(),
                    request.getWeight(),
                    request.getEndpointUrl(),
                    request.getPollingUrlTemplate(),
                    request.getMediaUploadUrl(),
                    request.getHttpMethod(),
                    request.getHeadersTemplate(),
                    request.getApiKey(),
                    request.getRequestBodyTemplate(),
                    request.getResponseMapping(),
                    request.getPollResponseMapping(),
                    request.getIsActive()
            );
            toSave.add(ep);
        }

        if (!toSave.isEmpty()) {
            List<AiUpstreamEndpoint> saved = upstreamEndpointRepository.saveAll(toSave);
            for (AiUpstreamEndpoint ep : saved) {
                AiDispatchGroup parent = ep.getDispatchGroup();
                if (parent != null) {
                    if (parent.getUpstreamEndpoints() == null) {
                        parent.setUpstreamEndpoints(new ArrayList<>());
                    }
                    parent.getUpstreamEndpoints().add(ep);
                }
            }
        }

        return AdminBulkUpstreamEndpointsResponse.builder()
                .nodesCreated(toSave.size())
                .notFoundCount(notFoundIds.size())
                .notFoundIds(notFoundIds)
                .build();
    }

    @Override
    @Transactional
    public AdminBulkUpstreamEndpointsResponse bulkUpdateUpstreamEndpoints(AdminBulkUpdateUpstreamEndpointsRequest request) {
        List<Long> notFoundIds = new ArrayList<>();
        Map<Long, AiUpstreamEndpoint> targets = resolveTargetEndpoints(
                request.getEndpointIds(),
                request.getDispatchGroupIds(),
                notFoundIds
        );

        String newEndpointUrl = trimOrNull(request.getEndpointUrl());
        boolean clearPolling = Boolean.TRUE.equals(request.getClearPollingUrl());
        String newPollingUrl = trimOrNull(request.getPollingUrlTemplate());
        boolean clearMediaUpload = Boolean.TRUE.equals(request.getClearMediaUploadUrl());
        String newMediaUploadUrl = trimOrNull(request.getMediaUploadUrl());
        String newName = trimOrNull(request.getName());
        String newMethod = trimOrNull(request.getHttpMethod());
        String newHeaders = trimOrNull(request.getHeadersTemplate());
        boolean clearApiKey = Boolean.TRUE.equals(request.getClearApiKey());
        String newApiKey = trimOrNull(request.getApiKey());
        String newBody = trimOrNull(request.getRequestBodyTemplate());
        String newResponseMap = trimOrNull(request.getResponseMapping());
        String newPollMap = trimOrNull(request.getPollResponseMapping());
        boolean resetHealth = Boolean.TRUE.equals(request.getResetHealth());

        List<AiUpstreamEndpoint> toSave = new ArrayList<>();
        for (AiUpstreamEndpoint ep : targets.values()) {
            AiDispatchGroup parent = ep.getDispatchGroup();
            String clusterName = parent != null ? parent.getName() : "";
            String clusterCode = parent != null ? parent.getGroupCode() : "";

            if (newName != null) {
                ep.setName(truncate(replaceClusterPlaceholders(newName, clusterName, clusterCode), 150));
            }
            if (request.getPriority() != null) {
                ep.setPriority(request.getPriority());
            }
            if (request.getWeight() != null) {
                ep.setWeight(request.getWeight());
            }
            if (newEndpointUrl != null) {
                String resolvedUrl = replaceClusterPlaceholders(newEndpointUrl, clusterName, clusterCode);
                validateHttpUrl(resolvedUrl, "Endpoint URL không hợp lệ");
                ep.setEndpointUrl(truncate(resolvedUrl.trim(), 500));
            }
            if (clearPolling) {
                ep.setPollingUrlTemplate(null);
            } else if (newPollingUrl != null) {
                String resolvedPoll = replaceClusterPlaceholders(newPollingUrl, clusterName, clusterCode);
                validateHttpUrl(resolvedPoll, "Polling URL template không hợp lệ");
                ep.setPollingUrlTemplate(truncate(resolvedPoll.trim(), 500));
            }
            if (clearMediaUpload) {
                ep.setMediaUploadUrl(null);
            } else if (newMediaUploadUrl != null) {
                String resolvedMediaUpload = replaceClusterPlaceholders(newMediaUploadUrl, clusterName, clusterCode);
                validateHttpUrl(resolvedMediaUpload, "Media Upload URL không hợp lệ");
                ep.setMediaUploadUrl(truncate(resolvedMediaUpload.trim(), 500));
            }
            if (newMethod != null) {
                ep.setHttpMethod(truncate(newMethod.toUpperCase(Locale.ROOT), 10));
            }
            if (newHeaders != null) {
                ep.setHeadersTemplate(newHeaders);
            }
            if (clearApiKey) {
                ep.setApiKeyEncrypted(null);
            } else if (newApiKey != null) {
                ep.setApiKeyEncrypted(truncate(newApiKey, 500));
            }
            if (newBody != null) {
                ep.setRequestBodyTemplate(replaceClusterPlaceholders(newBody, clusterName, clusterCode));
            }
            if (newResponseMap != null) {
                ep.setResponseMapping(newResponseMap);
            }
            if (newPollMap != null) {
                ep.setPollResponseMapping(newPollMap);
            }
            if (request.getIsActive() != null) {
                ep.setIsActive(request.getIsActive());
            }
            if (resetHealth) {
                ep.setHealthStatus("HEALTHY");
                ep.setConsecutiveFailures(0);
                ep.setLastFailedAt(null);
                ep.setLastErrorMessage(null);
            }
            toSave.add(ep);
        }

        if (!toSave.isEmpty()) {
            upstreamEndpointRepository.saveAll(toSave);
        }

        return AdminBulkUpstreamEndpointsResponse.builder()
                .nodesUpdated(toSave.size())
                .notFoundCount(notFoundIds.size())
                .notFoundIds(notFoundIds)
                .build();
    }

    @Override
    @Transactional
    public AdminBulkUpstreamEndpointsResponse bulkDeleteUpstreamEndpoints(AdminBulkDeleteUpstreamEndpointsRequest request) {
        List<Long> notFoundIds = new ArrayList<>();
        Map<Long, AiUpstreamEndpoint> targets = resolveTargetEndpoints(
                request.getEndpointIds(),
                request.getDispatchGroupIds(),
                notFoundIds
        );

        int deletedCount = targets.size();
        if (!targets.isEmpty()) {
            Set<Long> targetIds = targets.keySet();
            for (AiUpstreamEndpoint ep : targets.values()) {
                AiDispatchGroup parent = ep.getDispatchGroup();
                if (parent != null && parent.getUpstreamEndpoints() != null) {
                    parent.getUpstreamEndpoints().removeIf(item -> targetIds.contains(item.getId()));
                }
            }
            upstreamEndpointRepository.deleteAll(targets.values());
            upstreamEndpointRepository.flush();
        }

        return AdminBulkUpstreamEndpointsResponse.builder()
                .nodesDeleted(deletedCount)
                .notFoundCount(notFoundIds.size())
                .notFoundIds(notFoundIds)
                .build();
    }

    private Map<Long, AiUpstreamEndpoint> resolveTargetEndpoints(
            List<Long> endpointIds,
            List<Long> dispatchGroupIds,
            List<Long> notFoundIds
    ) {
        boolean hasEndpoints = endpointIds != null && endpointIds.stream().anyMatch(Objects::nonNull);
        boolean hasGroups = dispatchGroupIds != null && dispatchGroupIds.stream().anyMatch(Objects::nonNull);
        if (!hasEndpoints && !hasGroups) {
            throw new IllegalArgumentException("Vui lòng chọn ít nhất 1 Upstream Node hoặc Cụm Điều Phối");
        }

        Map<Long, AiUpstreamEndpoint> targets = new LinkedHashMap<>();
        if (hasEndpoints) {
            Set<Long> reqEpIds = endpointIds.stream().filter(Objects::nonNull).collect(Collectors.toCollection(LinkedHashSet::new));
            Map<Long, AiUpstreamEndpoint> foundEps = upstreamEndpointRepository.findAllById(reqEpIds).stream()
                    .collect(Collectors.toMap(AiUpstreamEndpoint::getId, ep -> ep, (a, b) -> a, LinkedHashMap::new));
            for (Long id : reqEpIds) {
                AiUpstreamEndpoint ep = foundEps.get(id);
                if (ep == null) {
                    notFoundIds.add(id);
                } else {
                    targets.put(ep.getId(), ep);
                }
            }
        }

        if (hasGroups) {
            Set<Long> reqGroupIds = dispatchGroupIds.stream().filter(Objects::nonNull).collect(Collectors.toCollection(LinkedHashSet::new));
            for (AiUpstreamEndpoint ep : upstreamEndpointRepository.findAll()) {
                if (ep.getDispatchGroup() != null && reqGroupIds.contains(ep.getDispatchGroup().getId())) {
                    targets.putIfAbsent(ep.getId(), ep);
                }
            }
        }
        return targets;
    }

    private AiUpstreamEndpoint buildEndpointForGroup(
            AiDispatchGroup group,
            String rawName,
            Integer priority,
            Integer weight,
            String rawEndpointUrl,
            String rawPollingUrl,
            String rawMediaUploadUrl,
            String httpMethod,
            String headersTemplate,
            String apiKey,
            String rawBodyTemplate,
            String responseMapping,
            String pollResponseMapping,
            Boolean isActive
    ) {
        String clusterName = group.getName();
        String clusterCode = group.getGroupCode();

        String resolvedEndpointUrl = replaceClusterPlaceholders(rawEndpointUrl, clusterName, clusterCode);
        validateHttpUrl(resolvedEndpointUrl, "Endpoint URL không hợp lệ");

        String resolvedPollingUrl = replaceClusterPlaceholders(rawPollingUrl, clusterName, clusterCode);
        if (resolvedPollingUrl != null && !resolvedPollingUrl.isBlank()) {
            validateHttpUrl(resolvedPollingUrl, "Polling URL template không hợp lệ");
        }

        String resolvedMediaUploadUrl = replaceClusterPlaceholders(rawMediaUploadUrl, clusterName, clusterCode);
        if (resolvedMediaUploadUrl != null && !resolvedMediaUploadUrl.isBlank()) {
            validateHttpUrl(resolvedMediaUploadUrl, "Media Upload URL không hợp lệ");
        }

        String defaultNodeName = "Node 1 - " + clusterName;
        String resolvedNodeName = replaceClusterPlaceholders(rawName, clusterName, clusterCode);
        String finalNodeName = truncate(trimOrDefault(resolvedNodeName, defaultNodeName), 150);

        String resolvedBodyTemplate = replaceClusterPlaceholders(rawBodyTemplate, clusterName, clusterCode);

        return AiUpstreamEndpoint.builder()
                .dispatchGroup(group)
                .name(finalNodeName)
                .priority(priority != null ? priority : 1)
                .weight(weight != null ? weight : 100)
                .endpointUrl(truncate(resolvedEndpointUrl.trim(), 500))
                .pollingUrlTemplate(truncateNullable(trimOrNull(resolvedPollingUrl), 500))
                .mediaUploadUrl(truncateNullable(trimOrNull(resolvedMediaUploadUrl), 500))
                .httpMethod(truncate(trimOrDefault(httpMethod, "POST").toUpperCase(Locale.ROOT), 10))
                .headersTemplate(trimOrDefault(headersTemplate, "{}"))
                .apiKeyEncrypted(truncateNullable(trimOrNull(apiKey), 500))
                .requestBodyTemplate(trimOrDefault(resolvedBodyTemplate, "{}"))
                .responseMapping(trimOrDefault(responseMapping, "{}"))
                .pollResponseMapping(trimOrDefault(pollResponseMapping, "{}"))
                .isActive(isActive != null ? isActive : true)
                .healthStatus("HEALTHY")
                .build();
    }

    private String generateClusterCode(String name, Set<String> takenLowerCodes) {
        String cleanName = name != null ? name.replace('đ', 'd').replace('Đ', 'D') : "cluster";
        String normalized = Normalizer.normalize(cleanName, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (normalized.isBlank()) {
            normalized = "cluster";
        }
        String base = normalized.startsWith("dg-") ? normalized : "dg-" + normalized;
        base = truncate(base, 90);
        String candidate = base;
        int suffix = 2;
        while (takenLowerCodes.contains(candidate.toLowerCase(Locale.ROOT))) {
            candidate = truncate(base, 88) + "-" + suffix++;
        }
        return candidate;
    }

    private String replaceClusterPlaceholders(String template, String clusterName, String clusterCode) {
        if (template == null) return null;
        return template
                .replace("{{CLUSTER_NAME}}", clusterName != null ? clusterName : "")
                .replace("{{CLUSTER_CODE}}", clusterCode != null ? clusterCode : "");
    }

    private void validateHttpUrl(String rawUrl, String errorMessage) {
        try {
            String forParsing = rawUrl.trim().replaceAll("\\{\\{?[A-Za-z0-9_.-]+\\}?\\}", "placeholder");
            outboundUrlValidator.requireSafeHttpUrl(forParsing);
        } catch (Exception ex) {
            throw new IllegalArgumentException(errorMessage, ex);
        }
    }

    // ---- AI Providers CRUD ----

    @Override
    @Transactional(readOnly = true)
    public List<AdminProviderResponse> listProviders(String serviceType) {
        List<AiProvider> all = aiProviderRepository.findAllByOrderByDisplayOrderAscNameAsc();
        List<AdminProviderResponse> result = new ArrayList<>();
        for (AiProvider p : all) {
            if (serviceType != null && !serviceType.isBlank() && !p.supportsServiceType(serviceType)) {
                continue;
            }
            result.add(mapToProviderResponse(p));
        }
        return result;
    }

    @Override
    @Transactional
    public AdminProviderResponse renameAndSaveProvider(String existingId, AdminProviderRequest request) {
        String oldId = normalizeProviderSlug(existingId);
        String newId = normalizeProviderSlug(request.getId());
        if (oldId.isBlank() || newId.isBlank()) {
            throw new IllegalArgumentException("Provider ID không hợp lệ");
        }
        if (oldId.equals(newId)) {
            request.setId(oldId);
            return saveProvider(request);
        }
        AiProvider oldProvider = aiProviderRepository.findById(oldId)
                .orElseThrow(() -> new ResourceNotFoundException("AiProvider", "id", existingId));
        if (aiProviderRepository.existsById(newId)) {
            throw new IllegalStateException("Provider slug '" + newId + "' đã tồn tại");
        }

        AiProvider newProvider = AiProvider.builder().id(newId).build();
        copyProviderFields(oldProvider, newProvider);
        newProvider.setId(newId);
        aiProviderRepository.saveAndFlush(newProvider);

        aiModelRepository.findAllByAiProviderId(oldId).forEach(model -> model.setAiProvider(newProvider));
        aiVoiceRepository.findAllByAiProviderId(oldId).forEach(voice -> voice.setAiProvider(newProvider));
        aiModelRepository.flush();
        aiVoiceRepository.flush();
        aiProviderRepository.delete(oldProvider);
        aiProviderRepository.flush();
        request.setId(newId);
        return saveProvider(request);
    }

    private void copyProviderFields(AiProvider source, AiProvider target) {
        target.setName(source.getName());
        target.setSubtitle(source.getSubtitle());
        target.setDescription(source.getDescription());
        target.setLogoUrl(source.getLogoUrl());
        target.setAvatarUrl(source.getAvatarUrl());
        target.setToneHex(source.getToneHex());
        target.setServiceTypes(source.getServiceTypes());
        target.setIsFree(source.getIsFree());
        target.setIsActive(source.getIsActive());
        target.setDisplayOrder(source.getDisplayOrder());
        target.setSpeedMin(source.getSpeedMin());
        target.setSpeedMax(source.getSpeedMax());
        target.setSpeedDefault(source.getSpeedDefault());
        target.setSpeedStep(source.getSpeedStep());
        target.setSpeedParamName(source.getSpeedParamName());
        target.setSupportsPitch(source.getSupportsPitch());
        target.setPitchMin(source.getPitchMin());
        target.setPitchMax(source.getPitchMax());
        target.setPitchDefault(source.getPitchDefault());
        target.setPitchStep(source.getPitchStep());
        target.setPitchParamName(source.getPitchParamName());
        target.setSupportsEmotions(source.getSupportsEmotions());
        target.setEmotionsJson(source.getEmotionsJson());
        target.setLanguagesJson(source.getLanguagesJson());
        target.setVoiceSyncUrl(source.getVoiceSyncUrl());
        target.setVoiceSyncApiKeyEncrypted(source.getVoiceSyncApiKeyEncrypted());
    }

    @Override
    @Transactional
    public AdminProviderResponse saveProvider(AdminProviderRequest request) {
        String cleanId = normalizeProviderSlug(request.getId());
        if (cleanId.isBlank()) {
            throw new IllegalArgumentException("Provider ID không hợp lệ");
        }
        AiProvider entity = aiProviderRepository.findById(cleanId).orElseGet(() -> AiProvider.builder()
                .id(cleanId)
                .build());

        entity.setName(truncate(request.getName().trim(), 120));
        entity.setSubtitle(truncateNullable(trimOrNull(request.getSubtitle()), 200));
        entity.setDescription(trimOrNull(request.getDescription()));
        entity.setLogoUrl(truncateNullable(trimOrNull(request.getLogoUrl()), 500));
        if (request.getAvatarUrl() != null) {
            entity.setAvatarUrl(truncateNullable(trimOrNull(request.getAvatarUrl()), 500));
        }
        String toneHex = trimOrNull(request.getToneHex());
        entity.setToneHex(toneHex != null ? truncate(toneHex, 20) : "#8ec8ff");
        entity.setServiceTypes(truncate(
                trimOrDefault(request.getServiceTypes(), entity.getServiceTypes() != null ? entity.getServiceTypes() : "IMAGE,VIDEO")
                        .toUpperCase(Locale.ROOT),
                100));
        if (request.getIsFree() != null) entity.setIsFree(request.getIsFree());
        if (request.getIsActive() != null) entity.setIsActive(request.getIsActive());
        if (request.getDisplayOrder() != null) entity.setDisplayOrder(request.getDisplayOrder());

        // Speed & Pitch upstream parameters
        if (request.getSpeedMin() != null) entity.setSpeedMin(request.getSpeedMin());
        if (request.getSpeedMax() != null) entity.setSpeedMax(Math.max(entity.getSpeedMin(), request.getSpeedMax()));
        if (request.getSpeedDefault() != null) {
            entity.setSpeedDefault(Math.max(entity.getSpeedMin(), Math.min(entity.getSpeedMax(), request.getSpeedDefault())));
        }
        if (request.getSpeedStep() != null && request.getSpeedStep() > 0) entity.setSpeedStep(request.getSpeedStep());
        if (trimOrNull(request.getSpeedParamName()) != null) {
            entity.setSpeedParamName(truncate(request.getSpeedParamName().trim(), 64));
        }

        if (request.getSupportsPitch() != null) entity.setSupportsPitch(request.getSupportsPitch());
        if (request.getPitchMin() != null) entity.setPitchMin(request.getPitchMin());
        if (request.getPitchMax() != null) entity.setPitchMax(Math.max(entity.getPitchMin(), request.getPitchMax()));
        if (request.getPitchDefault() != null) {
            entity.setPitchDefault(Math.max(entity.getPitchMin(), Math.min(entity.getPitchMax(), request.getPitchDefault())));
        }
        if (request.getPitchStep() != null && request.getPitchStep() > 0) entity.setPitchStep(request.getPitchStep());
        if (trimOrNull(request.getPitchParamName()) != null) {
            entity.setPitchParamName(truncate(request.getPitchParamName().trim(), 64));
        }

        if (request.getSupportsEmotions() != null) entity.setSupportsEmotions(request.getSupportsEmotions());
        if (request.getEmotions() != null) {
            try {
                entity.setEmotionsJson(objectMapper.writeValueAsString(request.getEmotions()));
            } catch (Exception ignored) {
            }
        }
        if (request.getLanguages() != null) {
            try {
                entity.setLanguagesJson(objectMapper.writeValueAsString(request.getLanguages()));
            } catch (Exception ignored) {
            }
        }
        if (request.getVoiceSyncUrl() != null) {
            entity.setVoiceSyncUrl(truncateNullable(trimOrNull(request.getVoiceSyncUrl()), 500));
        }
        if (trimOrNull(request.getVoiceSyncApiKey()) != null) {
            entity.setVoiceSyncApiKeyEncrypted(truncateNullable(request.getVoiceSyncApiKey().trim(), 500));
        }

        AiProvider saved = aiProviderRepository.save(entity);
        return mapToProviderResponse(saved);
    }

    @Override
    @Transactional
    public void deleteProvider(String id) {
        String cleanId = normalizeProviderSlug(id);
        if (!aiProviderRepository.existsById(cleanId)) {
            throw new ResourceNotFoundException("AiProvider", "id", id);
        }
        long boundModels = aiModelRepository.countByAiProviderId(cleanId);
        if (boundModels > 0) {
            throw new IllegalStateException("Nhà cung cấp '" + cleanId + "' đang gắn với " + boundModels + " AI model. Vui lòng chuyển hoặc xoá model trước.");
        }
        aiProviderRepository.deleteById(cleanId);
    }

    @Override
    @Transactional
    public int bulkUpdateProviders(AdminBulkUpdateProvidersRequest request) {
        if (request == null || request.getProviderIds() == null || request.getProviderIds().isEmpty()) {
            throw new IllegalArgumentException("Danh sách nhà cung cấp không được để trống");
        }
        Set<String> cleanIds = new LinkedHashSet<>();
        for (String id : request.getProviderIds()) {
            String slug = normalizeProviderSlug(id);
            if (!slug.isBlank()) {
                cleanIds.add(slug);
            }
        }
        if (cleanIds.isEmpty()) {
            throw new IllegalArgumentException("Không có Provider ID hợp lệ để cập nhật");
        }
        List<AiProvider> providers = aiProviderRepository.findAllById(cleanIds);
        boolean clearAvatar = Boolean.TRUE.equals(request.getClearAvatarUrl());
        String newAvatar = truncateNullable(trimOrNull(request.getAvatarUrl()), 500);
        for (AiProvider p : providers) {
            if (clearAvatar) {
                p.setAvatarUrl(null);
            } else if (newAvatar != null) {
                p.setAvatarUrl(newAvatar);
            }
            if (request.getIsActive() != null) {
                p.setIsActive(request.getIsActive());
            }
        }
        aiProviderRepository.saveAll(providers);
        return providers.size();
    }

    private AiProvider resolveOrCreateProvider(String rawProvider, String serviceType) {
        String cleanRaw = trimOrDefault(rawProvider, "jencastudio");
        String slug = truncate(normalizeProviderSlug(cleanRaw), 64);
        if (slug.isBlank()) {
            slug = "jencastudio";
        }
        String normService = serviceType != null && !serviceType.isBlank()
                ? serviceType.trim().toUpperCase(Locale.ROOT)
                : "IMAGE";
        AiProvider existing = aiProviderRepository.findById(slug).orElse(null);
        if (existing != null) {
            if (!existing.supportsServiceType(normService)) {
                String current = existing.getServiceTypes() != null ? existing.getServiceTypes().trim() : "";
                String updated = current.isEmpty() ? normService : current + "," + normService;
                existing.setServiceTypes(truncate(updated, 100));
                return aiProviderRepository.save(existing);
            }
            return existing;
        }
        boolean isEleven = slug.contains("eleven");
        boolean isMinimax = slug.contains("minimax");
        boolean isFree = slug.contains("free") || slug.contains("leonix");
        AiProvider created = AiProvider.builder()
                .id(slug)
                .name(truncate(cleanRaw.length() <= 3 ? cleanRaw.toUpperCase(Locale.ROOT) : cleanRaw, 120))
                .serviceTypes(truncate(normService, 100))
                .isFree(isFree)
                .isActive(true)
                .speedMin(isEleven ? 0.7 : 0.5)
                .speedMax(isEleven ? 1.2 : 2.0)
                .speedDefault(1.0)
                .speedStep(0.05)
                .speedParamName("speed")
                .supportsPitch(!isEleven && "VOICE".equals(normService))
                .pitchMin(-12)
                .pitchMax(12)
                .pitchDefault(0)
                .pitchStep(1)
                .pitchParamName("pitch")
                .supportsEmotions(isEleven || isMinimax)
                .build();
        return aiProviderRepository.save(created);
    }

    private AdminProviderResponse mapToProviderResponse(AiProvider p) {
        List<String> emotions = Collections.emptyList();
        if (p.getEmotionsJson() != null && !p.getEmotionsJson().isBlank()) {
            try {
                emotions = objectMapper.readValue(p.getEmotionsJson(), new TypeReference<List<String>>() {});
            } catch (Exception ignored) {
            }
        }
        List<AdminProviderRequest.LanguageItem> languages = Collections.emptyList();
        if (p.getLanguagesJson() != null && !p.getLanguagesJson().isBlank()) {
            try {
                languages = objectMapper.readValue(p.getLanguagesJson(), new TypeReference<List<AdminProviderRequest.LanguageItem>>() {});
            } catch (Exception ignored) {
            }
        }
        return AdminProviderResponse.builder()
                .id(p.getId())
                .name(p.getName())
                .subtitle(p.getSubtitle())
                .description(p.getDescription())
                .logoUrl(p.getLogoUrl())
                .avatarUrl(p.getAvatarUrl())
                .toneHex(p.getToneHex())
                .serviceTypes(p.getServiceTypes())
                .isFree(p.getIsFree())
                .isActive(p.getIsActive())
                .displayOrder(p.getDisplayOrder())
                .speedMin(p.getSpeedMin())
                .speedMax(p.getSpeedMax())
                .speedDefault(p.getSpeedDefault())
                .speedStep(p.getSpeedStep())
                .speedParamName(p.getSpeedParamName())
                .supportsPitch(p.getSupportsPitch())
                .pitchMin(p.getPitchMin())
                .pitchMax(p.getPitchMax())
                .pitchDefault(p.getPitchDefault())
                .pitchStep(p.getPitchStep())
                .pitchParamName(p.getPitchParamName())
                .supportsEmotions(p.getSupportsEmotions())
                .emotions(emotions)
                .languages(languages)
                .voiceSyncUrl(p.getVoiceSyncUrl())
                .voiceSyncApiKeyConfigured(p.getVoiceSyncApiKeyEncrypted() != null && !p.getVoiceSyncApiKeyEncrypted().isBlank())
                .modelsCount(aiModelRepository.countByAiProviderId(p.getId()))
                .voicesCount(aiVoiceRepository.countByAiProviderId(p.getId()))
                .createdAt(p.getCreatedAt())
                .updatedAt(p.getUpdatedAt())
                .build();
    }

    private static String normalizeProviderSlug(String raw) {
        if (raw == null) return "";
        return raw.trim()
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9_-]+", "-")
                .replaceAll("^-+|-+$", "");
    }
}
