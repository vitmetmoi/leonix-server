package com.example.myapp.features.gateway;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AiProviderRepository extends JpaRepository<AiProvider, String> {
    List<AiProvider> findAllByOrderByDisplayOrderAscNameAsc();
    List<AiProvider> findByIsActiveTrueOrderByDisplayOrderAscNameAsc();
}
