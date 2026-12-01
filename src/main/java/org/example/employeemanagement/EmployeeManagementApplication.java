package org.example.employeemanagement;

import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.entity.Role;
import org.example.employeemanagement.repository.EmployeeRepository;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.data.web.config.EnableSpringDataWebSupport;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.time.LocalDate;

import static org.springframework.data.web.config.EnableSpringDataWebSupport.PageSerializationMode.VIA_DTO;

@SpringBootApplication
@EnableAsync
@EnableScheduling
@EnableCaching
@EnableSpringDataWebSupport(pageSerializationMode = VIA_DTO)
public class EmployeeManagementApplication {

   public static void main(String[] args) {
      SpringApplication.run(EmployeeManagementApplication.class, args);
   }

   @Bean
   ApplicationRunner createDefaultAdmin(EmployeeRepository employeeRepository, PasswordEncoder passwordEncoder) {
      return args -> {
         if (!employeeRepository.existsByRole(Role.ROLE_ADMIN)) {
            employeeRepository.save(Employee.builder()
                    .username("admin")
                    .name("admin")
                    .email("admin@example.com")
                    .password(passwordEncoder.encode("admin12345"))
                    .role(Role.ROLE_ADMIN)
                    .enabled(true)
                    .createdAt(Instant.now())
                    .hireDate(LocalDate.now())
                    .build());
         }
      };
   }
}
