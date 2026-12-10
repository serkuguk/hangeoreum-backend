package com.hangeoreum.api.admin.api;

import com.hangeoreum.api.identity.application.AuthService;
import com.hangeoreum.api.identity.domain.User;
import com.hangeoreum.api.identity.domain.UserRole;
import com.hangeoreum.api.identity.infrastructure.PasswordResetMailSender;
import com.hangeoreum.api.identity.infrastructure.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class AdminInsightsIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.docker.compose.enabled", () -> false);
    }

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired AuthService auth;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean PasswordResetMailSender mailSender;

    @Test
    void usersListFiltersByRoleStatusAndProAndShowsLastSeen() throws Exception {
        String admin = token(UserRole.ADMIN);
        User pro = users.saveAndFlush(User.register("Pro Filter", "pro-filter-" + UUID.randomUUID() + "@example.com", "hash"));
        auth.issueTokens(pro);
        UUID planId = jdbc.queryForObject("select id from plans where code = 'pro_month'", UUID.class);
        jdbc.update("insert into subscriptions (user_id, plan_id, provider) values (?, ?, 'STRIPE')", pro.getId(), planId);
        User blocked = User.register("Blocked Filter", "blocked-filter-" + UUID.randomUUID() + "@example.com", "hash");
        blocked.setActive(false);
        users.saveAndFlush(blocked);

        mvc.perform(get("/api/v1/admin/users?search=filter&pro=true").header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].isPro").value(true))
                .andExpect(jsonPath("$.content[0].lastSeenAt").isNotEmpty());
        mvc.perform(get("/api/v1/admin/users?search=filter&active=false").header("Authorization", admin))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].email").value(blocked.getEmail()))
                .andExpect(jsonPath("$.content[0].isActive").value(false));
        mvc.perform(get("/api/v1/admin/users?search=filter&pro=false&role=USER").header("Authorization", admin))
                .andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/api/v1/admin/users?role=NOPE").header("Authorization", admin))
                .andExpect(status().isBadRequest());
    }

    @Test
    void wordsFilterMissingMediaAndImportSkipsDuplicates() throws Exception {
        String editor = token(UserRole.EDITOR);
        String hangul = "가" + UUID.randomUUID().toString().substring(0, 6);
        String body = """
                [{"hangul":"%1$s","romanization":"ga","translation":"one"},
                 {"hangul":"%1$s","romanization":"ga","translation":"dup in file"},
                 {"hangul":"%1$s2","romanization":"ga2","translation":"two"}]""".formatted(hangul);
        mvc.perform(post("/api/v1/admin/words/import").header("Authorization", editor)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.created").value(2))
                .andExpect(jsonPath("$.skipped").value(1));
        mvc.perform(post("/api/v1/admin/words/import").header("Authorization", editor)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(jsonPath("$.created").value(0)).andExpect(jsonPath("$.skipped").value(3));
        mvc.perform(post("/api/v1/admin/words/import").header("Authorization", editor)
                        .contentType(MediaType.APPLICATION_JSON).content("[{\"hangul\":\"x\",\"romanization\":\"\",\"translation\":\"t\"}]"))
                .andExpect(status().isBadRequest());

        jdbc.update("update words set audio_url = '/media/a.mp3' where hangul = ?", hangul);
        mvc.perform(get("/api/v1/admin/words?search=" + hangul + "&missingAudio=true").header("Authorization", editor))
                .andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.content[0].hangul").value(hangul + "2"));
        mvc.perform(get("/api/v1/admin/words?search=" + hangul + "&missingImage=true").header("Authorization", editor))
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void reportsFlowFromLearnerToEditorAndAuditLogIsAdminOnly() throws Exception {
        String learner = token(UserRole.USER);
        String editor = token(UserRole.EDITOR);
        String admin = token(UserRole.ADMIN);
        UUID lessonId = lesson();
        UUID exerciseId = jdbc.queryForObject("""
                insert into exercises (lesson_id, position, kind, payload) values (?, 1, 'CHOICE', '{}') returning id
                """, UUID.class, lessonId);

        mvc.perform(post("/api/v1/lessons/" + lessonId + "/reports").header("Authorization", learner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"exerciseId\":\"" + exerciseId + "\",\"message\":\"Wrong answer key\"}"))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/v1/lessons/" + lessonId + "/reports").header("Authorization", learner)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"  \"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/lessons/" + UUID.randomUUID() + "/reports").header("Authorization", learner)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"x\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/admin/reports").header("Authorization", learner)).andExpect(status().isForbidden());

        String reportId = com.jayway.jsonpath.JsonPath.read(
                mvc.perform(get("/api/v1/admin/reports").header("Authorization", editor))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(1)))
                        .andExpect(jsonPath("$.content[0].exercisePosition").value(1))
                        .andExpect(jsonPath("$.content[0].lessonTitle").value("Report lesson"))
                        .andReturn().getResponse().getContentAsString(), "$.content[0].id");
        mvc.perform(patch("/api/v1/admin/reports/" + reportId).header("Authorization", editor)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"RESOLVED\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/admin/reports?status=RESOLVED").header("Authorization", editor))
                .andExpect(jsonPath("$.content[0].resolvedAt").isNotEmpty());
        mvc.perform(get("/api/v1/admin/reports").header("Authorization", editor))
                .andExpect(jsonPath("$.totalElements").value(0));

        mvc.perform(get("/api/v1/admin/audit").header("Authorization", editor)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/audit").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].method").value("PATCH"))
                .andExpect(jsonPath("$.content[0].path").value("/api/v1/admin/reports/" + reportId))
                .andExpect(jsonPath("$.content[0].status").value(204))
                .andExpect(jsonPath("$.content[0].actorEmail").isNotEmpty());
    }

    @Test
    void overviewAndProblemsAggregateLearningData() throws Exception {
        String admin = token(UserRole.ADMIN);
        UUID lessonId = lesson();
        User learner = users.saveAndFlush(User.register("Learner", "learner-" + UUID.randomUUID() + "@example.com", "hash"));
        UUID exerciseId = jdbc.queryForObject("""
                insert into exercises (lesson_id, position, kind, payload) values (?, 1, 'CHOICE', '{}') returning id
                """, UUID.class, lessonId);
        UUID sessionId = UUID.randomUUID();
        jdbc.update("""
                insert into lesson_sessions (id, user_id, lesson_id, course_id, lesson_title, lesson_type, exercises,
                                             started_at, last_received_at)
                values (?, ?, ?, ?, 'Report lesson', 'LESSON', '[]', now(), now())
                """, sessionId, learner.getId(), lessonId, UUID.randomUUID());
        jdbc.update("""
                insert into lesson_exercise_results (session_id, sequence_number, exercise_id, correct, received_at)
                values (?, 1, ?, false, now()), (?, 2, ?, true, now())
                """, sessionId, exerciseId, sessionId, exerciseId);
        jdbc.update("insert into daily_activity (user_id, activity_date) values (?, current_date)", learner.getId());

        mvc.perform(get("/api/v1/admin/metrics/overview").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days", hasSize(30)))
                .andExpect(jsonPath("$.days[29].activeUsers").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.funnel.startedLesson").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.retention.d1Cohort").isNumber());
        String problems = mvc.perform(get("/api/v1/admin/metrics/problems").header("Authorization", admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertEquals(java.util.List.of(1), com.jayway.jsonpath.JsonPath.read(problems,
                "$.lessons[?(@.lessonId == '" + lessonId + "')].startedUsers"));
        assertEquals(java.util.List.of(1), com.jayway.jsonpath.JsonPath.read(problems,
                "$.exercises[?(@.exerciseId == '" + exerciseId + "')].wrongAnswers"));
        mvc.perform(get("/api/v1/admin/metrics/problems").header("Authorization", token(UserRole.EDITOR)))
                .andExpect(status().isForbidden());
    }

    private UUID lesson() {
        UUID course = jdbc.queryForObject("insert into courses (title) values ('Report course') returning id", UUID.class);
        UUID unit = jdbc.queryForObject("insert into units (course_id, position, title) values (?, 1, 'U') returning id",
                UUID.class, course);
        return jdbc.queryForObject("insert into lessons (unit_id, position, title) values (?, 1, 'Report lesson') returning id",
                UUID.class, unit);
    }

    private String token(UserRole role) {
        User user = User.register(role.name(), role.name().toLowerCase() + "-" + UUID.randomUUID() + "@example.com", "hash");
        if (role != UserRole.USER) user.changeRole(role);
        if (role == UserRole.ADMIN) jdbc.update("delete from users where role = 'ADMIN'");
        return "Bearer " + auth.issueTokens(users.saveAndFlush(user)).accessToken();
    }
}
