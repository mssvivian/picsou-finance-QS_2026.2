package com.picsou.service;

import com.picsou.dto.FinaryAccountMapping;
import com.picsou.dto.FinaryImportRequest;
import com.picsou.dto.FinaryMappingAction;
import com.picsou.dto.NewAccountDetails;
import com.picsou.finary.FinaryPersistenceHelper;
import com.picsou.model.AccountType;
import com.picsou.model.FamilyMember;
import com.picsou.repository.AccountRepository;
import com.picsou.repository.FamilyMemberRepository;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.when;

/**
 * Requisito RQ-CF-1 (ISO/IEC 25010, Confiabilidade/Recuperabilidade): se a gravação falhar no
 * meio da importação, nada fica gravado.
 *
 * <p>"Mock que falha" (Aula 13) dentro de um teste de integração: o banco (PostgreSQL real),
 * os repositórios e o gerenciador de transações são reais; só o {@link FinaryPersistenceHelper}
 * é substituído, para falhar de forma determinística ao gravar a 2ª conta.
 *
 * <p>Diferente de {@code FinaryImportServiceIT}, este teste roda <b>sem</b> a transação externa
 * do {@code @DataJpaTest} ({@code Propagation.NOT_SUPPORTED}). Assim o {@code @Transactional}
 * de {@code executeImport} é a transação de verdade e o rollback dele fica observável no banco.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(FinaryImportService.class)
@Testcontainers
@EnabledIf("dockerAvailable")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class FinaryImportRollbackIT {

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

    @Autowired private FinaryImportService service;
    @Autowired private AccountRepository accountRepository;
    @Autowired private FamilyMemberRepository memberRepository;

    @MockitoBean private FinaryPersistenceHelper persistenceHelper;

    private FamilyMember member;

    @BeforeEach
    void setUp() {
        member = memberRepository.save(FamilyMember.builder().displayName("Rollback").build());
    }

    @AfterEach
    void tearDown() {
        accountRepository.deleteAll(accountRepository.findAllByMemberIdOrderByCreatedAtAsc(member.getId()));
        memberRepository.deleteById(member.getId());
    }

    @Test
    void falhaAoGravarASegundaConta_desfazAPrimeiraContaJaCriada() throws IOException {
        when(persistenceHelper.importTransactions(argThat(a -> "Conta B".equals(a.getName())), any(), any()))
            .thenThrow(new IllegalStateException("falha simulada ao gravar transações"));
        String token = service.preview(twoAccountsFile(), member.getId()).fileToken();
        FinaryImportRequest req = new FinaryImportRequest(List.of(
            createNew("Conta A"), createNew("Conta B")), token);

        assertThatThrownBy(() -> service.executeImport(req, member.getId()))
            .isInstanceOf(IllegalStateException.class);

        // A "Conta A" foi salva antes da falha; com o rollback, não pode ter ficado no banco.
        assertThat(accountRepository.findAllByMemberIdOrderByCreatedAtAsc(member.getId())).isEmpty();
    }

    @Test
    void semFalha_asDuasContasSaoGravadas_controleNegativo() throws IOException {
        String token = service.preview(twoAccountsFile(), member.getId()).fileToken();

        service.executeImport(new FinaryImportRequest(List.of(
            createNew("Conta A"), createNew("Conta B")), token), member.getId());

        assertThat(accountRepository.findAllByMemberIdOrderByCreatedAtAsc(member.getId())).hasSize(2);
    }

    private static FinaryAccountMapping createNew(String name) {
        return new FinaryAccountMapping(null, name, "Checkings", FinaryMappingAction.CREATE_NEW, null,
            new NewAccountDetails(name, AccountType.CHECKING, "Banco", "EUR", null));
    }

    private static MockMultipartFile twoAccountsFile() throws IOException {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet s = wb.createSheet("Checkings");
            Row h = s.createRow(0);
            h.createCell(0).setCellValue("Name");
            h.createCell(1).setCellValue("Institution");
            h.createCell(2).setCellValue("Balance");
            h.createCell(3).setCellValue("Currency");
            String[] names = {"Conta A", "Conta B"};
            for (int i = 0; i < names.length; i++) {
                Row r = s.createRow(i + 1);
                r.createCell(0).setCellValue(names[i]);
                r.createCell(1).setCellValue("Banco");
                r.createCell(2).setCellValue(100 * (i + 1));
                r.createCell(3).setCellValue("EUR");
            }
            wb.write(out);
            return new MockMultipartFile("file", "finary.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", out.toByteArray());
        }
    }
}
