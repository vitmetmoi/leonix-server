package com.example.myapp.features.marketing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface MarketingWorkspaceDraftRepository extends JpaRepository<MarketingWorkspaceDraft, Long> {
    Optional<MarketingWorkspaceDraft> findByUserIdAndWorkspaceKey(Long userId, String workspaceKey);
    long countByWorkspaceKey(String workspaceKey);
}
