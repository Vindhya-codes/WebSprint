package com.websprint.backend.Repository;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.websprint.backend.Model.Level;

public interface LevelRepository extends JpaRepository<Level, Long> {

    @EntityGraph(attributePaths = "subject")
    List<Level> findBySubjectCodeOrderByLevelNumber(String code);

    // Only the levels of ONE subject, so the DB does the filtering
    // (ProgressService used to load every level and filter in Java).
    @EntityGraph(attributePaths = "subject")
    List<Level> findBySubjectIdOrderByLevelNumber(Long subjectId);

    // Every level, grouped by subject, with the subject joined in the same query.
    @EntityGraph(attributePaths = "subject")
    List<Level> findAllByOrderBySubjectIdAscLevelNumberAsc();
}