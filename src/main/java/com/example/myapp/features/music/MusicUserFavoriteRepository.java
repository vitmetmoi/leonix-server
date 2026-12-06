package com.example.myapp.features.music;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MusicUserFavoriteRepository extends JpaRepository<MusicUserFavorite, Long> {
    List<MusicUserFavorite> findByUserId(Long userId);
    Optional<MusicUserFavorite> findByUserIdAndTrackId(Long userId, String trackId);
}
