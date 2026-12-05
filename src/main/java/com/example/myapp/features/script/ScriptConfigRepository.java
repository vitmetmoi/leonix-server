package com.example.myapp.features.script;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ScriptConfigRepository extends JpaRepository<ScriptConfig, Long> {
    Optional<ScriptConfig> findByConfigKey(String configKey);
}
