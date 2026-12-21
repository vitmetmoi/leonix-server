package com.example.myapp.features.marketing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface MarketingFeatureConfigRepository extends JpaRepository<MarketingFeatureConfig, Long> {
    Optional<MarketingFeatureConfig> findByConfigKey(String configKey);
}
