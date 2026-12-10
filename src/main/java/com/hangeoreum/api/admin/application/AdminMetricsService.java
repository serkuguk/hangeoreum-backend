package com.hangeoreum.api.admin.application;

import com.hangeoreum.api.billing.application.BillingService;
import com.hangeoreum.api.gamification.application.ActivityQueryService;
import com.hangeoreum.api.identity.application.IdentityQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Admin analytics. Cross-context aggregates are read with SQL directly: they are read-only reports,
 * and routing them through each context's services would mean one query per user.
 */
@Service
@RequiredArgsConstructor
public class AdminMetricsService {
    static final int SERIES_DAYS = 30;
    private static final int PROBLEM_LIMIT = 10;

    private final IdentityQueryService identity;
    private final ActivityQueryService activity;
    private final BillingService billing;
    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public Metrics metrics() {
        long users = identity.userCount();
        long activeSubs = billing.activeSubscriptionCount();
        var daily = activity.dailyMetrics(LocalDate.now());
        return new Metrics(users, daily.activeUsers(), daily.lessonsCompleted(), activeSubs,
                users == 0 ? 0 : (double) activeSubs / users);
    }

    public record Metrics(long totalUsers, long dau, long lessonsCompletedToday,
                          long activeSubscriptions, double conversion) {}

    public record DayPoint(LocalDate date, long activeUsers, long registrations, long lessonsCompleted) {}

    /** Day-N retention: of users registered in the window, how many were active exactly N days later. */
    public record Retention(long d1Cohort, long d1Returned, long d7Cohort, long d7Returned) {}

    public record Funnel(long registered, long startedLesson, long completedLesson, long pro) {}

    public record Overview(List<DayPoint> days, Retention retention, Funnel funnel) {}

    @Transactional(readOnly = true)
    public Overview overview() {
        LocalDate today = LocalDate.now();
        LocalDate from = today.minusDays(SERIES_DAYS - 1);
        List<DayPoint> days = jdbc.query("""
                select d::date as day,
                       (select count(*) from daily_activity a where a.activity_date = d::date) as active_users,
                       (select count(*) from users u where u.created_at::date = d::date) as registrations,
                       (select coalesce(sum(a.lessons_completed), 0) from daily_activity a
                         where a.activity_date = d::date) as lessons
                from generate_series(?::date, ?::date, interval '1 day') d
                order by d
                """, (rs, i) -> new DayPoint(rs.getObject("day", LocalDate.class), rs.getLong("active_users"),
                rs.getLong("registrations"), rs.getLong("lessons")), from, today);
        Retention retention = jdbc.queryForObject("""
                select count(*) filter (where u.created_at::date <= ?::date - 1) as d1_cohort,
                       count(*) filter (where u.created_at::date <= ?::date - 1 and exists (
                           select 1 from daily_activity a where a.user_id = u.id
                              and a.activity_date = u.created_at::date + 1)) as d1_returned,
                       count(*) filter (where u.created_at::date <= ?::date - 7) as d7_cohort,
                       count(*) filter (where u.created_at::date <= ?::date - 7 and exists (
                           select 1 from daily_activity a where a.user_id = u.id
                              and a.activity_date = u.created_at::date + 7)) as d7_returned
                from users u
                where u.created_at::date >= ?::date
                """, (rs, i) -> new Retention(rs.getLong("d1_cohort"), rs.getLong("d1_returned"),
                rs.getLong("d7_cohort"), rs.getLong("d7_returned")), today, today, today, today, from);
        Funnel funnel = jdbc.queryForObject("""
                select count(*) as registered,
                       count(*) filter (where exists (select 1 from lesson_progress p where p.user_id = u.id)
                           or exists (select 1 from lesson_sessions s where s.user_id = u.id)) as started,
                       count(*) filter (where exists (select 1 from lesson_progress p
                           where p.user_id = u.id and p.status = 'COMPLETED')) as completed,
                       count(*) filter (where exists (select 1 from subscriptions s
                           where s.user_id = u.id and s.status = 'ACTIVE')) as pro
                from users u
                """, (rs, i) -> new Funnel(rs.getLong("registered"), rs.getLong("started"),
                rs.getLong("completed"), rs.getLong("pro")));
        return new Overview(days, retention, funnel);
    }

    public record ProblemLesson(UUID lessonId, String title, long startedUsers, long completedUsers,
                                long answers, long wrongAnswers) {}

    public record ProblemExercise(UUID exerciseId, UUID lessonId, String lessonTitle, String kind, int position,
                                  long answers, long wrongAnswers) {}

    public record Problems(List<ProblemLesson> lessons, List<ProblemExercise> exercises) {}

    @Transactional(readOnly = true)
    public Problems problems() {
        List<ProblemLesson> lessons = jdbc.query("""
                with started as (select lesson_id, count(distinct user_id) as users
                                 from lesson_sessions group by lesson_id),
                     done as (select lesson_id, count(*) as users from lesson_progress
                              where status = 'COMPLETED' group by lesson_id),
                     answers as (select s.lesson_id, count(*) as total, count(*) filter (where not r.correct) as wrong
                                 from lesson_exercise_results r join lesson_sessions s on s.id = r.session_id
                                 group by s.lesson_id)
                select l.id, l.title, st.users as started, coalesce(d.users, 0) as completed,
                       coalesce(a.total, 0) as answers, coalesce(a.wrong, 0) as wrong
                from lessons l
                join started st on st.lesson_id = l.id
                left join done d on d.lesson_id = l.id
                left join answers a on a.lesson_id = l.id
                order by coalesce(a.wrong, 0)::float / nullif(a.total, 0) desc nulls last,
                         coalesce(d.users, 0)::float / st.users, st.users desc
                limit ?
                """, (rs, i) -> new ProblemLesson(rs.getObject("id", UUID.class), rs.getString("title"),
                rs.getLong("started"), rs.getLong("completed"), rs.getLong("answers"), rs.getLong("wrong")),
                PROBLEM_LIMIT);
        List<ProblemExercise> exercises = jdbc.query("""
                select e.id, e.lesson_id, l.title, e.kind, e.position,
                       count(*) as total, count(*) filter (where not r.correct) as wrong
                from lesson_exercise_results r
                join exercises e on e.id = r.exercise_id
                join lessons l on l.id = e.lesson_id
                group by e.id, e.lesson_id, l.title, e.kind, e.position
                having count(*) filter (where not r.correct) > 0
                order by count(*) filter (where not r.correct)::float / count(*) desc, count(*) desc
                limit ?
                """, (rs, i) -> new ProblemExercise(rs.getObject("id", UUID.class),
                rs.getObject("lesson_id", UUID.class), rs.getString("title"), rs.getString("kind"),
                rs.getInt("position"), rs.getLong("total"), rs.getLong("wrong")), PROBLEM_LIMIT);
        return new Problems(lessons, exercises);
    }
}
