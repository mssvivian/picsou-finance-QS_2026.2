/*
 * ============================================================================
 *  COS482 - Qualidade de Software | Trabalho 2
 *  Teste de Integração HTTP: TransactionImportController + Spring MVC
 * ----------------------------------------------------------------------------
 *  Autor:             Arthur Monteiro Senra
 *  Fronteira testada: Spring MVC -> TransactionImportController
 *                     -> Bean Validation (@Valid) -> GlobalExceptionHandler
 *                     -> Bucket4j (syncBuckets) -> TransactionImportService (mock)
 * ============================================================================
 */
package com.picsou.controller;

import com.picsou.config.AccessKeyAuthFilter;
import com.picsou.config.JwtAuthenticationFilter;
import com.picsou.config.PersistentTokenAuthFilter;
import com.picsou.config.SetupFilter;
import com.picsou.dto.ColumnMappingDto;
import com.picsou.dto.CsvDialectDto;
import com.picsou.dto.TransactionImportPreviewResponse;
import com.picsou.dto.TransactionImportRequest;
import com.picsou.dto.TransactionImportResultResponse;
import com.picsou.dto.TransactionImportResultResponse.RowError;
import com.picsou.exception.ResourceNotFoundException;
import com.picsou.service.TransactionImportService;
import com.picsou.service.UserContext;
import io.github.bucket4j.Bucket;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integração entre {@link TransactionImportController} e a pilha Spring MVC: binding de
 * {@code multipart/form-data}, negociação de {@code Content-Type}, desserialização JSON dos
 * parâmetros entregues ao {@code TransactionRowMapper} ({@link ColumnMappingDto},
 * {@link CsvDialectDto}, {@code feesIncludedInAmount}, {@code sideValueMap}), validação
 * {@code @Valid}, limitação de taxa via Bucket4j e tradução de exceções pelo
 * {@code GlobalExceptionHandler}.
 */
@WebMvcTest(
    controllers = TransactionImportController.class,
    excludeFilters = @ComponentScan.Filter(
        type = FilterType.ASSIGNABLE_TYPE,
        classes = {
            JwtAuthenticationFilter.class,
            PersistentTokenAuthFilter.class,
            AccessKeyAuthFilter.class,
            SetupFilter.class
        }
    )
)
@Import(TransactionImportControllerIT.RateLimitTestConfig.class)
@AutoConfigureMockMvc(addFilters = false)
class TransactionImportControllerIT {

    private static final long ACCOUNT_ID = 7L;
    private static final long MEMBER_ID = 42L;
    private static final String PREVIEW_URL = "/api/accounts/" + ACCOUNT_ID + "/transactions/import/preview";
    private static final String IMPORT_URL = "/api/accounts/" + ACCOUNT_ID + "/transactions/import";

    @TestConfiguration
    static class RateLimitTestConfig {
        @Bean("syncBuckets")
        Map<String, Bucket> syncBuckets() {
            return new ConcurrentHashMap<>();
        }
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    @Qualifier("syncBuckets")
    private Map<String, Bucket> syncBuckets;

    @MockitoBean
    private TransactionImportService importService;

    @MockitoBean
    private UserContext userContext;

    /** {@code @EnableJpaAuditing} fica na classe principal; sem JPA no slice web, o contexto precisa ser simulado. */
    @MockitoBean
    private JpaMetamodelMappingContext jpaMetamodelMappingContext;

    @BeforeEach
    void setUp() {
        syncBuckets.clear();
        when(userContext.currentMemberId()).thenReturn(MEMBER_ID);
    }

    // ---- POST /api/accounts/{id}/transactions/import/preview ----------------------------

    /** IH-01: Upload multipart válido devolve 200 e delega accountId, memberId e MultipartFile. */
    @Test
    void IH01_preview_multipartValido_retorna200EDelegaParaServico() throws Exception {
        ColumnMappingDto suggested = new ColumnMappingDto(0, 1, 2, 3, 4, 5, 6, 7, 8);
        when(importService.preview(eq(ACCOUNT_ID), eq(MEMBER_ID), any()))
            .thenReturn(new TransactionImportPreviewResponse(
                "tok-csv-123",
                List.of("Date", "Side", "Ticker", "Name", "Qty", "Price", "Fees", "Currency", "Amount"),
                List.of(List.of("2026-03-15", "BUY", "AAPL", "Apple", "10", "150.00", "5.00", "USD", "-1505.00")),
                1,
                true,
                new CsvDialectDto(",", "DOT", "yyyy-MM-dd"),
                suggested
            ));
        byte[] content = "Date,Side,Ticker\n2026-03-15,BUY,AAPL\n".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "trades.csv", "text/csv", content);

