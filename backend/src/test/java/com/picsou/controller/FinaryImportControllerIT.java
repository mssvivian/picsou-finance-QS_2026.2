package com.picsou.controller;

import com.picsou.config.AccessKeyAuthFilter;
import com.picsou.config.JwtAuthenticationFilter;
import com.picsou.config.PersistentTokenAuthFilter;
import com.picsou.config.SetupFilter;
import com.picsou.dto.FinaryImportRequest;
import com.picsou.dto.FinaryImportResultResponse;
import com.picsou.dto.FinaryPreviewResponse;
import com.picsou.exception.ResourceNotFoundException;
import com.picsou.service.FinaryImportService;
import com.picsou.service.UserContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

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
 * Integração entre {@link FinaryImportController} e a pilha Spring MVC: binding de
 * multipart, negociação de Content-Type, (de)serialização JSON e o mapeamento de exceções
 * do {@code GlobalExceptionHandler} para códigos HTTP.
 *
 * <p>O serviço é substituído por mock: o alvo aqui é o contrato HTTP do endpoint, não a
 * lógica de importação (coberta por {@code FinaryImportServiceTest} e
 * {@code FinaryImportServiceIT}). Os filtros de autenticação são retirados do contexto;
 * a autorização é exercida no teste de sistema (E2E), que faz login de verdade.
 *
 * <p>Regressão da issue #2: o servidor só aceita {@code multipart/form-data} em
 * {@code /api/finary/preview}; qualquer outro Content-Type deve dar 415.
 */
@WebMvcTest(
    controllers = FinaryImportController.class,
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
@AutoConfigureMockMvc(addFilters = false)
class FinaryImportControllerIT {

    private static final long MEMBER_ID = 42L;
    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private FinaryImportService finaryImportService;

    @MockitoBean
    private UserContext userContext;

    /** {@code @EnableJpaAuditing} fica na classe principal e vaza para o slice web; sem JPA no slice, o contexto de mapeamento precisa ser simulado. */
    @MockitoBean
    private JpaMetamodelMappingContext jpaMetamodelMappingContext;

    @BeforeEach
    void setUp() {
        when(userContext.currentMemberId()).thenReturn(MEMBER_ID);
    }

    // ---- /api/finary/preview ------------------------------------------------------------

    @Test
    void preview_multipartUpload_returns200AndDelegatesFileWithMemberFromUserContext() throws Exception {
        when(finaryImportService.preview(any(), anyLong()))
            .thenReturn(new FinaryPreviewResponse(List.of(), List.of(), 3, "token-123", false, List.of()));
        MockMultipartFile file = new MockMultipartFile("file", "finary.xlsx", XLSX, new byte[]{1, 2, 3});

        mvc.perform(multipart("/api/finary/preview").file(file))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.fileToken").value("token-123"))
            .andExpect(jsonPath("$.totalTransactionCount").value(3));

        ArgumentCaptor<MultipartFile> captor = ArgumentCaptor.forClass(MultipartFile.class);
        verify(finaryImportService).preview(captor.capture(), eq(MEMBER_ID));
        assertThat(captor.getValue().getOriginalFilename()).isEqualTo("finary.xlsx");
        assertThat(captor.getValue().getBytes()).containsExactly(1, 2, 3);
    }

    @Test
    void preview_jsonContentType_returns415_issue2() throws Exception {
        mvc.perform(post("/api/finary/preview")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isUnsupportedMediaType());

        verify(finaryImportService, never()).preview(any(), anyLong());
    }

    @Test
    void preview_multipartWithoutFilePart_returns400() throws Exception {
        mvc.perform(multipart("/api/finary/preview").param("other", "x"))
            .andExpect(status().isBadRequest());

        verify(finaryImportService, never()).preview(any(), anyLong());
    }

    @Test
    void preview_invalidSpreadsheet_mapsIllegalArgumentTo400WithMessage() throws Exception {
        when(finaryImportService.preview(any(), anyLong()))
            .thenThrow(new IllegalArgumentException("That file isn't a valid Excel spreadsheet (.xlsx)."));
        MockMultipartFile file = new MockMultipartFile("file", "notes.txt", "text/plain", "hello".getBytes());

        mvc.perform(multipart("/api/finary/preview").file(file))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("That file isn't a valid Excel spreadsheet (.xlsx)."));
    }

    // ---- /api/finary/import -------------------------------------------------------------

    @Test
    void import_validJson_returns200WithCountersAndDeserializesRequest() throws Exception {
        when(finaryImportService.executeImport(any(), anyLong()))
            .thenReturn(new FinaryImportResultResponse(1, 0, 1, 4, 2, List.of()));
        String body = """
            {"fileToken":"tok","mappings":[
              {"finaryId":"checkings_conta","finaryName":"Conta","finaryCategory":"Checkings",
               "action":"CREATE_NEW",
               "newAccount":{"name":"Conta","type":"CHECKING","provider":"BNP","currency":"EUR","color":"#123456"}},
              {"finaryId":"savings_livret","finaryName":"Livret","finaryCategory":"Savings","action":"SKIP"}
            ]}""";

        mvc.perform(post("/api/finary/import").contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.accountsCreated").value(1))
            .andExpect(jsonPath("$.accountsSkipped").value(1))
            .andExpect(jsonPath("$.snapshotsCreated").value(4))
            .andExpect(jsonPath("$.transactionsImported").value(2));

        ArgumentCaptor<FinaryImportRequest> captor = ArgumentCaptor.forClass(FinaryImportRequest.class);
        verify(finaryImportService).executeImport(captor.capture(), eq(MEMBER_ID));
        FinaryImportRequest req = captor.getValue();
        assertThat(req.fileToken()).isEqualTo("tok");
        assertThat(req.mappings()).hasSize(2);
        assertThat(req.mappings().get(0).newAccount().name()).isEqualTo("Conta");
        assertThat(req.mappings().get(1).action().name()).isEqualTo("SKIP");
    }

    @Test
    void import_expiredToken_returns400WithServiceMessage() throws Exception {
        when(finaryImportService.executeImport(any(), anyLong()))
            .thenThrow(new IllegalArgumentException("Preview expired or invalid -- please re-upload the file"));

        mvc.perform(post("/api/finary/import")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"fileToken\":\"gone\",\"mappings\":[]}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("Preview expired or invalid -- please re-upload the file"));
    }

    @Test
    void import_unknownMember_returns404() throws Exception {
        when(finaryImportService.executeImport(any(), anyLong()))
            .thenThrow(new ResourceNotFoundException("Family member not found"));

        mvc.perform(post("/api/finary/import")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"fileToken\":\"tok\",\"mappings\":[]}"))
            .andExpect(status().isNotFound());
    }

    @Test
    void import_malformedJson_returns400WithoutCallingService() throws Exception {
        mvc.perform(post("/api/finary/import")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{not json"))
            .andExpect(status().isBadRequest());

        verify(finaryImportService, never()).executeImport(any(), anyLong());
    }
}
