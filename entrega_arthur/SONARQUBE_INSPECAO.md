# Inspeção de código com SonarQube: `TransactionRowMapper`

**Data:** 06/12/2026 · **Servidor:** SonarQube Community Build v26.12 (`26.12.0.136340`, local, `docker-compose.sonar.yml` + `docker-compose.sonar.tmpfs.yml`) · **Projeto:** `picsou-backend`  
**Autor:** Arthur Monteiro Senra · **Disciplina:** Qualidade de Software (COS482) — UFRJ 2026.2

---

## 1. Configuração da análise

- **Perfil de qualidade:** **Sonar way extended** (perfil oficial da SonarSource, 326 regras Java).
  - O perfil padrão desta versão, *Sonar way core* (263 regras), apontou **0** issues em `TransactionRowMapper.java` e deixou passar uma complexidade cognitiva de **20** em um único método (`resolveSide`, limite 15; total da classe: **40**), porque o perfil *core* não inclui a regra `java:S3776`.
  - Foi selecionado o perfil **Sonar way extended**: o perfil oficial mais completo sem regras puramente estilísticas (como o *comprehensive*, com 608 regras).
  - Os resultados de ambos os perfis (*core* e *extended*) estão registrados abaixo para transparência.
- **Cobertura:** o SonarQube importa o relatório `backend/target/site/jacoco/jacoco.xml` gerado pelo JaCoCo durante `mvn verify`.
- **Comandos executados (a partir de `backend/`):**
  ```bash
  # Análise completa (perfil padrão core)
  mvn verify sonar:sonar -Dsonar.token=<token>

  # Reanálise focada em TransactionRowMapper (perfil Sonar way extended)
  mvn sonar:sonar -Dsonar.token=<token> \
    -Dsonar.inclusions=src/main/java/com/picsou/imports/TransactionRowMapper.java \
    -Dsonar.test.inclusions=src/test/java/com/picsou/imports/TransactionRowMapperTest.java,src/test/java/com/picsou/imports/TransactionRowMapperFunctionalTest.java \
    -Dsonar.scm.disabled=true
  ```

---

## 2. Antes

![Issues antes](prints/sonar_antes_issues.png)

| # | Linha | Regra | Qualidade / Severidade | Mensagem | Perfil que acusa |
|---|---|---|---|---|---|
| 1 | 90 (`resolveSide`) | `java:S3776` | Manutenibilidade / Alta (`CRITICAL`, `brain-overload`, débito `10min`) | *Refactor this method to reduce its Cognitive Complexity from 20 to the 15 allowed.* | extended |

*(No perfil padrão **Sonar way core**: 0 issues.)*

**Métricas da classe antes da refatoração:**
- Complexidade cognitiva: **40** *(sendo 20 concentrados em `resolveSide`)*;
- Complexidade ciclomática: **37** *(máximo por método: 15 em `resolveSide`)*;
- Linhas de código (`ncloc`): **132**;
- **0** bugs; **0** vulnerabilidades; **0** *security hotspots*; **0,0%** de duplicação;
- Cobertura (JaCoCo importado): **100,0%** (62/62 ramos e 73/73 linhas).

**Mais prints do "antes":**
- [Issue S3776 aberta](prints/sonar_antes_issue_S3776.png): exibe `resolveSide` com os **11 incrementos** que somam complexidade cognitiva **20** (`+1`, `+1`, `+2 (incl 1 for nesting)`, `+3 (incl 2 for nesting)`, `+4 (incl 3 for nesting)`, `+2`, `+1`, `+2`, `+1`, `+1`, `+2`).
- [Medidas: complexidade cognitiva 40](prints/sonar_antes_medidas_complexidade_cognitiva.png) · [complexidade ciclomática 37](prints/sonar_antes_medidas_complexidade_ciclomatica.png).

![S3776 antes: resolveSide com os 11 incrementos de complexidade cognitiva](prints/sonar_antes_issue_S3776.png)

---

## 3. Correção aplicada

### Issue 1 — `java:S3776`: complexidade cognitiva excessiva em `resolveSide` (20 → 4)

Originalmente, `resolveSide(...)` concentrava em um único bloco aninhado em 4 níveis:
1. verificação de nulidade/vazio de `sideCell`;
2. busca *case-insensitive* no `sideValueMap` (com `if` dentro de `for` dentro de `if` dentro de `if`, somando `+4`);
3. classificação léxica por tokens (`s`/`vent`/`sell`/`sale` e `b`/`ach`/`buy`);
4. fallback pelo sinal numérico de `amount` (operador ternário dentro de `if`).

O método foi decomposto por responsabilidade em 4 métodos curtos, sem aninhamento profundo, preservando a ordem exata de precedência e o comportamento observável:

| Método | Responsabilidade | Complexidade Cognitiva | V(G) (JaCoCo) |
|---|---|:---:|:---:|
| `resolveSide` | Orquestra a precedência: tenta resolver via célula (`sideCell` + `sideValueMap`) e, se nulo, aplica o fallback pelo sinal de `amount` | **4** *(era **20**)* | **4** *(era **15**)* |
| `resolveSideFromCell` | Cláusula de guarda para `sideCell` nulo/em branco, delega para `resolveSideFromMap` e depois para `resolveSideFromToken` | **3** | **4** |
| `resolveSideFromMap` | Percorre `sideValueMap` (com guarda para mapa nulo) e resolve `TransactionType` *case-insensitive* | **4** | **4** |
| `resolveSideFromToken` | Avalia os tokens léxicos de venda (`s`/`vent`/`sell`/`sale`) e compra (`b`/`ach`/`buy`) | **4** | **8** |

