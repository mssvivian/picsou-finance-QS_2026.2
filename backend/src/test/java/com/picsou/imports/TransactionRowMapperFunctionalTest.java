/*
 * ============================================================================
 *  COS482 - Qualidade de Software | Trabalho 2
 *  Ampliação dos testes unitários de TransactionRowMapper
 * ----------------------------------------------------------------------------
 *  Autor:             Arthur Monteiro Senra
 *  Classe sob teste:  backend/src/main/java/com/picsou/imports/TransactionRowMapper.java
 * ----------------------------------------------------------------------------
 *  Complementa TransactionRowMapperTest (Trabalho 1, caminhos básicos) com:
 *
 *  A. Isolamento de dependências com Mockito
 *     - ArgumentCaptor e verify / verifyNoInteractions / verifyNoMoreInteractions
 *       sobre InstrumentFieldResolver (incluindo name == null, o que também
 *       mata o mutante EmptyObjectReturnValsMutator em cell());
 *     - "mock que falha": InstrumentFieldResolver lança RuntimeException e o
 *       mapeador propaga a exceção sem mascará-la;
 *     - mock de Account para comprovar que getCurrency() só é consultado quando
 *       a coluna de moeda está ausente/nula ou em branco.
 *
 *  B. Técnica funcional (Delamaro, cap. 2 / Aula 18)
 *     - Particionamento em classes de equivalência (entrada V/I e saída S);
 *     - Análise de valor-limite (L1 a L7);
 *     - Tabelas de decisão de resolveSide (RS1..RS7) e resolvePrice (RP1..RP7).
 *
 *  C. Técnica estrutural (JaCoCo — todas-arestas) e baseada em defeitos (PIT)
 *     - Fecha o ramo currency == null (L62) ausente na Entrega 1;
 *     - Elimina mascaramentos que mantinham 7 mutantes vivos no PIT
 *       (L94, L96, L104, L114, L124, L143 e L144).
 * ============================================================================
 */
package com.picsou.imports;

