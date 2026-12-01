package org.example.employeemanagement.entity;

import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "departments")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode
@ToString(exclude = "employees")
public class Department {

   @Id
   @GeneratedValue(strategy = GenerationType.IDENTITY)
   private Long id;

   @Column(name = "name", nullable = false, unique = true, length = 100)
   private String name;

   @Column(name = "code", nullable = false, unique = true, length = 10)
   private String code;

   @OneToMany(mappedBy = "department", fetch = FetchType.LAZY)
   @Builder.Default
   private List<Employee> employees = new ArrayList<>();

}
