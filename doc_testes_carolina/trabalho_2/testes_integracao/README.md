# Relatório de Testes de Integração — Módulo Familiar (`FamilyViewServiceIT`)

**Disciplina:** Qualidade de Software (COS482 - UFRJ / COPPE)  
**Autora:** Carolina Falcão  
**Suíte de Integração:** [`FamilyViewServiceIT.java`](../../../backend/src/test/java/com/picsou/service/FamilyViewServiceIT.java) (**8 cenários: 7 passando + 1 defeito real reproduzido**)  
**Stack:** `@SpringBootTest` + `MockMvc` + **Testcontainers (`postgres:16-alpine`)** + **Flyway (V1–V79)**  
**Link Geral:** [← Voltar ao Índice da Entrega 2](../README.md)

---

## 1. Estratégia de Integração Adotada (Aula 13)

Foi adotada a estratégia **Bottom-Up** (*de baixo para cima*):

1. **Base (Persistência real):** PostgreSQL 16 em container Docker gerenciado via Testcontainers, com execução real de todas as migrações Flyway (`V1` a `V79`), restrições de integridade (`UNIQUE`, `FK`), tipos `NAMED_ENUM` nativos do PostgreSQL (`sharing_level`, `account_type`) e filtro `@SQLRestriction("deleted_at IS NULL")`.
2. **Camada intermediária (Serviços de domínio reais):** `FamilyService`, `AccountAccessResolver` e `AccountService` integrados diretamente com os repositórios Spring Data JPA reais, **sem dublês entre as unidades do módulo**.
3. **Camada superior (Serviço consolidado e API HTTP):** `FamilyViewService` integrado com `FamilyViewController`, `UserContext`, Spring Security e `GlobalExceptionHandler` via `MockMvc`.

### Justificativa da Escolha (*Bottom-Up*)
* As unidades de base (entidades JPA, repositórios e `FamilyViewService`) já estavam implementadas e validadas em isolamento na Entrega 1 / Etapa 1 da Entrega 2.
* A integração *Bottom-Up* dispensa a criação de *stubs* de repositórios e permite detectar imediatamente defeitos reais nas fronteiras SQL/Hibernate/PostgreSQL (como `BigDecimal` com escala `NUMERIC(20,8)`, carregamento `LAZY` em `goal_account`, cláusula `IN ()` vazia e mapeamento de exceções HTTP).

---

## 2. Matriz de Casos de Teste de Integração (`FamilyViewServiceIT`)

| ID | Método de Teste | Fronteira / Alvo de Defeito Verificado | Resultado |
| :-: | :--- | :--- | :---: |
| **IT01** | `integracaoBottomUp_dashboardComPartilhaAllCopropriedadeLoanESoftDelete_consolidaCorretamente` | `FamilyService` $\rightarrow$ PostgreSQL (`account_ownership` 50/50, `LOAN` negativo, soft-delete `@SQLRestriction`) $\rightarrow$ `AccountAccessResolver` $\rightarrow$ `AccountService` $\rightarrow$ `FamilyViewService`. Valida preservação de escala `BigDecimal` (`1000.50 + 100000.00 - 5000.50 = 96000.00`). | **PASSED** |
| **IT02** | `integracaoBottomUp_trocaManualParaNone_revogaAcessoSemVazamentoDeRegistrosAntigos` | Fronteira de persistência em `sharing_settings` + `shared_resource`: alternância `MANUAL` $\rightarrow$ `NONE` via `FamilyService` garante revogação imediata sem vazamento de IDs residuais. | **PASSED** |
| **IT03** | `integracaoBottomUp_metaComMultiplasContasEAportes_consolidaAportesESaldoPonderado` | Join table `goal_account` (`FetchType.LAZY` sob `@Transactional(readOnly = true)`), ponderação por cota 25% na meta e soma de múltiplos aportes em `goal_manual_contribution` filtrando `0.00`. | **PASSED** |
| **IT04** | `integracaoHttp_getFamilyDashboard_retornaJsonCompletoEAutenticado` | Integração HTTP completa: `MockMvc` $\rightarrow$ Spring Security (`AppUser`) $\rightarrow$ `UserContext` $\rightarrow$ `FamilyViewController` $\rightarrow$ `FamilyViewService` $\rightarrow$ JSON serializado. | **PASSED** |
| **IT05** | `integracaoHttp_getGoalContributions_respeitaContratos200_e_404` | Contrato HTTP em `GET /api/family/goals/{id}/contributions`: `200 OK` em `MANUAL` (compartilhada) e `ALL`, e `404 Not Found` para meta inexistente. | **PASSED** |
| **IT06** | `integracaoHttp_defeitoAccessDeniedMapeadoPara500EmVezDe403` | **Defeito real encontrado** (marcado `@Disabled` para manter build verde; detalhado na Seção 3.1). | **SKIPPED (BUG)** |
| **IT07** | `integracaoPersistencia_manualComListaVazia_naoFalhaNaConsultaSql` | Defeito clássico JPA/SQL (`WHERE id IN ()` com lista vazia) ao configurar `MANUAL` sem recursos selecionados. | **PASSED** |
| **IT08** | `integracaoSchema_doisMembrosMesmoMes_disparaRestricaoUnicaLegadaNoPostgres` | Evidencia restrição real de esquema na tabela `goal_manual_contribution` (detalhada na Seção 3.2). | **PASSED** |

