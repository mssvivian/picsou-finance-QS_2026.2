/*
 * ============================================================================
 *  COS482 - Qualidade de Software | Trabalho 2
 *  Teste de Integração do Pipeline CSV: TransactionRowMapper + Colaboradores Reais
 * ----------------------------------------------------------------------------
 *  Autor:             Arthur Monteiro Senra
 *  Fronteira testada: CsvReader -> CsvDialectDetector -> CsvValueParser
 *                     -> TransactionRowMapper -> InstrumentFieldResolver
 *                     -> TransactionAmountCalculator
 * ============================================================================
 */
package com.picsou.imports;

import com.picsou.adapter.OpenFigiIsinConverter;
import com.picsou.adapter.OpenFigiIsinConverter.TickerResult;
import com.picsou.dto.ColumnMappingDto;
import com.picsou.imports.csv.CsvDialect;
import com.picsou.imports.csv.CsvDialectDetector;
import com.picsou.imports.csv.CsvReader;
import com.picsou.imports.csv.DecimalStyle;
import com.picsou.model.Account;
import com.picsou.model.AccountType;
import com.picsou.model.Transaction;
import com.picsou.model.TransactionType;
import com.picsou.service.InstrumentFieldResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Integração real de {@link TransactionRowMapper} com todo o pipeline de leitura e
 * resolução de CSV ({@link CsvReader}, {@link CsvDialectDetector}, {@code CsvValueParser},
 * {@link InstrumentFieldResolver} e {@link TransactionAmountCalculator}).
 *
 * <p>Apenas a fronteira HTTP externa ({@link OpenFigiIsinConverter}) é substituída por mock,
 * garantindo execução determinística e sem dependência de internet ou Docker.
 */
@ExtendWith(MockitoExtension.class)
class TransactionRowMapperIntegrationIT {

    @Mock
    private OpenFigiIsinConverter openFigiIsinConverter;

    private TransactionRowMapper rowMapper;
    private Account peaAccount;

    @BeforeEach
    void setUp() {
        InstrumentFieldResolver realResolver = new InstrumentFieldResolver(openFigiIsinConverter);
        rowMapper = new TransactionRowMapper(realResolver);
        peaAccount = Account.builder()
            .id(10L)
            .name("PEA Principal")
            .type(AccountType.PEA)
            .currency("EUR")
            .isManual(true)
            .build();
    }

    /**
     * IC-01: Pipeline completo em CSV US/ISO (vírgula, ponto decimal, yyyy-MM-dd)
     * com ticker direto em minúsculas normalizado pelo InstrumentFieldResolver real.
     */
    @Test
    void IC01_csvIsoComTickerDireto_integraReaderDetectorMapperResolverECalculator() {
        String csv = """
            Date,Side,Ticker,Name,Quantity,UnitPrice,Fees,Currency,Amount
            2026-03-15,BUY,aapl,"Apple, Inc.",10,150.25,4.50,USD,-1507.00
            """;

        char delimiter = CsvDialectDetector.detectDelimiter(csv);
        List<List<String>> rows = CsvReader.parse(csv, delimiter);
        List<List<String>> dataRows = rows.subList(1, rows.size());
        CsvDialect dialect = new CsvDialect(
            delimiter,
            CsvDialectDetector.detectDecimal(rows),
            CsvDialectDetector.detectDateFormat(rows)
        );
        ColumnMappingDto mapping = new ColumnMappingDto(0, 1, 2, 3, 4, 5, 6, 7, 8);

        Transaction tx = rowMapper.map(dataRows.get(0), mapping, dialect, null, false, peaAccount);

        assertThat(delimiter).isEqualTo(',');
        assertThat(dialect.decimal()).isEqualTo(DecimalStyle.DOT);
        assertThat(dialect.dateFormat()).isEqualTo("yyyy-MM-dd");
        assertThat(tx.getAccount()).isSameAs(peaAccount);
        assertThat(tx.getDate()).isEqualTo(LocalDate.of(2026, 3, 15));
        assertThat(tx.getTxType()).isEqualTo(TransactionType.BUY);
        assertThat(tx.getTicker()).isEqualTo("AAPL");
        assertThat(tx.getName()).isEqualTo("Apple, Inc.");
        assertThat(tx.getDescription()).isEqualTo("Apple, Inc.");
        assertThat(tx.getQuantity()).isEqualByComparingTo("10");
        assertThat(tx.getPricePerUnit()).isEqualByComparingTo("150.25");
        assertThat(tx.getFees()).isEqualByComparingTo("4.50");
        assertThat(tx.getAmount()).isEqualByComparingTo("-1507.00");
        assertThat(tx.getNativeCurrency()).isEqualTo("USD");
        assertThat(tx.isManual()).isTrue();
        verifyNoInteractions(openFigiIsinConverter);
    }

