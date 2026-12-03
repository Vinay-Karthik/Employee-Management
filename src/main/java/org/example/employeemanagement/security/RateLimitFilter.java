package org.example.employeemanagement.security;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

@Component
public class RateLimitFilter extends OncePerRequestFilter {

//   private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

   private final Cache<String, Bucket> buckets = CacheBuilder.newBuilder()
           .maximumSize(10_000)
           .expireAfterAccess(10, TimeUnit.MINUTES)
           .build();

   @Value("${rate.limit.capacity:5}")
   private long capacity;

   @Override
   protected void doFilterInternal(HttpServletRequest request,
                                   HttpServletResponse response,
                                   FilterChain filterChain) throws ServletException, IOException {

      Authentication auth = SecurityContextHolder.getContext().getAuthentication();
      String key = (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getName()))
              ? auth.getName()
              : request.getRemoteAddr();
      Bucket bucket = buckets.asMap().computeIfAbsent(key, k -> createBucket());

      if (bucket.tryConsume(1)) {
         filterChain.doFilter(request, response);
         return;
      }

      response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
      response.getWriter().write("Too many requests");
   }

   private Bucket createBucket() {
      Bandwidth limit = Bandwidth.builder()
              .capacity(capacity)
              .refillGreedy(capacity, Duration.ofMinutes(1))
              .build();
      return Bucket.builder().addLimit(limit).build();
   }
}