        mvc.perform(multipart(PREVIEW_URL).file(file))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.fileToken").value("tok-csv-123"))
            .andExpect(jsonPath("$.totalRows").value(1))
            .andExpect(jsonPath("$.dialect.decimal").value("DOT"))
            .andExpect(jsonPath("$.suggestedMapping.date").value(0));

        ArgumentCaptor<MultipartFile> captor = ArgumentCaptor.forClass(MultipartFile.class);
        verify(importService).preview(eq(ACCOUNT_ID), eq(MEMBER_ID), captor.capture());
        assertThat(captor.getValue().getOriginalFilename()).isEqualTo("trades.csv");
        assertThat(captor.getValue().getBytes()).isEqualTo(content);
    }

    /** IH-02: Content-Type application/json em /preview devolve 415 Unsupported Media Type. */
    @Test
    void IH02_preview_contentTypeJson_retorna415SemChamarServico() throws Exception {
        mvc.perform(post(PREVIEW_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isUnsupportedMediaType());

        verify(importService, never()).preview(anyLong(), anyLong(), any());
    }

    /** IH-03: Multipart sem a parte "file" devolve 400 Bad Request sem chamar o serviço. */
    @Test
    void IH03_preview_multipartSemParteFile_retorna400SemChamarServico() throws Exception {
        mvc.perform(multipart(PREVIEW_URL).param("other", "x"))
            .andExpect(status().isBadRequest());

        verify(importService, never()).preview(anyLong(), anyLong(), any());
    }

    /** IH-04: IllegalArgumentException do serviço (ex.: conta não-investimento) vira 400 com detail. */
    @Test
    void IH04_preview_contaNaoElegivel_mapeiaIllegalArgumentPara400ComMensagem() throws Exception {
        when(importService.preview(eq(ACCOUNT_ID), eq(MEMBER_ID), any()))
            .thenThrow(new IllegalArgumentException(
                "CSV transaction import is only available for investment accounts (PEA, CTO, crypto)"));
        MockMultipartFile file = new MockMultipartFile("file", "trades.csv", "text/csv", "a,b\n1,2\n".getBytes());

        mvc.perform(multipart(PREVIEW_URL).file(file))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail")
                .value("CSV transaction import is only available for investment accounts (PEA, CTO, crypto)"));
    }

    // ---- POST /api/accounts/{id}/transactions/import ------------------------------------

