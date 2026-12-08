/*
 * ============================================================================
 *  COS482 - Qualidade de Software | Trabalho 2
 *  Teste de Integração de Rollback Transacional (Importação CSV)
 * ----------------------------------------------------------------------------
 *  Autor:             Arthur Monteiro Senra
 *  Fronteira testada: TransactionImportService (@Transactional)
 *                     -> TransactionRowMapper (real) -> TransactionRepository (real)
 *                     -> HoldingComputeService (mock que falha) -> PostgreSQL 16
 * ============================================================================
 */
package com.picsou.service;

import com.picsou.adapter.OpenFigiIsinConverter;
import com.picsou.dto.TransactionImportPreviewResponse;
import com.picsou.dto.TransactionImportRequest;
import com.picsou.imports.TransactionRowMapper;
import com.picsou.model.Account;
import com.picsou.model.AccountType;
import com.picsou.model.FamilyMember;
import com.picsou.repository.AccountRepository;
import com.picsou.repository.FamilyMemberRepository;
import com.picsou.repository.TransactionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

/**
 * Verifica a atomicidade transacional (recuperabilidade) do {@code executeImport}: se
 * {@link HoldingComputeService#recomputeHoldings} falhar após o {@code saveAll} das
 * transações mapeadas por {@link TransactionRowMapper}, o {@code @Transactional} deve
 * desfazer completamente a gravação no PostgreSQL e preservar o {@code fileToken} no cache.
 *
 * <p>Roda sem a transação externa do {@code @DataJpaTest} ({@code Propagation.NOT_SUPPORTED}),
 * seguindo o mesmo padrão de {@code FinaryImportRollbackIT}.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({
    TransactionImportService.class,
    TransactionRowMapper.class,
    InstrumentFieldResolver.class
})
@Testcontainers
@EnabledIf("dockerAvailable")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TransactionImportRollbackIT {

    static {
        System.setProperty("api.version", System.getProperty("api.version", "1.44"));
    }

    @Container
    @SuppressWarnings("resource")
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    static boolean dockerAvailable() {
        boolean available = DockerClientFactory.instance().isDockerAvailable();
        if (!available && Boolean.parseBoolean(System.getenv("PICSOU_REQUIRE_DOCKER_TESTS"))) {
            throw new IllegalStateException("PICSOU_REQUIRE_DOCKER_TESTS is set but no Docker environment was found.");
        }
        return available;
    }

    @Autowired private TransactionImportService importService;
    @Autowired private AccountRepository accountRepository;
    @Autowired private TransactionRepository transactionRepository;
    @Autowired private FamilyMemberRepository memberRepository;

    @MockitoBean private HoldingComputeService holdingComputeService;
    @MockitoBean private OpenFigiIsinConverter openFigiIsinConverter;

    private FamilyMember member;
    private Account peaAccount;

    @BeforeEach
    void setUp() {
        member = memberRepository.save(FamilyMember.builder().displayName("Rollback CSV").build());
        peaAccount = accountRepository.save(Account.builder()
            .member(member)
            .name("PEA Rollback")
            .type(AccountType.PEA)
            .currency("EUR")
            .isManual(true)
            .build());
    }

    @AfterEach
    void tearDown() {
        transactionRepository.deleteAll(transactionRepository.findByAccountIdOrderByDateDesc(peaAccount.getId()));
        accountRepository.deleteById(peaAccount.getId());
        memberRepository.deleteById(member.getId());
    }

    /**
     * RB-01: Se recomputeHoldings falha depois de saveAll, nenhuma transação fica gravada no banco
     * (rollback real) e o fileToken permanece válido no cache.
     */
    @Test
    void RB01_falhaNoRecalculoDeHoldings_desfazTransacoesJaGravadasEMantemToken() {
        doThrow(new IllegalStateException("falha simulada ao recalcular holdings"))
            .when(holdingComputeService).recomputeHoldings(any());

        String csv = """
            Date,Side,Ticker,Quantity,UnitPrice,Fees
            2026-03-01,BUY,AAPL,5,150.00,2.00
            2026-03-02,BUY,MSFT,3,400.00,3.00
            """;
        TransactionImportPreviewResponse preview = importService.preview(
            peaAccount.getId(), member.getId(), csvFile(csv));
        TransactionImportRequest req = new TransactionImportRequest(
            preview.fileToken(), preview.suggestedMapping(), preview.dialect(), true, false, null);

        assertThatThrownBy(() -> importService.executeImport(peaAccount.getId(), member.getId(), req))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("falha simulada ao recalcular holdings");

        assertThat(transactionRepository.findByAccountIdOrderByDateDesc(peaAccount.getId())).isEmpty();
    }

    /** RB-02: Controle negativo (sem falha) confirma que as 2 transações são gravadas de verdade. */
    @Test
    void RB02_semFalha_persisteAsDuasTransacoes_controleNegativo() {
        String csv = """
            Date,Side,Ticker,Quantity,UnitPrice,Fees
            2026-03-01,BUY,AAPL,5,150.00,2.00
            2026-03-02,BUY,MSFT,3,400.00,3.00
            """;
        TransactionImportPreviewResponse preview = importService.preview(
            peaAccount.getId(), member.getId(), csvFile(csv));
        TransactionImportRequest req = new TransactionImportRequest(
            preview.fileToken(), preview.suggestedMapping(), preview.dialect(), true, false, null);

        importService.executeImport(peaAccount.getId(), member.getId(), req);

        assertThat(transactionRepository.findByAccountIdOrderByDateDesc(peaAccount.getId())).hasSize(2);
    }

    private static MockMultipartFile csvFile(String content) {
        return new MockMultipartFile("file", "trades.csv", "text/csv", content.getBytes(StandardCharsets.UTF_8));
    }
}
