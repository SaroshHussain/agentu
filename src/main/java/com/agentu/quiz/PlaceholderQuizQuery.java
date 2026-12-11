package com.agentu.quiz;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.agentu.common.sample.SampleIds;
import org.springframework.stereotype.Component;

@Component
class PlaceholderQuizQuery implements QuizQuery {

    private static final Summary SAMPLE = new Summary(
            SampleIds.QUIZ, SampleIds.COURSE, SampleIds.NOTES, "Software Design Quiz", 1);

    @Override
    public List<Summary> list(UUID userId) {
        return SampleIds.USER.equals(userId) ? List.of(SAMPLE) : List.of();
    }

    @Override
    public Optional<Summary> findById(UUID userId, UUID id) {
        return list(userId).stream()
                .filter(item -> item.id().equals(id))
                .findFirst();
    }
}