import com.picsou.dto.ColumnMappingDto;
import com.picsou.imports.csv.CsvDialect;
import com.picsou.imports.csv.DecimalStyle;
import com.picsou.model.Account;
import com.picsou.model.Transaction;
import com.picsou.model.TransactionType;
import com.picsou.service.InstrumentFieldResolver;
import com.picsou.service.InstrumentFieldResolver.ResolvedInstrument;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionRowMapperFunctionalTest {

    private static final CsvDialect ISO_DOT = new CsvDialect(',', DecimalStyle.DOT, "yyyy-MM-dd");
    private static final CsvDialect FR_COMMA = new CsvDialect(';', DecimalStyle.COMMA, "dd/MM/yyyy");
    private static final ColumnMappingDto DEFAULT_MAPPING = new ColumnMappingDto(0, 1, 2, 3, 4, 5, 6, 7, 8);
    private static final ResolvedInstrument AAPL = new ResolvedInstrument("AAPL", "Apple Inc.", "Apple Inc.");

    @Mock
    private InstrumentFieldResolver instrumentFieldResolver;

    @InjectMocks
    private TransactionRowMapper mapper;

    private Account defaultAccount;

    @BeforeEach
    void setUp() {
        defaultAccount = Account.builder()
            .id(1L)
            .name("PEA")
            .currency("EUR")
            .build();
    }

    private void stubApple() {
        when(instrumentFieldResolver.resolve(any(), any())).thenReturn(AAPL);
    }

    // ═══════════════════ A. Isolamento com Mockito ═══════════════════

    @Nested
    class IsolamentoComMockito {

        /**
         * Verifica via ArgumentCaptor que ticker/ISIN e nome chegam aparados ao resolver e
         * que nenhuma outra interação ocorre após o mapeamento.
         */
        @Test
        void V21_map_entregaTickerENomeAparadosAoResolverESemInteracoesExtras() {
            ResolvedInstrument etf = new ResolvedInstrument("CW8.PA", "Amundi MSCI World", "Amundi MSCI World");
            when(instrumentFieldResolver.resolve("LU1681043599", "Amundi MSCI World")).thenReturn(etf);
            List<String> row = Arrays.asList(
                "2026-03-15", "BUY", "  LU1681043599  ", "  Amundi MSCI World  ",
                "2", "500.00", "1.50", "EUR", "-1001.50"
            );

            Transaction tx = mapper.map(row, DEFAULT_MAPPING, ISO_DOT, null, false, defaultAccount);

            ArgumentCaptor<String> tickerCaptor = ArgumentCaptor.forClass(String.class);
            ArgumentCaptor<String> nameCaptor = ArgumentCaptor.forClass(String.class);
            verify(instrumentFieldResolver).resolve(tickerCaptor.capture(), nameCaptor.capture());
            verifyNoMoreInteractions(instrumentFieldResolver);

            assertThat(tickerCaptor.getValue()).isEqualTo("LU1681043599");
            assertThat(nameCaptor.getValue()).isEqualTo("Amundi MSCI World");
            assertThat(tx.getTicker()).isEqualTo("CW8.PA");
            assertThat(tx.getName()).isEqualTo("Amundi MSCI World");
            assertThat(tx.getDescription()).isEqualTo("Amundi MSCI World");
            assertThat(tx.getAccount()).isSameAs(defaultAccount);
            assertThat(tx.isManual()).isTrue();
        }

        /**
         * V22 + Mutante L144 (EmptyObjectReturnValsMutator em cell()):
         * Quando a coluna name não está mapeada (índice null), cell() DEVE retornar null
         * (e não ""), passando exatamente null como 2º argumento a instrumentFieldResolver.resolve().
         */
        @Test
        void V22_colunaNameNaoMapeada_passaNullExatoParaResolver() {
            ResolvedInstrument onlyTicker = new ResolvedInstrument("AAPL", null, "AAPL");
            when(instrumentFieldResolver.resolve("AAPL", null)).thenReturn(onlyTicker);
            ColumnMappingDto mappingWithoutName = new ColumnMappingDto(0, 1, 2, null, 4, 5, 6, 7, 8);
            List<String> row = Arrays.asList(
                "2026-03-15", "BUY", "AAPL", "ignorado", "10", "150.00", "0", "USD", "-1500.00"
            );

            Transaction tx = mapper.map(row, mappingWithoutName, ISO_DOT, null, false, defaultAccount);

            verify(instrumentFieldResolver).resolve("AAPL", null);
            verifyNoMoreInteractions(instrumentFieldResolver);
            assertThat(tx.getTicker()).isEqualTo("AAPL");
            assertThat(tx.getName()).isNull();
            assertThat(tx.getDescription()).isEqualTo("AAPL");
        }

        /**
         * "Mock que falha" (I18 / S9): se InstrumentFieldResolver lança RuntimeException
         * (por exemplo, indisponibilidade inesperada do conversor OpenFIGI), a exceção
         * é propagada sem ser engolida ou mascarada.
         */
        @Test
        void I18_S9_resolverQueFalha_propagaRuntimeExceptionSemMascarar() {
            RuntimeException upstreamFailure = new RuntimeException("OpenFIGI timeout");
            when(instrumentFieldResolver.resolve("US0378331005", "Apple")).thenThrow(upstreamFailure);
            List<String> row = Arrays.asList(
                "2026-03-15", "BUY", "US0378331005", "Apple", "10", "150.00", "0", "USD", "-1500.00"
            );

            assertThatThrownBy(() -> mapper.map(row, DEFAULT_MAPPING, ISO_DOT, null, false, defaultAccount))
                .isSameAs(upstreamFailure);
            verify(instrumentFieldResolver).resolve("US0378331005", "Apple");
        }

        /**
         * Isolamento de Account (V18): quando a linha informa moeda explícita,
         * account.getCurrency() não deve ser consultado.
         */
        @Test
        void V18_S5_moedaExplicitaNaLinha_naoConsultaMoedaDaConta() {
            stubApple();
            Account mockedAccount = mock(Account.class);
            List<String> row = Arrays.asList(
                "2026-03-15", "BUY", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "-1500.00"
            );

            Transaction tx = mapper.map(row, DEFAULT_MAPPING, ISO_DOT, null, false, mockedAccount);

            assertThat(tx.getNativeCurrency()).isEqualTo("USD");
            verify(mockedAccount, never()).getCurrency();
        }

        /**
         * Isolamento de Account + Fechamento de ramo JaCoCo L62 (V20):
         * Quando a coluna de moeda não está mapeada (currency == null),
         * o mapeador consulta account.getCurrency() exatamente uma vez.
         */
        @Test
        void V20_S5_colunaMoedaNaoMapeada_currencyNull_consultaMoedaDaConta() {
            stubApple();
            Account mockedAccount = mock(Account.class);
            when(mockedAccount.getCurrency()).thenReturn("CHF");
            ColumnMappingDto mappingWithoutCurrency = new ColumnMappingDto(0, 1, 2, 3, 4, 5, 6, null, 8);
            List<String> row = Arrays.asList(
                "2026-03-15", "BUY", "AAPL", "Apple Inc.", "10", "150.00", "0", "IGNORED", "-1500.00"
            );

            Transaction tx = mapper.map(row, mappingWithoutCurrency, ISO_DOT, null, false, mockedAccount);

            assertThat(tx.getNativeCurrency()).isEqualTo("CHF");
            verify(mockedAccount).getCurrency();
        }

        /**
         * Falha antecipada de validação não deve acionar InstrumentFieldResolver.
         */
        @Test
        void I14_precoUnitarioMalformado_falhaAntesDeConsultarResolver() {
            List<String> row = Arrays.asList(
                "2026-03-15", "BUY", "AAPL", "Apple Inc.", "10", "abc", "0", "USD", "-1500.00"
            );

            assertThatThrownBy(() -> mapper.map(row, DEFAULT_MAPPING, ISO_DOT, null, false, defaultAccount))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid unit price 'abc'")
                .hasCauseInstanceOf(NumberFormatException.class);
            verifyNoInteractions(instrumentFieldResolver);
        }
    }

    // ═══════════════════ B. Técnica Funcional: Classes de Equivalência e AVL ═══════════════════

    @Nested
    class ClassesDeEquivalenciaEValoresLimite {

        /**
         * V8 (classes válidas acumuladas no dialeto francês/europeu):
         * formato dd/MM/yyyy, separador decimal vírgula, milhar com espaço/NBSP e símbolo €.
         */
        @Test
        void V8_S1_dialetoFrancesComVirgulaSeparadorDeMilharESimboloEuro_mapeiaCorretamente() {
            stubApple();
            List<String> row = Arrays.asList(
                "15/03/2026", "Achat", "AAPL", "Apple Inc.", "+2,5", "1 234,56 €", "3,25 €", "EUR", "-3\u00A0089,65 €"
            );

            Transaction tx = mapper.map(row, DEFAULT_MAPPING, FR_COMMA, null, false, defaultAccount);

            assertThat(tx.getDate()).isEqualTo(LocalDate.of(2026, 3, 15));
            assertThat(tx.getTxType()).isEqualTo(TransactionType.BUY);
            assertThat(tx.getQuantity()).isEqualByComparingTo("2.5");
            assertThat(tx.getPricePerUnit()).isEqualByComparingTo("1234.56");
            assertThat(tx.getFees()).isEqualByComparingTo("3.25");
            // -(2.5 * 1234.56 + 3.25) = -(3086.40 + 3.25) = -3089.65
            assertThat(tx.getAmount()).isEqualByComparingTo("-3089.65");
            assertThat(tx.getNativeCurrency()).isEqualTo("EUR");
        }

        /**
         * V20: célula de moeda nula (dentro dos limites da lista) também aciona currency == null.
         */
        @Test
        void V20_celulaMoedaNulaNaLista_herdaMoedaDaConta() {
            stubApple();
            List<String> row = Arrays.asList(
                "2026-03-15", "BUY", "AAPL", "Apple Inc.", "10", "150.00", "0", null, "-1500.00"
            );

            Transaction tx = mapper.map(row, DEFAULT_MAPPING, ISO_DOT, null, false, defaultAccount);

            assertThat(tx.getNativeCurrency()).isEqualTo("EUR");
        }

        /**
         * L1 (V9, I8, I9): quantidade logo abaixo, exatamente em e logo acima de zero.
         */
        @ParameterizedTest(name = "quantidade inválida \"{0}\" é rejeitada")
        @ValueSource(strings = {"-0.00000001", "0", "0.00000000"})
        void L1_quantidadeNaoPositivaNaFronteiraDeZero_lancaExcecao(String qty) {
            List<String> row = Arrays.asList(
                "2026-03-15", "BUY", "AAPL", "Apple Inc.", qty, "150.00", "0", "USD", "-1500.00"
            );

            assertThatThrownBy(() -> mapper.map(row, DEFAULT_MAPPING, ISO_DOT, null, false, defaultAccount))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Missing or non-positive quantity");
        }

        @Test
        void L1_quantidadeMinimaFracionariaPositiva_eAceita() {
            stubApple();
            List<String> row = Arrays.asList(
                "2026-03-15", "BUY", "AAPL", "Apple Inc.", "0.00000001", "100000.00", "0", "USD", ""
            );

            Transaction tx = mapper.map(row, DEFAULT_MAPPING, ISO_DOT, null, false, defaultAccount);

            assertThat(tx.getQuantity()).isEqualByComparingTo("0.00000001");
            assertThat(tx.getAmount()).isEqualByComparingTo("-0.00100000");
        }

        /**
         * L2 (V10, V11, I11): taxas logo abaixo (-0.01), no limite (0) e logo acima (0.01).
         */
        @Test
        void L2_taxaLogoAbaixoDeZero_lancaExcecao() {
            List<String> row = Arrays.asList(
                "2026-03-15", "BUY", "AAPL", "Apple Inc.", "10", "150.00", "-0.01", "USD", "-1500.00"
            );

            assertThatThrownBy(() -> mapper.map(row, DEFAULT_MAPPING, ISO_DOT, null, false, defaultAccount))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Fees cannot be negative");
        }

        @ParameterizedTest(name = "taxa {0} é aceita e produz amount {1}")
        @CsvSource({"0, -1500.00", "0.01, -1500.01"})
        void L2_taxaNoLimiteEAcimaDeZero_eAceita(String fees, String expectedAmount) {
            stubApple();
            List<String> row = Arrays.asList(
                "2026-03-15", "BUY", "AAPL", "Apple Inc.", "10", "150.00", fees, "USD", ""
            );

            Transaction tx = mapper.map(row, DEFAULT_MAPPING, ISO_DOT, null, false, defaultAccount);

            assertThat(tx.getFees()).isEqualByComparingTo(fees);
            assertThat(tx.getAmount()).isEqualByComparingTo(expectedAmount);
        }

        /**
         * L3 (V13, V14, I13) + Mutante L124 (ConditionalsBoundaryMutator em price.signum() < 0):
         * Preço unitário -0.01 falha; 0 (ação bonificada/split) e 0.01 são aceitos.
         */
        @Test
        void L3_precoUnitarioLogoAbaixoDeZero_lancaExcecao() {
            List<String> row = Arrays.asList(
                "2026-03-15", "BUY", "AAPL", "Apple Inc.", "10", "-0.01", "0", "USD", ""
            );

            assertThatThrownBy(() -> mapper.map(row, DEFAULT_MAPPING, ISO_DOT, null, false, defaultAccount))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unit price cannot be negative");
        }

        @ParameterizedTest(name = "preço unitário {0} é aceito e produz amount {1}")
        @CsvSource({"0, 0", "0.01, -0.10"})
        void L3_precoUnitarioZeroEPositivo_eAceito(String unitPrice, String expectedAmount) {
            stubApple();
            List<String> row = Arrays.asList(
                "2026-03-15", "BUY", "AAPL", "Apple Inc.", "10", unitPrice, "0", "USD", ""
            );

            Transaction tx = mapper.map(row, DEFAULT_MAPPING, ISO_DOT, null, false, defaultAccount);

            assertThat(tx.getPricePerUnit()).isEqualByComparingTo(unitPrice);
            assertThat(tx.getAmount()).isEqualByComparingTo(expectedAmount);
        }

        /**
         * L4 (V5, V6) + Mutante L114 (ConditionalsBoundaryMutator em amount.signum() < 0):
         * Na inferência de lado pelo sinal de amount, -0.01 -> BUY, 0 -> SELL, +0.01 -> SELL.
         */
        @ParameterizedTest(name = "amount {0} sem coluna side infere {1}")
        @CsvSource({"-0.01, BUY", "0, SELL", "0.01, SELL"})
        void L4_inferenciaDeSidePeloSinalDeAmountEmTornoDeZero(String amount, TransactionType expectedSide) {
            stubApple();
            List<String> row = Arrays.asList(
                "2026-03-15", "", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", amount
            );

            Transaction tx = mapper.map(row, DEFAULT_MAPPING, ISO_DOT, null, false, defaultAccount);

            assertThat(tx.getTxType()).isEqualTo(expectedSide);
        }

        /**
         * L5 (V23, V24) + Mutante L143 (ConditionalsBoundaryMutator em index >= row.size()):
         * Testa exatamente o último índice válido (size - 1 = 7) e o limite exato fora da lista
         * (size = 8), garantindo que index == row.size() retorna null sem IndexOutOfBoundsException.
         */
        @Test
        void L5_indiceExatamenteIgualAoTamanhoDaLista_retornaNullSemIndexOutOfBounds() {
            stubApple();
            // Lista com exatamente 8 elementos (índices válidos: 0..7).
            // currency mapeada no índice 7 (size - 1 -> "USD") e amount no índice 8 (== size -> null).
            List<String> rowOfSize8 = Arrays.asList(
                "2026-03-15", "BUY", "AAPL", "Apple Inc.", "10", "150.00", "5.00", "USD"
            );

            Transaction tx = mapper.map(rowOfSize8, DEFAULT_MAPPING, ISO_DOT, null, false, defaultAccount);

            assertThat(tx.getNativeCurrency()).isEqualTo("USD");
            assertThat(tx.getPricePerUnit()).isEqualByComparingTo("150.00");
            assertThat(tx.getAmount()).isEqualByComparingTo("-1505.00");
        }

        /**
         * L6 (lado válido): datas nas fronteiras de fevereiro (bissexto e comum) e virada de ano.
         */
        @ParameterizedTest(name = "data válida de fronteira {0} é aceita")
        @ValueSource(strings = {"2024-02-28", "2024-02-29", "2023-02-28", "2024-12-31", "2025-01-01"})
        void L6_datasValidasNaFronteiraDoCalendario_saoAceitas(String rawDate) {
            stubApple();
            List<String> row = Arrays.asList(
                rawDate, "BUY", "AAPL", "Apple Inc.", "1", "10.00", "0", "USD", ""
            );

            Transaction tx = mapper.map(row, DEFAULT_MAPPING, ISO_DOT, null, false, defaultAccount);

            assertThat(tx.getDate()).isEqualTo(LocalDate.parse(rawDate));
        }

        /**
         * L6 · I6 (lado inválido): data impossível (ex.: 2024-02-30).
         * DateTimeFormatter.ofPattern usa ResolverStyle.SMART, ajustando para o último dia válido
         * do mês em vez de lançar DateTimeParseException. Este teste fixa o comportamento atual.
         */
        @ParameterizedTest(name = "data impossível {0} é ajustada para {1} pelo ResolverStyle.SMART")
        @CsvSource({"2024-02-30, 2024-02-29", "2023-02-29, 2023-02-28", "2024-04-31, 2024-04-30"})
        void L6_dataImpossivel_comportamentoAtualSmart_ajustaParaUltimoDiaDoMes(String rawDate, LocalDate expected) {
            stubApple();
            List<String> row = Arrays.asList(
                rawDate, "BUY", "AAPL", "Apple Inc.", "1", "10.00", "0", "USD", ""
            );

            Transaction tx = mapper.map(row, DEFAULT_MAPPING, ISO_DOT, null, false, defaultAccount);

            assertThat(tx.getDate()).isEqualTo(expected);
        }

        /**
         * L7 (S4): arredondamento do preço unitário derivado com escala 8 e RoundingMode.HALF_UP
         * (resto abaixo de meio, acima de meio e exatamente meio: 0.000000005 -> 0.00000001).
         */
        @ParameterizedTest(name = "amount {0} / qty {1} -> unitPrice {2}")
        @CsvSource({
            "-100.00, 3, 33.33333333",
            "-200.00, 3, 66.66666667",
            "-1, 200000000, 0.00000001"
        })
        void L7_S4_precoDerivadoComDivisaoNaoExata_arredondaEmOitoCasasHalfUp(
                String amount, String qty, String expectedPrice) {
            stubApple();
            List<String> row = Arrays.asList(
                "2026-03-15", "BUY", "AAPL", "Apple Inc.", qty, "", "0", "USD", amount
            );

            Transaction tx = mapper.map(row, DEFAULT_MAPPING, ISO_DOT, null, false, defaultAccount);

            assertThat(tx.getPricePerUnit()).isEqualTo(new BigDecimal(expectedPrice));
        }

        /**
         * I3, I12, I16 (S8): erros de conversão numérica isolados para cada campo decimal
         * (amount no fallback de side, fees e amount na derivação de unitPrice).
         */
        @Test
        void I3_S8_amountMalformadoNoFallbackDeSide_lancaIllegalArgumentComCausa() {
            List<String> row = Arrays.asList(
                "2026-03-15", "", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "nao_numero"
            );

            assertThatThrownBy(() -> mapper.map(row, DEFAULT_MAPPING, ISO_DOT, null, false, defaultAccount))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid amount 'nao_numero'")
                .hasCauseInstanceOf(NumberFormatException.class);
        }

        @Test
        void I12_S8_feesMalformado_lancaIllegalArgumentComCausa() {
            List<String> row = Arrays.asList(
                "2026-03-15", "BUY", "AAPL", "Apple Inc.", "10", "150.00", "taxa_x", "USD", "-1500.00"
            );

            assertThatThrownBy(() -> mapper.map(row, DEFAULT_MAPPING, ISO_DOT, null, false, defaultAccount))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid fees 'taxa_x'")
                .hasCauseInstanceOf(NumberFormatException.class);
        }

        @Test
        void I16_S8_amountMalformadoNaDerivacaoDePreco_lancaIllegalArgumentComCausa() {
            List<String> row = Arrays.asList(
                "2026-03-15", "BUY", "AAPL", "Apple Inc.", "10", "", "0", "USD", "total_invalido"
            );

            assertThatThrownBy(() -> mapper.map(row, DEFAULT_MAPPING, ISO_DOT, null, false, defaultAccount))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid amount 'total_invalido'")
                .hasCauseInstanceOf(NumberFormatException.class);
        }

        /**
         * S2 e S3: saída de SELL com montante positivo (bruto > taxas) e negativo (taxas > bruto).
         */
        @Test
        void S2_sellComTaxasMenoresQueBruto_produzAmountPositivo() {
            stubApple();
            List<String> row = Arrays.asList(
                "2026-03-15", "SELL", "AAPL", "Apple Inc.", "10", "150.00", "5.00", "USD", ""
            );

            Transaction tx = mapper.map(row, DEFAULT_MAPPING, ISO_DOT, null, false, defaultAccount);

            assertThat(tx.getTxType()).isEqualTo(TransactionType.SELL);
            assertThat(tx.getAmount()).isEqualByComparingTo("1495.00");
        }

        @Test
        void S3_sellComTaxasMaioresQueBruto_produzAmountNegativo() {
            stubApple();
            List<String> row = Arrays.asList(
                "2026-03-15", "SELL", "AAPL", "Apple Inc.", "1", "2.00", "5.00", "USD", ""
            );

            Transaction tx = mapper.map(row, DEFAULT_MAPPING, ISO_DOT, null, false, defaultAccount);

            assertThat(tx.getTxType()).isEqualTo(TransactionType.SELL);
            assertThat(tx.getAmount()).isEqualByComparingTo("-3.00");
        }
    }

    // ═══════════════════ C. Tabelas de Decisão e Morte de Mutantes ═══════════════════

    @Nested
    class TabelasDeDecisaoEMutacao {

        /**
         * RS1 (V1) + Mutantes L94 e L96 (RemoveConditionalMutator_EQUAL_ELSE em resolveSide):
         * Chave neutra no sideValueMap (sem conter "ach"/"buy"/"vent"/"sell"/"sale") com
         * correspondência case-insensitive, múltiplas entradas e valor com espaços em minúsculas,
         * além de amount com sinal OPOSTO para eliminar qualquer mascaramento por fallback.
         */
        @Test
        void RS1_sideValueMap_caseInsensitiveESemMascaramento_prevaleceSobreHeuristicaEMontante() {
            stubApple();
            Map<String, String> sideMap = new LinkedHashMap<>();
            sideMap.put("OUTRA_OP", "BUY");
            sideMap.put("ordem_custom", "  sell  ");
            // amount negativo (-1500) inferiria BUY no fallback, provando que o sideValueMap decidiu SELL
            List<String> row = Arrays.asList(
                "2026-03-15", "ORDEM_CUSTOM", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "-1500.00"
            );

            Transaction tx = mapper.map(row, DEFAULT_MAPPING, ISO_DOT, sideMap, false, defaultAccount);

            assertThat(tx.getTxType()).isEqualTo(TransactionType.SELL);
            assertThat(tx.getAmount()).isEqualByComparingTo("1500.00");
        }

        /**
         * RS1 (precedência): sideValueMap tem prioridade mesmo quando o texto contém token léxico oposto.
         */
        @Test
        void RS1_sideValueMap_sobrescreveHeuristicaLexicaOposta() {
            stubApple();
            Map<String, String> sideMap = Map.of("BUY_OVERRIDE", "SELL");
            List<String> row = Arrays.asList(
                "2026-03-15", "buy_override", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", ""
            );

            Transaction tx = mapper.map(row, DEFAULT_MAPPING, ISO_DOT, sideMap, false, defaultAccount);

            assertThat(tx.getTxType()).isEqualTo(TransactionType.SELL);
        }

        /**
         * RS5: sideCell em branco ignora mesmo uma chave vazia ("") no sideValueMap,
         * caindo no fallback de amount (mata mutante L105 em resolveSideFromCell).
         */
        @Test
        void RS5_sideCellEmBranco_ignoraChaveVaziaNoSideValueMapECaiNoFallbackDeAmount() {
            stubApple();
            Map<String, String> sideMap = Map.of("", "BUY");
            List<String> row = Arrays.asList(
                "2026-03-15", "   ", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "1500.00"
            );

            Transaction tx = mapper.map(row, DEFAULT_MAPPING, ISO_DOT, sideMap, false, defaultAccount);

            assertThat(tx.getTxType()).isEqualTo(TransactionType.SELL);
        }

        /**
         * RS7 (I2): sideValueMap com valor inválido fora do enum TransactionType lança IllegalArgumentException.
         */
        @Test
        void RS7_sideValueMap_valorDesconhecidoNoEnum_lancaIllegalArgumentException() {
            Map<String, String> sideMap = Map.of("OP_X", "INVALID_TYPE");
            List<String> row = Arrays.asList(
                "2026-03-15", "OP_X", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "-1500.00"
            );

            assertThatThrownBy(() -> mapper.map(row, DEFAULT_MAPPING, ISO_DOT, sideMap, false, defaultAccount))
                .isInstanceOf(IllegalArgumentException.class);
            verifyNoInteractions(instrumentFieldResolver);
        }

        /**
         * RS2 (V3) + Mutante L104 (RemoveConditionalMutator_EQUAL_ELSE em lower.contains("sale")):
         * Testa TODOS os tokens de SELL (incluindo "S" maiúsculo e "Direct Sale") com amount VAZIO,
         * impedindo que o fallback pelo sinal de amount mascare falhas na heurística léxica.
         */
        @ParameterizedTest(name = "token SELL \"{0}\" sem amount resolve SELL sem depender de fallback")
        @ValueSource(strings = {"s", "S", "Vente de titres", "Market Sell", "Direct Sale", "RESALE"})
        void RS2_tokensDeSellSemAmount_resolvemSellSemMascaramento(String sideToken) {
            stubApple();
            List<String> row = Arrays.asList(
                "2026-03-15", sideToken, "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", ""
            );

            Transaction tx = mapper.map(row, DEFAULT_MAPPING, ISO_DOT, Map.of(), false, defaultAccount);

            assertThat(tx.getTxType()).isEqualTo(TransactionType.SELL);
        }

        /**
         * RS3 (V4): testa TODOS os tokens de BUY (incluindo "B" maiúsculo) com amount VAZIO,
         * sem depender do sinal do montante.
         */
        @ParameterizedTest(name = "token BUY \"{0}\" sem amount resolve BUY sem depender de fallback")
        @ValueSource(strings = {"b", "B", "Achat d'actions", "Limit Buy", "REBUY"})
        void RS3_tokensDeBuySemAmount_resolvemBuySemMascaramento(String sideToken) {
            stubApple();
            List<String> row = Arrays.asList(
                "2026-03-15", sideToken, "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", ""
            );

            Transaction tx = mapper.map(row, DEFAULT_MAPPING, ISO_DOT, Map.of(), false, defaultAccount);

            assertThat(tx.getTxType()).isEqualTo(TransactionType.BUY);
        }

        /**
         * RS4/RS5: palavras iniciadas por 's' ou 'b' (ex.: "Souscription", "Bonus") NÃO devem
         * casar com equals("s")/equals("b"), caindo corretamente no fallback de amount.
         */
        @ParameterizedTest(name = "token ambíguo \"{0}\" com amount {1} cai no fallback -> {2}")
        @CsvSource({
            "Souscription, -100.00, BUY",
            "Bonus, 100.00, SELL"
        })
        void RS4_RS5_palavrasIniciadasComSOuBNaoCasamExato_caemNoFallback(
                String sideToken, String amount, TransactionType expectedSide) {
            stubApple();
            List<String> row = Arrays.asList(
                "2026-03-15", sideToken, "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", amount
            );

            Transaction tx = mapper.map(row, DEFAULT_MAPPING, ISO_DOT, null, false, defaultAccount);

            assertThat(tx.getTxType()).isEqualTo(expectedSide);
        }

        /**
         * RP1: quando unitPrice explícito está presente, ele prevalece mesmo quando amount diverge
         * e feesIncludedInAmount = true.
         */
        @Test
        void RP1_precoExplicitoPresente_ignoraAmountETaxasEmbutidasNaDerivacao() {
            stubApple();
            List<String> row = Arrays.asList(
                "2026-03-15", "BUY", "AAPL", "Apple Inc.", "10", "150.00", "5.00", "USD", "-9999.00"
            );

            Transaction tx = mapper.map(row, DEFAULT_MAPPING, ISO_DOT, null, true, defaultAccount);

            assertThat(tx.getPricePerUnit()).isEqualByComparingTo("150.00");
            assertThat(tx.getAmount()).isEqualByComparingTo("-1505.00");
        }

        /**
         * RP7 (S6 — caso de borda observado pela tabela de decisão):
         * Em BUY sem unitPrice, com feesIncludedInAmount = true e fees > |amount|,
         * a fórmula gross = |amount| - fees gera preço unitário derivado negativo (-0.50000000),
         * diferentemente da validação explícita "Unit price cannot be negative" aplicada quando
         * o preço vem na coluna unitPrice. Teste ativo fixando o comportamento atual.
         */
        @Test
        void RP7_S6_buyComFeesIncludedETaxasMaioresQueMontante_geraPrecoUnitarioDerivadoNegativo() {
            stubApple();
            List<String> row = Arrays.asList(
                "2026-03-15", "BUY", "AAPL", "Apple Inc.", "10", "", "15.00", "USD", "-10.00"
            );

            Transaction tx = mapper.map(row, DEFAULT_MAPPING, ISO_DOT, null, true, defaultAccount);

            assertThat(tx.getPricePerUnit()).isEqualTo(new BigDecimal("-0.50000000"));
            // signedAmount = -(10 * (-0.5) + 15) = -(-5 + 15) = -10.00
            assertThat(tx.getAmount()).isEqualByComparingTo("-10.00");
        }
    }
}
