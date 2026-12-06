package com.picsou.service;

/*
 * ============================================================================
 *  COS482 - Qualidade de Software | Trabalho Prático (Entregas 1 e 2)
 *  Testes Unitários com Isolamento por Dublês + Técnicas Funcional,
 *  Estrutural (Todas-Arestas) e Baseada em Defeitos (Teste de Mutação - PIT)
 * ----------------------------------------------------------------------------
 *  Autora:            Carolina Falcão
 *  Classe sob teste:  backend/src/main/java/com/picsou/service/FamilyViewService.java
 * ----------------------------------------------------------------------------
 *  Complexidade Ciclomática (McCabe):
 *
 *  Método                                              P    V(G)
 *  --------------------------------------------------  ---  ----
 *  FamilyViewService(...)  (construtor)                 0     1
 *  getFamilyDashboard(Long)                            13    14
 *  getGoalContributions(Long, Long, List)               4     5
 *  isGoalVisibleTo(Goal, Long)  (privado)               3     4
 *  --------------------------------------------------  ---  ----
 *  Total da classe (WMC)                                     24
 * ----------------------------------------------------------------------------
 *  Taxonomia de Dublês aplicada (Aulas 12–14):
 *  - Stub:  dependências configuradas com when(...).thenReturn(...) para
 *           controlar entradas indiretas e caminhos de execução.
 *  - Mock:  dependências verificadas com verify(...), verifyNoInteractions(...)
 *           e ArgumentCaptor para validar protocolo/interações comportamentais.
 *  - Dummy: objetos passados apenas para satisfazer assinatura de método
 *           (ex.: lista DUMMY_MEMBERS em cenários de exceção imediata).
 *  - Spy:   encapsulamento de instância real (spy(...)) para observar chamadas
 *           preservando comportamento real do objeto de domínio.
 * ============================================================================
 */

