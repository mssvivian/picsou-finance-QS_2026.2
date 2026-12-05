# Medidas dos Atributos de Qualidade — ISO/IEC 25010 (Framework GQM)

**Disciplina:** Qualidade de Software (COS482 - UFRJ / COPPE)  
**Autora:** Carolina Falcão  
**Sistema sob Avaliação:** Picsou Finance (Módulo de Visão Familiar e Compartilhamento — `FamilyViewService` / `FamilyService`)  
**Escopo da Entrega:** Trabalho 2 (Seção pronta para consolidação no Google Docs do Grupo DinDin)  
**Link Geral:** [← Voltar ao Índice da Entrega 2](../README.md)

---

## 1. Premissas Metodológicas e Rigor Conceitual

Seguindo rigorosamente as diretrizes da disciplina (Aulas 4, 5, 27 e 28):

1. **Abordagem Prescritiva (Como o Sistema DEVE Ser):** As especificações abaixo estabelecem **metas e critérios de qualidade desejados** para um sistema financeiro familiar seguro e confiável — e **não** uma descrição de como o código atual do Picsou Finance foi implementado.
2. **Distinção entre Segurança (*Security*) e *Safety*:** Neste documento, a característica **Segurança** da ISO/IEC 25010 refere-se estritamente à proteção de ativos informacionais (saldos bancários, metas, tokens de sessão) contra acesso, modificação ou divulgação indevida (*Confidencialidade*, *Integridade*, *Autenticidade* e *Responsabilização*), não devendo ser confundida com *Safety* (prevenção de danos físicos à vida, saúde ou bens materiais).
3. **Separação Formal entre Medida, Métrica e Indicador:**
   * **Medida:** Valor bruto obtido diretamente de uma observação ou execução (ex.: *"0 recursos privados retornados na suíte de 32 testes"*).
   * **Métrica:** Método/fórmula de quantificação acompanhada de sua unidade e escala (ex.: *"Taxa de vazamento de recursos privados = (recursos retornados com `NONE` ou não autorizados / total de recursos privados) × 100, em %"*).
   * **Indicador:** Métrica comparada a um limiar ou faixa de decisão gerencial (ex.: *"Verde: 0%; Vermelho (bloqueia release): > 0%"*).
4. **Respeito às Escalas de Medição:**
   * **Absoluta / Razão:** Admitem contagens exatas, proporções e médias (ex.: número de vazamentos, tempo de resposta em ms, percentual de cobertura).
   * **Ordinal:** Estabelecem apenas relação de ordem sem distância uniforme entre níveis (ex.: severidade `Info < Baixa < Média < Alta < Crítica`). **Nunca se calcula média aritmética** sobre escalas ordinais; aplicam-se apenas contagem por categoria, moda, mediana ou pior caso (máximo).
   * **Nominal:** Classificam categorias sem ordem (ex.: tipo de falha de autorização).

---

## 2. Característica Principal: Segurança (*Security*) — Subcaracterísticas: Confidencialidade, Integridade e Autenticidade

### 2.1 Definição da Meta GQM (Goal)

| Dimensão do GQM | Especificação |
| :--- | :--- |
| **Objeto** | Módulo de Gestão e Visão Familiar (API `/api/family/**`, painel compartilhado e ativação de membros) do Picsou Finance |
| **Propósito** | Especificar requisitos mensuráveis e avaliar a aderência do controle de privacidade |
| **Foco de Qualidade** | **Segurança** (Confidencialidade no compartilhamento entre membros, Integridade na revogação de acesso e Autenticidade na emissão de tokens/sessões) |
| **Ponto de Vista** | Engenheiro de Qualidade e Usuário Membro da Família (titular dos dados financeiros) |
| **Contexto** | Ambiente doméstico multimembro onde dados financeiros sensíveis coexistem sob políticas de compartilhamento (`NONE`, `ALL`, `MANUAL`) |

### 2.2 Matriz GQM (Questões → Métricas → Escalas → Indicadores Prescritivos)