    /**
     * IH-05: Commit JSON válido retorna 201 Created e desserializa integralmente os parâmetros
     * que alimentam TransactionRowMapper (mapping, dialect, feesIncludedInAmount e sideValueMap).
     */
    @Test
    void IH05_execute_jsonValido_retorna201EDesserializaParametrosDoTransactionRowMapper() throws Exception {
        when(importService.executeImport(eq(ACCOUNT_ID), eq(MEMBER_ID), any()))
            .thenReturn(new TransactionImportResultResponse(
                2, 1, List.of(new RowError(4, "Missing or non-positive quantity"))));

        String body = """
            {
              "fileToken": "tok-csv-123",
              "mapping": {
                "date": 0, "side": 1, "tickerOrIsin": 2, "name": 3,
                "quantity": 4, "unitPrice": 5, "fees": 6, "currency": 7, "amount": 8
              },
              "dialect": { "delimiter": ";", "decimal": "COMMA", "dateFormat": "dd/MM/yyyy" },
              "hasHeaderRow": true,
              "feesIncludedInAmount": true,
              "sideValueMap": { "COMPRA_EXT": "BUY", "VENDA_EXT": "SELL" }
            }
            """;

        mvc.perform(post(IMPORT_URL).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.imported").value(2))
            .andExpect(jsonPath("$.skipped").value(1))
            .andExpect(jsonPath("$.errors[0].rowNumber").value(4))
            .andExpect(jsonPath("$.errors[0].message").value("Missing or non-positive quantity"));

        ArgumentCaptor<TransactionImportRequest> captor = ArgumentCaptor.forClass(TransactionImportRequest.class);
        verify(importService).executeImport(eq(ACCOUNT_ID), eq(MEMBER_ID), captor.capture());
        TransactionImportRequest req = captor.getValue();
        assertThat(req.fileToken()).isEqualTo("tok-csv-123");
        assertThat(req.mapping()).isEqualTo(new ColumnMappingDto(0, 1, 2, 3, 4, 5, 6, 7, 8));
        assertThat(req.dialect()).isEqualTo(new CsvDialectDto(";", "COMMA", "dd/MM/yyyy"));
        assertThat(req.hasHeaderRow()).isTrue();
        assertThat(req.feesIncludedInAmount()).isTrue();
        assertThat(req.sideValueMap()).containsEntry("COMPRA_EXT", "BUY").containsEntry("VENDA_EXT", "SELL");
    }

    /**
     * IH-06: Violação de @Valid (fileToken em branco e mapping/dialect ausentes) aciona
     * GlobalExceptionHandler.handleMethodArgumentNotValid -> 422 Unprocessable Entity.
     */
    @Test
    void IH06_execute_violacaoDeBeanValidation_retorna422SemChamarServico() throws Exception {
        String invalidBody = """
            { "fileToken": "   ", "mapping": null, "dialect": null, "hasHeaderRow": true }
            """;

        mvc.perform(post(IMPORT_URL).contentType(MediaType.APPLICATION_JSON).content(invalidBody))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.title").value("Validation failed"))
            .andExpect(jsonPath("$.errors.fileToken").exists())
            .andExpect(jsonPath("$.errors.mapping").exists())
            .andExpect(jsonPath("$.errors.dialect").exists());

        verify(importService, never()).executeImport(anyLong(), anyLong(), any());
    }

    /** IH-07: Conta inexistente ou de outro membro (ResourceNotFoundException) devolve 404. */
    @Test
    void IH07_execute_contaInexistenteOuDeOutroMembro_retorna404() throws Exception {
        when(importService.executeImport(eq(ACCOUNT_ID), eq(MEMBER_ID), any()))
            .thenThrow(ResourceNotFoundException.account(ACCOUNT_ID));

        String body = """
            {
              "fileToken": "tok-csv-123",
              "mapping": { "date": 0, "quantity": 1 },
              "dialect": { "delimiter": ",", "decimal": "DOT", "dateFormat": "yyyy-MM-dd" }
            }
            """;

        mvc.perform(post(IMPORT_URL).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isNotFound());
    }

    /** IH-08: JSON sintaticamente malformado devolve 400 Bad Request sem chamar o serviço. */
    @Test
    void IH08_execute_jsonMalformado_retorna400SemChamarServico() throws Exception {
        mvc.perform(post(IMPORT_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{not json"))
            .andExpect(status().isBadRequest());

        verify(importService, never()).executeImport(anyLong(), anyLong(), any());
    }

    /**
     * IH-09: Rate limiting Bucket4j (syncBuckets: 10 req/min por IP) devolve 429 Too Many Requests
     * na 11ª chamada sem acionar o serviço.
     */
    @Test
    void IH09_rateLimitExcedido_retorna429NaDecimaPrimeiraRequisicao() throws Exception {
        when(importService.preview(eq(ACCOUNT_ID), eq(MEMBER_ID), any()))
            .thenReturn(new TransactionImportPreviewResponse(
                "tok", List.of("Date"), List.of(), 0, true,
                new CsvDialectDto(",", "DOT", "yyyy-MM-dd"),
                new ColumnMappingDto(0, null, null, null, null, null, null, null, null)
            ));
        MockMultipartFile file = new MockMultipartFile("file", "trades.csv", "text/csv", "Date\n".getBytes());

        for (int i = 0; i < 10; i++) {
            mvc.perform(multipart(PREVIEW_URL).file(file).with(req -> {
                req.setRemoteAddr("198.51.100.10");
                return req;
            })).andExpect(status().isOk());
        }

        mvc.perform(multipart(PREVIEW_URL).file(file).with(req -> {
                req.setRemoteAddr("198.51.100.10");
                return req;
            }))
            .andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.detail").value("Too many import requests. Please wait a moment."));
    }
}
