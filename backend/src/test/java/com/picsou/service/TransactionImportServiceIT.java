/*
 * ============================================================================
 *  COS482 - Qualidade de Software | Trabalho 2
 *  Teste de Integração Serviço + TransactionRowMapper + PostgreSQL 16 (Flyway)
 * ----------------------------------------------------------------------------
 *  Autor:             Arthur Monteiro Senra
 *  Fronteira testada: TransactionImportService -> TransactionRowMapper (real)
 *                     -> InstrumentFieldResolver (real) -> HoldingComputeService (real)
 *                     -> JPA/Hibernate -> Flyway -> PostgreSQL 16 (Testcontainers)
 * ============================================================================
 */
package com.picsou.service;

import com.picsou.adapter.OpenFigiIsinConverter;
import com.picsou.adapter.OpenFigiIsinConverter.TickerResult;
import com.picsou.dto.ColumnMappingDto;
import com.picsou.dto.CsvDialectDto;
import com.picsou.dto.TransactionImportPreviewResponse;
import com.picsou.dto.TransactionImportRequest;
import com.picsou.dto.TransactionImportResultResponse;
import com.picsou.dto.TransactionImportResultResponse.RowError;
import com.picsou.exception.ResourceNotFoundException;
import com.picsou.imports.TransactionRowMapper;
import com.picsou.model.Account;
import com.picsou.model.AccountHolding;
import com.picsou.model.AccountType;
import com.picsou.model.FamilyMember;
import com.picsou.model.Transaction;
import com.picsou.model.TransactionType;
import com.picsou.repository.AccountHoldingRepository;
import com.picsou.repository.AccountRepository;
import com.picsou.repository.FamilyMemberRepository;
import com.picsou.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.when;

