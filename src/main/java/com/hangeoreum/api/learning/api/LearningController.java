package com.hangeoreum.api.learning.api;

import com.hangeoreum.api.learning.application.LearningService;
import com.hangeoreum.api.shared.security.CurrentUser;
import com.hangeoreum.api.shared.web.ApiException;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.hangeoreum.api.learning.domain.LessonGrading;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;

import java.util.UUID;

@Tag(name = "Learning")
@RestController
@RequestMapping("/api/v1")
public class LearningController {

    private final LearningService learningService;
    private final tools.jackson.databind.ObjectMapper objectMapper;
    private final jakarta.validation.Validator validator;
    private static final int MAX_TRACKING_BODY_BYTES = 8 * 1024;
    private static final int MAX_COMPLETION_BODY_BYTES = 2 * 1024 * 1024;

    public LearningController(LearningService learningService, tools.jackson.databind.ObjectMapper objectMapper,
                              jakarta.validation.Validator validator) {
        this.learningService = learningService;
        this.objectMapper = objectMapper.rebuild()
                .disable(tools.jackson.databind.MapperFeature.ALLOW_COERCION_OF_SCALARS)
                .disable(tools.jackson.databind.DeserializationFeature.ACCEPT_FLOAT_AS_INT).build();
        this.validator = validator;
    }

    @PostMapping(value = "/lessons/{id}/sessions", consumes = "application/json")
    public ResponseEntity<LearningService.SessionAccepted> startSession(@PathVariable String id,
                                                                       jakarta.servlet.http.HttpServletRequest body) {
        var request = readBody(body, LearningService.StartSessionRequest.class, MAX_TRACKING_BODY_BYTES);
        var result = learningService.startSession(CurrentUser.id(), trackingId(id), request.sessionId());
        return ResponseEntity.status(result.created() ? 201 : 200).body(result.value());
    }

    @PostMapping(value = "/lessons/{id}/sessions/{sessionId}/results", consumes = "application/json")
    public ResponseEntity<LearningService.ResultAccepted> exerciseResult(@PathVariable String id,
            @PathVariable String sessionId, jakarta.servlet.http.HttpServletRequest body) {
        var request = readBody(body, LearningService.ExerciseResultRequest.class, MAX_TRACKING_BODY_BYTES);
        var result = learningService.recordExerciseResult(CurrentUser.id(), trackingId(id), trackingId(sessionId), request);
        return ResponseEntity.status(result.created() ? 201 : 200).body(result.value());
    }

    private UUID trackingId(String value) {
        try {
            UUID id = UUID.fromString(value);
            if (!id.toString().equalsIgnoreCase(value)) throw new IllegalArgumentException();
            return id;
        } catch (IllegalArgumentException exception) {
            throw ApiException.badRequest("Invalid tracking UUID");
        }
    }

    private <T> T readBody(jakarta.servlet.http.HttpServletRequest body, Class<T> type, int limit) {
        try {
            byte[] bytes = body.getInputStream().readNBytes(limit + 1);
            if (bytes.length > limit) throw ApiException.badRequest("Request exceeds size limit");
            T request = objectMapper.readerFor(type)
                    .with(tools.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(tools.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue(bytes);
            if (request == null || !validator.validate(request).isEmpty()) throw ApiException.badRequest("Invalid lesson request");
            return request;
        } catch (java.io.IOException | tools.jackson.core.JacksonException exception) {
            throw ApiException.badRequest("Invalid lesson request");
        }
    }

    @GetMapping("/courses/current/map")
    public LearningService.CourseMap map() {
        return learningService.getCourseMap(CurrentUser.id());
    }

    @GetMapping("/lessons/{id}")
    public LearningService.LessonDto lesson(@PathVariable UUID id) {
        return learningService.getLesson(CurrentUser.id(), id);
    }

    @GetMapping("/lessons/{id}/tip")
    public LearningService.TipDto tip(@PathVariable UUID id) {
        return learningService.getTip(CurrentUser.id(), id);
    }

    @com.fasterxml.jackson.annotation.JsonIgnoreProperties({"lessonId", "score", "accuracy"})
    public record CompleteRequest(@NotNull UUID attemptId, java.util.List<LessonGrading.Answer> answers) {
    }

    @PostMapping(value = "/lessons/{id}/complete", consumes = "application/json")
    @io.swagger.v3.oas.annotations.Operation(description = "Submit an attempt UUID and ordered exercise answers. Each answer contains exerciseId and values: a choice index as a string, a typed or fill-in answer, a joined sentence, or the matched right cells in left-row order (index:text). The server checks the exercise queue and calculates score and accuracy. Stories require only the UUID. Repeating an accepted UUID for the same user and lesson returns its receipt.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @io.swagger.v3.oas.annotations.media.Content(mediaType = "application/json",
                            schema = @io.swagger.v3.oas.annotations.media.Schema(implementation = CompleteRequest.class))))
    public ResponseEntity<LearningService.CompletionAccepted> complete(@PathVariable UUID id,
                                                   jakarta.servlet.http.HttpServletRequest body) {
        var request = readBody(body, CompleteRequest.class, MAX_COMPLETION_BODY_BYTES);
        return ResponseEntity.accepted().body(learningService.completeLesson(CurrentUser.id(), id, request.attemptId(), request.answers()));
    }

    @GetMapping("/lessons/attempts/{attemptId}")
    public LearningService.CompletionStatus completionStatus(@PathVariable UUID attemptId) {
        return learningService.completionStatus(CurrentUser.id(), attemptId);
    }

    @GetMapping("/lessons/{id}/story")
    public LearningService.StoryDto story(@PathVariable UUID id) {
        return learningService.getStory(CurrentUser.id(), id);
    }

    @GetMapping("/alphabet")
    public LearningService.AlphabetDto alphabet() {
        return learningService.getAlphabet(CurrentUser.id());
    }

    @PostMapping("/alphabet/{letterId}/learned")
    public LearningService.LetterLearnedResult letterLearned(@PathVariable UUID letterId) {
        return learningService.markLetterLearned(CurrentUser.id(), letterId);
    }
}
