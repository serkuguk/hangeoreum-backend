package com.hangeoreum.api.admin.application;

import com.hangeoreum.api.shared.web.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AdminAuditService {
    private static final int MAX_PATH = 500;

    private final JdbcTemplate jdbc;

    public record AuditRow(long id, UUID actorId, String actorEmail, String method, String path, int status,
                           Instant createdAt) {}

    @Transactional
    public void record(UUID actorId, String method, String path, int status) {
        jdbc.update("insert into admin_audit_log (actor_id, method, path, status) values (?, ?, ?, ?)",
                actorId, method, path.length() > MAX_PATH ? path.substring(0, MAX_PATH) : path, status);
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditRow> entries(int page, int size) {
        Long total = jdbc.queryForObject("select count(*) from admin_audit_log", Long.class);
        List<AuditRow> rows = jdbc.query("""
                select a.id, a.actor_id, u.email, a.method, a.path, a.status, a.created_at
                from admin_audit_log a left join users u on u.id = a.actor_id
                order by a.created_at desc, a.id desc
                limit ? offset ?
                """, (rs, i) -> new AuditRow(rs.getLong("id"), rs.getObject("actor_id", UUID.class),
                rs.getString("email"), rs.getString("method"), rs.getString("path"), rs.getInt("status"),
                rs.getTimestamp("created_at").toInstant()), size, (long) page * size);
        return new PageResponse<>(rows, total == null ? 0 : total, page);
    }
}
