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
              "execution(* org.example.employeemanagement.service.AttendanceService.*(..)) || " +
              "execution(* org.example.employeemanagement.service.LeaveService.*(..)) || " +
              "execution(* org.example.employeemanagement.service.PayrollService.*(..)) || " +
              "execution(* org.example.employeemanagement.service.HolidayService.*(..)) || " +
              "execution(* org.example.employeemanagement.service.RefreshTokenService.*(..))")
    public void auditedServices() {
    }

    @AfterReturning(pointcut = "auditedServices()", returning = "result")
    public void logSuccess(JoinPoint joinPoint, Object result) {
        String user = userLogged(result);
        log.info("AUDIT user={} action={} status=SUCCESS",
                user, joinPoint.getSignature().toShortString());
    }

    @AfterThrowing(pointcut = "auditedServices()", throwing = "ex")
    public void logFailure(JoinPoint joinPoint, Throwable ex) {
        String user = userLogged(null);
        log.warn("AUDIT user={} action={} status=FAILED error={}",
                user, joinPoint.getSignature().toShortString(), ex.getClass().getSimpleName());
    }


    private String userLogged(Object result) {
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
