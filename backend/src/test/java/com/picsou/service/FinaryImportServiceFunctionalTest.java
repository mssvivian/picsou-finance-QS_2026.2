/*
 * ============================================================================
 *  COS482 - Qualidade de Software | Trabalho 2
 *  Ampliação dos testes unitários de FinaryImportService
 * ----------------------------------------------------------------------------
 *  Autora:            Vivian Souza
 *  Classe sob teste:  backend/src/main/java/com/picsou/service/FinaryImportService.java
 * ----------------------------------------------------------------------------
 *  Complementa FinaryImportServiceTest (Trabalho 1, caminhos básicos) com:
 *
 *  A. Isolamento de dependências com Mockito (Aula 13)
 *     - mock de MultipartFile que falha na leitura;
 *     - "mock que falha": o FinaryPersistenceHelper lança exceção no meio da
 *       importação (requisito RQ-CF-1 da ISO 25010);
 *     - ArgumentCaptor e verifyNoMoreInteractions para checar exatamente o
 *       que o serviço entrega às dependências e que a prévia não grava nada.
 *
 *  B. Casos da técnica funcional (Aula 18), projetados em
 *     "Vivian - Documentação Testes/entrega2/testes_unitarios/README.md". O nome de cada
 *     teste cita a classe (V/I/S) ou o valor-limite (L) que cobre.
 *
 *  Os testes @Disabled documentam defeitos: o comportamento esperado vem da
 *  especificação, e o teste falha enquanto o defeito existir.
 * ============================================================================
 */
package com.picsou.service;

