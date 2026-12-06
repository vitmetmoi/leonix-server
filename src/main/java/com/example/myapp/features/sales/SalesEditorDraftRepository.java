package com.example.myapp.features.sales;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface SalesEditorDraftRepository extends JpaRepository<SalesEditorDraft, Long> {
    Optional<SalesEditorDraft> findByUserId(Long userId);
}
