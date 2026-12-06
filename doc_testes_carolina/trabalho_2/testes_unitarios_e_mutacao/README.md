# Relatório de Testes Unitários, Dublês e Teste de Mutação — `FamilyViewService`

**Disciplina:** Qualidade de Software (COS482 - UFRJ / COPPE)  
**Autora:** Carolina Falcão  
**Classe sob teste:** [`FamilyViewService.java`](../../../backend/src/main/java/com/picsou/service/FamilyViewService.java) ($V(G)_{\text{principal}} = 14$, $WMC = 24$)  
**Suíte de testes:** [`FamilyViewServiceTest.java`](../../../backend/src/test/java/com/picsou/service/FamilyViewServiceTest.java) (**32 casos de teste**)  
**Link Geral:** [← Voltar ao Índice da Entrega 2](../README.md)

---

## 1. Isolamento de Unidade e Taxonomia de Dublês (Aulas 12–14)

A classe `FamilyViewService` coordena **8 dependências externas** (6 repositórios Spring Data JPA e 2 serviços auxiliares). Nenhum teste unitário acessa banco de dados, rede ou interface gráfica: a classe de teste atua estritamente como **Driver**, enquanto as dependências são substituídas por **Dublês** via Mockito 5, classificados conforme a taxonomia formal da disciplina:

| Tipo de Dublê | Papel Conceitual | Aplicação Concreta em `FamilyViewServiceTest` |
| :--- | :--- | :--- |
| **Stub** | Fornece respostas pré-programadas (`when(...).thenReturn(...)`) para controlar entradas indiretas e guiar o fluxo de execução. | `memberRepository`, `sharingSettingsRepository`, `accountRepository`, `goalRepository`, `accountService`, `contributionRepository` e `accessResolver` configurados por cenário (ex.: `T01–T32`). |
| **Mock** | Verifica interações comportamentais (`verify`, `verifyNoInteractions`, `never`, `ArgumentCaptor`) entre o SUT e seus colaboradores. | `verifyNoInteractions(sharedResourceRepository)` em `T23` (`NONE`) e `T24` (`ALL`); `verify(accessResolver, times(2)).sharesFor(captor.capture(), eq(ANA_ID))` em `T19` comprovando deduplicação em lote; `verifyNoInteractions(sharingSettingsRepository)` em `T01`, `T02`, `T21`. |
| **Dummy** | Objeto passado apenas para preencher assinatura de método sem ser lido nem verificado. | Campo `dummyMembers = List.of(membro(999L, "Dummy"))` passado em `T20`, `T22`, `T23` e `T26`, onde a execução lança `ResourceNotFoundException` ou `AccessDeniedException` antes de iterar a lista de membros. |
| **Spy** | Encapsula um objeto real permitindo observar chamadas preservando o comportamento real da instância. | `Goal metaSpy = spy(meta(...))` em `T31` (`dashboard_metaComContaCopropriedade_ponderaSaldoPelaCotaDaDona`), preservando a lógica real da entidade `Goal` enquanto verifica `verify(metaSpy, atLeastOnce()).getAccounts()`. |
| **Fake** | Implementação funcional simplificada em memória (não necessária aqui pois os repositórios são substituídos por Stubs/Mocks na unidade e pelo PostgreSQL real via Testcontainers nos testes de integração). | Documentado por contraste na seção de [Testes de Integração](../testes_integracao/README.md). |

---

## 2. Aplicação das Três Técnicas de Projeto de Testes (Aulas 17–23)

> **Princípio Fundamental:** Mesmo nos testes derivados estruturalmente (caixa-branca) e por mutação, **o oráculo (resultado esperado) provém sempre da especificação de negócio** do compartilhamento familiar, jamais do código implementado.

### 2.1 Técnica Funcional / Caixa-Preta (Aulas 17–18)

#### A) Particionamento em Classes de Equivalência (1 classe inválida por caso — sem mascaramento)

| Entrada / Domínio | Classes Válidas | Classes Inválidas (testadas isoladamente) | Casos de Teste |
| :--- | :--- | :--- | :--- |
| Identificador da meta (`goalId`) | Meta existente pertencente ao dono | Meta inexistente (`Optional.empty()`) $\rightarrow$ `ResourceNotFoundException` | `T20` |
| Política de compartilhamento de meta (`getGoalContributions`) | Visualizador é dono; ou dono com `ALL`; ou dono com `MANUAL` + meta selecionada | Sem configuração (`null`) $\rightarrow$ `AccessDeniedException`; nível `NONE` $\rightarrow$ `AccessDeniedException`; nível `MANUAL` com meta não selecionada $\rightarrow$ `AccessDeniedException` | `T21`–`T26` |
| Nível de compartilhamento no painel (`ACCOUNT`/`GOAL`) | `ALL` (com/sem itens), `MANUAL` (com/sem itens), `NONE`, sem configuração (`null`) | *(comportamento seguro: não expõe dados)* | `T03`–`T07`, `T11`–`T14`, `T32` |
| Cota de propriedade (`sharePercent`) | Integral (`100%`), parcial (`0 < p < 100`), nula (`0%`) ou ausente no mapa (`null` $\rightarrow$ `0`) | — | `T08`, `T09`, `T30`, `T31` |

