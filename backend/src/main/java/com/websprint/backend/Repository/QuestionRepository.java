package com.websprint.backend.Repository;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.websprint.backend.Model.Question;

public interface QuestionRepository extends JpaRepository<Question, Long> {

    // Loads the questions AND their options in ONE query (join fetch).
    // Without the graph, Hibernate ran 1 query for the questions plus 1 extra
    // query per question for its options (the N+1 problem).
    @EntityGraph(attributePaths = "options")
    List<Question> findByLevelIdOrderByOrderIndex(Long levelId);
}