package com.example.myapp.features.music;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MusicCategoryRepository extends JpaRepository<MusicCategory, String> {
    List<MusicCategory> findAllByOrderByCategoryTypeAscDisplayOrderAscNameAsc();
    List<MusicCategory> findByCategoryTypeOrderByDisplayOrderAscNameAsc(String categoryType);
}
