# Ferramentas de qualidade: configuração e uso (Entrega 2)

Os plugins ficam no [`backend/pom.xml`](../../../backend/pom.xml). Este documento trata só da classe `FinaryImportService`. Todos os comandos rodam a partir de `backend/`.

| Ferramenta | Versão | Para quê |
|---|---|---|
| JaCoCo | 0.8.12 | Cobertura estrutural. O critério **todas-arestas** corresponde à coluna *Branches* |
| PIT (pitest) + junit5-plugin | 1.30.2 / 1.2.3 | Teste de mutação (técnica baseada em defeitos) |
| SonarQube Community + sonar-maven-plugin | latest / 5.9.0.7382 | Inspeção de código |

## JaCoCo (cobertura)

```bash
mvn test -Dtest=FinaryImportServiceTest
# relatório: backend/target/site/jacoco/index.html  (pacote com.picsou.service → FinaryImportService)
```

O agente roda automaticamente em todo `mvn test`, sem precisar de flags extras.

**Antes da inspeção (04/12/2026):** ramos **65/65 (100%)**, linhas **163/163 (100%)**.

**Depois das correções do SonarQube (04/12/2026):** ramos **59/59 (100%)**, linhas **167/167 (100%)**. Print: [prints/jacoco_FinaryImportService.png](prints/jacoco_FinaryImportService.png). O número de ramos caiu porque 6 ternários repetidos viraram um único método; ver [inspecao_sonarqube/](../inspecao_sonarqube/README.md).

## PIT (mutação)

```bash
# FinaryImportService, com as duas classes de teste unitário (Trabalho 1 e Trabalho 2):
mvn test-compile org.pitest:pitest-maven:mutationCoverage \
  -DtargetClasses=com.picsou.service.FinaryImportService \
  "-DtargetTests=com.picsou.service.FinaryImportService*Test*"
# relatório: backend/target/pit-reports/index.html
```

> Os testes de integração (`*IT`) ficam fora da análise de mutação de propósito. Eles precisam de Docker e são lentos, e o PIT roda a suíte uma vez por mutante.

**Antes da inspeção (04/12/2026):** 56 mutantes, 54 mortos. **Escore de 96%** (52 mortos por falha de teste + 2 por *timeout*). Os 2 sobreviventes eram os `row == null` de `parseXlsx`, nas linhas 203 e 231.

**Depois das correções do SonarQube (04/12/2026, resultado final):** 58 mutantes, 55 mortos. **Escore de 95%**, acima dos 80% exigidos. Prints: [resumo](prints/pit_index.png) e [linha a linha](prints/pit_FinaryImportService.png).

| Status | Método / linha | Mutação | Análise |
|---|---|---|---|
| SURVIVED | `parseAccountSheet` L216 | `row == null` → `false` | **Equivalente.** Sem o `continue`, `row.getCell()` lança NPE, que o `catch (Exception)` captura, e a linha é descartada do mesmo jeito. Só muda a mensagem de log |
| SURVIVED | `parseTransactionSheet` L253 | `row == null` → `false` | **Equivalente**, pelo mesmo motivo, na aba Transactions |
| SURVIVED | `parseTransactionRow` L278 | guarda `dateStr == null` (ou `accountName == null`) → `false` | **Equivalente.** Sem a guarda, o `.trim()` lança NPE, que o `catch (Exception)` de `parseTransactionSheet` captura, e a linha é descartada. Confirmado aplicando à mão as duas variantes: a suíte inteira passa nos dois casos |

Descontando os 3 equivalentes, o escore efetivo é 55/55 = **100%**. Os testes de integração e os novos do Trabalho 2 não mudaram o escore, que já estava alto; eles cobrem classes funcionais e defeitos, não mutantes vivos.

> Antes de tirar o print, apague `backend/target/pit-reports`. Com `timestampedReports=false`, o PIT não limpa os relatórios de execuções anteriores de outras classes.

## SonarQube (inspeção)

```bash
# 1. Subir o servidor (na raiz do repositório).
docker compose -f docker-compose.sonar.yml up -d
#    Com menos de 10% de disco livre, o Elasticsearch interno não sobe. Nesse caso:
#    docker compose -f docker-compose.sonar.yml -f docker-compose.sonar.tmpfs.yml up -d
# 2. Abrir http://localhost:9000, entrar com admin/admin, trocar a senha e gerar um token
#    em My Account → Security.
# 3. Em Project Settings → Quality Profiles, escolher "Sonar way extended" para Java
#    (justificativa em ../inspecao_sonarqube/README.md).
# 4. Analisar (o verify gera o jacoco.xml, que o Sonar importa):
cd backend
mvn verify sonar:sonar -Dsonar.token=SEU_TOKEN
```

**Resultado:** 2 issues antes, 0 depois. Detalhes, prints e correções em [inspecao_sonarqube/](../inspecao_sonarqube/README.md).