import com.picsou.dto.ContributionBreakdownResponse;
import com.picsou.dto.FamilyDashboardResponse;
import com.picsou.dto.FamilyDashboardResponse.ContributionInfo;
import com.picsou.dto.FamilyDashboardResponse.SharedAccountInfo;
import com.picsou.dto.FamilyDashboardResponse.SharedGoalInfo;
import com.picsou.exception.ResourceNotFoundException;
import com.picsou.model.Account;
import com.picsou.model.AccountType;
import com.picsou.model.FamilyMember;
import com.picsou.model.Goal;
import com.picsou.model.GoalManualContribution;
import com.picsou.model.SharedResource;
import com.picsou.model.SharingLevel;
import com.picsou.model.SharingSettings;
import com.picsou.repository.AccountRepository;
import com.picsou.repository.FamilyMemberRepository;
import com.picsou.repository.GoalManualContributionRepository;
import com.picsou.repository.GoalRepository;
import com.picsou.repository.SharedResourceRepository;
import com.picsou.repository.SharingSettingsRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FamilyViewServiceTest {

    private static final Long VIEWER_ID = 1L;
    private static final Long ANA_ID = 2L;
    private static final Long BRUNO_ID = 3L;
    private static final Long META_ID = 20L;

    private final FamilyMember viewer = membro(VIEWER_ID, "Carolina"); // quem está vendo o painel
    private final FamilyMember ana = membro(ANA_ID, "Ana");
    private final FamilyMember bruno = membro(BRUNO_ID, "Bruno");

    // Dublê do tipo Dummy: usado apenas para preencher assinatura de método quando
    // a execução falha antes de consultar o parâmetro (não é lido nem verificado).
    private final List<FamilyMember> dummyMembers = List.of(membro(999L, "Dummy"));

    // Dublês gerenciados pelo Mockito: atuam como Stub (when/thenReturn) e/ou
    // Mock (verify/verifyNoInteractions/ArgumentCaptor) conforme o objetivo de cada teste.
    @Mock FamilyMemberRepository memberRepository;
    @Mock SharingSettingsRepository sharingSettingsRepository;
    @Mock SharedResourceRepository sharedResourceRepository;
    @Mock AccountRepository accountRepository;
    @Mock GoalRepository goalRepository;
    @Mock AccountService accountService;
    @Mock GoalManualContributionRepository contributionRepository;
    @Mock AccountAccessResolver accessResolver;

    @InjectMocks FamilyViewService service; // SUT (System Under Test) com injeção por construtor

    // =========================================================================
    //  getFamilyDashboard
    // =========================================================================

    // T01 - sem membros na família -> painel vazio e patrimônio zero (Stub + Mock)
    @Test
    void dashboard_semMembros_retornaVazioETotalZero() {
        when(memberRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of());

        FamilyDashboardResponse painel = service.getFamilyDashboard(VIEWER_ID);

        assertTrue(painel.sharedAccounts().isEmpty());
        assertTrue(painel.sharedGoals().isEmpty());
        assertValor("0", painel.totalSharedNetWorth());
        verifyNoInteractions(sharingSettingsRepository);
    }

    // T02 - só existe o próprio visualizador -> ele é ignorado (Stub + Mock)
    @Test
    void dashboard_apenasVisualizador_ignoraOProprioMembro() {
        when(memberRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of(viewer));

        FamilyDashboardResponse painel = service.getFamilyDashboard(VIEWER_ID);

        assertTrue(painel.sharedAccounts().isEmpty());
        assertTrue(painel.sharedGoals().isEmpty());
        verifyNoInteractions(sharingSettingsRepository);
    }

    // T03 - membro sem configuração de compartilhamento -> nada aparece (Tabela de Decisão: null/null)
    @Test
    void dashboard_membroSemConfiguracao_naoCompartilhaNada() {
        when(memberRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of(viewer, ana));
        compartilhamento(ANA_ID, null, null);

        FamilyDashboardResponse painel = service.getFamilyDashboard(VIEWER_ID);

        assertTrue(painel.sharedAccounts().isEmpty());
        assertTrue(painel.sharedGoals().isEmpty());
        verifyNoInteractions(accountRepository, goalRepository);
    }

    // T04 - contas com nível NONE -> contas não são buscadas (Tabela de Decisão: NONE)
    @Test
    void dashboard_contasComNivelNone_naoBuscaContas() {
        when(memberRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of(viewer, ana));
        compartilhamento(ANA_ID, SharingLevel.NONE, null);

        FamilyDashboardResponse painel = service.getFamilyDashboard(VIEWER_ID);

        assertTrue(painel.sharedAccounts().isEmpty());
        verifyNoInteractions(accountRepository, sharedResourceRepository);
    }

    // T05 - nível ALL mas o membro não tem contas -> patrimônio zero (AVL: 0 contas)
    @Test
    void dashboard_contasNivelAllListaVazia_totalZero() {
        when(memberRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of(viewer, ana));
        compartilhamento(ANA_ID, SharingLevel.ALL, null);
        when(accountRepository.findAllByMemberIdOrderByCreatedAtAsc(ANA_ID)).thenReturn(List.of());

        FamilyDashboardResponse painel = service.getFamilyDashboard(VIEWER_ID);

        assertTrue(painel.sharedAccounts().isEmpty());
        assertValor("0", painel.totalSharedNetWorth());
    }

    // T06 - nível ALL -> retorna todas as contas com todos os campos do DTO verificados
    // (Entrega 2: asserções fortalecidas em name, currency e currentBalance matam mutantes
    // NonVoidMethodCallMutator nas linhas 101, 103 e 104 do PITest)
    @Test
    void dashboard_contasNivelAll_retornaTodasAsContasComCamposCompletos() {
        Account corrente = conta(10L, "Conta Corrente Ana", AccountType.CHECKING, "EUR", "1000.00");
        Account poupanca = conta(11L, "Poupança USD", AccountType.SAVINGS, "USD", "550.00");
        when(memberRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of(viewer, ana));
        compartilhamento(ANA_ID, SharingLevel.ALL, null);
        when(accountRepository.findAllByMemberIdOrderByCreatedAtAsc(ANA_ID)).thenReturn(List.of(corrente, poupanca));
        when(accessResolver.sharesFor(any(), eq(ANA_ID))).thenReturn(Map.of(10L, cota("100"), 11L, cota("100")));
        when(accountService.signedLiveBalanceEur(corrente)).thenReturn(new BigDecimal("1000"));
        when(accountService.signedLiveBalanceEur(poupanca)).thenReturn(new BigDecimal("500"));

        FamilyDashboardResponse painel = service.getFamilyDashboard(VIEWER_ID);
        List<SharedAccountInfo> contas = painel.sharedAccounts();

        assertEquals(2, contas.size());
        SharedAccountInfo primeira = contas.get(0);
        assertEquals(10L, primeira.id());
        assertEquals("Ana", primeira.ownerName());
        assertEquals("Conta Corrente Ana", primeira.name());
        assertEquals("CHECKING", primeira.type());
        assertEquals("EUR", primeira.currency());
        assertValor("1000", primeira.balance());
        assertValor("1000", primeira.balanceEur());

        SharedAccountInfo segunda = contas.get(1);
        assertEquals(11L, segunda.id());
        assertEquals("Poupança USD", segunda.name());
        assertEquals("SAVINGS", segunda.type());
        assertEquals("USD", segunda.currency());
        assertValor("550", segunda.balance());
        assertValor("500", segunda.balanceEur());

        assertValor("1500", painel.totalSharedNetWorth());
        verify(sharedResourceRepository, never()).findAllByOwnerMemberIdAndResourceType(any(), any());
    }

    // T07 - nível MANUAL -> retorna só as contas marcadas como compartilhadas (Stub + Mock)
    @Test
    void dashboard_contasNivelManual_retornaSoAsCompartilhadas() {
        Account compartilhada = conta(10L, AccountType.CHECKING);
        when(memberRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of(viewer, ana));
        compartilhamento(ANA_ID, SharingLevel.MANUAL, null);
        when(sharedResourceRepository.findAllByOwnerMemberIdAndResourceType(ANA_ID, "ACCOUNT"))
            .thenReturn(List.of(recursoCompartilhado(10L)));
        when(accountRepository.findByIdInAndMemberId(List.of(10L), ANA_ID)).thenReturn(List.of(compartilhada));

        List<SharedAccountInfo> contas = service.getFamilyDashboard(VIEWER_ID).sharedAccounts();

        assertEquals(1, contas.size());
        assertEquals(10L, contas.get(0).id());
        verify(accountRepository, never()).findAllByMemberIdOrderByCreatedAtAsc(any());
    }

    // T08 - conta com cota de 50% -> conta só metade do saldo (PE: cota parcial)
    @Test
    void dashboard_contaComCotaDe50_pesaMetadeDoSaldo() {
        Account imovel = conta(10L, AccountType.REAL_ESTATE);
        when(memberRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of(viewer, ana));
        compartilhamento(ANA_ID, SharingLevel.ALL, null);
        when(accountRepository.findAllByMemberIdOrderByCreatedAtAsc(ANA_ID)).thenReturn(List.of(imovel));
        when(accessResolver.sharesFor(any(), eq(ANA_ID))).thenReturn(Map.of(10L, cota("50")));
        when(accountService.signedLiveBalanceEur(imovel)).thenReturn(new BigDecimal("1000"));

        FamilyDashboardResponse painel = service.getFamilyDashboard(VIEWER_ID);

        assertValor("500", painel.sharedAccounts().get(0).balanceEur());
    }

    // T09 - conta sem cota definida no mapa (null) -> saldo ponderado vira zero (PE: ausente)
    @Test
    void dashboard_contaSemCotaNoMapa_saldoZero() {
        Account corrente = conta(10L, AccountType.CHECKING);
        when(memberRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of(viewer, ana));
        compartilhamento(ANA_ID, SharingLevel.ALL, null);
        when(accountRepository.findAllByMemberIdOrderByCreatedAtAsc(ANA_ID)).thenReturn(List.of(corrente));
        when(accessResolver.sharesFor(any(), eq(ANA_ID))).thenReturn(Map.of());
        when(accountService.signedLiveBalanceEur(corrente)).thenReturn(new BigDecimal("1000"));

        FamilyDashboardResponse painel = service.getFamilyDashboard(VIEWER_ID);

        assertValor("0", painel.sharedAccounts().get(0).balanceEur());
    }

    // T10 - conta LOAN diminui o patrimônio líquido compartilhado
    @Test
    void dashboard_contaLoan_reduzPatrimonio() {
        Account corrente = conta(10L, AccountType.CHECKING);
        Account emprestimo = conta(11L, AccountType.LOAN);
        when(memberRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of(viewer, ana));
        compartilhamento(ANA_ID, SharingLevel.ALL, null);
        when(accountRepository.findAllByMemberIdOrderByCreatedAtAsc(ANA_ID)).thenReturn(List.of(corrente, emprestimo));
        when(accessResolver.sharesFor(any(), eq(ANA_ID))).thenReturn(Map.of(10L, cota("100"), 11L, cota("100")));
        when(accountService.signedLiveBalanceEur(corrente)).thenReturn(new BigDecimal("1000"));
        when(accountService.signedLiveBalanceEur(emprestimo)).thenReturn(new BigDecimal("-300"));

        FamilyDashboardResponse painel = service.getFamilyDashboard(VIEWER_ID);

        assertValor("700", painel.totalSharedNetWorth());
    }

    // T11 - metas com nível NONE -> metas não são buscadas (Tabela de Decisão: NONE)
    @Test
    void dashboard_metasComNivelNone_naoBuscaMetas() {
        when(memberRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of(viewer, ana));
        compartilhamento(ANA_ID, null, SharingLevel.NONE);

        FamilyDashboardResponse painel = service.getFamilyDashboard(VIEWER_ID);

        assertTrue(painel.sharedGoals().isEmpty());
        verifyNoInteractions(goalRepository, sharedResourceRepository);
    }

    // T12 - metas com nível ALL mas o membro não tem metas (AVL: 0 metas)
    @Test
    void dashboard_metasNivelAllListaVazia_semMetas() {
        when(memberRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of(viewer, ana));
        compartilhamento(ANA_ID, null, SharingLevel.ALL);
        when(goalRepository.findAllByMemberIdOrderByCreatedAtAsc(ANA_ID)).thenReturn(List.of());

        FamilyDashboardResponse painel = service.getFamilyDashboard(VIEWER_ID);

        assertTrue(painel.sharedGoals().isEmpty());
        verifyNoInteractions(contributionRepository);
    }

    // T13 - meta ALL -> soma o saldo das contas da meta, verifica todos os campos do DTO
    // e garante que o conjunto exato de contas vinculadas é enviado ao accessResolver.sharesFor
    // (Entrega 2: asserções em name e targetAmount + matcher exato do Set matam mutantes
    // NonVoidMethodCallMutator nas linhas 131, 159 e 160 do PITest)
    @Test
    void dashboard_metaNivelAll_somaSaldoDasContasEAportesComCamposCompletos() {
        Account corrente = conta(10L, AccountType.CHECKING);
        Account poupanca = conta(11L, AccountType.SAVINGS);
        Goal reserva = meta(META_ID, ana, "Reserva Familiar", "5000", corrente, poupanca);
        when(memberRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of(viewer, ana));
        compartilhamento(ANA_ID, null, SharingLevel.ALL);
        when(goalRepository.findAllByMemberIdOrderByCreatedAtAsc(ANA_ID)).thenReturn(List.of(reserva));
        when(accessResolver.sharesFor(eq(Set.of(corrente, poupanca)), eq(ANA_ID)))
            .thenReturn(Map.of(10L, cota("100"), 11L, cota("100")));
        when(accountService.signedLiveBalanceEur(corrente)).thenReturn(new BigDecimal("1000"));
        when(accountService.signedLiveBalanceEur(poupanca)).thenReturn(new BigDecimal("500"));
        when(contributionRepository.findByGoalIdAndMemberId(META_ID, VIEWER_ID)).thenReturn(List.of());
        when(contributionRepository.findByGoalIdAndMemberId(META_ID, ANA_ID)).thenReturn(List.of(aporte("200")));

        SharedGoalInfo metaInfo = service.getFamilyDashboard(VIEWER_ID).sharedGoals().get(0);

        assertEquals(META_ID, metaInfo.id());
        assertEquals("Ana", metaInfo.ownerName());
        assertEquals("Reserva Familiar", metaInfo.name());
        assertValor("5000", metaInfo.targetAmount());
        assertValor("1500", metaInfo.currentTotal());
        assertEquals(1, metaInfo.contributions().size());
        assertEquals("Ana", metaInfo.contributions().get(0).memberName());
        assertValor("200", metaInfo.contributions().get(0).amount());
    }

    // T14 - metas com nível MANUAL -> busca só as metas compartilhadas (Stub + Mock)
    @Test
    void dashboard_metaNivelManual_buscaPorIds() {
        when(memberRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of(viewer, ana));
        compartilhamento(ANA_ID, null, SharingLevel.MANUAL);
        when(sharedResourceRepository.findAllByOwnerMemberIdAndResourceType(ANA_ID, "GOAL"))
            .thenReturn(List.of(recursoCompartilhado(META_ID)));
        when(goalRepository.findByIdInAndMemberId(List.of(META_ID), ANA_ID)).thenReturn(List.of(meta(META_ID, ana)));

        List<SharedGoalInfo> metas = service.getFamilyDashboard(VIEWER_ID).sharedGoals();

        assertEquals(1, metas.size());
        assertEquals(META_ID, metas.get(0).id());
        verify(goalRepository, never()).findAllByMemberIdOrderByCreatedAtAsc(any());
    }

    // T15 - aportes no limite (-0.01, 0.00, 0.01) -> só o estritamente positivo entra (AVL)
    @Test
    void dashboard_aporteNoLimite_soPositivoEntra() {
        when(memberRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of(viewer, ana, bruno));
        compartilhamento(ANA_ID, null, SharingLevel.ALL);
        compartilhamento(BRUNO_ID, null, null);
        when(goalRepository.findAllByMemberIdOrderByCreatedAtAsc(ANA_ID)).thenReturn(List.of(meta(META_ID, ana)));
        when(contributionRepository.findByGoalIdAndMemberId(META_ID, VIEWER_ID)).thenReturn(List.of(aporte("-0.01")));
        when(contributionRepository.findByGoalIdAndMemberId(META_ID, ANA_ID)).thenReturn(List.of(aporte("0.00")));
        when(contributionRepository.findByGoalIdAndMemberId(META_ID, BRUNO_ID)).thenReturn(List.of(aporte("0.01")));

        List<ContributionInfo> aportes = service.getFamilyDashboard(VIEWER_ID).sharedGoals().get(0).contributions();

        assertEquals(1, aportes.size());
        assertEquals("Bruno", aportes.get(0).memberName());
        assertValor("0.01", aportes.get(0).amount());
    }

    // T16 - meta sem contas vinculadas -> total atual zero (AVL: 0 contas na meta)
    @Test
    void dashboard_metaSemContas_currentTotalZero() {
        when(memberRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of(viewer, ana));
        compartilhamento(ANA_ID, null, SharingLevel.ALL);
        when(goalRepository.findAllByMemberIdOrderByCreatedAtAsc(ANA_ID)).thenReturn(List.of(meta(META_ID, ana)));

        FamilyDashboardResponse painel = service.getFamilyDashboard(VIEWER_ID);

        assertValor("0", painel.sharedGoals().get(0).currentTotal());
    }

    // T17 - vários membros -> mantém a ordem cronológica e ignora o visualizador
    @Test
    void dashboard_variosMembros_respeitaOrdemEIgnoraVisualizador() {
        when(memberRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of(viewer, ana, bruno));
        compartilhamento(ANA_ID, SharingLevel.ALL, null);
        compartilhamento(BRUNO_ID, SharingLevel.ALL, null);
        when(accountRepository.findAllByMemberIdOrderByCreatedAtAsc(ANA_ID))
            .thenReturn(List.of(conta(10L, AccountType.CHECKING)));
        when(accountRepository.findAllByMemberIdOrderByCreatedAtAsc(BRUNO_ID))
            .thenReturn(List.of(conta(30L, AccountType.CHECKING)));

        List<String> donos = service.getFamilyDashboard(VIEWER_ID).sharedAccounts().stream()
            .map(SharedAccountInfo::ownerName).toList();

        assertEquals(List.of("Ana", "Bruno"), donos);
    }

    // T18 - metas não entram no patrimônio líquido compartilhado
    @Test
    void dashboard_metasNaoEntramNoPatrimonio() {
        Account corrente = conta(10L, AccountType.CHECKING);
        Account poupanca = conta(11L, AccountType.SAVINGS);
        when(memberRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of(viewer, ana));
        compartilhamento(ANA_ID, SharingLevel.ALL, SharingLevel.ALL);
        when(accountRepository.findAllByMemberIdOrderByCreatedAtAsc(ANA_ID)).thenReturn(List.of(corrente));
        when(goalRepository.findAllByMemberIdOrderByCreatedAtAsc(ANA_ID)).thenReturn(List.of(meta(META_ID, ana, poupanca)));
        when(accessResolver.sharesFor(any(), eq(ANA_ID))).thenReturn(Map.of(10L, cota("100"), 11L, cota("100")));
        when(accountService.signedLiveBalanceEur(corrente)).thenReturn(new BigDecimal("100"));
        when(accountService.signedLiveBalanceEur(poupanca)).thenReturn(new BigDecimal("500"));

        FamilyDashboardResponse painel = service.getFamilyDashboard(VIEWER_ID);

        assertValor("100", painel.totalSharedNetWorth());
    }

    // T19 - cotas buscadas em lote (1 vez para contas e 1 vez para metas com deduplicação)
    // (Entrega 2: Mock com ArgumentCaptor comprova que goalAccounts contém {c1, c2, c3} sem duplicar c2)
    @Test
    @SuppressWarnings("unchecked")
    void dashboard_sharesForChamadoEmLoteComContasDeMetasDeduplicadas() {
        Account c1 = conta(10L, AccountType.CHECKING);
        Account c2 = conta(11L, AccountType.SAVINGS);
        Account c3 = conta(12L, AccountType.PEA);
        when(memberRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of(viewer, ana));
        compartilhamento(ANA_ID, SharingLevel.ALL, SharingLevel.ALL);
        when(accountRepository.findAllByMemberIdOrderByCreatedAtAsc(ANA_ID)).thenReturn(List.of(c1, c2, c3));
        when(goalRepository.findAllByMemberIdOrderByCreatedAtAsc(ANA_ID))
            .thenReturn(List.of(meta(20L, ana, c1, c2), meta(21L, ana, c2, c3)));

        service.getFamilyDashboard(VIEWER_ID);

        ArgumentCaptor<Collection<Account>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(accessResolver, times(2)).sharesFor(captor.capture(), eq(ANA_ID));
        List<Collection<Account>> chamadas = captor.getAllValues();
        assertEquals(List.of(c1, c2, c3), chamadas.get(0));
        assertEquals(Set.of(c1, c2, c3), chamadas.get(1));
    }

    // T30 (Entrega 2 - AVL em cota de propriedade [0, 100]) -> testa fronteiras 0%, 0.01%, 99.99%, 100%
    @Test
    void dashboard_contasNosLimitesDeCota_calculaPonderacaoExata() {
        Account aZero = conta(10L, AccountType.CHECKING);
        Account aMinPos = conta(11L, AccountType.CHECKING);
        Account aQuaseFull = conta(12L, AccountType.CHECKING);
        Account aFull = conta(13L, AccountType.CHECKING);
        when(memberRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of(viewer, ana));
        compartilhamento(ANA_ID, SharingLevel.ALL, null);
        when(accountRepository.findAllByMemberIdOrderByCreatedAtAsc(ANA_ID))
            .thenReturn(List.of(aZero, aMinPos, aQuaseFull, aFull));
        when(accessResolver.sharesFor(any(), eq(ANA_ID))).thenReturn(Map.of(
            10L, cota("0"),
            11L, cota("0.01"),
            12L, cota("99.99"),
            13L, cota("100")
        ));
        when(accountService.signedLiveBalanceEur(any())).thenReturn(new BigDecimal("10000"));

        FamilyDashboardResponse painel = service.getFamilyDashboard(VIEWER_ID);

        assertValor("0", painel.sharedAccounts().get(0).balanceEur());
        assertValor("1", painel.sharedAccounts().get(1).balanceEur());
        assertValor("9999", painel.sharedAccounts().get(2).balanceEur());
        assertValor("10000", painel.sharedAccounts().get(3).balanceEur());
        assertValor("20000", painel.totalSharedNetWorth());
    }

    // T31 (Entrega 2 - PE + Spy) -> meta vinculada a conta co-propriedade (50%) pondera saldo pela cota da dona
    // Usa Spy sobre a entidade Goal real para observar getAccounts() preservando comportamento real.
    @Test
    void dashboard_metaComContaCopropriedade_ponderaSaldoPelaCotaDaDona() {
        Account imovelConjunto = conta(10L, AccountType.REAL_ESTATE);
        Goal metaSpy = spy(meta(META_ID, ana, "Quitar Imóvel", "100000", imovelConjunto));
        when(memberRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of(viewer, ana));
        compartilhamento(ANA_ID, null, SharingLevel.ALL);
        when(goalRepository.findAllByMemberIdOrderByCreatedAtAsc(ANA_ID)).thenReturn(List.of(metaSpy));
        when(accessResolver.sharesFor(eq(Set.of(imovelConjunto)), eq(ANA_ID)))
            .thenReturn(Map.of(10L, cota("50")));
        when(accountService.signedLiveBalanceEur(imovelConjunto)).thenReturn(new BigDecimal("200000"));

        SharedGoalInfo metaInfo = service.getFamilyDashboard(VIEWER_ID).sharedGoals().get(0);

        assertValor("100000", metaInfo.currentTotal());
        verify(metaSpy, atLeastOnce()).getAccounts();
    }

    // T32 (Entrega 2 - PE classe de borda) -> nível MANUAL sem nenhum recurso selecionado retorna lista vazia
    @Test
    void dashboard_contasEMetasManualSemRecursosSelecionados_retornaVazio() {
        when(memberRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of(viewer, ana));
        compartilhamento(ANA_ID, SharingLevel.MANUAL, SharingLevel.MANUAL);
        when(sharedResourceRepository.findAllByOwnerMemberIdAndResourceType(ANA_ID, "ACCOUNT")).thenReturn(List.of());
        when(sharedResourceRepository.findAllByOwnerMemberIdAndResourceType(ANA_ID, "GOAL")).thenReturn(List.of());
        when(accountRepository.findByIdInAndMemberId(List.of(), ANA_ID)).thenReturn(List.of());
        when(goalRepository.findByIdInAndMemberId(List.of(), ANA_ID)).thenReturn(List.of());

        FamilyDashboardResponse painel = service.getFamilyDashboard(VIEWER_ID);

        assertTrue(painel.sharedAccounts().isEmpty());
        assertTrue(painel.sharedGoals().isEmpty());
        assertValor("0", painel.totalSharedNetWorth());
    }

    // =========================================================================
    //  getGoalContributions (+ isGoalVisibleTo)
    // =========================================================================

    // T20 - meta inexistente -> ResourceNotFoundException (PE: 1 classe inválida isolada + Dummy)
    @Test
    void contribuicoes_metaInexistente_lancaResourceNotFound() {
        when(goalRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
            () -> service.getGoalContributions(99L, VIEWER_ID, dummyMembers));
        verifyNoInteractions(sharingSettingsRepository, sharedResourceRepository, contributionRepository);
    }

    // T21 - visualizador é o dono -> não checa compartilhamento (Tabela de Decisão: Regra 1)
    @Test
    void contribuicoes_visualizadorEhDono_naoConsultaCompartilhamento() {
        when(goalRepository.findById(META_ID)).thenReturn(Optional.of(meta(META_ID, ana)));
        when(contributionRepository.findByGoalIdAndMemberId(META_ID, ANA_ID)).thenReturn(List.of(aporte("100")));

        List<ContributionBreakdownResponse> aportes = service.getGoalContributions(META_ID, ANA_ID, List.of(ana));

        assertEquals(List.of(contribuicao("Ana", "100")), aportes);
        verifyNoInteractions(sharingSettingsRepository, sharedResourceRepository);
    }

    // T22 - não é o dono e não há configuração -> acesso negado (Tabela de Decisão: Regra 2 + Dummy)
    @Test
    void contribuicoes_naoDonoSemConfiguracao_lancaAccessDenied() {
        when(goalRepository.findById(META_ID)).thenReturn(Optional.of(meta(META_ID, ana)));
        when(sharingSettingsRepository.findByMemberIdAndResourceType(ANA_ID, "GOAL")).thenReturn(Optional.empty());

        assertThrows(AccessDeniedException.class,
            () -> service.getGoalContributions(META_ID, VIEWER_ID, dummyMembers));
        verifyNoInteractions(sharedResourceRepository, contributionRepository);
    }

    // T23 - não é o dono e o nível é NONE -> acesso negado SEM consultar sharedResourceRepository
    // (Entrega 2: verifyNoInteractions(sharedResourceRepository) atua como Mock estrito e mata
    // os 2 mutantes da linha 198 no PITest — impedindo vazamento caso existam registros manuais residuais)
    @Test
    void contribuicoes_naoDonoNivelNone_lancaAccessDeniedSemConsultarListaManual() {
        when(goalRepository.findById(META_ID)).thenReturn(Optional.of(meta(META_ID, ana)));
        when(sharingSettingsRepository.findByMemberIdAndResourceType(ANA_ID, "GOAL"))
            .thenReturn(Optional.of(config(SharingLevel.NONE)));

        assertThrows(AccessDeniedException.class,
            () -> service.getGoalContributions(META_ID, VIEWER_ID, dummyMembers));
        verifyNoInteractions(sharedResourceRepository, contributionRepository);
    }

    // T24 - não é o dono e o nível é ALL -> acesso liberado (Tabela de Decisão: Regra 4)
    @Test
    void contribuicoes_naoDonoNivelAll_retornaLista() {
        when(goalRepository.findById(META_ID)).thenReturn(Optional.of(meta(META_ID, ana)));
        when(sharingSettingsRepository.findByMemberIdAndResourceType(ANA_ID, "GOAL"))
            .thenReturn(Optional.of(config(SharingLevel.ALL)));
        when(contributionRepository.findByGoalIdAndMemberId(META_ID, ANA_ID)).thenReturn(List.of(aporte("100")));

        List<ContributionBreakdownResponse> aportes = service.getGoalContributions(META_ID, VIEWER_ID, List.of(ana));

        assertEquals(List.of(contribuicao("Ana", "100")), aportes);
        verifyNoInteractions(sharedResourceRepository);
    }

    // T25 - nível MANUAL e a meta está compartilhada -> acesso liberado (Tabela de Decisão: Regra 5)
    @Test
    void contribuicoes_naoDonoManualCompartilhada_retornaLista() {
        when(goalRepository.findById(META_ID)).thenReturn(Optional.of(meta(META_ID, ana)));
        when(sharingSettingsRepository.findByMemberIdAndResourceType(ANA_ID, "GOAL"))
            .thenReturn(Optional.of(config(SharingLevel.MANUAL)));
        when(sharedResourceRepository.existsByOwnerMemberIdAndResourceTypeAndResourceId(ANA_ID, "GOAL", META_ID))
            .thenReturn(true);
        when(contributionRepository.findByGoalIdAndMemberId(META_ID, ANA_ID)).thenReturn(List.of(aporte("100")));

        List<ContributionBreakdownResponse> aportes = service.getGoalContributions(META_ID, VIEWER_ID, List.of(ana));

        assertEquals(List.of(contribuicao("Ana", "100")), aportes);
    }

    // T26 - nível MANUAL e a meta não está compartilhada -> acesso negado (Tabela de Decisão: Regra 6 + Dummy)
    @Test
    void contribuicoes_naoDonoManualNaoCompartilhada_lancaAccessDenied() {
        when(goalRepository.findById(META_ID)).thenReturn(Optional.of(meta(META_ID, ana)));
        when(sharingSettingsRepository.findByMemberIdAndResourceType(ANA_ID, "GOAL"))
            .thenReturn(Optional.of(config(SharingLevel.MANUAL)));
        when(sharedResourceRepository.existsByOwnerMemberIdAndResourceTypeAndResourceId(ANA_ID, "GOAL", META_ID))
            .thenReturn(false);

        assertThrows(AccessDeniedException.class,
            () -> service.getGoalContributions(META_ID, VIEWER_ID, dummyMembers));
        verifyNoInteractions(contributionRepository);
    }

    // T27 - lista de membros vazia -> retorna lista vazia (AVL: 0 membros)
    @Test
    void contribuicoes_listaDeMembrosVazia_retornaVazio() {
        when(goalRepository.findById(META_ID)).thenReturn(Optional.of(meta(META_ID, ana)));

        List<ContributionBreakdownResponse> aportes = service.getGoalContributions(META_ID, ANA_ID, List.of());

        assertTrue(aportes.isEmpty());
        verifyNoInteractions(contributionRepository);
    }

    // T28 - somas no limite (-0.01, 0.00, 0.01) -> só positivo aparece (AVL)
    @Test
    void contribuicoes_somaNoLimite_soPositivoEntra() {
        when(goalRepository.findById(META_ID)).thenReturn(Optional.of(meta(META_ID, ana)));
        when(contributionRepository.findByGoalIdAndMemberId(META_ID, VIEWER_ID)).thenReturn(List.of(aporte("-0.01")));
        when(contributionRepository.findByGoalIdAndMemberId(META_ID, ANA_ID)).thenReturn(List.of(aporte("0.00")));
        when(contributionRepository.findByGoalIdAndMemberId(META_ID, BRUNO_ID)).thenReturn(List.of(aporte("0.01")));

        List<ContributionBreakdownResponse> aportes =
            service.getGoalContributions(META_ID, ANA_ID, List.of(viewer, ana, bruno));

        assertEquals(List.of(contribuicao("Bruno", "0.01")), aportes);
    }

    // T29 - vários aportes do mesmo membro são somados
    @Test
    void contribuicoes_variosAportes_somaPorMembro() {
        when(goalRepository.findById(META_ID)).thenReturn(Optional.of(meta(META_ID, ana)));
        when(contributionRepository.findByGoalIdAndMemberId(META_ID, ANA_ID))
            .thenReturn(List.of(aporte("100"), aporte("50")));
        when(contributionRepository.findByGoalIdAndMemberId(META_ID, BRUNO_ID)).thenReturn(List.of(aporte("30")));

        List<ContributionBreakdownResponse> aportes =
            service.getGoalContributions(META_ID, ANA_ID, List.of(ana, bruno));

        assertEquals(List.of(contribuicao("Ana", "150"), contribuicao("Bruno", "30")), aportes);
    }

    // =========================================================================
    //  Auxiliares de montagem de massa de dados (Test Data Builders)
    // =========================================================================

    private void compartilhamento(Long memberId, SharingLevel contas, SharingLevel metas) {
        when(sharingSettingsRepository.findByMemberIdAndResourceType(memberId, "ACCOUNT"))
            .thenReturn(Optional.ofNullable(contas).map(FamilyViewServiceTest::config));
        when(sharingSettingsRepository.findByMemberIdAndResourceType(memberId, "GOAL"))
            .thenReturn(Optional.ofNullable(metas).map(FamilyViewServiceTest::config));
    }

    private static void assertValor(String esperado, BigDecimal obtido) {
        assertEquals(new BigDecimal(esperado).stripTrailingZeros(), obtido.stripTrailingZeros());
    }

    private static FamilyMember membro(Long id, String nome) {
        return FamilyMember.builder().id(id).displayName(nome).build();
    }

    private static Account conta(Long id, AccountType tipo) {
        return conta(id, "Conta " + id, tipo, "EUR", "0");
    }

    private static Account conta(Long id, String nome, AccountType tipo, String moeda, String saldoAtual) {
        return Account.builder()
            .id(id)
            .name(nome)
            .type(tipo)
            .currency(moeda)
            .currentBalance(new BigDecimal(saldoAtual))
            .build();
    }

    private static Goal meta(Long id, FamilyMember dono, Account... contas) {
        return meta(id, dono, "Meta " + id, "5000", contas);
    }

    private static Goal meta(Long id, FamilyMember dono, String nome, String alvo, Account... contas) {
        return Goal.builder()
            .id(id)
            .member(dono)
            .name(nome)
            .targetAmount(new BigDecimal(alvo))
            .accounts(new ArrayList<>(List.of(contas)))
            .build();
    }

    private static SharingSettings config(SharingLevel nivel) {
        return SharingSettings.builder().sharingLevel(nivel).build();
    }

    private static SharedResource recursoCompartilhado(Long resourceId) {
        return SharedResource.builder().resourceId(resourceId).build();
    }

    private static GoalManualContribution aporte(String valor) {
        GoalManualContribution aporte = new GoalManualContribution();
        aporte.setAmount(new BigDecimal(valor));
        return aporte;
    }

    private static ContributionBreakdownResponse contribuicao(String nome, String valor) {
        return new ContributionBreakdownResponse(nome, new BigDecimal(valor));
    }

    private static BigDecimal cota(String percentual) {
        return new BigDecimal(percentual);
    }
}
