package com.picsou.service;

import com.picsou.exception.ResourceNotFoundException;
import com.picsou.model.Account;
import com.picsou.model.AccountType;
import com.picsou.model.Debt;
import com.picsou.repository.AccountHoldingRepository;
import com.picsou.repository.AccountRepository;
import com.picsou.repository.BalanceSnapshotRepository;
import com.picsou.repository.DebtRepository;
import com.picsou.repository.PropertyValuationRepository;
import com.picsou.repository.RealEstateMetadataRepository;
import com.picsou.repository.TransactionRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("integration")
class LoanAmortizationServiceIT {
    private static final long ACCOUNT_ID = 9L;
    private static final long MEMBER_ID = 1L;

    private final AccountRepository accounts = mock(AccountRepository.class);
    private final DebtRepository debts = mock(DebtRepository.class);
    private final AccountService service = new AccountService(
        accounts, mock(BalanceSnapshotRepository.class),
        mock(AccountHoldingRepository.class), mock(TransactionRepository.class),
        mock(RealEstateMetadataRepository.class), mock(PropertyValuationRepository.class),
        debts, mock(PriceService.class), new LoanAmortizationService(),
        mock(AccountAccessResolver.class), mock(BankLogoResolver.class)
    );
    private final Account loan = Account.builder().id(ACCOUNT_ID).type(AccountType.LOAN).build();

    @Test
    void loanSummary_calculatesScheduleFromStoredDebt() {
        when(accounts.findByIdAndMemberId(ACCOUNT_ID, MEMBER_ID)).thenReturn(Optional.of(loan));
        var start = LocalDate.now().plusYears(1);
        var debt = Debt.builder().account(loan)
            .borrowedAmount(new BigDecimal("1200"))
            .startDate(start).endDate(start.plusMonths(12)).build();
        when(debts.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(debt));

        var result = service.getLoanSummary(ACCOUNT_ID, MEMBER_ID);

        assertThat(result.schedule()).hasSize(12);
        assertThat(result.summary().remainingBalance()).isEqualByComparingTo("1200");
        assertThat(result.summary().monthlyPayment()).isEqualByComparingTo("100");
    }

    @Test
    void loanSummary_rejectsAccountWithoutDebt() {
        when(accounts.findByIdAndMemberId(ACCOUNT_ID, MEMBER_ID)).thenReturn(Optional.of(loan));
        when(debts.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getLoanSummary(ACCOUNT_ID, MEMBER_ID))
            .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void loanSummary_rejectsOtherMemberBeforeLoadingDebt() {
        long otherMemberId = 2L;
        when(accounts.findByIdAndMemberId(ACCOUNT_ID, otherMemberId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getLoanSummary(ACCOUNT_ID, otherMemberId))
            .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(debts);
    }
}
