package com.example.myapp.features.script;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.script.dto.*;

import java.util.List;

public interface ScriptService {

    PublicScriptConfigResponse getPublicConfig();

    ScriptHistoryResponse generateScript(User user, ScriptGenerateRequest request);

    List<ScriptHistoryResponse> getUserHistory(User user, int limit);

    ScriptHistoryResponse updateUserScript(User user, String requestUuid, ScriptUpdateRequest request);

    void deleteUserHistory(User user, String requestUuid);

    AdminScriptConfigResponse getAdminConfig();

    AdminScriptConfigResponse updateAdminConfig(AdminScriptConfigRequest request);

    ScriptHistoryResponse testAdminConfig(User admin, ScriptGenerateRequest request);

    AdminScriptHistoryPageResponse getAdminHistory(
            String query,
            String status,
            String narrationStyle,
            int page,
            int size
    );
}
