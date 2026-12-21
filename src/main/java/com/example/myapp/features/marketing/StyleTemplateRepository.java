package com.example.myapp.features.marketing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface StyleTemplateRepository extends JpaRepository<StyleTemplate, Long> {
    Optional<StyleTemplate> findByStyleCode(String styleCode);
    boolean existsByStyleCode(String styleCode);
    List<StyleTemplate> findByIsActiveTrueOrderByDisplayOrderAscStyleCodeAsc();
    List<StyleTemplate> findAllByOrderByDisplayOrderAscStyleCodeAsc();
}
