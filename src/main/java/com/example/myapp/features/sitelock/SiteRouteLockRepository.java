package com.example.myapp.features.sitelock;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SiteRouteLockRepository extends JpaRepository<SiteRouteLock, Long> {
    Optional<SiteRouteLock> findByRouteKey(String routeKey);
}