| ID | Questão (GQM) | Métrica (Fórmula e Unidade) | Escala | Medida (Exemplo de Coleta) | Indicador Prescritivo (Limiar de Aceitação) |
| :---: | :--- | :--- | :---: | :--- | :--- |
| **Q1** | **Confidencialidade:** Recursos marcados como privados (`NONE`), sem configuração ou fora da lista `MANUAL` podem ser expostos a outro membro da família? | **Taxa de Exposição Indevida de Recursos Privados ($TEI$):**<br>$$TEI = \frac{N_{\text{privados expostos}}}{N_{\text{privados testados}}} \times 100\ (\%)$$ | Razão (%) | Contagem de contas/metas privadas presentes na resposta de `/api/family/dashboard` ou `/api/family/goals/{id}/contributions` | **Meta obrigatória:** $TEI = 0\%$ (qualquer valor $> 0\%$ constitui defeito crítico bloqueante de release) |
| **Q2** | **Integridade de Revogação:** Após um titular revogar o compartilhamento (`ALL`/`MANUAL` $\rightarrow$ `NONE`), quanto tempo leva para o acesso ser efetivamente bloqueado? | **Latência de Efetivação de Revogação ($LER$):**<br>$$LER = t_{\text{bloqueio efetivo}} - t_{\text{confirmação da revogação}}\ (\text{segundos})$$ | Razão (s) | Intervalo entre o `PUT /api/family/sharing` (`NONE`) e a primeira requisição subsequente negada | **Meta obrigatória:** $LER = 0\text{ s}$ (revogação síncrona/imediata na próxima leitura; proibido servir cache obsoleto) |
| **Q3** | **Conformidade de Contrato de Autorização:** Requisições não autorizadas a recursos familiares respondem com o código semântico correto de acesso negado (`403 Forbidden`), sem expor erro interno (`500`) nem *stack trace*? | **Índice de Respostas Semânticas de Autorização ($IRSA$):**<br>$$IRSA = \frac{N_{\text{respostas HTTP 403 válidas}}}{N_{\text{tentativas não autorizadas}}} \times 100\ (\%)$$ | Razão (%) | Quantidade de respostas HTTP `403` sem *stack trace* nos testes de integração HTTP | **Meta obrigatória:** $IRSA = 100\%$ *(Nota: nos testes de integração da Entrega 2 identificou-se desvio real neste indicador — `GlobalExceptionHandler` devolve HTTP `500` para `AccessDeniedException`)* |
| **Q4** | **Qualidade Estática de Segurança/Confiabilidade:** Qual é o pior nível de severidade de apontamentos abertos em rotinas de autenticação/ativação familiar? | **Severidade Máxima Aberta ($SMA$):**<br>Máximo na ordem `{Nenhuma < Info < Baixa < Média < Alta < Crítica/Blocker}` | **Ordinal** *(sem média aritmética)* | Classificação do apontamento mais grave aberto no SonarQube na classe inspecionada | **Meta obrigatória:** $SMA \le \text{Baixa}$ (zero apontamentos `Média`, `Alta` ou `Blocker` abertos em produção; decisão por pior caso e contagem por faixa, jamais média) |
| **Q5** | **Autenticidade (Proteção contra Força Bruta):** O mecanismo de login bloqueia tentativas excessivas consecutivas originadas de um mesmo cliente? | **Limite de Tentativas Consecutivas sem Bloqueio ($LTC$):**<br>Número máximo de tentativas falhas antes de HTTP `429 Too Many Requests` (contagem) | Absoluta (tentativas) | Número de requisições `POST /api/auth/login` inválidas até o primeiro `429` | **Meta obrigatória:** $3 \le LTC \le 10$ tentativas por janela de bloqueio (equilibra contenção de força bruta sem inviabilizar erros legítimos de digitação) |

---

## 3. Característica Complementar: Adequação Funcional (Corretude) e Manutenibilidade

### 3.1 Meta GQM Complementar
* **Objeto:** Cálculo de consolidação patrimonial familiar e estrutura do código de serviços familiares.
* **Propósito:** Assegurar exatidão aritmética monetária e sustentabilidade da evolução do código.
* **Foco de Qualidade:** Adequação Funcional (*Corretude Funcional*) e Manutenibilidade (*Testabilidade* e *Modificabilidade*).
* **Ponto de Vista:** Equipe de Engenharia e Mantenedores do Picsou Finance.
* **Contexto:** Evolução contínua de regras de co-propriedade (`account_ownership`), empréstimos e compartilhamento de metas.

### 3.2 Matriz GQM Complementar