#### B) Análise do Valor Limite (AVL)

* **Aportes manuais (condição de inclusão `total > 0`):** testados os valores na fronteira $\{-0{,}01,\ 0{,}00,\ +0{,}01\}$ em `T15` (dashboard) e `T28` (contribuições), detectando erros relacionais (`>` vs `>=`).
* **Cota de propriedade no intervalo fechado $[0,\ 100]$:** testados os limites $\{0,\ 0{,}01,\ 50,\ 99{,}99,\ 100\}$ em `T08` e `T30` (`dashboard_contasNosLimitesDeCota_calculaPonderacaoExata`), garantindo ausência de erro de arredondamento ou condição de contorno.
* **Cardinalidade de coleções:** `0` membros (`T01`, `T27`), `1` membro (somente visualizador, `T02`), `0` contas (`T05`, `T16`), `0` metas (`T12`), `0` recursos selecionados em modo `MANUAL` (`T32`).

#### C) Tabela de Decisão Reduzida (`getGoalContributions` — Controle de Acesso)

Utiliza `-` (*don't care*) quando uma condição não afeta a decisão:

| Condição / Ação | R1 | R2 | R3 | R4 | R5 | R6 | R7 |
| :--- | :-: | :-: | :-: | :-: | :-: | :-: | :-: |
| Meta existe na base? | **N** | S | S | S | S | S | S |
| Visualizador é o dono (`viewer == owner`)? | - | **S** | N | N | N | N | N |
| `SharingSettings` existe? | - | - | **N** | S | S | S | S |
| Nível de compartilhamento (`GOAL`) | - | - | - | **NONE** | **ALL** | **MANUAL** | **MANUAL** |
| Meta presente em `SharedResource`? | - | - | - | - | - | **S** | **N** |
| **Ação Esperada (Oráculo)** | `404` (`ResourceNotFound`) | **Permitir** (sem checar sharing) | `403` (`AccessDenied`) | `403` (`AccessDenied`, sem ler `SharedResource`) | **Permitir** (sem ler `SharedResource`) | **Permitir** | `403` (`AccessDenied`) |
| **Caso de Teste** | `T20` | `T21` | `T22` | `T23` | `T24` | `T25` | `T26` |

---

### 2.2 Técnica Estrutural / Caixa-Branca — JaCoCo Todas-Arestas (Aulas 20–21)

Exigência da disciplina: **$\ge 80\%$ no critério Todas-Arestas (Branches)** na classe de alta complexidade ($V(G) \ge 10$), sem substituir cobertura de arestas por cobertura de linhas.

| Métrica JaCoCo (`FamilyViewService`) | Total | Coberto | Perdido | Percentual |
| :--- | :---: | :---: | :---: | :---: |
| **Todas-Arestas (Branches)** | **40** | **40** | **0** | **100%** |
| Instruções Bytecode | 437 | 437 | 0 | 100% |
| Linhas | 103 | 103 | 0 | 100% |
| Complexidade Ciclomática | 26 | 26 | 0 | 100% |

🔗 **Relatório HTML navegável:** [Abrir relatório JaCoCo](relatorio_jacoco/com.picsou.service/FamilyViewService.html)

![Cobertura JaCoCo FamilyViewService](prints/04_jacoco_FamilyViewService_depois.png)

---

### 2.3 Técnica Baseada em Defeitos — Teste de Mutação com PITest (Aulas 22–23)

Exigência da disciplina: **$\ge 80\%$ de Escore de Mutação** na mesma classe de alta complexidade, aplicando a fórmula:

$$\text{Escore de Mutação} = \frac{\text{Mutantes Mortos}}{\text{Total de Mutantes Gerados} - \text{Mutantes Equivalentes}}$$

Para elevar o rigor da avaliação, o **PITest 1.17.4** foi executado não apenas no conjunto padrão (`DEFAULTS`, 24 mutantes), mas também com o perfil completo **`ALL` (190 mutantes)**.

#### Evolução Antes vs. Depois (Modelo RIP — *Reachability, Infection, Propagation*)

| Execução PITest (`FamilyViewService`) | Mutadores | Gerados | Mortos | Sobreviventes | Equivalentes | Escore de Mutação |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| **Antes (Suíte Entrega 1 — 29 testes)** | `DEFAULTS` | 24 | 23 | 1 | 0 | 95,8% (96%) |
| **Antes (Suíte Entrega 1 — 29 testes)** | **`ALL`** | **190** | **182** | **8** | **0** | **95,8% (96%)** |
| **Depois (Suíte Entrega 2 — 32 testes)** | **`ALL`** | **190** | **190** | **0** | **0** | **100%** |

> **Lição empírica do Modelo RIP:** Mesmo com **100% de cobertura de arestas no JaCoCo (40/40)** na suíte da Entrega 1, **8 mutantes sobreviveram** no PITest (`ALL`). Cobertura estrutural garante apenas *Reachability* (alcance); matar mutantes exige *Infection* e *Propagation* até asserções fortes e verificação adequada de interações.

#### Análise Detalhada dos 8 Mutantes Sobreviventes na Linha de Base e Como Foram Mortos

| # | Linha | Mutador PITest | Mutação Injetada | Diagnóstico RIP (Por que sobreviveu?) | Ação Corretiva na Entrega 2 | Equivalente? |
| :-: | :-: | :--- | :--- | :--- | :--- | :-: |
| 1 | L101 | `NonVoidMethodCallMutator` | Removeu `Account::getName` | `T06` não verificava `name()` no DTO `SharedAccountInfo` (falha de *Propagation*). | Adicionada asserção `assertEquals("Conta Corrente Ana", primeira.name())` em `T06`. | Não |
| 2 | L103 | `NonVoidMethodCallMutator` | Removeu `Account::getCurrency` | `T06` não verificava `currency()` no DTO. | Adicionadas asserções `"EUR"` e `"USD"` em `T06`. | Não |
| 3 | L104 | `NonVoidMethodCallMutator` | Removeu `Account::getCurrentBalance` | `T06` não verificava `balance()` no DTO (helper deixava nulo). | Preenchido `currentBalance` e adicionadas asserções em `T06`. | Não |
| 4 | L131 | `NonVoidMethodCallMutator` | Removeu `Set::addAll` em `goalAccounts` | Os stubs usavam `accessResolver.sharesFor(any(), ...)` — matcher permissivo aceitava conjunto vazio! | Substituído `any()` por `eq(Set.of(corrente, poupanca))` em `T13` e adicionado `ArgumentCaptor` em `T19`. | Não |
| 5 | L159 | `NonVoidMethodCallMutator` | Removeu `Goal::getName` | `T13` não verificava `metaInfo.name()`. | Adicionada asserção `assertEquals("Reserva Familiar", metaInfo.name())` em `T13`. | Não |
| 6 | L160 | `NonVoidMethodCallMutator` | Removeu `Goal::getTargetAmount` | `T13` não verificava `metaInfo.targetAmount()`. | Adicionada asserção `assertValor("5000", metaInfo.targetAmount())` em `T13`. | Não |
| 7 | L198 | `NonVoidMethodCallMutator` | Removeu `SharingSettings::getSharingLevel` | Em `T23` (`NONE`), ao cair no `else` (`sharedResourceRepository.existsBy...`), Mockito retornava `false` por padrão, ainda lançando `AccessDeniedException`. | Adicionado `verifyNoInteractions(sharedResourceRepository)` em `T23`. **Não é equivalente:** em produção, registros residuais em `shared_resource` causariam vazamento de meta após troca `MANUAL -> NONE`! | Não |
| 8 | L198 | `RemoveConditionalMutator_EQUAL_ELSE` | Substituiu `level == NONE` por `false` | Mesma causa do mutante #7 (falta de verificação de interação no Mock). | Morto simultaneamente pelo `verifyNoInteractions(sharedResourceRepository)` em `T23`. | Não |

#### Evidências Visuais do PITest (Antes vs. Depois)

**Antes (96% — 182/190 mortos, 8 sobreviventes):**  
🔗 [Relatório HTML PITest Antes](relatorio_pit_antes/com.picsou.service/FamilyViewService.java.html)

![PITest Antes - Resumo](prints/02_pit_ALL_antes_resumo.png)

**Depois (100% — 190/190 mortos, 0 sobreviventes):**  
🔗 [Relatório HTML PITest Depois](relatorio_pit_depois/com.picsou.service/FamilyViewService.java.html)

![PITest Depois - Resumo](prints/05_pit_ALL_depois_resumo.png)
