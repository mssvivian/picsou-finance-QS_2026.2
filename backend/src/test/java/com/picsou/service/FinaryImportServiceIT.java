package com.picsou.service;

import com.picsou.dto.*;
import com.picsou.finary.FinaryPersistenceHelper;
import com.picsou.model.*;
import com.picsou.repository.AccountRepository;
import com.picsou.repository.BalanceSnapshotRepository;
import com.picsou.repository.FamilyMemberRepository;
import com.picsou.repository.TransactionRepository;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/**
 * Integração de {@link FinaryImportService} com as dependências reais:
 * {@link FinaryPersistenceHelper}, os repositórios Spring Data JPA, o Hibernate, o
 * esquema criado pelo Flyway e um PostgreSQL 16 real (Testcontainers).
 *
 * <p>Nenhum mock: cada teste gera um .xlsx real com Apache POI, chama
 * {@code preview} e depois {@code executeImport}, e confere o que ficou gravado no banco.
 *
 * <p>Por que PostgreSQL e não H2: as migrações Flyway usam recursos exclusivos do
 * PostgreSQL ({@code CREATE TYPE ... AS ENUM}), e {@code Account.type} é mapeado como
 * {@code NAMED_ENUM} ({@code account_type}). O H2 não consegue criar esse esquema.
 *
 * <p>A classe é pulada quando não há Docker acessível, como manda
 * {@code docs/conventions/testing.md}.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({FinaryImportService.class, FinaryPersistenceHelper.class})
@Testcontainers
@EnabledIf("dockerAvailable")
class FinaryImportServiceIT {

    static {
        // Ver docs/conventions/testing.md: sem isso o docker-java negocia a API 1.32,
        // recusada por Docker Engine >= 28.
        System.setProperty("api.version", System.getProperty("api.version", "1.44"));
    }

    @Container
    @SuppressWarnings("resource") // fechado pela extensão JUnit do Testcontainers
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

    @Autowired private FinaryImportService service;
    @Autowired private AccountRepository accountRepository;
    @Autowired private TransactionRepository transactionRepository;
    @Autowired private BalanceSnapshotRepository snapshotRepository;
    @Autowired private FamilyMemberRepository memberRepository;
    @Autowired private TestEntityManager em;

    private FamilyMember member;

    @BeforeEach
    void setUp() {
        member = memberRepository.save(FamilyMember.builder().displayName("Vivian").build());
    }

    // ---- Cenários ------------------------------------------------------------------------

    /**
     * Fluxo principal (CREATE_NEW + SKIP): a conta é criada com os metadados do Finary, as
     * transações são gravadas e o histórico de saldo é reconstruído de trás para frente.
     */
    @Test
    void previewThenCreateNew_persistsAccountTransactionsAndReconstructedSnapshots() throws IOException {
        FinaryPreviewResponse preview = service.preview(standardFile(), member.getId());

        assertThat(preview.accounts())
            .extracting(FinaryAccountPreview::finaryName, FinaryAccountPreview::suggestedType, FinaryAccountPreview::transactionCount)
            .containsExactlyInAnyOrder(
                tuple("Conta Corrente", AccountType.CHECKING, 2),
                tuple("Livret A", AccountType.SAVINGS, 0));
        assertThat(preview.totalTransactionCount()).isEqualTo(2);

        FinaryImportResultResponse result = service.executeImport(new FinaryImportRequest(List.of(
            createNew("Checkings", "Conta Corrente", AccountType.CHECKING),
            skip("Savings", "Livret A")
        ), preview.fileToken()), member.getId());
        flushAndClear();

        assertThat(result.accountsCreated()).isEqualTo(1);
        assertThat(result.accountsSkipped()).isEqualTo(1);
        assertThat(result.transactionsImported()).isEqualTo(2);
        assertThat(result.snapshotsCreated()).isEqualTo(3);

        List<Account> accounts = accountRepository.findAllByMemberIdOrderByCreatedAtAsc(member.getId());
        assertThat(accounts).hasSize(1);
        Account acc = accounts.get(0);
        assertThat(acc.getName()).isEqualTo("Conta Corrente");
        assertThat(acc.getType()).isEqualTo(AccountType.CHECKING);
        assertThat(acc.getExternalAccountId()).isEqualTo("finary_Checkings_conta_corrente");
        assertThat(acc.isManual()).isTrue();
        assertThat(acc.getCurrentBalance()).isEqualByComparingTo("1000");

        assertThat(transactionRepository.findByAccountIdOrderByDateDesc(acc.getId()))
            .extracting(Transaction::getDate, Transaction::getDescription, t -> t.getAmount().stripTrailingZeros().toPlainString())
            .containsExactly(
                tuple(LocalDate.of(2024, 3, 5), "Mercado", "-200"),
                tuple(LocalDate.of(2024, 3, 1), "Salario", "500"));

        // Hoje = 1000; antes de -200 em 05/03 = 1200; antes de +500 em 01/03 = 700.
        assertThat(snapshotRepository.findByAccountIdOrderByDateAsc(acc.getId()))
            .extracting(BalanceSnapshot::getDate, s -> s.getBalance().stripTrailingZeros().toPlainString())
            .containsExactly(
                tuple(LocalDate.of(2024, 3, 1), "700"),
                tuple(LocalDate.of(2024, 3, 5), "1200"),
                tuple(LocalDate.now(), "1000"));
    }

    /**
     * Reimportar o mesmo arquivo numa conta já mapeada substitui as transações importadas
     * (sem duplicar) e preserva as transações que o usuário lançou à mão.
     */
    @Test
    void reimportMapExisting_replacesImportedTransactionsAndKeepsManualOnes() throws IOException {
        Account existing = accountRepository.save(Account.builder()
            .member(member).name("Minha conta").type(AccountType.CHECKING)
            .currentBalance(new BigDecimal("1000")).build());
        transactionRepository.save(Transaction.builder().account(existing)
            .date(LocalDate.of(2024, 1, 10)).description("Lançamento manual")
            .amount(new BigDecimal("-30")).isManual(true).build());
        transactionRepository.save(Transaction.builder().account(existing)
            .date(LocalDate.of(2023, 12, 1)).description("Import antigo")
            .amount(new BigDecimal("99")).isManual(false).build());
        flushAndClear();

        for (int round = 0; round < 2; round++) {
            FinaryPreviewResponse preview = service.preview(standardFile(), member.getId());
            service.executeImport(new FinaryImportRequest(List.of(
                mapExisting("Checkings", "Conta Corrente", existing.getId()),
                skip("Savings", "Livret A")
            ), preview.fileToken()), member.getId());
            flushAndClear();
        }

        assertThat(transactionRepository.findByAccountIdOrderByDateDesc(existing.getId()))
            .extracting(Transaction::getDescription)
            .containsExactlyInAnyOrder("Mercado", "Salario", "Lançamento manual");
        assertThat(accountRepository.findAllByMemberIdOrderByCreatedAtAsc(member.getId())).hasSize(1);
    }

    /**
     * Escopo por membro: a prévia só lista contas do próprio membro, e MAP_EXISTING para a
     * conta de outro membro é recusado sem tocar nos dados dela.
     */
    @Test
    void memberScoping_previewListsOnlyOwnAccountsAndMappingForeignAccountFails() throws IOException {
        FamilyMember other = memberRepository.save(FamilyMember.builder().displayName("Outro").build());
        Account foreign = accountRepository.save(Account.builder()
            .member(other).name("Conta do outro").type(AccountType.CHECKING).build());
        Account own = accountRepository.save(Account.builder()
            .member(member).name("Conta própria").type(AccountType.CHECKING).build());
        flushAndClear();

        FinaryPreviewResponse preview = service.preview(standardFile(), member.getId());
        assertThat(preview.existingPicsouAccounts()).extracting(AccountResponse::id).containsExactly(own.getId());

        FinaryImportRequest req = new FinaryImportRequest(
            List.of(mapExisting("Checkings", "Conta Corrente", foreign.getId())), preview.fileToken());
        assertThatThrownBy(() -> service.executeImport(req, member.getId()))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("Account " + foreign.getId() + " not found");

        assertThat(transactionRepository.findByAccountIdOrderByDateDesc(foreign.getId())).isEmpty();
        assertThat(snapshotRepository.findByAccountIdOrderByDateAsc(foreign.getId())).isEmpty();
    }

    /** O token da prévia é de uso único: depois de importar, ele sai do cache. */
    @Test
    void fileToken_isSingleUse() throws IOException {
        FinaryPreviewResponse preview = service.preview(standardFile(), member.getId());
        FinaryImportRequest req = new FinaryImportRequest(
            List.of(createNew("Checkings", "Conta Corrente", AccountType.CHECKING)), preview.fileToken());

        service.executeImport(req, member.getId());

        assertThatThrownBy(() -> service.executeImport(req, member.getId()))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("Preview expired or invalid");
        flushAndClear();
        assertThat(accountRepository.findAllByMemberIdOrderByCreatedAtAsc(member.getId())).hasSize(1);
    }

    /** Membro inexistente: falha antes de gravar qualquer coisa. */
    @Test
    void unknownMember_throwsResourceNotFoundAndPersistsNothing() throws IOException {
        FinaryPreviewResponse preview = service.preview(standardFile(), member.getId());
        long ghostId = member.getId() + 10_000;
        FinaryImportRequest req = new FinaryImportRequest(
            List.of(createNew("Checkings", "Conta Corrente", AccountType.CHECKING)), preview.fileToken());

        assertThatThrownBy(() -> service.executeImport(req, ghostId))
            .isInstanceOf(com.picsou.exception.ResourceNotFoundException.class);
        assertThat(accountRepository.findAllByMemberIdOrderByCreatedAtAsc(ghostId)).isEmpty();
    }

    /** Conta sem transações: o histórico vira um único ponto, hoje, com o saldo do arquivo. */
    @Test
    void accountWithoutTransactions_getsSingleSnapshotForToday() throws IOException {
        FinaryPreviewResponse preview = service.preview(standardFile(), member.getId());
        service.executeImport(new FinaryImportRequest(List.of(
            skip("Checkings", "Conta Corrente"),
            createNew("Savings", "Livret A", AccountType.SAVINGS)
        ), preview.fileToken()), member.getId());
        flushAndClear();

        Account livret = accountRepository.findAllByMemberIdOrderByCreatedAtAsc(member.getId()).get(0);
        assertThat(snapshotRepository.findByAccountIdOrderByDateAsc(livret.getId()))
            .extracting(BalanceSnapshot::getDate, s -> s.getBalance().stripTrailingZeros().toPlainString())
            .containsExactly(tuple(LocalDate.now(), "2500"));
        assertThat(transactionRepository.findByAccountIdOrderByDateDesc(livret.getId())).isEmpty();
    }

    /** L6: transação com a data de hoje não gera um 2º snapshot de hoje; o âncora é o saldo do arquivo. */
    @Test
    void L6_transacaoComADataDeHoje_mantemUmUnicoSnapshotDeHoje() throws IOException {
        Account acc = importSingleAccount(1000, new Object[][]{{LocalDate.now().toString(), 300}});

        assertThat(snapshotRepository.findByAccountIdOrderByDateAsc(acc.getId()))
            .extracting(BalanceSnapshot::getDate, s -> s.getBalance().stripTrailingZeros().toPlainString())
            .containsExactly(tuple(LocalDate.now(), "1000"));
        assertThat(transactionRepository.findByAccountIdOrderByDateDesc(acc.getId())).hasSize(1);
    }

    /** L9 · S15: duas transações na mesma data geram UM snapshot, com o efeito das duas somado. */
    @Test
    void L9_duasTransacoesNaMesmaData_geramUmSnapshotComOEfeitoSomado() throws IOException {
        Account acc = importSingleAccount(1000, new Object[][]{{"2024-03-01", 100}, {"2024-03-01", 50}});

        assertThat(snapshotRepository.findByAccountIdOrderByDateAsc(acc.getId()))
            .extracting(BalanceSnapshot::getDate, s -> s.getBalance().stripTrailingZeros().toPlainString())
            .containsExactly(
                tuple(LocalDate.of(2024, 3, 1), "850"),
                tuple(LocalDate.now(), "1000"));
        assertThat(transactionRepository.findByAccountIdOrderByDateDesc(acc.getId())).hasSize(2);
    }

    /** L10 · S16 a S18 (limite de SAÍDA): saldo passado logo abaixo, em e logo acima de zero. */
    @ParameterizedTest(name = "saldo 100 e transação de {0} → saldo passado {1}")
    @CsvSource({"100.01, -0.01", "100.00, 0", "99.99, 0.01"})
    void L10_saldoReconstruidoEmTornoDeZero(String amount, String expectedPast) throws IOException {
        Account acc = importSingleAccount(100, new Object[][]{{"2024-03-01", Double.parseDouble(amount)}});

        BalanceSnapshot past = snapshotRepository.findByAccountIdAndDate(acc.getId(), LocalDate.of(2024, 3, 1)).orElseThrow();
        assertThat(past.getBalance()).isEqualByComparingTo(expectedPast);
    }

    // ---- Apoio ---------------------------------------------------------------------------

    private void flushAndClear() {
        em.flush();
        em.clear();
    }

    /**
     * Planilha no formato da exportação do Finary: uma aba por categoria
     * (Name, Institution, Balance, Currency) e a aba Transactions
     * (Category, Date, Name, Amount, Type, Account, Institution, Currency).
     */
    private static MockMultipartFile standardFile() throws IOException {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet checkings = wb.createSheet("Checkings");
            header(checkings, "Name", "Institution", "Balance", "Currency");
            accountRow(checkings, 1, "Conta Corrente", "BNP Paribas", 1000, "EUR");

            Sheet savings = wb.createSheet("Savings");
            header(savings, "Name", "Institution", "Balance", "Currency");
            accountRow(savings, 1, "Livret A", "BNP Paribas", 2500, "EUR");

            Sheet tx = wb.createSheet("Transactions");
            header(tx, "Category", "Date", "Name", "Amount", "Type", "Account", "Institution", "Currency");
            txRow(tx, 1, "2024-03-01", "Salario", 500, "Income");
            txRow(tx, 2, "2024-03-05", "Mercado", -200, "Expense");

            wb.write(out);
            return new MockMultipartFile("file", "finary.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", out.toByteArray());
        }
    }

    /** Importa (CREATE_NEW) uma conta "Conta Corrente" com o saldo e as transações {data, valor} dados. */
    private Account importSingleAccount(double balance, Object[][] txs) throws IOException {
        MockMultipartFile file;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet checkings = wb.createSheet("Checkings");
            header(checkings, "Name", "Institution", "Balance", "Currency");
            accountRow(checkings, 1, "Conta Corrente", "BNP Paribas", balance, "EUR");
            Sheet tx = wb.createSheet("Transactions");
            header(tx, "Category", "Date", "Name", "Amount", "Type", "Account", "Institution", "Currency");
            for (int i = 0; i < txs.length; i++) {
                txRow(tx, i + 1, (String) txs[i][0], "Tx " + i, ((Number) txs[i][1]).doubleValue(), "Income");
            }
            wb.write(out);
            file = new MockMultipartFile("file", "finary.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", out.toByteArray());
        }
        FinaryPreviewResponse preview = service.preview(file, member.getId());
        service.executeImport(new FinaryImportRequest(
            List.of(createNew("Checkings", "Conta Corrente", AccountType.CHECKING)), preview.fileToken()), member.getId());
        flushAndClear();
        return accountRepository.findAllByMemberIdOrderByCreatedAtAsc(member.getId()).get(0);
    }

    private static void header(Sheet sheet, String... names) {
        Row row = sheet.createRow(0);
        for (int i = 0; i < names.length; i++) row.createCell(i).setCellValue(names[i]);
    }

    private static void accountRow(Sheet sheet, int idx, String name, String inst, double balance, String ccy) {
        Row row = sheet.createRow(idx);
        row.createCell(0).setCellValue(name);
        row.createCell(1).setCellValue(inst);
        row.createCell(2).setCellValue(balance);
        row.createCell(3).setCellValue(ccy);
    }

    private static void txRow(Sheet sheet, int idx, String date, String name, double amount, String type) {
        Row row = sheet.createRow(idx);
        row.createCell(0).setCellValue("Checkings");
        row.createCell(1).setCellValue(date);
        row.createCell(2).setCellValue(name);
        row.createCell(3).setCellValue(amount);
        row.createCell(4).setCellValue(type);
        row.createCell(5).setCellValue("Conta Corrente");
        row.createCell(6).setCellValue("BNP Paribas");
        row.createCell(7).setCellValue("EUR");
    }

    private static FinaryAccountMapping createNew(String category, String name, AccountType type) {
        return new FinaryAccountMapping(null, name, category, FinaryMappingAction.CREATE_NEW, null,
            new NewAccountDetails(name, type, "BNP Paribas", "EUR", null));
    }

    private static FinaryAccountMapping mapExisting(String category, String name, Long targetId) {
        return new FinaryAccountMapping(null, name, category, FinaryMappingAction.MAP_EXISTING, targetId, null);
    }

    private static FinaryAccountMapping skip(String category, String name) {
        return new FinaryAccountMapping(null, name, category, FinaryMappingAction.SKIP, null, null);
    }
}