| ID | Questão (GQM) | Métrica (Fórmula e Unidade) | Escala | Medida (Exemplo de Coleta) | Indicador Prescritivo (Limiar de Aceitação) |
| :---: | :--- | :--- | :---: | :--- | :--- |
| **Q6** | **Corretude Funcional:** Os cálculos de patrimônio líquido compartilhado e saldo ponderado por cota apresentam divergência de arredondamento em relação ao valor exato esperado? | **Desvio Monetário Absoluto Máximo ($DMAM$):**<br>$$DMAM = \max_i |V_{\text{calculado},i} - V_{\text{especificado},i}|\ (\text{EUR})$$ | Razão (EUR) | Diferença máxima observada entre saldo calculado e oráculo da especificação | **Meta obrigatória:** $DMAM \le 0{,}01\text{ EUR}$ (e $0{,}00\text{ EUR}$ em valores sem dízima) |
| **Q7** | **Testabilidade (Eficácia da Suíte):** Os testes automatizados das classes críticas de negócio exercitam desvios e detectam defeitos injetados? | **Cobertura de Arestas ($CA$)** e **Escore de Mutação ($EM$):**<br>$$EM = \frac{M_{\text{mortos}}}{M_{\text{gerados}} - M_{\text{equivalentes}}} \times 100\ (\%)$$ | Razão (%) | Relatórios JaCoCo (`BRANCH`) e PITest (`Mutation Coverage`) | **Meta obrigatória:** $CA \ge 80\%$ e $EM \ge 80\%$ em toda classe crítica ($V(G) \ge 10$) |
| **Q8** | **Manutenibilidade (Modificabilidade):** A complexidade estrutural e a dívida técnica de código estão sob controle para futuras alterações? | **Complexidade Ciclomática por Método ($V(G)$)** e **Tempo Estimado de Remediação (Dívida Técnica, em min)** | Absoluta / Razão (min) | Valor $V(G)$ por método e *Effort* reportado pelo SonarQube | **Meta desejada:** $V(G) \le 10$ por método (métodos acima de 10 entram em fila prioritária de refatoração/cobertura reforçada) e Dívida Técnica $= 0\text{ min}$ nas classes refatoradas |

---

## 4. Análise Explícita de Trade-offs entre Características (ISO/IEC 25010)

Projetar qualidade exige explicitar conflitos entre atributos — melhorar um atributo frequentemente impõe custo a outro:

1. **Segurança (Confidencialidade / Integridade de Revogação) $\times$ Eficiência de Desempenho:**
   * *Conflito:* Introduzir *cache* no resultado de `getFamilyDashboard` reduziria o tempo de resposta e o número de consultas SQL (melhorando *Eficiência de Desempenho*). Contudo, se um membro alternar seu compartilhamento de `ALL` para `NONE`, um cache sem invalidação imediata violaria o indicador **Q2** ($LER = 0\text{ s}$) e degradaria *Confidencialidade* e *Corretude Funcional* ao servir dados financeiros revogados.
   * *Decisão prescritiva:* Em um sistema financeiro pessoal, **Confidencialidade tem precedência sobre latência mínima** — o sistema deve priorizar consultas em lote eficientes (ex.: `sharesFor` em único `IN`) em vez de cachear respostas sensíveis com TTL demorado.
2. **Segurança (Autenticidade / *Rate Limiting*) $\times$ Usabilidade (Operabilidade):**
   * *Conflito:* Um limite de tentativas muito baixo no login (ex.: $LTC = 2$) aumenta a barreira contra ataques de força bruta, mas causa bloqueios frequentes em usuários legítimos que trocam de conta em um computador familiar compartilhado (como observado na Execução 1 do teste manual da Entrega 1).
   * *Decisão prescritiva:* Adotar a faixa $3 \le LTC \le 10$ (**Q5**) com mensagem clara indicando o tempo restante de espera, equilibrando segurança e experiência de uso.
3. **Segurança (Criptografia / PRNG Criptográfico) $\times$ Manutenibilidade e Eficiência de Recursos:**
   * *Conflito:* Instanciar `new SecureRandom()` a cada geração de token de ativação/recuperação de senha (apontado pelo SonarQube `java:S2119` em `FamilyService`) gera desperdício de entropia/recursos do SO e degrada confiabilidade/desempenho sob carga, enquanto usar `java.util.Random` seria mais rápido mas quebraria *Segurança (Autenticidade)* por previsibilidade dos tokens.
   * *Decisão prescritiva:* Reutilizar uma única instância estática *thread-safe* de `SecureRandom`, preservando segurança criptográfica sem penalizar eficiência.
