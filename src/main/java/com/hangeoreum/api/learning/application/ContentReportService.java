package com.hangeoreum.api.learning.application;

import com.hangeoreum.api.shared.web.ApiException;
import com.hangeoreum.api.shared.web.PageResponse;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ContentReportService {
    static final int DAILY_LIMIT_PER_USER = 20;

    private final JdbcTemplate jdbc;

    public enum Status { OPEN, RESOLVED }

    public record CreateReportRequest(UUID exerciseId, @NotBlank @Size(max = 1000) String message) {}

    public record StatusRequest(@NotNull Status status) {}

    public record ReportRow(UUID id, UUID lessonId, String lessonTitle, UUID exerciseId, Integer exercisePosition,
                           String exerciseKind, String userEmail, String message, Status status,
                           Instant createdAt, Instant resolvedAt) {}

    @Transactional
    public void create(UUID userId, UUID lessonId, CreateReportRequest r) {
        Boolean lessonExists = jdbc.queryForObject("select exists (select 1 from lessons where id = ?)",
                Boolean.class, lessonId);
        if (!Boolean.TRUE.equals(lessonExists)) throw ApiException.notFound("Lesson");
        Long today = jdbc.queryForObject("""
                select count(*) from content_reports where user_id = ? and created_at > now() - interval '1 day'
                """, Long.class, userId);
        if (today != null && today >= DAILY_LIMIT_PER_USER) {
            throw ApiException.forbidden("LIMIT_REACHED", "Too many reports today");
        }
        jdbc.update("insert into content_reports (user_id, lesson_id, exercise_id, message) values (?, ?, ?, ?)",
                userId, lessonId, r.exerciseId(), r.message().trim());
    }

    @Transactional(readOnly = true)
    public PageResponse<ReportRow> reports(Status status, int page, int size) {
        Long total = jdbc.queryForObject("select count(*) from content_reports where status = ?",
                Long.class, status.name());
        List<ReportRow> rows = jdbc.query("""
                select r.id, r.lesson_id, l.title, r.exercise_id, e.position, e.kind, u.email,
                       r.message, r.status, r.created_at, r.resolved_at
                from content_reports r
                left join lessons l on l.id = r.lesson_id
                left join exercises e on e.id = r.exercise_id
                left join users u on u.id = r.user_id
                where r.status = ?
                order by r.created_at desc, r.id
                limit ? offset ?
                """, (rs, i) -> new ReportRow(rs.getObject("id", UUID.class), rs.getObject("lesson_id", UUID.class),
                rs.getString("title"), rs.getObject("exercise_id", UUID.class),
                (Integer) rs.getObject("position", Integer.class), rs.getString("kind"), rs.getString("email"),
                rs.getString("message"), Status.valueOf(rs.getString("status")),
                rs.getTimestamp("created_at").toInstant(), toInstant(rs.getTimestamp("resolved_at"))),
                status.name(), size, (long) page * size);
        return new PageResponse<>(rows, total == null ? 0 : total, page);
    }

    @Transactional
    public void setStatus(UUID id, Status status) {
        int updated = jdbc.update("""
                update content_reports set status = ?,
                       resolved_at = case when cast(? as text) = 'RESOLVED' then now() end
                where id = ?
                """, status.name(), status.name(), id);
        if (updated == 0) throw ApiException.notFound("Report");
    }

    private static Instant toInstant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
