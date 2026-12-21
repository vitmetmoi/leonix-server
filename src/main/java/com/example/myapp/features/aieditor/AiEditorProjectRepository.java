package com.example.myapp.features.aieditor;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AiEditorProjectRepository extends JpaRepository<AiEditorProject, Long> {
    List<AiEditorProject> findByUserIdOrderByUpdatedAtDesc(Long userId);
    Optional<AiEditorProject> findByEditorUuidAndUserId(String editorUuid, Long userId);
}