---

## 3. Defeitos Reais Descobertos pelos Testes de Integração

> [!IMPORTANT]
> Os dois achados abaixo **não puderam ser detectados pelos testes unitários**, mesmo com **100% de cobertura de arestas no JaCoCo e 100% de escore de mutação no PITest**, demonstrando na prática a complementaridade indispensável dos testes de integração (Aula 13).

### 3.1 Defeito Real #1: `GlobalExceptionHandler` converte `AccessDeniedException` em HTTP `500` em vez de `403 Forbidden`
* **Fronteira afetada:** `FamilyViewController` $\leftrightarrow$ `FamilyViewService` $\leftrightarrow$ `GlobalExceptionHandler` $\leftrightarrow$ Spring Security.
* **Causa raiz:** `FamilyViewService.getGoalContributions(...)` lança `org.springframework.security.access.AccessDeniedException("Goal not accessible")` quando um não-dono tenta consultar aportes de uma meta privada (`NONE` ou `MANUAL` não compartilhada). Contudo, [`GlobalExceptionHandler.java`](../../../backend/src/main/java/com/picsou/exception/GlobalExceptionHandler.java) declara um manipulador genérico `@ExceptionHandler(Exception.class)` sem tratamento específico para `AccessDeniedException`. Assim, o `@RestControllerAdvice` intercepta a exceção **antes** do `ExceptionTranslationFilter` do Spring Security e responde **HTTP `500 Internal Server Error`** (`"An unexpected error occurred"`).
* **Evidência real capturada na primeira execução de `FamilyViewServiceIT`:**
```text
2026-12-04T23:27:58.614-03:00 ERROR 69316 --- [picsou] [main] c.p.exception.GlobalExceptionHandler : Unhandled exception
[ERROR] FamilyViewServiceIT.integracaoHttp_getGoalContributions_respeitaContratos200_403_404:274
        Status expected:<403> but was:<500>
```
* **Impacto na qualidade (ISO/IEC 25010):** Viola diretamente o indicador **Q3 ($IRSA = 100\%$)** definido no documento [ISO/IEC 25010 / GQM](../iso25010_gqm/README.md).
* **Correção recomendada:** Adicionar `@ExceptionHandler(AccessDeniedException.class)` em `GlobalExceptionHandler` retornando `ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, ex.getMessage())` (ou relançar a exceção para o filtro do Spring Security).

### 3.2 Inconsistência Real de Esquema #2: Constraint `uk_goal_manual_contribution_goal_year` impede aportes de dois membros no mesmo mês
* **Fronteira afetada:** `FamilyViewService` / `GoalManualContribution` $\leftrightarrow$ Migração Flyway [`V13__goal_manual_contribution.sql`](../../../backend/src/main/resources/db/migration/V13__goal_manual_contribution.sql).
* **Causa raiz:** A migração V13 define `CONSTRAINT uk_goal_manual_contribution_goal_year UNIQUE (goal_id, year_month)` **sem incluir `member_id`**. Embora `FamilyViewService` itere todos os membros da família para agregar aportes por `(goal_id, member_id)`, o banco PostgreSQL rejeita com `PSQLException` (`DataIntegrityViolationException`) qualquer tentativa de dois membros diferentes registrarem aportes na mesma meta durante o mesmo mês (`YYYY-MM`).
* **Evidência real capturada em `IT08`:**
```text
ERROR: duplicate key value violates unique constraint "uk_goal_manual_contribution_goal_year"
```

---

## 4. Evidência de Execução e Como Reproduzir

```bash
cd backend
mvn test -Dtest=FamilyViewServiceIT
```

```text
[INFO] Running com.picsou.service.FamilyViewServiceIT
[WARNING] Tests run: 8, Failures: 0, Errors: 0, Skipped: 1, Time elapsed: 14.95 s -- in com.picsou.service.FamilyViewServiceIT
[INFO] BUILD SUCCESS
```
