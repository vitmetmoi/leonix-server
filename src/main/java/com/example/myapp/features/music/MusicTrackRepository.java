package com.example.myapp.features.music;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MusicTrackRepository extends JpaRepository<MusicTrack, String> {
    List<MusicTrack> findAllByOrderByPlaysDescReleaseDateDesc();
    List<MusicTrack> findByIsActiveTrueAndIsPremiumFalse();
    long countByIsActiveTrue();
}
