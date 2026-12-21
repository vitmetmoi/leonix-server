package com.example.myapp.features.music;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MusicTrackCategoryRepository extends JpaRepository<MusicTrackCategory, Long> {
    List<MusicTrackCategory> findByCategoryId(String categoryId);
    List<MusicTrackCategory> findByTrackId(String trackId);
    void deleteByTrackId(String trackId);
    void deleteByTrackIdIn(List<String> trackIds);
}
