package org.example.employeemanagement.aspect;

import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.AfterThrowing;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.example.employeemanagement.dto.auth.AuthResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Aspect
@Component
@Slf4j
public class AuditAspect {

    @Pointcut("execution(* org.example.employeemanagement.service.AuthService.*(..)) || " +
              "execution(* org.example.employeemanagement.service.AdminService.*(..)) || " +
              "execution(* org.example.employeemanagement.service.EmployeeService.*(..)) || " +
              "execution(* org.example.employeemanagement.service.DepartmentService.*(..)) || " +
              "execution(* org.example.employeemanagement.service.AttendanceService.*(..))")
    public void auditedServices() {
    }

    @AfterReturning(pointcut = "auditedServices()", returning = "result")
    public void logSuccess(JoinPoint joinPoint, Object result) {
        String actor = resolveActor(result);
        log.info("AUDIT actor={} action={} status=SUCCESS",
                actor, joinPoint.getSignature().toShortString());
    }

    @AfterThrowing(pointcut = "auditedServices()", throwing = "ex")
    public void logFailure(JoinPoint joinPoint, Throwable ex) {
        String actor = resolveActor(null);
        log.warn("AUDIT actor={} action={} status=FAILED error={}",
                actor, joinPoint.getSignature().toShortString(), ex.getClass().getSimpleName());
    }

    private String resolveActor(Object result) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getName())) {
            return auth.getName();
        }
        if (result instanceof AuthResponse authResponse && authResponse.getUsername() != null) {
            return authResponse.getUsername();
        }
        return "ANONYMOUS";
    }
}
