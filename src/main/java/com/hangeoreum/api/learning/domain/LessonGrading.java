package com.hangeoreum.api.learning.domain;

import com.hangeoreum.api.shared.domain.DomainException;
import tools.jackson.databind.JsonNode;

import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

public final class LessonGrading {
    private LessonGrading() {}

    public record Answer(UUID exerciseId, List<String> values) {}
    public record Grade(short score, short accuracy) {}

    // Match String.prototype.trim and JavaScript whitespace for typed Korean answers.
    private static final Pattern SPACE = Pattern.compile("[\\p{Z}\\t-\\r\\uFEFF]+");

    public static List<String> answerKey(ExerciseKind kind, JsonNode payload) {
        List<String> key = new ArrayList<>();
        switch (kind) {
            case CHOICE, LISTEN_CHOICE -> {
                var options = payload.path("options");
                for (int i = 0; i < options.size(); i++) {
                    if (options.get(i).path("correct").asBoolean(false)) key.add(String.valueOf(i));
                }
            }
            case MATCH_PAIRS -> {
                for (var pair : payload.path("pairs")) key.add(key.size() + ":" + pair.path("right").asText(""));
            }
            case WORD_ORDER -> {
                for (var token : payload.path("tokens")) key.add(token.asText());
                if (!key.isEmpty()) return List.of(String.join(" ", key));
            }
            case TYPE_WORD, FILL_BLANK -> {
                var value = payload.path(kind == ExerciseKind.TYPE_WORD ? "answer" : "correct");
                if (value.isString() && !value.asText().isEmpty()) key.add(value.asText());
            }
        }
        return List.copyOf(key);
    }

    public static Grade grade(List<LessonSession.ExerciseSnapshot> exercises, List<Answer> answers) {
        if (exercises.isEmpty() || answers == null || answers.isEmpty() || answers.size() > LessonExerciseResult.MAX_SEQUENCE) {
            throw DomainException.validation("Exercise answers are required");
        }
        var remaining = new ArrayDeque<>(exercises);
        var missed = new HashSet<UUID>();
        for (var answer : answers) {
            var exercise = remaining.poll();
            if (exercise == null || answer == null || !exercise.exerciseId().equals(answer.exerciseId())
                    || answer.values() == null || answer.values().stream().anyMatch(java.util.Objects::isNull)) {
                throw DomainException.validation("Answer does not match the current exercise");
            }
            var key = exercise.answerKey();
            if (key == null || key.isEmpty()) throw DomainException.validation("Exercise has no answer key");
            var values = answer.values();
            boolean correct = switch (exercise.kind()) {
                case CHOICE, LISTEN_CHOICE -> values.size() == 1 && key.contains(values.getFirst());
                case TYPE_WORD -> values.size() == 1 && normalize(values.getFirst()).equals(normalize(key.getFirst()));
                default -> key.equals(values);
            };
            if (!correct) {
                missed.add(exercise.exerciseId());
                remaining.addLast(exercise);
            }
        }
        if (!remaining.isEmpty()) throw DomainException.validation("Complete all exercises before finishing");
        return new Grade(percent(exercises.size() - missed.size(), exercises.size()), percent(exercises.size(), answers.size()));
    }

    private static String normalize(String value) {
        return SPACE.matcher(Normalizer.normalize(value, Normalizer.Form.NFC)).replaceAll(" ").replaceAll("^ | $", "");
    }

    private static short percent(int count, int total) {
        return (short) Math.round(100.0 * count / total);
    }
}