    /**
     * IC-02: Pipeline completo em CSV francês (ponto-e-vírgula, vírgula decimal, dd/MM/yyyy,
     * símbolo €, NBSP) com preço unitário derivado de amount e feesIncludedInAmount = true.
     */
    @Test
    void IC02_csvFrancesComDeteccaoAutomaticaEDerivacaoDePrecoComTaxasEmbutidas() {
        String csv = "Date;Sens;Ticker;Libelle;Quantite;Frais;Montant\n"
            + "15/03/2026;Achat;cw8.pa;\"Amundi; MSCI World\";2,5;5,00 €;\"-1\u00A0255,00 €\"\n";

        char delimiter = CsvDialectDetector.detectDelimiter(csv);
        List<List<String>> rows = CsvReader.parse(csv, delimiter);
        CsvDialect dialect = new CsvDialect(
            delimiter,
            CsvDialectDetector.detectDecimal(rows),
            CsvDialectDetector.detectDateFormat(rows)
        );
        ColumnMappingDto mapping = new ColumnMappingDto(0, 1, 2, 3, 4, null, 5, null, 6);

        Transaction tx = rowMapper.map(rows.get(1), mapping, dialect, null, true, peaAccount);

        assertThat(delimiter).isEqualTo(';');
        assertThat(dialect.decimal()).isEqualTo(DecimalStyle.COMMA);
        assertThat(dialect.dateFormat()).isEqualTo("dd/MM/yyyy");
        assertThat(tx.getDate()).isEqualTo(LocalDate.of(2026, 3, 15));
        assertThat(tx.getTxType()).isEqualTo(TransactionType.BUY);
        assertThat(tx.getTicker()).isEqualTo("CW8.PA");
        assertThat(tx.getName()).isEqualTo("Amundi; MSCI World");
        assertThat(tx.getQuantity()).isEqualByComparingTo("2.5");
        // gross = | -1255.00 | - 5.00 = 1250.00 -> 1250.00 / 2.5 = 500.00000000
        assertThat(tx.getPricePerUnit()).isEqualTo(new BigDecimal("500.00000000"));
        assertThat(tx.getFees()).isEqualByComparingTo("5.00");
        assertThat(tx.getAmount()).isEqualByComparingTo("-1255.00");
        assertThat(tx.getNativeCurrency()).isEqualTo("EUR"); // herdada de peaAccount
    }

    /**
     * IC-03: Integração TransactionRowMapper <-> InstrumentFieldResolver real com ISIN:
     * OpenFIGI converte ISIN para ticker Yahoo e o nome fornecido no CSV prevalece sobre o do OpenFIGI.
     */
    @Test
    void IC03_isinNoCsv_resolvidoViaInstrumentFieldResolverRealComPrecedenciaDoNomeDoUsuario() {
        when(openFigiIsinConverter.resolve("LU1681043599"))
            .thenReturn(new TickerResult("CW8.PA", "AMUNDI MSCI WORLD UCITS ETF"));
        String csv = "Date,Side,ISIN,Name,Quantity,UnitPrice,Fees,Currency\n"
            + "2026-04-10,BUY,LU1681043599,ETF World PEA,4,510.00,2.00,EUR\n";

        List<List<String>> rows = CsvReader.parse(csv, ',');
        CsvDialect dialect = new CsvDialect(',', DecimalStyle.DOT, "yyyy-MM-dd");
        ColumnMappingDto mapping = new ColumnMappingDto(0, 1, 2, 3, 4, 5, 6, 7, null);

        Transaction tx = rowMapper.map(rows.get(1), mapping, dialect, null, false, peaAccount);

        verify(openFigiIsinConverter).resolve("LU1681043599");
        assertThat(tx.getTicker()).isEqualTo("CW8.PA");
        assertThat(tx.getName()).isEqualTo("ETF World PEA");
        assertThat(tx.getDescription()).isEqualTo("ETF World PEA");
        assertThat(tx.getAmount()).isEqualByComparingTo("-2042.00");
    }

