package com.example.myapp.features.marketing;

import com.example.myapp.features.auth.AuthService;
import com.example.myapp.features.auth.User;
import com.example.myapp.features.gateway.*;
import com.example.myapp.features.script.ScriptConfig;
import com.example.myapp.features.script.ScriptConfigRepository;
import com.example.myapp.features.script.ScriptLlmClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Shared helper for resolving AI Models & Gateway routing metadata and enforcing Admin roles
 * across /admin/phongcach, /admin/sales, and /admin/marketing/*.
 */
@Component
@RequiredArgsConstructor
public class GatewayModelLookupHelper {

    private final AiModelRepository aiModelRepository;
    private final AiUpstreamEndpointRepository upstreamEndpointRepository;
    private final ScriptConfigRepository scriptConfigRepository;
    private final ScriptLlmClient scriptLlmClient;

    public record GatewayModelInfo(
            String modelId,
            String modelName,
            String provider,
            String serviceType,
            Long dispatchGroupId,
            String dispatchGroupCode,
            String dispatchGroupName,
            int activeUpstreamsCount,
            boolean modelExists,
            boolean modelActive,
            boolean modelMaintenance,
            boolean inheritedFromScripts
    ) {}

    public static void requireAdmin(AuthService authService) {
        User user = authService != null ? authService.getCurrentUser() : null;
        String role = user != null && user.getRole() != null ? user.getRole().toUpperCase() : "";
        if (!"ADMIN".equals(role)
                && !"ROLE_ADMIN".equals(role)
                && !"SUPER_ADMIN".equals(role)
                && !"ROLE_SUPER_ADMIN".equals(role)) {
            throw new IllegalStateException("FORBIDDEN_ADMIN");
        }
    }

    public AiModel requireExistingModel(String rawModelId) {
        String id = rawModelId != null ? rawModelId.trim() : "";
        return aiModelRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Model '" + id + "' không tồn tại trong danh mục AI Models. Vui lòng tạo/chọn model tại AI Models hoặc AI Gateway trước."));
    }

    public AiModel requireOptionalModel(String rawModelId) {
        if (rawModelId == null || rawModelId.isBlank()) {
            return null;
        }
        return requireExistingModel(rawModelId);
    }

    public GatewayModelInfo resolveLlmGatewayInfo(String configuredModelId) {
        String explicit = configuredModelId != null ? configuredModelId.trim() : "";
        boolean inherited = explicit.isBlank();
        String effectiveId = inherited
                ? scriptConfigRepository.findByConfigKey(ScriptConfig.DEFAULT_KEY)
                        .map(ScriptConfig::getModelId)
                        .orElse("")
                : explicit;

        AiModel model = !effectiveId.isBlank()
                ? aiModelRepository.findById(effectiveId).orElse(null)
                : null;
        AiCapability cap = model != null ? scriptLlmClient.resolveCapabilityForScript(model) : null;
        AiDispatchGroup dg = cap != null ? cap.getDispatchGroup() : null;
        int activeUpstreams = dg != null
                ? upstreamEndpointRepository.findByDispatchGroupIdAndIsActiveTrueOrderByPriorityAsc(dg.getId()).size()
                : 0;

        return new GatewayModelInfo(
                effectiveId,
                model != null ? model.getName() : null,
                model != null ? model.getProvider() : null,
                model != null ? model.getServiceType() : null,
                dg != null ? dg.getId() : null,
                dg != null ? dg.getGroupCode() : null,
                dg != null ? dg.getName() : null,
                activeUpstreams,
                model != null,
                model != null && Boolean.TRUE.equals(model.getIsActive()),
                model != null && Boolean.TRUE.equals(model.getIsMaintenance()),
                inherited
        );
    }

    public String requireEffectiveLlmModelId(String configuredModelId, String featureTitle) {
        String explicit = configuredModelId != null ? configuredModelId.trim() : "";
        String effective = !explicit.isBlank()
                ? explicit
                : scriptConfigRepository.findByConfigKey(ScriptConfig.DEFAULT_KEY)
                        .map(ScriptConfig::getModelId)
                        .orElse("");
        if (effective == null || effective.isBlank()) {
            throw new IllegalStateException(
                    "Chưa chọn AI Model cho " + featureTitle + ". Vui lòng chọn một Model từ AI Models & Gateway.");
        }
        return effective.trim();
    }
}
