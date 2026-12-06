# Medidas dos Atributos de Qualidade — ISO/IEC 25010:2023

**Disciplina:** Qualidade de Software (COS482 - UFRJ / COPPE)  
**Autora:** Carolina Falcão  
**Sistema sob Avaliação:** Picsou Finance — Módulo Familiar (`FamilyViewService` / `FamilyService`)  
**Link Geral:** [← Voltar ao Índice da Entrega 2](../README.md)

---

## 1. Escala de Prioridade e Abordagem Prescritiva

A avaliação abaixo classifica **todas as 9 características da norma ISO/IEC 25010:2023** sob abordagem **prescritiva** — definindo **como o sistema deveria ser** em um software de gestão financeira familiar multimembro, e **não** descrevendo como está implementado atualmente.

**Escala ordinal de prioridade adotada pelo grupo:**
* **Nível 1 — Baixa:** impacto limitado, com alternativa simples para o usuário.
* **Nível 2 — Média:** impacto secundário ou esforço adicional aceitável.
* **Nível 3 — Alta:** requisito importante para um fluxo frequente ou evolução sustentável.
* **Nível 4 — Crítica:** critério indispensável para fluxo essencial, correção monetária ou proteção de dados financeiros sensíveis.
* **N/A — Não aplicável:** característica fora do escopo do produto (com justificativa explícita).

> **Rigor de escala:** trata-se de uma **escala ordinal** (`1 < 2 < 3 < 4`), que estabelece ordem de prioridade sem distância numérica uniforme — portanto, **não se calcula média aritmética** sobre os níveis.

---

## 2. Classificação das 9 Características da ISO/IEC 25010:2023

| Característica (ISO/IEC 25010:2023) | Prioridade e justificativa | Meta prescritiva (como o sistema deve ser) |
| :--- | :--- | :--- |
| **Adequação funcional** | **4 — Crítica.** O painel familiar consolida patrimônio líquido compartilhado, cotas de co-propriedade (`account_ownership`), empréstimos (`LOAN`) e progresso de metas. Qualquer erro aritmético ou omissão distorce decisões financeiras da família. | Cálculos de saldo ponderado por cota, patrimônio líquido compartilhado e soma de aportes devem apresentar desvio monetário absoluto máximo de **≤ 0,01 EUR** (0,00 EUR em valores exatos), respeitando rigorosamente os níveis `NONE`, `ALL` e `MANUAL` e excluindo contas excluídas logicamente. |
| **Segurança (*Security*)** | **4 — Crítica.** O módulo manipula dados financeiros privados de múltiplos membros convivendo na mesma instância, além de tokens de ativação e recuperação de senha. Vazamento entre membros compromete diretamente a confiança no produto. | **0%** de recursos privados (`NONE`, sem configuração ou fora de `MANUAL`) expostos a outros membros; revogação de compartilhamento (`ALL`/`MANUAL` → `NONE`) efetivada **imediatamente (0 s)** na leitura seguinte; respostas não autorizadas devem retornar estritamente **HTTP 403 Forbidden** (sem `500` nem *stack trace* — desvio real registrado na [Issue #25](https://github.com/mssvivian/picsou-finance-QS_2026.2/issues/25)); proteção contra força bruta no login bloqueando após **3 a 10 tentativas** consecutivas; tokens gerados com `SecureRandom` reutilizado. |
| **Confiabilidade** | **3 — Alta.** Configurações de compartilhamento, metas compartilhadas e aportes manuais precisam persistir de forma íntegra e previsível entre sessões e recargas, mesmo com múltiplos familiares atuando simultaneamente. | Alterações de nível de compartilhamento e criação de metas devem permanecer consistentes após logout/login de outro membro; múltiplos membros devem conseguir registrar aportes na mesma meta no mesmo mês sem erro de integridade (desvio real registrado na [Issue #26](https://github.com/mssvivian/picsou-finance-QS_2026.2/issues/26)). |
| **Capacidade de interação** | **3 — Alta.** Usuários domésticos não técnicos precisam criar metas, configurar privacidade (`Privé` / `Tout partager` / `Sélectionner`) e realizar login sem fricção ou comportamento inesperado nos campos. | Fluxos principais (criar meta, ativar compartilhamento e visualizar no painel familiar) concluídos sem ajuda em **≤ 3 minutos**; campos de formulário (como datas em `DateInput`) devem aceitar digitação natural com 4 dígitos no ano sem corromper o texto (desvio real registrado na [Issue #27](https://github.com/mssvivian/picsou-finance-QS_2026.2/issues/27)) e logins derivados devem ser exibidos ao usuário ([Issue #18](https://github.com/mssvivian/picsou-finance-QS_2026.2/issues/18)). |
| **Manutenibilidade** | **3 — Alta.** As regras de compartilhamento e co-propriedade têm alta complexidade ciclomática (`FamilyViewService`, $V(G) = 14$) e sofrem evolução frequente; sem testes fortes e código limpo, cada mudança gera regressões caras. | Cobertura estrutural **≥ 80% em todas-arestas (JaCoCo)** e **escore de mutação ≥ 80% (PITest)** nas classes críticas; **0 apontamentos** de severidade Média ou superior no SonarQube nas classes mantidas (`FamilyService`: 4 → 0 issues). |
| **Eficiência de desempenho** | **3 — Alta.** O painel familiar agrega contas, metas, cotas e aportes de todos os membros da família em uma única tela frequentemente acessada. | O carregamento de `GET /api/family/dashboard` deve responder em **≤ 2 s (P95)** para famílias com até 10 membros e 100 contas, evitando consultas *N+1* (buscas de cotas em lote via cláusula `IN`). |
| **Compatibilidade** | **2 — Média.** O módulo familiar consome internamente a API REST do próprio Picsou e renderiza no navegador web, com baixa dependência de integrações externas diretas. | Respostas JSON de `/api/family/**` devem manter contrato consistente entre backend e frontend, funcionando nos navegadores desktop modernos (Chrome, Firefox) e respeitando os idiomas suportados (`fr`, `en`, `de`, `es`). |
| **Flexibilidade** | **2 — Média.** Como software *self-hosted*, precisa rodar de forma previsível em ambientes domésticos distintos (Docker Compose ou execução local com PostgreSQL 16 e Java 21). | O módulo deve inicializar e passar a suíte automatizada de forma idêntica em Linux, macOS e Windows via Docker, sem depender de configurações manuais específicas de sistema operacional. |
| **Segurança operacional (*Safety*)** | **N/A — Não aplicável.** O Picsou Finance é um sistema de acompanhamento financeiro pessoal e não controla equipamentos físicos nem oferece risco à vida, saúde ou integridade física. | Não se aplica ao escopo atual. Deve ser reavaliada apenas caso o produto passe a operar em domínio com risco físico (*safety-critical*). |

---

## 3. Trade-offs Explícitos entre Características

1. **Segurança (4 — Crítica) × Eficiência de desempenho (3 — Alta):** cachear o retorno de `getFamilyDashboard` reduziria a latência, mas poderia exibir dados revogados após a troca `ALL → NONE`. Como Segurança é **Crítica**, a revogação imediata prevalece sobre latência mínima (otimiza-se com consultas em lote em vez de cache com TTL longo).
2. **Segurança (4 — Crítica) × Capacidade de interação (3 — Alta):** o *rate limiting* no login protege contra força bruta, mas limites muito rígidos dificultam a troca rápida de contas familiares no mesmo dispositivo; a faixa de 3 a 10 tentativas equilibra proteção e fluidez de uso.
