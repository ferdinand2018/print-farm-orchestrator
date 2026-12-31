package io.printfarm.aop;

import io.printfarm.metrics.FarmMetrics;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

@Aspect
@Component
@RequiredArgsConstructor
public class ResponseAspect {

    private final ErrorResponses errors;
    private final FarmMetrics metrics;

    @Around("execution(public org.springframework.http.ResponseEntity io.printfarm.controllers.*Controller.*(..))")
    public Object invoke(ProceedingJoinPoint invocation) throws Throwable {
        ResponseEntity<?> result;
        try {
            result = (ResponseEntity<?>) invocation.proceed();
        } catch (Exception exception) {
            result = errors.response(exception);
        }
        metrics.response(invocation.getSignature().getName(), result.getStatusCode().value());
        return result;
    }
}
