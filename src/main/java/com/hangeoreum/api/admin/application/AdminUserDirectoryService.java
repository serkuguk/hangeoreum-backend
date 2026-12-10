package com.hangeoreum.api.admin.application;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.hangeoreum.api.identity.domain.UserRole;
import com.hangeoreum.api.shared.web.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Read-only admin listing: joins identity with billing and sessions in one query instead of N service calls. */
@Service
@RequiredArgsConstructor
public class AdminUserDirectoryService {

    private static final String IS_PRO =
            "exists (select 1 from subscriptions s where s.user_id = u.id and s.status = 'ACTIVE')";

    private final JdbcTemplate jdbc;

    public record Filter(String search, UserRole role, Boolean active, Boolean pro) {}

    public record UserRow(UUID id, String name, String email, String avatarUrl, String role, String startLevel,
                          Instant createdAt, @JsonProperty("isActive") boolean isActive,
                          @JsonProperty("isPro") boolean isPro, Instant lastSeenAt) {}

    @Transactional(readOnly = true)
    public PageResponse<UserRow> users(Filter filter, int page, int size) {
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder(" where 1 = 1");
        if (filter.search() != null && !filter.search().isBlank()) {
            String pattern = "%" + filter.search().trim().toLowerCase(Locale.ROOT) + "%";
            where.append(" and (lower(u.name) like ? or lower(u.email) like ?)");
            args.add(pattern);
            args.add(pattern);
        }
        if (filter.role() != null) {
            where.append(" and u.role = cast(? as user_role)");
            args.add(filter.role().name());
        }
        if (filter.active() != null) {
            where.append(" and u.is_active = ?");
            args.add(filter.active());
        }
        if (filter.pro() != null) {
            where.append(filter.pro() ? " and " : " and not ").append(IS_PRO);
        }
        Long total = jdbc.queryForObject("select count(*) from users u" + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((long) page * size);
        List<UserRow> rows = jdbc.query("""
                select u.id, u.name, u.email, u.avatar_url, u.role, u.start_level, u.created_at, u.is_active,
                       %s as is_pro,
                       (select max(r.created_at) from refresh_tokens r where r.user_id = u.id) as last_seen_at
                from users u""".formatted(IS_PRO) + where + " order by u.created_at desc, u.id limit ? offset ?",
                (rs, i) -> new UserRow(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("email"),
                        rs.getString("avatar_url"), rs.getString("role"), rs.getString("start_level"),
                        rs.getTimestamp("created_at").toInstant(), rs.getBoolean("is_active"), rs.getBoolean("is_pro"),
                        toInstant(rs.getTimestamp("last_seen_at"))),
                pageArgs.toArray());
        return new PageResponse<>(rows, total == null ? 0 : total, page);
    }

    private static Instant toInstant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
