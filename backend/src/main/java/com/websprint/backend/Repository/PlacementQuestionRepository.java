package com.websprint.backend.Repository;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.websprint.backend.Model.PlacementQuestion;

public interface PlacementQuestionRepository extends JpaRepository<PlacementQuestion, Long> {

    // options + subject come back in the same single query instead of
    // one extra query per question (options) and per subject.
    @EntityGraph(attributePaths = {"options", "subject"})
    List<PlacementQuestion> findBySubjectIdOrderByOrderIndex(Long subjectId);

    @EntityGraph(attributePaths = {"options", "subject"})
    List<PlacementQuestion> findAllByOrderBySubjectIdAscOrderIndexAsc();
}