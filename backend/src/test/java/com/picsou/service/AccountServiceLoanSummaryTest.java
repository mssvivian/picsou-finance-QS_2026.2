package com.picsou.service;

import com.picsou.model.Account;
import com.picsou.model.AccountType;
import com.picsou.repository.AccountRepository;
import com.picsou.repository.DebtRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountServiceLoanSummaryTest {
    @Mock private AccountRepository accounts;
    @Mock private DebtRepository debts;
    @Mock private LoanAmortizationService amortization;
    @InjectMocks private AccountService service;

    @Test
    void loanSummary_rejectsCheckingAccountBeforeCalculatingSchedule() {
        long accountId = 9L;
        long memberId = 1L;
        var account = Account.builder().id(accountId).type(AccountType.CHECKING).build();
        when(accounts.findByIdAndMemberId(accountId, memberId)).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> service.getLoanSummary(accountId, memberId))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Account is not a loan");
        verifyNoInteractions(debts, amortization);
    }
}
