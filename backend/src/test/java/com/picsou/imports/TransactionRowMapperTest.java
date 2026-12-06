// COMPLEXIDADE CICLOMÁTICA TOTAL: 39

package com.picsou.imports;

import com.picsou.dto.ColumnMappingDto;
import com.picsou.imports.csv.CsvDialect;
import com.picsou.imports.csv.DecimalStyle;
import com.picsou.model.Account;
import com.picsou.model.Transaction;
import com.picsou.model.TransactionType;
import com.picsou.service.InstrumentFieldResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionRowMapperTest {

    @Mock
    private InstrumentFieldResolver instrumentFieldResolver;

    @InjectMocks
    private TransactionRowMapper mapper;

    private Account defaultAccount;
    private CsvDialect defaultDialect;

    @BeforeEach
    void setUp() {
        defaultAccount = Account.builder()
            .currency("EUR")
            .build();

        defaultDialect = new CsvDialect(',', DecimalStyle.DOT, "yyyy-MM-dd");
    }

    private ColumnMappingDto defaultMapping() {
        return new ColumnMappingDto(0, 1, 2, 3, 4, 5, 6, 7, 8);
    }

    private void mockResolvedInstrument() {
        InstrumentFieldResolver.ResolvedInstrument inst =
            new InstrumentFieldResolver.ResolvedInstrument("AAPL", "Apple Inc.", "Apple Inc. (AAPL)");
        when(instrumentFieldResolver.resolve(any(), any())).thenReturn(inst);
    }

    // GRUPO DE TESTES 1: MÉTODO map(...)

    @Test
    @DisplayName("01. map: Caminho Feliz com todos os campos válidos")
    void test01_map_success_allFieldsValid() {
        mockResolvedInstrument();
        List<String> row = Arrays.asList("2026-03-15", "BUY", "AAPL", "Apple Inc.", "10", "150.00", "5.00", "USD", "-1505.00");

        Transaction tx = mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount);

        assertThat(tx).isNotNull();
        assertThat(tx.getAccount()).isSameAs(defaultAccount);
        assertThat(tx.getDate()).isEqualTo(LocalDate.of(2026, 3, 15));
        assertThat(tx.getDescription()).isEqualTo("Apple Inc. (AAPL)");
        assertThat(tx.getAmount()).isEqualByComparingTo("-1505.00");
        assertThat(tx.getTxType()).isEqualTo(TransactionType.BUY);
        assertThat(tx.getTicker()).isEqualTo("AAPL");
        assertThat(tx.getName()).isEqualTo("Apple Inc.");
        assertThat(tx.getQuantity()).isEqualByComparingTo("10");
        assertThat(tx.getPricePerUnit()).isEqualByComparingTo("150.00");
        assertThat(tx.getFees()).isEqualByComparingTo("5.00");
        assertThat(tx.isManual()).isTrue();
        assertThat(tx.getNativeCurrency()).isEqualTo("USD");

        verify(instrumentFieldResolver).resolve("AAPL", "Apple Inc.");
        verifyNoMoreInteractions(instrumentFieldResolver);
    }

    @Test
    @DisplayName("02. map: date == null deve lançar IllegalArgumentException")
    void test02_map_dateNull_throwsException() {
        List<String> row = Arrays.asList("", "BUY", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "-1500.00");

        assertThatThrownBy(() -> mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Missing date");
        verifyNoInteractions(instrumentFieldResolver);
    }

    @Test
    @DisplayName("03. map: quantity == null deve lançar IllegalArgumentException")
    void test03_map_quantityNull_throwsException() {
        List<String> row = Arrays.asList("2026-03-15", "BUY", "AAPL", "Apple Inc.", "", "150.00", "0", "USD", "-1500.00");

        assertThatThrownBy(() -> mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Missing or non-positive quantity");
        verifyNoInteractions(instrumentFieldResolver);
    }

    @Test
    @DisplayName("04. map: quantity <= 0 (zero) deve lançar IllegalArgumentException")
    void test04_map_quantityZero_throwsException() {
        List<String> row = Arrays.asList("2026-03-15", "BUY", "AAPL", "Apple Inc.", "0", "150.00", "0", "USD", "-1500.00");

        assertThatThrownBy(() -> mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Missing or non-positive quantity");
        verifyNoInteractions(instrumentFieldResolver);
    }

    @Test
    @DisplayName("05. map: quantity <= 0 (negativo) deve lançar IllegalArgumentException")
    void test05_map_quantityNegative_throwsException() {
        List<String> row = Arrays.asList("2026-03-15", "BUY", "AAPL", "Apple Inc.", "-5", "150.00", "0", "USD", "-1500.00");

        assertThatThrownBy(() -> mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Missing or non-positive quantity");
        verifyNoInteractions(instrumentFieldResolver);
    }

    @Test
    @DisplayName("06. map: fees == null deve assumir BigDecimal.ZERO")
    void test06_map_feesNull_defaultsToZero() {
        mockResolvedInstrument();
        List<String> row = Arrays.asList("2026-03-15", "BUY", "AAPL", "Apple Inc.", "10", "150.00", "", "USD", "-1500.00");

        Transaction tx = mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount);

        assertThat(tx.getFees()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(tx.getAmount()).isEqualByComparingTo("-1500.00");
    }

    @Test
    @DisplayName("07. map: fees < 0 deve lançar IllegalArgumentException")
    void test07_map_feesNegative_throwsException() {
        List<String> row = Arrays.asList("2026-03-15", "BUY", "AAPL", "Apple Inc.", "10", "150.00", "-2.00", "USD", "-1500.00");

        assertThatThrownBy(() -> mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Fees cannot be negative");
        verifyNoInteractions(instrumentFieldResolver);
    }

    @Test
    @DisplayName("08. map: currency vazia deve herdar moeda da conta")
    void test08_map_currencyBlank_defaultsToAccountCurrency() {
        mockResolvedInstrument();
        defaultAccount.setCurrency("EUR");

        List<String> row = Arrays.asList(
            "2026-03-15", "BUY", "AAPL", "Apple Inc.", "10", "150.00", "0", "   ", "-1500.00"
        );

        Transaction tx = mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount);

        assertThat(tx).isNotNull();
        assertThat(tx.getNativeCurrency()).isEqualTo("EUR");
    }

    @Test
    @DisplayName("09. map: instrument == null deve lançar IllegalArgumentException")
    void test09_map_instrumentNull_throwsException() {
        when(instrumentFieldResolver.resolve(any(), any())).thenReturn(null);
        List<String> row = Arrays.asList("2026-03-15", "BUY", "UNKNOWN", "Unknown", "10", "150.00", "0", "USD", "-1500.00");

        assertThatThrownBy(() -> mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Missing ticker/ISIN");
        verify(instrumentFieldResolver).resolve("UNKNOWN", "Unknown");
    }

    // GRUPO DE TESTES 2: método resolveSide()

    @Test
    @DisplayName("10. resolveSide: sideCell preenchido encontra correspondência no sideValueMap")
    void test10_resolveSide_sideValueMap_hit() {
        mockResolvedInstrument();
        Map<String, String> map = Collections.singletonMap("ACHAT_PERSO", "BUY");
        List<String> row = Arrays.asList("2026-03-15", "ACHAT_PERSO", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "-1500.00");

        Transaction tx = mapper.map(row, defaultMapping(), defaultDialect, map, false, defaultAccount);

        assertThat(tx.getTxType()).isEqualTo(TransactionType.BUY);
        assertThat(tx.getAmount()).isEqualByComparingTo("-1500.00");
    }

    @Test
    @DisplayName("11. resolveSide: sideValueMap não é nulo mas não contém chave correspondente")
    void test11_resolveSide_sideValueMap_miss_fallsThrough() {
        mockResolvedInstrument();
        Map<String, String> map = Collections.singletonMap("OUTRO", "BUY");
        List<String> row = Arrays.asList("2026-03-15", "sell", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "1500.00");

        Transaction tx = mapper.map(row, defaultMapping(), defaultDialect, map, false, defaultAccount);

        assertThat(tx.getTxType()).isEqualTo(TransactionType.SELL);
        assertThat(tx.getAmount()).isEqualByComparingTo("1500.00");
    }

    @Test
    @DisplayName("12. resolveSide: lower.equals('s') resulta em SELL")
    void test12_resolveSide_tokenExactS_returnsSell() {
        mockResolvedInstrument();
        List<String> row = Arrays.asList("2026-03-15", "s", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "1500.00");

        Transaction tx = mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount);

        assertThat(tx.getTxType()).isEqualTo(TransactionType.SELL);
    }

    @Test
    @DisplayName("13. resolveSide: lower contém 'vent' resulta em SELL")
    void test13_resolveSide_tokenContainsVent_returnsSell() {
        mockResolvedInstrument();
        List<String> row = Arrays.asList("2026-03-15", "Vente de titres", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "1500.00");

        Transaction tx = mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount);

        assertThat(tx.getTxType()).isEqualTo(TransactionType.SELL);
    }

    @Test
    @DisplayName("14. resolveSide: lower contém 'sell' resulta em SELL")
    void test14_resolveSide_tokenContainsSell_returnsSell() {
        mockResolvedInstrument();
        List<String> row = Arrays.asList("2026-03-15", "Market Sell", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "1500.00");

        Transaction tx = mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount);

        assertThat(tx.getTxType()).isEqualTo(TransactionType.SELL);
    }

    @Test
    @DisplayName("15. resolveSide: lower contém 'sale' resulta em SELL")
    void test15_resolveSide_tokenContainsSale_returnsSell() {
        mockResolvedInstrument();
        List<String> row = Arrays.asList("2026-03-15", "Direct Sale", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "1500.00");

        Transaction tx = mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount);

        assertThat(tx.getTxType()).isEqualTo(TransactionType.SELL);
    }

    @Test
    @DisplayName("16. resolveSide: lower.equals('b') resulta em BUY")
    void test16_resolveSide_tokenExactB_returnsBuy() {
        mockResolvedInstrument();
        List<String> row = Arrays.asList("2026-03-15", "b", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "-1500.00");

        Transaction tx = mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount);

        assertThat(tx.getTxType()).isEqualTo(TransactionType.BUY);
    }

    @Test
    @DisplayName("17. resolveSide: lower contém 'ach' resulta em BUY")
    void test17_resolveSide_tokenContainsAch_returnsBuy() {
        mockResolvedInstrument();
        List<String> row = Arrays.asList("2026-03-15", "Achat d'actions", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "-1500.00");

        Transaction tx = mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount);

        assertThat(tx.getTxType()).isEqualTo(TransactionType.BUY);
    }

    @Test
    @DisplayName("18. resolveSide: lower contém 'buy' resulta em BUY")
    void test18_resolveSide_tokenContainsBuy_returnsBuy() {
        mockResolvedInstrument();
        List<String> row = Arrays.asList("2026-03-15", "Limit Buy", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "-1500.00");

        Transaction tx = mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount);

        assertThat(tx.getTxType()).isEqualTo(TransactionType.BUY);
    }

    @Test
    @DisplayName("19. resolveSide: sideCell presente mas desconhecido, recorre a amount negativo -> BUY")
    void test19_resolveSide_unknownSideCell_fallbackNegativeAmount_returnsBuy() {
        mockResolvedInstrument();
        List<String> row = Arrays.asList("2026-03-15", "Souscription", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "-500.00");

        Transaction tx = mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount);

        assertThat(tx.getTxType()).isEqualTo(TransactionType.BUY);
    }

    @Test
    @DisplayName("20. resolveSide: sideCell presente mas desconhecido, recorre a amount positivo -> SELL")
    void test20_resolveSide_unknownSideCell_fallbackPositiveAmount_returnsSell() {
        mockResolvedInstrument();
        List<String> row = Arrays.asList("2026-03-15", "Redemption", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "500.00");

        Transaction tx = mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount);

        assertThat(tx.getTxType()).isEqualTo(TransactionType.SELL);
    }

    @Test
    @DisplayName("21. resolveSide: sideCell nulo/em branco e amount negativo -> BUY")
    void test21_resolveSide_blankSideCell_negativeAmount_returnsBuy() {
        mockResolvedInstrument();
        List<String> row = Arrays.asList("2026-03-15", "   ", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "-1200.00");

        Transaction tx = mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount);

        assertThat(tx.getTxType()).isEqualTo(TransactionType.BUY);
    }

    @Test
    @DisplayName("22. resolveSide: sideCell nulo/em branco e amount positivo -> SELL")
    void test22_resolveSide_blankSideCell_positiveAmount_returnsSell() {
        mockResolvedInstrument();
        List<String> row = Arrays.asList("2026-03-15", null, "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "1200.00");

        Transaction tx = mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount);

        assertThat(tx.getTxType()).isEqualTo(TransactionType.SELL);
    }

    @Test
    @DisplayName("23. resolveSide: sideCell nulo e amount nulo lança IllegalArgumentException")
    void test23_resolveSide_blankSideCell_nullAmount_throwsException() {
        List<String> row = Arrays.asList("2026-03-15", "", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "");

        assertThatThrownBy(() -> mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Cannot determine BUY/SELL");
        verifyNoInteractions(instrumentFieldResolver);
    }

    @Test
    @DisplayName("24. resolveSide: sideCell com texto irrelevante e amount nulo lança IllegalArgumentException")
    void test24_resolveSide_unrecognizedSideCell_nullAmount_throwsException() {
        List<String> row = Arrays.asList("2026-03-15", "Transfer", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "");

        assertThatThrownBy(() -> mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Cannot determine BUY/SELL");
        verifyNoInteractions(instrumentFieldResolver);
    }

    // GRUPO DE TESTES 3: método resolvePrice()

    @Test
    @DisplayName("25. resolvePrice: price presente e positivo é retornado diretamente")
    void test25_resolvePrice_explicitPositivePrice_returned() {
        mockResolvedInstrument();
        List<String> row = Arrays.asList("2026-03-15", "BUY", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "-1500.00");

        Transaction tx = mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount);

        assertThat(tx.getPricePerUnit()).isEqualByComparingTo("150.00");
        assertThat(tx.getAmount()).isEqualByComparingTo("-1500.00");
    }

    @Test
    @DisplayName("26. resolvePrice: price negativo lança IllegalArgumentException")
    void test26_resolvePrice_negativePrice_throwsException() {
        List<String> row = Arrays.asList("2026-03-15", "BUY", "AAPL", "Apple Inc.", "10", "-10.00", "0", "USD", "-1500.00");

        assertThatThrownBy(() -> mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Unit price cannot be negative");
        verifyNoInteractions(instrumentFieldResolver);
    }

    @Test
    @DisplayName("27. resolvePrice: price ausente e amount ausente lança IllegalArgumentException")
    void test27_resolvePrice_missingPriceAndAmount_throwsException() {
        List<String> row = Arrays.asList("2026-03-15", "BUY", "AAPL", "Apple Inc.", "10", "", "0", "USD", "");

        assertThatThrownBy(() -> mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Missing unit price (or amount)");
        verifyNoInteractions(instrumentFieldResolver);
    }

    @Test
    @DisplayName("28. resolvePrice: price ausente, deduzido de amount sem taxas embutidas")
    void test28_resolvePrice_derivedFromAmount_feesNotIncluded() {
        mockResolvedInstrument();
        List<String> row = Arrays.asList("2026-03-15", "BUY", "AAPL", "Apple Inc.", "10", "", "15.00", "USD", "-1000.00");

        Transaction tx = mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount);

        BigDecimal expected = new BigDecimal("1000.00").divide(new BigDecimal("10"), 8, RoundingMode.HALF_UP);
        assertThat(tx.getPricePerUnit()).isEqualTo(expected);
        assertThat(tx.getAmount()).isEqualByComparingTo("-1015.00");
    }

    @Test
    @DisplayName("29. resolvePrice: deduzido de amount, taxas embutidas para BUY (gross - fees)")
    void test29_resolvePrice_derivedFromAmount_feesIncluded_buy() {
        mockResolvedInstrument();
        List<String> row = Arrays.asList("2026-03-15", "BUY", "AAPL", "Apple Inc.", "10", "", "5.00", "USD", "-105.00");

        Transaction tx = mapper.map(row, defaultMapping(), defaultDialect, null, true, defaultAccount);

        BigDecimal expected = new BigDecimal("100.00").divide(new BigDecimal("10"), 8, RoundingMode.HALF_UP);
        assertThat(tx.getPricePerUnit()).isEqualTo(expected);
        assertThat(tx.getAmount()).isEqualByComparingTo("-105.00");
    }

    @Test
    @DisplayName("30. resolvePrice: deduzido de amount, taxas embutidas para SELL (gross + fees)")
    void test30_resolvePrice_derivedFromAmount_feesIncluded_sell() {
        mockResolvedInstrument();
        List<String> row = Arrays.asList("2026-03-15", "SELL", "AAPL", "Apple Inc.", "10", "", "5.00", "USD", "95.00");

        Transaction tx = mapper.map(row, defaultMapping(), defaultDialect, null, true, defaultAccount);

        BigDecimal expected = new BigDecimal("100.00").divide(new BigDecimal("10"), 8, RoundingMode.HALF_UP);
        assertThat(tx.getPricePerUnit()).isEqualTo(expected);
        assertThat(tx.getAmount()).isEqualByComparingTo("95.00");
    }

    // GRUPO DE TESTES 4: método cell()

    @Test
    @DisplayName("31. cell: índice mapeado como nulo retorna null com segurança")
    void test31_cell_nullIndex_returnsNullSafely() {
        List<String> row = Arrays.asList("2026-03-15", "BUY", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "-1500.00");
        ColumnMappingDto mapping = new ColumnMappingDto(null, 1, 2, 3, 4, 5, 6, 7, 8);

        assertThatThrownBy(() -> mapper.map(row, mapping, defaultDialect, null, false, defaultAccount))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Missing date");
    }

    @Test
    @DisplayName("32. cell: índice negativo retorna null com segurança")
    void test32_cell_negativeIndex_returnsNullSafely() {
        List<String> row = Arrays.asList("2026-03-15", "BUY", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "-1500.00");
        ColumnMappingDto mapping = new ColumnMappingDto(-1, 1, 2, 3, 4, 5, 6, 7, 8);

        assertThatThrownBy(() -> mapper.map(row, mapping, defaultDialect, null, false, defaultAccount))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Missing date");
    }

    @Test
    @DisplayName("33. cell: índice maior ou igual ao tamanho da lista retorna null")
    void test33_cell_indexOutOfBounds_returnsNullSafely() {
        List<String> shortRow = Arrays.asList("2026-03-15", "BUY");
        ColumnMappingDto mapping = new ColumnMappingDto(0, 1, 5, 3, 4, 5, 6, 7, 8);

        assertThatThrownBy(() -> mapper.map(shortRow, mapping, defaultDialect, null, false, defaultAccount))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Missing or non-positive quantity");
    }

    @Test
    @DisplayName("34. cell: valor da célula nulo dentro dos limites retorna null")
    void test34_cell_nullElementInList_returnsNull() {
        List<String> rowWithNull = Arrays.asList(null, "BUY", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "-1500.00");

        assertThatThrownBy(() -> mapper.map(rowWithNull, defaultMapping(), defaultDialect, null, false, defaultAccount))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Missing date");
    }

    @Test
    @DisplayName("35. cell: valor com espaços é devidamente aparado (trim)")
    void test35_cell_stringWithWhitespace_isTrimmed() {
        mockResolvedInstrument();
        List<String> row = Arrays.asList("  2026-03-15  ", "  BUY  ", " AAPL ", " Apple ", " 10 ", " 150.00 ", " 0 ", " USD ", " -1500.00 ");

        Transaction tx = mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount);

        assertThat(tx.getNativeCurrency()).isEqualTo("USD");
        assertThat(tx.getDate()).isEqualTo(LocalDate.of(2026, 3, 15));
        verify(instrumentFieldResolver).resolve("AAPL", "Apple");
    }

    // GRUPO DE TESTES 5: parseDecimal e parseDate

    @Test
    @DisplayName("36. parseDecimal: string alfanumérica inválida lança NumberFormatException encapsulada")
    void test36_parseDecimal_malformedString_throwsIllegalArgumentException() {
        List<String> row = Arrays.asList("2026-03-15", "BUY", "AAPL", "Apple Inc.", "dez_acoes", "150.00", "0", "USD", "-1500.00");

        assertThatThrownBy(() -> mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Invalid quantity 'dez_acoes'")
            .hasCauseInstanceOf(NumberFormatException.class);
    }

    @Test
    @DisplayName("37. parseDecimal: valor válido é convertido com sucesso em BigDecimal")
    void test37_parseDecimal_validString_parsedCorrectly() {
        mockResolvedInstrument();
        List<String> row = Arrays.asList("2026-03-15", "BUY", "AAPL", "Apple Inc.", "15.75", "150.00", "0", "USD", "-2362.50");

        Transaction tx = mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount);

        assertThat(tx.getQuantity()).isEqualByComparingTo("15.75");
        assertThat(tx.getAmount()).isEqualByComparingTo("-2362.50");
    }

    @Test
    @DisplayName("38. parseDate: formato de data incompatível lança DateTimeParseException encapsulada")
    void test38_parseDate_malformedDate_throwsIllegalArgumentException() {
        List<String> row = Arrays.asList("2026/03/15", "BUY", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "-1500.00");

        assertThatThrownBy(() -> mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Invalid date '2026/03/15'")
            .hasCauseInstanceOf(DateTimeParseException.class);
    }

    @Test
    @DisplayName("39. parseDate: data compatível com o padrão do dialeto é convertida com sucesso")
    void test39_parseDate_validDate_parsedCorrectly() {
        mockResolvedInstrument();
        List<String> row = Arrays.asList("2026-12-31", "BUY", "AAPL", "Apple Inc.", "10", "150.00", "0", "USD", "-1500.00");

        Transaction tx = mapper.map(row, defaultMapping(), defaultDialect, null, false, defaultAccount);

        assertThat(tx.getDate()).isEqualTo(LocalDate.of(2026, 12, 31));
    }
}