/**
 * Integração de {@link TransactionImportService} e {@link TransactionRowMapper} com
 * {@link InstrumentFieldResolver}, {@link HoldingComputeService}, repositórios Spring Data JPA,
 * Hibernate, migrações Flyway e PostgreSQL 16 real (Testcontainers).
 *
 * <p>Apenas a chamada HTTP externa {@link OpenFigiIsinConverter} é simulada via
 * {@code @MockitoBean}; todo o fluxo de parsing CSV, mapeamento de linhas, persistência
 * e recálculo de posições ({@code account_holding}) executa de forma real.
 *
 * <p>A classe é pulada automaticamente quando o Docker não está disponível
 * ({@code docs/conventions/testing.md}).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({
    TransactionImportService.class,
    TransactionRowMapper.class,
    InstrumentFieldResolver.class,
    HoldingComputeService.class
})
@Testcontainers
@EnabledIf("dockerAvailable")
class TransactionImportServiceIT {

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
    @Autowired private AccountHoldingRepository holdingRepository;
    @Autowired private FamilyMemberRepository memberRepository;
    @Autowired private TestEntityManager em;

    @MockitoBean private OpenFigiIsinConverter openFigiIsinConverter;

    private FamilyMember member;
    private Account peaAccount;

    @BeforeEach
    void setUp() {
        member = memberRepository.save(FamilyMember.builder().displayName("Arthur").build());
        peaAccount = accountRepository.save(Account.builder()
            .member(member)
            .name("PEA Manual")
            .type(AccountType.PEA)
            .currency("EUR")
            .isManual(true)
            .build());
        flushAndClear();
    }

    /**
     * IS-01: Fluxo completo preview -> executeImport com BUY + SELL, taxas e resolução de ISIN.
     * Confere persistência na tabela transaction e recálculo real de account_holding (quantidade líquida e PMP).
     */
    @Test
    void IS01_previewEExecuteImport_persisteTransacoesMapeadasERecalculaHoldingsNoPostgres() {
        when(openFigiIsinConverter.resolve("LU1681043599"))
            .thenReturn(new TickerResult("CW8.PA", "Amundi MSCI World"));
        String csv = """
            Date,Side,ISIN,Name,Quantity,UnitPrice,Fees,Currency
            2026-03-01,BUY,LU1681043599,MSCI World,10,100.00,10.00,EUR
            2026-03-10,SELL,CW8.PA,MSCI World,4,120.00,2.00,EUR
            """;

        TransactionImportPreviewResponse preview = importService.preview(peaAccount.getId(), member.getId(), csvFile(csv));
        TransactionImportResultResponse result = importService.executeImport(
            peaAccount.getId(),
            member.getId(),
            new TransactionImportRequest(
                preview.fileToken(),
                preview.suggestedMapping(),
                preview.dialect(),
                preview.hasHeaderRow(),
                false,
                null
            )
        );
        flushAndClear();

        assertThat(result.imported()).isEqualTo(2);
        assertThat(result.skipped()).isZero();
        assertThat(result.errors()).isEmpty();

        List<Transaction> persisted = transactionRepository.findByAccountIdOrderByDateDesc(peaAccount.getId());
        assertThat(persisted)
            .extracting(
                Transaction::getDate,
                Transaction::getTxType,
                Transaction::getTicker,
                Transaction::isManual,
                t -> t.getAmount().stripTrailingZeros().toPlainString()
            )
            .containsExactly(
                tuple(LocalDate.of(2026, 3, 10), TransactionType.SELL, "CW8.PA", true, "478"),
                tuple(LocalDate.of(2026, 3, 1), TransactionType.BUY, "CW8.PA", true, "-1010")
            );

        // Posição resultante: 10 - 4 = 6 unidades; PMP (com taxas) = (10*100 + 10) / 10 = 101.00
        AccountHolding holding = holdingRepository.findByAccountIdAndTicker(peaAccount.getId(), "CW8.PA").orElseThrow();
        assertThat(holding.getQuantity()).isEqualByComparingTo("6");
        assertThat(holding.getAverageBuyIn()).isEqualByComparingTo("101");
        assertThat(holding.getName()).isEqualTo("MSCI World");
    }

    /**
     * IS-02: Tolerância a falhas por linha (partial success):
     * erros do TransactionRowMapper são reportados com rowNumber 1-based sem abortar as linhas válidas.
     */
    @Test
    void IS02_csvComLinhasValidasEInvalidas_persisteApenasValidasEReportaErrosPorLinha() {
        String csv = """
            Date,Side,Ticker,Name,Quantity,UnitPrice,Fees,Currency
            2026-03-01,BUY,AAPL,Apple Inc.,5,150.00,2.50,USD
            ,BUY,AAPL,Apple Inc.,5,150.00,0,USD
            2026-03-03,BUY,AAPL,Apple Inc.,0,150.00,0,USD
            2026-03-04,BUY,AAPL,Apple Inc.,3,160.00,1.50,USD
            """;

        TransactionImportPreviewResponse preview = importService.preview(peaAccount.getId(), member.getId(), csvFile(csv));
        TransactionImportResultResponse result = importService.executeImport(
            peaAccount.getId(),
            member.getId(),
            new TransactionImportRequest(
                preview.fileToken(),
                preview.suggestedMapping(),
                preview.dialect(),
                true,
                false,
                null
            )
        );
        flushAndClear();

        assertThat(result.imported()).isEqualTo(2);
        assertThat(result.skipped()).isEqualTo(2);
        assertThat(result.errors()).containsExactly(
            new RowError(3, "Missing date"),
            new RowError(4, "Missing or non-positive quantity")
        );

        assertThat(transactionRepository.findByAccountIdOrderByDateDesc(peaAccount.getId())).hasSize(2);
        AccountHolding aapl = holdingRepository.findByAccountIdAndTicker(peaAccount.getId(), "AAPL").orElseThrow();
        assertThat(aapl.getQuantity()).isEqualByComparingTo("8");
    }

    /**
     * IS-03: Dialeto francês (;, COMMA, dd/MM/yyyy) + feesIncludedInAmount = true + sideValueMap.
     * Confere precisão NUMERIC(20,8) no PostgreSQL para preço derivado não exato.
     */
    @Test
    void IS03_dialetoFrancesComPrecoDerivadoESideValueMap_persisteComPrecisaoOitoCasas() {
        String csv = """
            Date;Op;Ticker;Qty;Frais;Montant
            15/03/2026;ORDRE_ACHAT;AIR.PA;3;1,00 €;-101,00 €
            """;

        TransactionImportPreviewResponse preview = importService.preview(peaAccount.getId(), member.getId(), csvFile(csv));
        ColumnMappingDto mapping = new ColumnMappingDto(0, 1, 2, null, 3, null, 4, null, 5);
        CsvDialectDto dialect = new CsvDialectDto(";", "COMMA", "dd/MM/yyyy");

        TransactionImportResultResponse result = importService.executeImport(
            peaAccount.getId(),
            member.getId(),
            new TransactionImportRequest(
                preview.fileToken(),
                mapping,
                dialect,
                true,
                true,
                Map.of("ORDRE_ACHAT", "BUY")
            )
        );
        flushAndClear();

        assertThat(result.imported()).isEqualTo(1);
        Transaction tx = transactionRepository.findByAccountIdOrderByDateDesc(peaAccount.getId()).get(0);
        // gross = 101 - 1 = 100 -> 100 / 3 = 33.33333333
        assertThat(tx.getPricePerUnit()).isEqualByComparingTo("33.33333333");
        assertThat(tx.getFees()).isEqualByComparingTo("1.00");
        assertThat(tx.getNativeCurrency()).isEqualTo("EUR");
        assertThat(tx.getTxType()).isEqualTo(TransactionType.BUY);
    }

    /**
     * IS-04: Vínculo fileToken <-> accountId e isolamento entre membros.
     */
    @Test
    void IS04_vinculoTokenContaEEscopoPorMembro_bloqueiaReplayEContaAlheia() {
        Account otherOwnAccount = accountRepository.save(Account.builder()
            .member(member).name("CTO Manual").type(AccountType.COMPTE_TITRES).currency("EUR").isManual(true).build());
        FamilyMember stranger = memberRepository.save(FamilyMember.builder().displayName("Outro").build());
        Account foreignAccount = accountRepository.save(Account.builder()
            .member(stranger).name("PEA Outro").type(AccountType.PEA).currency("EUR").isManual(true).build());
        flushAndClear();

        String csv = "Date,Side,Ticker,Quantity,UnitPrice\n2026-03-01,BUY,AAPL,1,150.00\n";
        TransactionImportPreviewResponse preview = importService.preview(peaAccount.getId(), member.getId(), csvFile(csv));
        TransactionImportRequest req = new TransactionImportRequest(
            preview.fileToken(), preview.suggestedMapping(), preview.dialect(), true, false, null);

        // Token da conta PEA não pode ser reaproveitado na conta CTO
        assertThatThrownBy(() -> importService.executeImport(otherOwnAccount.getId(), member.getId(), req))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Preview does not belong to this account");

        // Conta pertencente a outro membro retorna ResourceNotFoundException
        assertThatThrownBy(() -> importService.executeImport(foreignAccount.getId(), member.getId(), req))
            .isInstanceOf(ResourceNotFoundException.class);

        assertThat(transactionRepository.findByAccountIdOrderByDateDesc(otherOwnAccount.getId())).isEmpty();
        assertThat(transactionRepository.findByAccountIdOrderByDateDesc(foreignAccount.getId())).isEmpty();
    }

    /**
     * IS-05: Elegibilidade da conta: contas não-investimento (CHECKING) e contas sincronizadas
     * (isManual = false) são rejeitadas antes de ler ou gravar dados.
     */
    @Test
    void IS05_contaNaoInvestimentoOuSincronizada_eRecusadaNoPreview() {
        Account checking = accountRepository.save(Account.builder()
            .member(member).name("Corrente").type(AccountType.CHECKING).currency("EUR").isManual(true).build());
        Account syncedPea = accountRepository.save(Account.builder()
            .member(member).name("PEA Synced").type(AccountType.PEA).currency("EUR").isManual(false).build());
        flushAndClear();

        MockMultipartFile file = csvFile("Date,Side,Ticker,Quantity,UnitPrice\n2026-03-01,BUY,AAPL,1,150.00\n");

        assertThatThrownBy(() -> importService.preview(checking.getId(), member.getId(), file))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("only available for investment accounts");

        assertThatThrownBy(() -> importService.preview(syncedPea.getId(), member.getId(), file))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("only available for manual investment accounts");
    }

    /**
     * IS-06: O fileToken é de uso único — uma segunda chamada a executeImport falha sem duplicar linhas.
     */
    @Test
    void IS06_fileTokenDeUsoUnico_segundaExecucaoFalhaSemDuplicarTransacoes() {
        String csv = "Date,Side,Ticker,Quantity,UnitPrice\n2026-03-01,BUY,AAPL,2,150.00\n";
        TransactionImportPreviewResponse preview = importService.preview(peaAccount.getId(), member.getId(), csvFile(csv));
        TransactionImportRequest req = new TransactionImportRequest(
            preview.fileToken(), preview.suggestedMapping(), preview.dialect(), true, false, null);

        importService.executeImport(peaAccount.getId(), member.getId(), req);

        assertThatThrownBy(() -> importService.executeImport(peaAccount.getId(), member.getId(), req))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("Preview expired or invalid");
        flushAndClear();
        assertThat(transactionRepository.findByAccountIdOrderByDateDesc(peaAccount.getId())).hasSize(1);
    }

    /**
     * IS-07: Quando todas as linhas falham no TransactionRowMapper, nada é gravado no banco
     * e nenhum holding é criado.
     */
    @Test
    void IS07_todasAsLinhasInvalidas_naoPersisteNadaENaoCriaHoldings() {
        String csv = """
            Date,Side,Ticker,Quantity,UnitPrice
            2026-03-01,BUY,AAPL,-1,150.00
            2026-03-02,BUY,AAPL,2,-10.00
            """;
        TransactionImportPreviewResponse preview = importService.preview(peaAccount.getId(), member.getId(), csvFile(csv));

        TransactionImportResultResponse result = importService.executeImport(
            peaAccount.getId(),
            member.getId(),
            new TransactionImportRequest(
                preview.fileToken(), preview.suggestedMapping(), preview.dialect(), true, false, null)
        );
        flushAndClear();

        assertThat(result.imported()).isZero();
        assertThat(result.skipped()).isEqualTo(2);
        assertThat(result.errors()).containsExactly(
            new RowError(2, "Missing or non-positive quantity"),
            new RowError(3, "Unit price cannot be negative")
        );
        assertThat(transactionRepository.findByAccountIdOrderByDateDesc(peaAccount.getId())).isEmpty();
        assertThat(holdingRepository.findByAccount_Id(peaAccount.getId())).isEmpty();
    }

    private void flushAndClear() {
        em.flush();
        em.clear();
    }

    private static MockMultipartFile csvFile(String content) {
        return new MockMultipartFile("file", "trades.csv", "text/csv", content.getBytes(StandardCharsets.UTF_8));
    }
}
