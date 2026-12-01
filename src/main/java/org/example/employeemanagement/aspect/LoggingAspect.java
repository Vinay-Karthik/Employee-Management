package org.example.employeemanagement.aspect;

import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.AfterThrowing;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.springframework.stereotype.Component;

@Aspect
@Component
@Slf4j
public class LoggingAspect {

    @Pointcut("execution(* org.example.employeemanagement.controller..*(..)) || " +
              "execution(* org.example.employeemanagement.service..*(..))")
    public void controllerOrServiceLayer() {
    }

    @Around("controllerOrServiceLayer()")
    public Object logExecution(ProceedingJoinPoint joinPoint) throws Throwable {
        String method = joinPoint.getSignature().toShortString();
        long startNs = System.nanoTime();
        log.info("Entering {}", method);

        Object result = joinPoint.proceed();

        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000;
        log.info("Completed {} in {} ms", method, elapsedMs);
        return result;
    }

    @AfterThrowing(pointcut = "controllerOrServiceLayer()", throwing = "ex")
    public void logException(JoinPoint joinPoint, Throwable ex) {
        log.error("Exception in {}: {} - {}",
                joinPoint.getSignature().toShortString(),
                ex.getClass().getSimpleName(),
                ex.getMessage());
    }
}
