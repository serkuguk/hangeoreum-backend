package com.hangeoreum.api.learning.domain;

import com.hangeoreum.api.shared.domain.DomainException;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LessonGradingTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void gradesEachExerciseKindAgainstItsSnapshotAndRequiresAllExercisesInOrder() {
        var exercises = List.of(
                exercise(ExerciseKind.CHOICE, 0, """
                        {"options":[{"correct":false},{"correct":true}]}"""),
                exercise(ExerciseKind.LISTEN_CHOICE, 1, """
                        {"options":[{"correct":true},{"correct":false}]}"""),
                exercise(ExerciseKind.FILL_BLANK, 2, """
                        {"correct":"은"}"""),
                exercise(ExerciseKind.WORD_ORDER, 3, """
                        {"tokens":["저는","학생입니다"]}"""),
                exercise(ExerciseKind.MATCH_PAIRS, 4, """
                        {"pairs":[{"right":"Hello"},{"right":"Thanks"}]}"""),
                exercise(ExerciseKind.TYPE_WORD, 5, """
                        {"answer":"한 글"}"""));
        var correct = List.of(answer(exercises.get(0), "1"), answer(exercises.get(1), "0"),
                answer(exercises.get(2), "은"), answer(exercises.get(3), "저는 학생입니다"),
                answer(exercises.get(4), "0:Hello", "1:Thanks"),
                answer(exercises.get(5), "  한\t글 "));
        assertEquals(new LessonGrading.Grade((short) 100, (short) 100), LessonGrading.grade(exercises, correct));
        assertThrows(DomainException.class, () -> LessonGrading.grade(exercises, correct.subList(0, 5)));
        assertThrows(DomainException.class, () -> LessonGrading.grade(exercises, correct.reversed()));
        var retry = new java.util.ArrayList<>(correct);
        retry.set(4, answer(exercises.get(4), "1:Thanks", "0:Hello"));
        retry.add(correct.get(4));
        assertEquals(new LessonGrading.Grade((short) 83, (short) 86), LessonGrading.grade(exercises, retry));
    }

    private LessonSession.ExerciseSnapshot exercise(ExerciseKind kind, int position, String payload) {
        return new LessonSession.ExerciseSnapshot(UUID.randomUUID(), kind, position, "",
                LessonGrading.answerKey(kind, json.readTree(payload)));
    }

    private LessonGrading.Answer answer(LessonSession.ExerciseSnapshot exercise, String... values) {
        return new LessonGrading.Answer(exercise.exerciseId(), List.of(values));
    }
}
