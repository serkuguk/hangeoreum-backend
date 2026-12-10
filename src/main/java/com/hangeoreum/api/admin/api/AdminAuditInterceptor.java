package com.hangeoreum.api.admin.api;

import com.hangeoreum.api.admin.application.AdminAuditService;
import com.hangeoreum.api.shared.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Set;

/** Writes every state-changing admin request (who, what, result) to admin_audit_log. */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class AdminAuditInterceptor implements HandlerInterceptor, WebMvcConfigurer {
    private static final Set<String> READ_METHODS = Set.of("GET", "HEAD", "OPTIONS");

    private final AdminAuditService audit;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/v1/admin/**");
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        if (READ_METHODS.contains(request.getMethod())) return;
        try {
            audit.record(CurrentUser.id(), request.getMethod(), request.getRequestURI(), response.getStatus());
        } catch (RuntimeException e) {
            // the admin action itself already happened; a lost audit row must not turn it into an error
            log.error("Admin audit write failed for {} {}", request.getMethod(), request.getRequestURI(), e);
        }
    }
}
