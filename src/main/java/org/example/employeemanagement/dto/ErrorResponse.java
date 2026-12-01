package org.example.employeemanagement.dto;

import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ErrorResponse {

   private LocalDateTime timestamp;
   private int status;
   private String error;
   private String message;

   public ErrorResponse(int status, String error, String message) {
      this.timestamp = LocalDateTime.now();
      this.status = status;
      this.error = error;
      this.message = message;
   }
}