    /**
     * IC-04: Integração com ISIN sem coluna Name (herda nome do OpenFIGI) e ticker sem coluna Name
     * (description cai para o próprio ticker canônico).
     */
    @Test
    void IC04_semColunaName_herdaNomeDoOpenFigiParaIsinETickerCanonicoParaTickerDireto() {
        when(openFigiIsinConverter.resolve("US0378331005"))
            .thenReturn(new TickerResult("AAPL", "Apple Inc."));
        String csv = "Date,Side,Instrument,Quantity,UnitPrice,Fees\n"
            + "2026-04-10,BUY,US0378331005,3,180.00,1.00\n"
            + "2026-04-11,SELL,msft,2,420.00,1.50\n";

        List<List<String>> rows = CsvReader.parse(csv, ',');
        CsvDialect dialect = new CsvDialect(',', DecimalStyle.DOT, "yyyy-MM-dd");
        ColumnMappingDto mapping = new ColumnMappingDto(0, 1, 2, null, 3, 4, 5, null, null);

        Transaction txIsin = rowMapper.map(rows.get(1), mapping, dialect, null, false, peaAccount);
        Transaction txTicker = rowMapper.map(rows.get(2), mapping, dialect, null, false, peaAccount);

        assertThat(txIsin.getTicker()).isEqualTo("AAPL");
        assertThat(txIsin.getName()).isEqualTo("Apple Inc.");
        assertThat(txIsin.getDescription()).isEqualTo("Apple Inc.");
        assertThat(txIsin.getAmount()).isEqualByComparingTo("-541.00");

        assertThat(txTicker.getTicker()).isEqualTo("MSFT");
        assertThat(txTicker.getName()).isNull();
        assertThat(txTicker.getDescription()).isEqualTo("MSFT");
        assertThat(txTicker.getAmount()).isEqualByComparingTo("838.50");
    }

    /**
     * IC-05: Ticker/ISIN em branco no CSV faz InstrumentFieldResolver real retornar null,
     * traduzido por TransactionRowMapper para IllegalArgumentException("Missing ticker/ISIN").
     */
    @Test
    void IC05_tickerEmBrancoNoCsv_resolverRealRetornaNullEMapperLancaMissingTickerIsin() {
        String csv = "Date,Side,ISIN,Name,Quantity,UnitPrice,Fees\n"
            + "2026-04-10,BUY,   ,Cash,1,100.00,0\n";
        List<List<String>> rows = CsvReader.parse(csv, ',');
        CsvDialect dialect = new CsvDialect(',', DecimalStyle.DOT, "yyyy-MM-dd");
        ColumnMappingDto mapping = new ColumnMappingDto(0, 1, 2, 3, 4, 5, 6, null, null);

        assertThatThrownBy(() -> rowMapper.map(rows.get(1), mapping, dialect, null, false, peaAccount))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Missing ticker/ISIN");
        verifyNoInteractions(openFigiIsinConverter);
    }

    /**
     * IC-06: CSV multilinha com sideValueMap customizado e isolamento de erros por linha:
     * linhas válidas viram Transaction e linha defeituosa gera IllegalArgumentException sem abortar o lote.
     */
    @Test
    void IC06_loteMultilinhaComSideValueMapEErroIsoladoPorLinha() {
        String csv = """
            Date;Op;Ticker;Qty;Price;Fees
            01/05/2026;COMPRA_EXT;AIR.PA;5;150,00;2,00
            02/05/2026;COMPRA_EXT;AIR.PA;0;155,00;2,00
            03/05/2026;VENDA_EXT;AIR.PA;2;160,00;1,50
            """;
        List<List<String>> rows = CsvReader.parse(csv, ';');
        CsvDialect dialect = new CsvDialect(';', DecimalStyle.COMMA, "dd/MM/yyyy");
        ColumnMappingDto mapping = new ColumnMappingDto(0, 1, 2, null, 3, 4, 5, null, null);
        Map<String, String> sideMap = Map.of("COMPRA_EXT", "BUY", "VENDA_EXT", "SELL");

        List<Transaction> mapped = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (int i = 1; i < rows.size(); i++) {
            try {
                mapped.add(rowMapper.map(rows.get(i), mapping, dialect, sideMap, false, peaAccount));
            } catch (IllegalArgumentException ex) {
                errors.add("row " + (i + 1) + ": " + ex.getMessage());
            }
        }

        assertThat(mapped).hasSize(2);
        assertThat(mapped.get(0).getTxType()).isEqualTo(TransactionType.BUY);
        assertThat(mapped.get(0).getAmount()).isEqualByComparingTo("-752.00");
        assertThat(mapped.get(1).getTxType()).isEqualTo(TransactionType.SELL);
        assertThat(mapped.get(1).getAmount()).isEqualByComparingTo("318.50");
        assertThat(errors).containsExactly("row 3: Missing or non-positive quantity");
    }
}
