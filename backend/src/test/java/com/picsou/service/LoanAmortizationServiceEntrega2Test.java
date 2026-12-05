package com.picsou.service;

import com.picsou.model.Debt;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.assertj.core.api.Assertions.*;

class LoanAmortizationServiceEntrega2Test {
    private final LoanAmortizationService service = new LoanAmortizationService();

    @ParameterizedTest
    @CsvSource({"2026-01-14,0,1200", "2026-01-15,0,1200", "2026-02-14,1,1100",
        "2026-02-15,1,1100", "2027-01-15,12,0", "2028-01-15,12,0"})
    void repaymentBoundary_reconcilesWholeSummary(String reference,int paid,String remaining) {
        var debt = Debt.builder().borrowedAmount(new BigDecimal("1200"))
            .interestRate(BigDecimal.ZERO).startDate(LocalDate.of(2026,1,15))
            .endDate(LocalDate.of(2027,1,15)).monthlyPayment(new BigDecimal("100")).build();
        var result = service.compute(debt,LocalDate.parse(reference));
        var s = result.summary();
        assertThat(s.paidInstallments()).isEqualTo(paid);
        assertThat(s.remainingInstallments()).isEqualTo(12-paid);
        assertThat(s.remainingBalance()).isEqualByComparingTo(remaining);
        assertThat(s.capitalRepaid()).isEqualByComparingTo(BigDecimal.valueOf(paid*100L));
        assertThat(s.totalRepaid()).isEqualByComparingTo(s.capitalRepaid());
        assertThat(s.totalCost()).isEqualByComparingTo("1200");
        assertThat(s.monthlyCapital()).isEqualByComparingTo("100");
        assertThat(s.monthlyInterest()).isZero();
        assertThat(result.schedule()).hasSize(12);
        assertThat(service.computeRemainingBalance(debt, LocalDate.parse(reference))).isEqualByComparingTo(remaining);
    }

    @Test
    void computesScheduleWithoutAnExplicitReferenceDate() {
        var debt = Debt.builder().borrowedAmount(new BigDecimal("1200"))
            .interestRate(BigDecimal.ZERO).startDate(LocalDate.of(2030, 1, 1))
            .endDate(LocalDate.of(2030, 4, 1)).build();

        var result = service.compute(debt);

        assertThat(result.schedule()).hasSize(3).allSatisfy(installment ->
            assertThat(installment.totalPayment()).isEqualByComparingTo("400"));
    }

    @Test
    void rateAndInsurance_invariantsHoldForEveryInstallment() {
        var debt = Debt.builder().borrowedAmount(new BigDecimal("10000"))
            .interestRate(new BigDecimal("0.12")).startDate(LocalDate.of(2026,1,1))
            .endDate(LocalDate.of(2027,1,1)).monthlyPayment(new BigDecimal("900"))
            .insuranceMonthly(new BigDecimal("5")).fileFees(new BigDecimal("50")).build();
        var r = service.compute(debt,LocalDate.of(2026,7,1));
        BigDecimal balance = debt.getBorrowedAmount();
        BigDecimal capital = BigDecimal.ZERO;
        for (var i : r.schedule()) {
            assertThat(i.interest()).isEqualByComparingTo(balance.multiply(new BigDecimal("0.01"))
                .setScale(2, java.math.RoundingMode.HALF_UP));
            assertThat(i.totalPayment()).isEqualByComparingTo(i.capital().add(i.interest()).add(i.insurance()));
            assertThat(i.remainingBalance()).isEqualByComparingTo(balance.subtract(i.capital()));
            assertThat(i.date()).isEqualTo(debt.getStartDate().plusMonths(i.number()));
            assertThat(i.insurance()).isEqualByComparingTo("5");
            capital = capital.add(i.capital());
            balance = i.remainingBalance();
        }
        assertThat(capital).isEqualByComparingTo("10000");
        assertThat(balance).isZero();
        assertThat(r.summary().totalInsuranceCost()).isEqualByComparingTo("60");
        assertThat(r.summary().totalCost()).isEqualByComparingTo(capital.add(r.summary().totalInterestCost()).add(new BigDecimal("110")));
        var mostRecentlyPaid = r.schedule().get(5);
        assertThat(r.summary().paidInstallments()).isEqualTo(6);
        assertThat(r.summary().monthlyCapital()).isEqualByComparingTo(mostRecentlyPaid.capital());
        assertThat(r.summary().monthlyInterest()).isEqualByComparingTo(mostRecentlyPaid.interest());
    }
}
