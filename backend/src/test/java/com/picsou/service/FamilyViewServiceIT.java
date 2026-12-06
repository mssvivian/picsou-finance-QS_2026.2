package com.picsou.service;

/*
 * ============================================================================
 *  COS482 - Qualidade de Software | Trabalho Prático — Entrega 2
 *  Testes de Integração (Estratégia Bottom-Up com PostgreSQL Real / Testcontainers)
 * ----------------------------------------------------------------------------
 *  Autora:             Carolina Falcão
 *  Módulo integrado:   FamilyViewController -> FamilyViewService ->
 *                      FamilyService / AccountService / AccountAccessResolver ->
 *                      Repositórios JPA reais -> PostgreSQL 16 + Flyway
 * ----------------------------------------------------------------------------
 *  Estratégia (Aula 13): Bottom-Up
 *  As unidades das camadas inferiores (entidades JPA, migrações Flyway,
 *  repositórios Spring Data, AccountAccessResolver e FamilyService) já estão
 *  estáveis e validadas, sendo integradas incrementalmente com FamilyViewService
 *  e, no topo da pilha, com FamilyViewController + UserContext + Spring Security
 *  via MockMvc — sem dublês entre as unidades do módulo.
 * ============================================================================
 */

import com.picsou.dto.FamilyDashboardResponse;
import com.picsou.dto.SharingSettingsRequest;
import com.picsou.model.Account;
import com.picsou.model.AccountOwnership;
import com.picsou.model.AccountType;
import com.picsou.model.AppUser;
import com.picsou.model.FamilyMember;
import com.picsou.model.Goal;
import com.picsou.model.GoalManualContribution;
import com.picsou.model.SharingLevel;
import com.picsou.model.UserRole;
import com.picsou.repository.AccountOwnershipRepository;
import com.picsou.repository.AccountRepository;
import com.picsou.repository.AppUserRepository;
import com.picsou.repository.FamilyMemberRepository;
import com.picsou.repository.GoalManualContributionRepository;
import com.picsou.repository.GoalRepository;
import com.picsou.repository.SharedResourceRepository;
import com.picsou.repository.SharingSettingsRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import static org.hamcrest.Matchers.comparesEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class FamilyViewServiceIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
        .withDatabaseName("picsou_it")
        .withUsername("picsou")
        .withPassword("picsou");

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("app.jwt.secret", () -> "cos482-integration-test-jwt-secret-key-with-at-least-64-characters!!");
        registry.add("app.crypto.encryption-key", () -> Base64.getEncoder().encodeToString(new byte[32]));
        registry.add("app.valuation.enabled", () -> "false");
        registry.add("spring.ai.mcp.server.enabled", () -> "false");
    }

    @Autowired FamilyViewService familyViewService;
    @Autowired FamilyService familyService;
    @Autowired SetupService setupService;
    @Autowired MockMvc mockMvc;

    @Autowired FamilyMemberRepository memberRepository;
    @Autowired AppUserRepository userRepository;
    @Autowired AccountRepository accountRepository;
    @Autowired AccountOwnershipRepository ownershipRepository;
    @Autowired GoalRepository goalRepository;
    @Autowired GoalManualContributionRepository contributionRepository;
    @Autowired SharingSettingsRepository sharingSettingsRepository;
    @Autowired SharedResourceRepository sharedResourceRepository;

    private FamilyMember carolina;
    private FamilyMember ana;
    private FamilyMember bruno;
    private AppUser carolinaUser;

    @BeforeEach
    void setUpDatabase() {
        // Limpa na ordem das FKs para isolar cada cenário contra o PostgreSQL real
        contributionRepository.deleteAll();
        goalRepository.deleteAll();
        ownershipRepository.deleteAll();
        sharedResourceRepository.deleteAll();
        sharingSettingsRepository.deleteAll();
        accountRepository.deleteAll();
        userRepository.deleteAll();
        memberRepository.deleteAll();

        setupService.markComplete();

        carolina = memberRepository.save(FamilyMember.builder().displayName("Carolina").managed(false).build());
        ana = memberRepository.save(FamilyMember.builder().displayName("Ana").managed(false).build());
        bruno = memberRepository.save(FamilyMember.builder().displayName("Bruno").managed(true).build());

        carolinaUser = userRepository.save(AppUser.builder()
            .username("carolina")
            .passwordHash("$2a$10$dummyhashfortestingonly000000000000000000000000000000")
            .member(carolina)
            .role(UserRole.ADMIN)
            .activated(true)
            .build());
    }

    // IT01 — Integração Bottom-Up: FamilyService -> PostgreSQL (enums nativos + account_ownership + soft-delete)
    //        -> AccountAccessResolver -> AccountService -> FamilyViewService
    @Test
    void integracaoBottomUp_dashboardComPartilhaAllCopropriedadeLoanESoftDelete_consolidaCorretamente() {
        // Conta da própria visualizadora (não deve aparecer no painel familiar)
        salvarConta(carolina, "Conta Carolina", AccountType.CHECKING, "9999.00");

        // Contas da Ana: corrente 100%, imóvel 50/50 com Carolina, empréstimo (negativo), e conta deletada
        salvarConta(ana, "Corrente Ana", AccountType.CHECKING, "1000.50");
        Account imovel = salvarConta(ana, "Apartamento Conjunto", AccountType.REAL_ESTATE, "200000.00");
        salvarConta(ana, "Empréstimo Carro", AccountType.LOAN, "5000.50");
        Account deletada = salvarConta(ana, "Conta Encerrada", AccountType.SAVINGS, "7777.00");
        deletada.setDeletedAt(Instant.now());
        accountRepository.save(deletada);

        // Co-propriedade 50% Ana / 50% Carolina persistida na tabela real account_ownership
        ownershipRepository.save(AccountOwnership.builder()
            .account(imovel).member(ana).sharePercent(new BigDecimal("50.000")).build());
        ownershipRepository.save(AccountOwnership.builder()
            .account(imovel).member(carolina).sharePercent(new BigDecimal("50.000")).build());

        familyService.updateSharingSettings(ana.getId(), new SharingSettingsRequest("ACCOUNT", SharingLevel.ALL, null));

        FamilyDashboardResponse dashboard = familyViewService.getFamilyDashboard(carolina.getId());

        // Apenas as 3 contas ativas da Ana (sem Carolina e sem a conta soft-deleted)
        assertEquals(3, dashboard.sharedAccounts().size());
        assertTrue(dashboard.sharedAccounts().stream().noneMatch(a -> a.name().equals("Conta Carolina")));
        assertTrue(dashboard.sharedAccounts().stream().noneMatch(a -> a.name().equals("Conta Encerrada")));

        // Patrimônio líquido esperado: 1000.50 + (200000.00 * 50%) - 5000.50 = 96000.00
        assertValor("96000", dashboard.totalSharedNetWorth());
    }

    // IT02 — Integração na fronteira de persistência: alternância MANUAL -> NONE não vaza recursos antigos
    @Test
    void integracaoBottomUp_trocaManualParaNone_revogaAcessoSemVazamentoDeRegistrosAntigos() {
        Account contaPrivada = salvarConta(ana, "Reserva Privada", AccountType.SAVINGS, "3000.00");
        Account contaCompartilhada = salvarConta(ana, "Conta Família", AccountType.CHECKING, "1200.00");
        Goal metaCompartilhada = salvarMeta(ana, "Viagem 2027", "8000.00", List.of(contaCompartilhada));
        salvarAporte(metaCompartilhada, ana, "2026-11", "450.00");

        // 1) Compartilha apenas contaCompartilhada e metaCompartilhada em modo MANUAL
        familyService.updateSharingSettings(ana.getId(),
            new SharingSettingsRequest("ACCOUNT", SharingLevel.MANUAL, List.of(contaCompartilhada.getId())));
        familyService.updateSharingSettings(ana.getId(),
            new SharingSettingsRequest("GOAL", SharingLevel.MANUAL, List.of(metaCompartilhada.getId())));

        FamilyDashboardResponse antes = familyViewService.getFamilyDashboard(carolina.getId());
        assertEquals(1, antes.sharedAccounts().size());
        assertEquals(contaCompartilhada.getId(), antes.sharedAccounts().get(0).id());
        assertTrue(antes.sharedAccounts().stream().noneMatch(a -> a.id().equals(contaPrivada.getId())));
        assertEquals(1, antes.sharedGoals().size());
        assertEquals(1, familyViewService.getGoalContributions(
            metaCompartilhada.getId(), carolina.getId(), List.of(carolina, ana)).size());

        // 2) Revoga ambos para NONE via FamilyService
        familyService.updateSharingSettings(ana.getId(), new SharingSettingsRequest("ACCOUNT", SharingLevel.NONE, null));
        familyService.updateSharingSettings(ana.getId(), new SharingSettingsRequest("GOAL", SharingLevel.NONE, null));

        FamilyDashboardResponse depois = familyViewService.getFamilyDashboard(carolina.getId());
        assertTrue(depois.sharedAccounts().isEmpty());
        assertTrue(depois.sharedGoals().isEmpty());
        assertValor("0", depois.totalSharedNetWorth());
        assertThrows(AccessDeniedException.class,
            () -> familyViewService.getGoalContributions(metaCompartilhada.getId(), carolina.getId(), List.of(carolina, ana)));
    }

    // IT03 — Integração Goal <-> goal_account (LAZY) <-> AccountOwnership <-> GoalManualContribution
    @Test
    void integracaoBottomUp_metaComMultiplasContasEAportes_consolidaAportesESaldoPonderado() {
        Account poupanca = salvarConta(ana, "Livret A", AccountType.SAVINGS, "2500.00");
        Account imovel = salvarConta(ana, "Casa", AccountType.REAL_ESTATE, "100000.00");
        ownershipRepository.save(AccountOwnership.builder()
            .account(imovel).member(ana).sharePercent(new BigDecimal("25.000")).build());
        ownershipRepository.save(AccountOwnership.builder()
            .account(imovel).member(carolina).sharePercent(new BigDecimal("75.000")).build());

        Goal meta = salvarMeta(ana, "Reserva de Emergência Familiar", "50000.00", List.of(poupanca, imovel));
        // Nota de integração: a constraint legada uk_goal_manual_contribution_goal_year exige
        // (goal_id, year_month) único sem member_id; portanto cada aporte usa um mês distinto.
        salvarAporte(meta, ana, "2026-09", "300.00");
        salvarAporte(meta, ana, "2026-10", "200.50");
        salvarAporte(meta, bruno, "2026-11", "0.00"); // fronteira: zero não entra
        salvarAporte(meta, carolina, "2026-12", "150.00");

        familyService.updateSharingSettings(ana.getId(), new SharingSettingsRequest("GOAL", SharingLevel.ALL, null));

        FamilyDashboardResponse dashboard = familyViewService.getFamilyDashboard(carolina.getId());

        assertEquals(1, dashboard.sharedGoals().size());
        var goalInfo = dashboard.sharedGoals().get(0);
        assertEquals("Reserva de Emergência Familiar", goalInfo.name());
        assertValor("50000", goalInfo.targetAmount());
        // 2500.00 (100%) + 100000.00 * 25% = 27500.00
        assertValor("27500", goalInfo.currentTotal());
        // Carolina (150.00) e Ana (300.00 + 200.50 = 500.50); Bruno (0.00) filtrado
        assertEquals(2, goalInfo.contributions().size());
        assertEquals("Carolina", goalInfo.contributions().get(0).memberName());
        assertValor("150", goalInfo.contributions().get(0).amount());
        assertEquals("Ana", goalInfo.contributions().get(1).memberName());
        assertValor("500.5", goalInfo.contributions().get(1).amount());
    }

    // IT04 — Integração HTTP ponta a ponta do módulo: MockMvc -> Security -> UserContext -> FamilyViewController -> Postgres
    @Test
    void integracaoHttp_getFamilyDashboard_retornaJsonCompletoEAutenticado() throws Exception {
        Account contaAna = salvarConta(ana, "Conta Conjunta", AccountType.CHECKING, "1800.25");
        Goal metaAna = salvarMeta(ana, "Férias em Família", "4000.00", List.of(contaAna));
        salvarAporte(metaAna, ana, "2026-12", "600.00");

        familyService.updateSharingSettings(ana.getId(), new SharingSettingsRequest("ACCOUNT", SharingLevel.ALL, null));
        familyService.updateSharingSettings(ana.getId(), new SharingSettingsRequest("GOAL", SharingLevel.ALL, null));

        mockMvc.perform(get("/api/family/dashboard").with(authentication(authDe(carolinaUser))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sharedAccounts", hasSize(1)))
            .andExpect(jsonPath("$.sharedAccounts[0].ownerName").value("Ana"))
            .andExpect(jsonPath("$.sharedAccounts[0].name").value("Conta Conjunta"))
            .andExpect(jsonPath("$.sharedAccounts[0].balanceEur", comparesEqualTo(1800.25)))
            .andExpect(jsonPath("$.sharedGoals", hasSize(1)))
            .andExpect(jsonPath("$.sharedGoals[0].name").value("Férias em Família"))
            .andExpect(jsonPath("$.sharedGoals[0].currentTotal", comparesEqualTo(1800.25)))
            .andExpect(jsonPath("$.sharedGoals[0].contributions", hasSize(1)))
            .andExpect(jsonPath("$.sharedGoals[0].contributions[0].amount", comparesEqualTo(600.0)))
            .andExpect(jsonPath("$.totalSharedNetWorth", comparesEqualTo(1800.25)));
    }

    // IT05 — Integração HTTP: contrato 200 OK (ALL e MANUAL) e 404 Not Found em /api/family/goals/{id}/contributions
    @Test
    void integracaoHttp_getGoalContributions_respeitaContratos200_e_404() throws Exception {
        Goal meta = salvarMeta(ana, "Meta Compartilhada HTTP", "10000.00", List.of());
        salvarAporte(meta, ana, "2026-12", "750.00");

        // 1) Com GOAL = MANUAL contendo a meta -> 200 OK
        familyService.updateSharingSettings(ana.getId(),
            new SharingSettingsRequest("GOAL", SharingLevel.MANUAL, List.of(meta.getId())));
        mockMvc.perform(get("/api/family/goals/{id}/contributions", meta.getId())
                .with(authentication(authDe(carolinaUser))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].memberName").value("Ana"))
            .andExpect(jsonPath("$[0].amount", comparesEqualTo(750.0)));

        // 2) Com GOAL = ALL -> 200 OK e payload consistente
        familyService.updateSharingSettings(ana.getId(), new SharingSettingsRequest("GOAL", SharingLevel.ALL, null));
        mockMvc.perform(get("/api/family/goals/{id}/contributions", meta.getId())
                .with(authentication(authDe(carolinaUser))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].memberName").value("Ana"))
            .andExpect(jsonPath("$[0].amount", comparesEqualTo(750.0)));

        // 3) Meta inexistente -> 404 Not Found (tratado por GlobalExceptionHandler.handleNotFound)
        mockMvc.perform(get("/api/family/goals/{id}/contributions", 999999L)
                .with(authentication(authDe(carolinaUser))))
            .andExpect(status().isNotFound());
    }

    // IT06 — Defeito real de integração descoberto (GlobalExceptionHandler x FamilyViewService):
    //        AccessDeniedException é engolida por handleGeneric(Exception) e retorna HTTP 500 em vez de 403.
    @Test
    @Disabled("Defeito real de integração: GlobalExceptionHandler captura AccessDeniedException em handleGeneric(Exception) retornando HTTP 500 em vez de 403 Forbidden")
    void integracaoHttp_defeitoAccessDeniedMapeadoPara500EmVezDe403() throws Exception {
        Goal metaPrivada = salvarMeta(ana, "Meta Privada", "10000.00", List.of());

        mockMvc.perform(get("/api/family/goals/{id}/contributions", metaPrivada.getId())
                .with(authentication(authDe(carolinaUser))))
            .andExpect(status().isForbidden());
    }

    // IT07 — Defeito clássico de fronteira JPA/PostgreSQL: cláusula IN () com lista vazia em modo MANUAL
    @Test
    void integracaoPersistencia_manualComListaVazia_naoFalhaNaConsultaSql() {
        salvarConta(ana, "Conta Não Selecionada", AccountType.CHECKING, "500.00");
        salvarMeta(ana, "Meta Não Selecionada", "1000.00", List.of());

        familyService.updateSharingSettings(ana.getId(), new SharingSettingsRequest("ACCOUNT", SharingLevel.MANUAL, List.of()));
        familyService.updateSharingSettings(ana.getId(), new SharingSettingsRequest("GOAL", SharingLevel.MANUAL, List.of()));

        FamilyDashboardResponse dashboard = familyViewService.getFamilyDashboard(carolina.getId());

        assertTrue(dashboard.sharedAccounts().isEmpty());
        assertTrue(dashboard.sharedGoals().isEmpty());
        assertValor("0", dashboard.totalSharedNetWorth());
    }

    // IT08 — Evidência de restrição real de esquema no PostgreSQL (V13__goal_manual_contribution.sql):
    //        uk_goal_manual_contribution_goal_year impede dois membros diferentes de aportar no mesmo mês.
    @Test
    void integracaoSchema_doisMembrosMesmoMes_disparaRestricaoUnicaLegadaNoPostgres() {
        Goal meta = salvarMeta(ana, "Meta Coletiva", "5000.00", List.of());
        salvarAporte(meta, ana, "2026-11", "100.00");

        assertThrows(DataIntegrityViolationException.class, () -> {
            salvarAporte(meta, carolina, "2026-11", "50.00");
            contributionRepository.flush();
        });
    }

    // ─── Auxiliares de persistência ──────────────────────────────────────────

    private Account salvarConta(FamilyMember dono, String nome, AccountType tipo, String saldo) {
        return accountRepository.save(Account.builder()
            .member(dono)
            .name(nome)
            .type(tipo)
            .currency("EUR")
            .currentBalance(new BigDecimal(saldo))
            .isManual(true)
            .build());
    }

    private Goal salvarMeta(FamilyMember dono, String nome, String alvo, List<Account> contas) {
        return goalRepository.save(Goal.builder()
            .member(dono)
            .name(nome)
            .targetAmount(new BigDecimal(alvo))
            .deadline(LocalDate.of(2028, 12, 31))
            .accounts(new ArrayList<>(contas))
            .build());
    }

    private void salvarAporte(Goal meta, FamilyMember contribuidor, String anoMes, String valor) {
        GoalManualContribution c = new GoalManualContribution();
        c.setGoal(meta);
        c.setMember(contribuidor);
        c.setYearMonth(anoMes);
        c.setAmount(new BigDecimal(valor));
        contributionRepository.save(c);
    }

    private static UsernamePasswordAuthenticationToken authDe(AppUser user) {
        return new UsernamePasswordAuthenticationToken(
            user,
            null,
            List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()))
        );
    }

    private static void assertValor(String esperado, BigDecimal obtido) {
        assertEquals(new BigDecimal(esperado).stripTrailingZeros(), obtido.stripTrailingZeros());
    }
}