**Cuidados para a refatoração não alterar o comportamento:**
- A assinatura de `resolveSide` (e a API pública `map(...)`) permaneceu idêntica — nenhum teste existente precisou ser alterado.
- A condição `if (sideCell != null && !sideCell.isBlank())` foi invertida pela lei de De Morgan para a cláusula de guarda equivalente `if (sideCell == null || sideCell.isBlank()) return null;` em `resolveSideFromCell`.
- A precedência (`sideValueMap` → tokens de `SELL` → tokens de `BUY` → sinal de `amount` → `IllegalArgumentException("Cannot determine BUY/SELL")`) foi mantida inalterada.

**Ajuste na suíte de mutação após a refatoração:**
Ao reexecutar o PIT sobre a versão refatorada, o total de mutantes passou de 47 para **52**, e 1 novo mutante sobreviveu na cláusula de guarda `sideCell.isBlank()` (linha 105 de `resolveSideFromCell`): caso o `sideValueMap` contivesse uma chave vazia `""`, remover `sideCell.isBlank()` faria uma célula em branco casar com o mapa em vez de cair no fallback de `amount`. Foi adicionado o teste `RS5_sideCellEmBranco_ignoraChaveVaziaNoSideValueMapECaiNoFallbackDeAmount` em `TransactionRowMapperFunctionalTest.java`, elevando o escore de mutação novamente para **52 / 52 (100%)**.

---

## 4. Depois

![Issues depois](prints/sonar_depois_issues.png)

| Métrica da classe (`TransactionRowMapper`) | Antes | Depois |
|---|:---:|:---:|
| Issues (*Sonar way extended*) | 1 (`java:S3776`) | **0** |
| Issues (*Sonar way core*) | 0 | **0** |
| Bugs / Vulnerabilidades / *Security Hotspots* | 0 / 0 / 0 | **0 / 0 / 0** |
| Complexidade cognitiva total da classe | 40 | **35** *(−12,5%)* |
| Complexidade cognitiva máxima por método | 20 (`resolveSide`) | **10** (`map`) · **4** (`resolveSide`) |
| Complexidade ciclomática total (JaCoCo / Sonar) | 37 | **42** |
| V(G) máximo por método (JaCoCo) | 15 (`resolveSide`) | **9** (`map`) |
| Cobertura de ramos / todas-arestas (JaCoCo) | 62 / 62 (100%) | **66 / 66 (100%)** |
| Cobertura de linhas (JaCoCo) | 73 / 73 (100%) | **83 / 83 (100%)** |
| Cobertura de instruções (JaCoCo) | 342 / 342 (100%) | **367 / 367 (100%)** |
| Escore de mutação (PIT, `DEFAULTS`) | 47 / 47 (100%) | **52 / 52 (100%)** *(0 sobreviventes)* |
| Testes automatizados (`mvn verify`) | 95 unitários + 24 integração | **96 unitários + 24 integração** *(todos passando)* |

**Por que a complexidade ciclomática total subiu de 37 para 42:** a complexidade ciclomática de uma classe é a soma do $V(G)$ de cada método, e cada novo método auxiliar contribui com seu próprio ponto base (`+1`) mais eventuais guardas de retorno (`fromCell != null`, `mapped != null`). Em contrapartida, o $V(G)$ máximo de um método caiu de **15 para 9** (`resolveSide` caiu de **15 para 4**), e a **complexidade cognitiva** — que mede a dificuldade real de leitura e aninhamento — caiu de **40 para 35** (com `resolveSide` caindo **80%**, de 20 para 4).

**Mais prints do "depois":**
- [Código refatorado de `TransactionRowMapper`](prints/sonar_depois_codigo.png): exibe `resolveSide`, `resolveSideFromCell`, `resolveSideFromMap` e `resolveSideFromToken` sem nenhuma issue e com cobertura verde em todas as linhas.
- [Medidas: complexidade cognitiva 35](prints/sonar_depois_medidas_complexidade_cognitiva.png) · [complexidade ciclomática 42](prints/sonar_depois_medidas_complexidade_ciclomatica.png).
- Evidências pós-refatoração das demais ferramentas: [JaCoCo (100%)](prints/jacoco_TransactionRowMapper.png) · [PIT resumo (100%)](prints/pit_index.png) · [PIT linha a linha](prints/pit_TransactionRowMapper.png).

![Código de TransactionRowMapper depois da refatoração](prints/sonar_depois_codigo.png)

![JaCoCo depois da refatoração: 100% em instruções, ramos, linhas e métodos](prints/jacoco_TransactionRowMapper.png)

---

## 5. Observação de ambiente

Como o disco local apresentava menos de 10% de espaço livre (~15 GB livres em 228 GB), o SonarQube foi iniciado com o arquivo complementar em memória (`tmpfs`), conforme documentado pelo grupo:

```bash
docker compose -f docker-compose.sonar.yml -f docker-compose.sonar.tmpfs.yml up -d
```

Por manter os dados em memória, a cada nova subida do contêiner é necessário gerar um novo token em *My Account → Security* e atribuir o perfil *Sonar way extended* ao projeto em *Project Settings → Quality Profiles*.
