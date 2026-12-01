package org.example.employeemanagement.dto;

import lombok.*;

import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuditLogDto {

    private Long id;
    private String actor;
    private String action;
    private String details;
    private Instant createdAt;
}