import com.picsou.dto.FinaryAccountMapping;
import com.picsou.dto.FinaryAccountPreview;
import com.picsou.dto.FinaryImportRequest;
import com.picsou.dto.FinaryImportResultResponse;
import com.picsou.dto.FinaryMappingAction;
import com.picsou.dto.FinaryPreviewResponse;
import com.picsou.dto.NewAccountDetails;
import com.picsou.finary.FinaryPersistenceHelper;
import com.picsou.finary.FinaryPersistenceHelper.ParsedFinaryAccount;
import com.picsou.finary.FinaryPersistenceHelper.ParsedFinaryTransaction;
import com.picsou.model.Account;
import com.picsou.model.AccountType;
import com.picsou.model.FamilyMember;
import com.picsou.repository.AccountRepository;
import com.picsou.repository.BalanceSnapshotRepository;
import com.picsou.repository.FamilyMemberRepository;
import com.picsou.repository.TransactionRepository;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FinaryImportServiceFunctionalTest {

    private static final Long MEMBER_ID = 1L;
    private static final String XLSX_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    @Mock private AccountRepository accountRepository;
    @Mock private BalanceSnapshotRepository balanceSnapshotRepository;
    @Mock private TransactionRepository transactionRepository;
    @Mock private FamilyMemberRepository familyMemberRepository;
    @Mock private FinaryPersistenceHelper persistenceHelper;

    private FinaryImportService service;
    private FamilyMember member;

    @BeforeEach
    void setUp() {
        service = new FinaryImportService(accountRepository, balanceSnapshotRepository,
            transactionRepository, familyMemberRepository, persistenceHelper);
        member = FamilyMember.builder().id(MEMBER_ID).displayName("Vivian").build();
        when(familyMemberRepository.findById(MEMBER_ID)).thenReturn(Optional.of(member));
        when(accountRepository.findAllByMemberIdOrderByCreatedAtAsc(MEMBER_ID)).thenReturn(List.of());
        when(accountRepository.save(any(Account.class))).thenAnswer(inv -> {
            Account a = inv.getArgument(0);
            if (a.getId() == null) a.setId(100L);
            return a;
        });
    }

    // ───────────────────────── apoio ─────────────────────────

    private static void put(Sheet sheet, int rowIndex, Object... values) {
        Row row = sheet.createRow(rowIndex);
        for (int c = 0; c < values.length; c++) {
            Object v = values[c];
            if (v == null) continue;
            Cell cell = row.createCell(c);
            if (v instanceof Number n) cell.setCellValue(n.doubleValue());
            else cell.setCellValue(v.toString());
        }
    }

    private static Sheet accountSheet(Workbook wb, String category) {
        Sheet sheet = wb.createSheet(category);
        put(sheet, 0, "Name", "Institution", "Balance", "Currency");
        return sheet;
    }

    private static Sheet transactionSheet(Workbook wb) {
        Sheet sheet = wb.createSheet("Transactions");
        put(sheet, 0, "Category", "Date", "Name", "Amount", "Type", "Account", "Institution", "Currency");
        return sheet;
    }

    private static byte[] xlsx(Consumer<Workbook> fill) {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            fill.accept(wb);
            wb.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private FinaryPreviewResponse preview(byte[] bytes) {
        return service.preview(new MockMultipartFile("file", "finary.xlsx", XLSX_TYPE, bytes), MEMBER_ID);
    }

    /** Uma conta "Conta" (Checkings, 1000) com uma transação de +50 em 2024-03-01. */
    private static byte[] oneAccountOneTransaction(Object balance, Object date, Object amount) {
        return xlsx(wb -> {
            put(accountSheet(wb, "Checkings"), 1, "Conta", "Banco", balance, "EUR");
            put(transactionSheet(wb), 1, "Checkings", date, "Tx", amount, "Income", "Conta", "Banco", "EUR");
        });
    }

    private static FinaryAccountMapping createNew(String category, String name) {
        return new FinaryAccountMapping(null, name, category, FinaryMappingAction.CREATE_NEW, null,
            new NewAccountDetails(name, AccountType.CHECKING, "Banco", "EUR", "#123456"));
    }

    private static FinaryAccountMapping mapExisting(String category, String name, long target) {
        return new FinaryAccountMapping(null, name, category, FinaryMappingAction.MAP_EXISTING, target, null);
    }

    private static FinaryAccountMapping skip(String category, String name) {
        return new FinaryAccountMapping(null, name, category, FinaryMappingAction.SKIP, null, null);
    }

    @SuppressWarnings("unchecked")
    private ConcurrentHashMap<String, FinaryImportService.ParsedFinaryData> cache() throws Exception {
        Field field = FinaryImportService.class.getDeclaredField("cache");
        field.setAccessible(true);
        return (ConcurrentHashMap<String, FinaryImportService.ParsedFinaryData>) field.get(service);
    }

    // ═══════════════════ A. Isolamento com Mockito ═══════════════════

    @Nested
    class IsolamentoComMockito {

        @Test
        void preview_multipartQueFalhaNaLeitura_viraIllegalArgumentComCausaENaoTocaNoBanco() throws IOException {
            MultipartFile broken = mock(MultipartFile.class);
            IOException cause = new IOException("disco removido");
            when(broken.getInputStream()).thenThrow(cause);

            assertThatThrownBy(() -> service.preview(broken, MEMBER_ID))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("valid Excel spreadsheet")
                .hasCause(cause);
            verifyNoInteractions(accountRepository, persistenceHelper, transactionRepository, balanceSnapshotRepository);
        }

        @Test
        void preview_eSomenteLeitura_consultaApenasAsContasDoMembroENaoGravaNada() {
            preview(oneAccountOneTransaction(1000, "2024-03-01", 50));

            verify(accountRepository).findAllByMemberIdOrderByCreatedAtAsc(MEMBER_ID);
            verifyNoMoreInteractions(accountRepository);
            verifyNoInteractions(persistenceHelper, transactionRepository, balanceSnapshotRepository, familyMemberRepository);
        }

        /**
         * "Mock que falha" (Aula 13; requisito RQ-CF-1): se a gravação das transações falha,
         * a exceção chega ao chamador (o que faz o @Transactional desfazer tudo), nenhum
         * passo posterior roda, e o token continua válido para o usuário tentar de novo.
         */
        @Test
        void executeImport_dependenciaQueFalhaNoMeio_propagaAExcecaoEMantemOTokenParaNovaTentativa() {
            byte[] file = xlsx(wb -> {
                Sheet s = accountSheet(wb, "Checkings");
                put(s, 1, "Conta A", "Banco", 100, "EUR");
                put(s, 2, "Conta B", "Banco", 200, "EUR");
            });
            String token = preview(file).fileToken();
            FinaryImportRequest req = new FinaryImportRequest(
                List.of(createNew("Checkings", "Conta A"), createNew("Checkings", "Conta B")), token);
            RuntimeException dbDown = new RuntimeException("conexão perdida");
            when(persistenceHelper.importTransactions(any(), any(), any()))
                .thenThrow(dbDown)          // 1ª tentativa, 1ª conta
                .thenReturn(0);             // tentativas seguintes

            assertThatThrownBy(() -> service.executeImport(req, MEMBER_ID)).isSameAs(dbDown);
            verify(accountRepository, times(1)).save(any());  // a 2ª conta nem chegou a ser criada

            FinaryImportResultResponse retry = service.executeImport(req, MEMBER_ID);
            assertThat(retry.accountsCreated()).isEqualTo(2);
        }

        /** O serviço entrega a cada chamada do helper a conta certa do arquivo e TODAS as transações. */
        @Test
        void executeImport_mapeamentoMisto_entregaAoHelperAContaCertaESomaOsContadores() {
            byte[] file = xlsx(wb -> {
                put(accountSheet(wb, "Checkings"), 1, "Corrente", "BNP", 1000, "EUR");
                put(accountSheet(wb, "Savings"), 1, "Livret", "BNP", 2500, "EUR");
                put(accountSheet(wb, "Cryptos"), 1, "Ledger", "Ledger", 300, "EUR");
                Sheet tx = transactionSheet(wb);
                put(tx, 1, "Checkings", "2024-03-01", "Salario", 500, "Income", "Corrente", "BNP", "EUR");
                put(tx, 2, "Savings", "2024-03-02", "Aporte", 100, "Transfer", "Livret", "BNP", "EUR");
            });
            String token = preview(file).fileToken();
            Account existing = Account.builder().id(7L).name("Poupança").type(AccountType.SAVINGS)
                .currentBalance(BigDecimal.ONE).build();
            when(accountRepository.findByIdAndMemberId(7L, MEMBER_ID)).thenReturn(Optional.of(existing));
            when(persistenceHelper.reconstructSnapshots(any(), any(), any())).thenReturn(2, 3);
            when(persistenceHelper.importTransactions(any(), any(), any())).thenReturn(1, 1);

            FinaryImportResultResponse result = service.executeImport(new FinaryImportRequest(List.of(
                createNew("Checkings", "Corrente"),
                mapExisting("Savings", "Livret", 7L),
                skip("Cryptos", "Ledger")), token), MEMBER_ID);

            assertThat(result).extracting(
                    FinaryImportResultResponse::accountsCreated, FinaryImportResultResponse::accountsMapped,
                    FinaryImportResultResponse::accountsSkipped, FinaryImportResultResponse::snapshotsCreated,
                    FinaryImportResultResponse::transactionsImported)
                .containsExactly(1, 1, 1, 5, 2);

            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<ParsedFinaryTransaction>> txs = ArgumentCaptor.forClass(List.class);
            ArgumentCaptor<ParsedFinaryAccount> accs = ArgumentCaptor.forClass(ParsedFinaryAccount.class);
            ArgumentCaptor<Account> targets = ArgumentCaptor.forClass(Account.class);
            verify(persistenceHelper, times(2)).importTransactions(targets.capture(), accs.capture(), txs.capture());

            assertThat(accs.getAllValues()).extracting(ParsedFinaryAccount::name, ParsedFinaryAccount::category)
                .containsExactly(tuple("Corrente", "Checkings"), tuple("Livret", "Savings"));
            assertThat(targets.getAllValues().get(1)).isSameAs(existing);
            assertThat(txs.getValue()).hasSize(2); // o filtro por conta é responsabilidade do helper
            verify(persistenceHelper, never()).importTransactions(any(), eq(new ParsedFinaryAccount(
                "Ledger", "Ledger", "Cryptos", new BigDecimal("300.0"), "EUR")), any());
        }
    }

    // ═══════════════════ B. Técnica funcional ═══════════════════

    @Nested
    class ClassesDeEquivalenciaEValoresLimite {

        /** V12, V13, V14 · L3: saldo logo abaixo, no e logo acima de zero. */
        @ParameterizedTest(name = "saldo {0} é aceito com o sinal preservado")
        @ValueSource(doubles = {-0.01, 0.0, 0.01})
        void L3_saldoEmTornoDeZero_eAceito(double balance) {
            FinaryPreviewResponse p = preview(oneAccountOneTransaction(balance, "2024-03-01", 50));

            assertThat(p.accounts()).singleElement()
                .extracting(FinaryAccountPreview::currentBalance).isEqualTo(balance);
        }

        /** V19, V20, V21 · L4: valor da transação logo abaixo, no e logo acima de zero. */
        @ParameterizedTest(name = "valor {0} é aceito")
        @ValueSource(doubles = {-0.01, 0.0, 0.01})
        void L4_valorEmTornoDeZero_eAceito(double amount) {
            FinaryPreviewResponse p = preview(oneAccountOneTransaction(1000, "2024-03-01", amount));

            assertThat(p.totalTransactionCount()).isEqualTo(1);
            assertThat(p.accounts().get(0).transactionCount()).isEqualTo(1);
        }

        /** L2: nome com 1 caractere é o menor nome válido. */
        @Test
        void L2_nomeComUmCaractere_eAceito() {
            FinaryPreviewResponse p = preview(xlsx(wb -> put(accountSheet(wb, "Checkings"), 1, "A", "B", 1, "EUR")));

            assertThat(p.accounts()).extracting(FinaryAccountPreview::finaryName).containsExactly("A");
        }

        /** L5 (lado válido): fim de fevereiro em ano bissexto e não bissexto. */
        @ParameterizedTest(name = "{0} é aceita")
        @ValueSource(strings = {"2024-02-28", "2024-02-29", "2023-02-28", "2024-12-31", "2025-01-01"})
        void L5_datasValidasNaFronteiraDoCalendario_saoAceitas(String date) {
            assertThat(preview(oneAccountOneTransaction(1000, date, 50)).totalTransactionCount()).isEqualTo(1);
        }

        /**
         * L5 · I11 (lado inválido): data impossível, como 2024-02-30.
         *
         * O parser usa DateTimeFormatter com ResolverStyle.SMART, que ajusta a data para o
         * último dia válido do mês em vez de rejeitá-la. Esse comportamento foi ACEITO, não
         * tratado como defeito: a exportação do Finary gera as datas a partir do calendário,
         * então uma data impossível não aparece num arquivo real. O teste fixa o comportamento
         * atual, para que uma mudança no parser seja percebida.
         */
        @ParameterizedTest(name = "{0} é gravada como {1}")
        @CsvSource({"2024-02-30, 2024-02-29", "2023-02-29, 2023-02-28", "2024-04-31, 2024-04-30"})
        void L5_dataImpossivel_comportamentoAtual_eAjustadaParaOUltimoDiaDoMes(String date, LocalDate stored) {
            String token = preview(oneAccountOneTransaction(1000, date, 50)).fileToken();
            service.executeImport(new FinaryImportRequest(List.of(createNew("Checkings", "Conta")), token), MEMBER_ID);

            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<ParsedFinaryTransaction>> txs = ArgumentCaptor.forClass(List.class);
            verify(persistenceHelper).importTransactions(any(), any(), txs.capture());
            assertThat(txs.getValue()).extracting(ParsedFinaryTransaction::date).containsExactly(stored);
        }

        /**
         * I10: data gravada como CÉLULA DE DATA do Excel (é o que o Excel faz ao abrir e salvar
         * de novo o arquivo). Pela especificação deveria ser aceita; hoje cellString devolve o
         * número de série ("45352") e a linha é descartada. Mais uma evidência da issue #9.
         */
        @Disabled("Defeito conhecido: ver Issue #9 — data como célula de data do Excel é descartada")
        @Test
        void I10_dataComoCelulaDeDataDoExcel_eAceita() {
            byte[] file = xlsx(wb -> {
                put(accountSheet(wb, "Checkings"), 1, "Conta", "Banco", 1000, "EUR");
                Sheet tx = transactionSheet(wb);
                put(tx, 1, "Checkings", null, "Tx", 50, "Income", "Conta", "Banco", "EUR");
                CellStyle dateStyle = wb.createCellStyle();
                dateStyle.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("yyyy-mm-dd"));
                Cell dateCell = tx.getRow(1).createCell(1);
                dateCell.setCellValue(LocalDate.of(2024, 3, 1));
                dateCell.setCellStyle(dateStyle);
            });

            assertThat(preview(file).totalTransactionCount()).isEqualTo(1);
        }

        /** V42 a V46 (diretriz 2): cada aba de categoria tem seu tipo sugerido. */
        @ParameterizedTest(name = "aba {0} sugere {1}")
        @CsvSource({
            "Checkings, CHECKING", "Savings, SAVINGS", "Investments, COMPTE_TITRES", "Cryptos, CRYPTO",
            "Real Estate, OTHER", "Fonds Euro, OTHER", "Commodities, OTHER", "Credits, OTHER",
            "Other Assets, OTHER", "Startups, OTHER"})
        void V42aV46_cadaCategoria_sugereOTipoCorrespondente(String sheet, AccountType expected) {
            FinaryPreviewResponse p = preview(xlsx(wb -> put(accountSheet(wb, sheet), 1, "Conta", "Banco", 10, "EUR")));

            assertThat(p.accounts()).singleElement().satisfies(a -> {
                assertThat(a.finaryCategory()).isEqualTo(sheet);
                assertThat(a.suggestedType()).isEqualTo(expected);
            });
        }

        /** I27 · S3: aba com nome fora da lista é ignorada; prévia vazia. */
        @ParameterizedTest(name = "aba \"{0}\" é ignorada")
        @ValueSource(strings = {"Loans", "Comptes", "Checking", "Check ings"})
        void I27_abaDesconhecida_eIgnoradaEAPreviaFicaVazia(String sheet) {
            FinaryPreviewResponse p = preview(xlsx(wb -> put(accountSheet(wb, sheet), 1, "Conta", "Banco", 10, "EUR")));

            assertThat(p.accounts()).isEmpty();
            assertThat(p.totalTransactionCount()).isZero();
            assertThat(p.fileToken()).isNotBlank();
        }

        /**
         * V47 (diretriz 4, classe dividida): o nome da aba só com a caixa diferente é aceito e
         * normalizado para a categoria canônica. A hipótese inicial era tratar "checkings" como
         * aba desconhecida (I27); o teste mostrou que o Apache POI procura abas sem distinguir
         * maiúsculas, o que é coerente com a especificação (aceitar o arquivo que o usuário tem).
         */
        @ParameterizedTest(name = "aba \"{0}\" é lida como Checkings")
        @ValueSource(strings = {"checkings", "CHECKINGS", "cHeCkInGs"})
        void V47_abaComCaixaDiferente_eAceitaComCategoriaCanonica(String sheet) {
            FinaryPreviewResponse p = preview(xlsx(wb -> put(accountSheet(wb, sheet), 1, "Conta", "Banco", 10, "EUR")));

            assertThat(p.accounts()).singleElement()
                .extracting(FinaryAccountPreview::finaryCategory, FinaryAccountPreview::suggestedType)
                .containsExactly("Checkings", AccountType.CHECKING);
        }

        /** I15: transação de conta que não existe no arquivo conta no total, mas em nenhuma conta. */
        @Test
        void I15_transacaoOrfa_contaNoTotalMasEmNenhumaConta() {
            byte[] file = xlsx(wb -> {
                put(accountSheet(wb, "Checkings"), 1, "Conta", "Banco", 1000, "EUR");
                Sheet tx = transactionSheet(wb);
                put(tx, 1, "Checkings", "2024-03-01", "Tx", 50, "Income", "Conta", "Banco", "EUR");
                put(tx, 2, "Checkings", "2024-03-02", "Órfã", 70, "Income", "Conta Inexistente", "Banco", "EUR");
            });

            FinaryPreviewResponse p = preview(file);

            assertThat(p.totalTransactionCount()).isEqualTo(2);
            assertThat(p.accounts()).singleElement().extracting(FinaryAccountPreview::transactionCount).isEqualTo(1);
        }

        /** V22: a conta da transação é comparada sem distinguir maiúsculas. */
        @Test
        void V22_nomeDaContaNaTransacao_ignoraCaixa() {
            FinaryPreviewResponse p = preview(oneAccountOneTransaction(1000, "2024-03-01", 50));
            byte[] upper = xlsx(wb -> {
                put(accountSheet(wb, "Checkings"), 1, "Conta", "Banco", 1000, "EUR");
                put(transactionSheet(wb), 1, "Checkings", "2024-03-01", "Tx", 50, "Income", "CONTA", "Banco", "EUR");
            });

            assertThat(p.accounts().get(0).transactionCount()).isEqualTo(1);
            assertThat(preview(upper).accounts().get(0).transactionCount()).isEqualTo(1);
        }

        /**
         * I25: MAP_EXISTING com id inexistente tem a mesma saída de I24 (conta de outro membro):
         * a mensagem não revela se a conta existe para outra pessoa.
         */
        @Test
        void I25_mapExistingComIdInexistente_recusadoComAMesmaMensagemDeContaAlheia() {
            String token = preview(oneAccountOneTransaction(1000, "2024-03-01", 50)).fileToken();
            when(accountRepository.findByIdAndMemberId(424242L, MEMBER_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.executeImport(
                    new FinaryImportRequest(List.of(mapExisting("Checkings", "Conta", 424242L)), token), MEMBER_ID))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Account 424242 not found");
            verify(persistenceHelper, never()).importTransactions(any(), any(), any());
        }
    }

    @Nested
    class ValidadeDaPrevia {

        /** L7: 29 min 59 s ainda vale; 30 min 01 s expirou. */
        @Test
        void L7_previaEmTornoDeTrintaMinutos() throws Exception {
            Instant now = Instant.now();
            cache().put("29m59s", new FinaryImportService.ParsedFinaryData(List.of(), List.of(), now.minusSeconds(1799)));
            cache().put("30m01s", new FinaryImportService.ParsedFinaryData(List.of(), List.of(), now.minusSeconds(1801)));

            service.cleanupExpiredCache();

            assertThat(cache()).containsOnlyKeys("29m59s");
        }
        // O valor exato de 30 min 00 s não é determinístico: o serviço chama Instant.now()
        // diretamente, sem um Clock injetável. É uma observação de testabilidade
        // (Manutenibilidade) registrada em TECNICA_FUNCIONAL.md.
    }

    @Nested
    class DefeitoSaldoMapExisting {

        /**
         * DEFEITO: a especificação (docs/features/finary-import.md) diz que MAP_EXISTING vincula a
         * conta "and the balance is updated", e o caminho de sincronização pela API
         * (FinaryApiSyncService) faz account.setCurrentBalance(...). No caminho .xlsx, o saldo
         * da conta existente NÃO é atualizado: o histórico termina em 1000 (arquivo), mas a
         * conta continua mostrando o saldo antigo (1).
         */
        @Disabled("Defeito: MAP_EXISTING na importação .xlsx não atualiza o saldo da conta existente")
        @Test
        void mapExisting_atualizaOSaldoDaContaComOSaldoDoArquivo() {
            String token = preview(oneAccountOneTransaction(1000, "2024-03-01", 50)).fileToken();
            Account existing = Account.builder().id(7L).name("Antiga").type(AccountType.CHECKING)
                .currentBalance(BigDecimal.ONE).build();
            when(accountRepository.findByIdAndMemberId(7L, MEMBER_ID)).thenReturn(Optional.of(existing));

            FinaryImportResultResponse result = service.executeImport(
                new FinaryImportRequest(List.of(mapExisting("Checkings", "Conta", 7L)), token), MEMBER_ID);

            assertThat(existing.getCurrentBalance()).isEqualByComparingTo("1000");
            assertThat(result.importedAccounts().get(0).currentBalance()).isEqualTo(1000.0);
        }
    }
}
