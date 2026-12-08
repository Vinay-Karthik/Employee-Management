package org.example.employeemanagement.service.payroll;

/**
 * Strategy step within the payroll calculation pipeline.
 */
public interface PayrollCalculationStep {

    void calculate(PayrollCalculationContext context);
}
