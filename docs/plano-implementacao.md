# Plano de Implementacao - Code Review SIGEOS IA

Baseado no `code-review-report.md` e no estado atual do codigo.

---

## Status dos Itens do Code Review

| # | Item | Status | Observacao |
|---|------|--------|------------|
| 5 | Externalizar IDs Hardcoded (Vtiger) | RESOLVIDO | `account_id` movido para `application.properties` via `vtiger.account.id` |
| - | Logging de dados sensiveis | RESOLVIDO | Removidos logs de payloads e sessoes do `VtigerClient` e `WhatsappClient` |
| - | Repeticao de codigo no JiraClient | RESOLVIDO | Extraidos `buildRequest()` e `sendRequest()` como metodos base |
| 1 | Testes unitarios | PENDENTE | Nenhum teste existe em `src/test/java` |
| 2 | Migrar para MicroProfile REST Client | PENDENTE (opcional) | Todos os clients usam `java.net.http.HttpClient` manual |
| 3 | Refatorar RaServicesImpl | PENDENTE | Metodo `getRADataProjection` com ~80 linhas e 6 responsabilidades |
| 4 | Padronizar tratamento de excecoes | PENDENTE | `GridClient` ainda retorna string de erro; `JiraClient` retorna `null` |
| - | Logica de negocio em Records | CANCELADO | Metodos operam sobre dados internos do record; extrair nao traz ganho real |

---

## Fase 1 - Tratamento de Erros e Resiliencia (Prioridade Alta)

### 1.1 Criar excecoes customizadas

**Objetivo:** Eliminar retorno de strings de erro e padronizar tratamento.

**Arquivos a criar:**
- `src/main/java/com/suxberger/jira/exception/IntegracaoException.java` - Excecao base para falhas de integracao
- `src/main/java/com/suxberger/jira/exception/JiraException.java` - Especifica para erros do Jira
- `src/main/java/com/suxberger/jira/exception/VtigerException.java` - Especifica para erros do Vtiger
- `src/main/java/com/suxberger/jira/exception/WhatsappException.java` - Especifica para erros do WhatsApp

**Arquivos a editar:**
- `JiraClient.java` - Substituir `return "Erro ao obter a OS"` (linha 55), `return "Erro ao obter o status de aprovacao"` (linha 83) e `return "Erro ao aprovar a solicitacao"` (linha 114) por `throw new JiraException(...)`
- `GridClient.java` - Substituir `return "Erro ao obter os dados do Grid"` por excecao
- `VtigerClient.java` - As `RuntimeException` genericas devem virar `VtigerException`
- `WhatsappClient.java` - A `RuntimeException` generica deve virar `WhatsappException`

**Arquivo a criar:**
- `src/main/java/com/suxberger/jira/exception/GlobalExceptionHandler.java` - Implementar `ExceptionMapper<IntegracaoException>` do JAX-RS para retornar respostas HTTP estruturadas (JSON com codigo, mensagem, timestamp)

**Impacto:** `RaServicesImpl` pode remover o `try-catch` generico e deixar as excecoes propagarem ate o `ExceptionMapper`.

---

### 1.2 Remover logging de dados sensiveis

**Objetivo:** Evitar exposicao de tokens e dados pessoais nos logs de producao.

**Arquivos a editar:**
- `WhatsappClient.java` linha 40 - Remover ou mascarar o log do payload (contem numero de telefone)
- `VtigerClient.java` - Log de login response contem `sessionName`. Trocar por log sem o token: `Log.info("Vtiger login OK - userId: " + userId)`
- `VtigerClient.java` - Log de payloads da cotacao pode conter dados de negocio. Manter em nivel `DEBUG` em vez de `INFO`

**Criterio:** Em producao, logs em nivel `INFO` nao devem conter tokens, sessoes, telefones ou payloads completos.

---

## Fase 2 - Refatoracao do RaServicesImpl (Prioridade Alta)

### 2.1 Extrair responsabilidades em metodos privados

**Objetivo:** Quebrar o metodo `getRADataProjection` (atualmente ~80 linhas, 6 responsabilidades) em sub-etapas claras.

**Arquivo a editar:** `RaServicesImpl.java`

**Metodos a extrair:**
1. `buscarDadosRequisicao(String chave)` - Busca RA no Jira + parse JSON (linhas 42-43)
2. `buscarMateriaisGrid(String raKey)` - Busca grid + parse (linhas 56-65)
3. `montarSolicitacaoAprovacao(String raDescription, GridDataProjection gridData)` - Monta o prompt (linhas 72-75)
4. `processarAprovacao(RADataProjection ra, GridDataProjection gridData, String raSummary)` - Aprova no Jira + cria cotacao Vtiger (linhas 89-108)
5. `processarRejeicao(String raKey, String iaResponse)` - Notifica via WhatsApp (linhas 109-113)

**Resultado esperado:** O metodo `getRADataProjection` fica com ~20 linhas, delegando para metodos com nomes que descrevem a intencao.

---

### ~~2.2 Extrair logica de parsing do RADataProjection~~ (CANCELADO)

Metodos `extractSipac()`, `extractOsChave()` e `extractPlainText()` permanecem no record `DescriptionProjection`. Operam diretamente sobre os dados internos do record; extrai-los para um service separado nao traz ganho real e aumenta burocracia.

---

## Fase 3 - Eliminacao de Codigo Repetido nos Clients (Prioridade Media)

### 3.1 Extrair metodo base no JiraClient

**Objetivo:** Eliminar a repeticao de autenticacao Basic + montagem de request nos 3 metodos do `JiraClient`.

**Arquivo a editar:** `JiraClient.java`

**Metodos a criar:**
- `private String getBasicAuth()` - Retorna o header Basic auth
- `private String executeGet(String url)` - Executa GET com auth e retorna body ou lanca excecao
- `private String executePost(String url, String body)` - Executa POST com auth e retorna body ou lanca excecao

**Resultado:** Os 3 metodos publicos (`getOs`, `getApprovalStatus`, `approveRequest`) ficam com 3-5 linhas cada.

---

### 3.2 (Opcional) Migrar para MicroProfile REST Client

**Objetivo:** Substituir `java.net.http.HttpClient` manual por interfaces declarativas do Quarkus.

**Arquivos a criar:**
- `src/main/java/com/suxberger/jira/clients/JiraRestClient.java` - Interface `@RegisterRestClient` para a API do Jira
- `src/main/java/com/suxberger/jira/clients/GridRestClient.java` - Interface para a API do Grid

**Nota:** O `VtigerClient` tem logica de autenticacao complexa (challenge + MD5 + form-urlencoded com JSON embutido) que nao se beneficia tanto da migracao. Manter com `HttpClient` manual e mais pragmatico.

**Decisao necessaria:** Avaliar se o ganho justifica o esforco, dado que o projeto ja funciona. Recomendado apenas se novos endpoints forem adicionados aos clients.

---

## Fase 4 - Testes (Prioridade Alta, Execucao Continua)

### 4.1 Testes unitarios para parsing

**Objetivo:** Garantir que mudancas no formato JSON do Jira/Grid nao quebrem silenciosamente.

**Arquivos a criar:**
- `src/test/java/com/suxberger/jira/projection/RADataProjectionTest.java`
  - Testar `extractPlainText()` com diferentes formatos de description
  - Testar `extractSipac()` com SIPAC presente, ausente ("NAO") e formato inesperado
  - Testar `extractOsChave()` com chave no texto, em link inline, e ausente
- `src/test/java/com/suxberger/jira/projection/GridDataProjectionTest.java`
  - Testar deserializacao com `id_vtiger` presente e ausente
  - Testar com `qtde` como int e como string
- `src/test/java/com/suxberger/jira/projection/ApprovalStatusProjectionTest.java`
  - Testar deserializacao com `values` como array (bug corrigido nesta sessao)
  - Testar com array vazio

### 4.2 Testes unitarios para logica de decisao

**Arquivo a criar:**
- `src/test/java/com/suxberger/jira/services/impl/RaServicesImplTest.java`
  - Mockar `JiraClient`, `GridClient`, `VtigerClient`, `WhatsappClient` e `ApprovalAgent`
  - Testar fluxo de aprovacao (IA aprova + Jira pending = Vtiger chamado)
  - Testar fluxo de aprovacao com Jira ja aprovado (nao deve chamar Vtiger)
  - Testar fluxo de rejeicao (IA rejeita = WhatsApp chamado)
  - Testar resposta inesperada da IA (deve lancar excecao)

### 4.3 Testes de integracao (futuro)

**Objetivo:** Validar o fluxo completo com servicos externos em ambiente de homologacao.

**Nota:** Requer configuracao de profiles do Quarkus (`%test`) com instancias de teste do Jira/Vtiger ou uso de WireMock para simular as APIs externas.

---

## Fase 5 - Melhorias de Producao (Prioridade Baixa)

### 5.1 Health checks

**Objetivo:** Monitorar a saude das integracoes externas.

**Arquivo a criar:**
- `src/main/java/com/suxberger/jira/health/VtigerHealthCheck.java` - Tenta `getchallenge` para validar conectividade
- `src/main/java/com/suxberger/jira/health/JiraHealthCheck.java` - Valida conexao com o Jira

### 5.2 Configuracao de logging por ambiente

**Arquivo a editar:** `application.properties`

**Adicionar:**
```properties
%prod.quarkus.log.level=INFO
%prod.quarkus.log.category."com.suxberger".level=INFO
%dev.quarkus.log.category."com.suxberger".level=DEBUG
```

Isso garante que os logs de debug (payloads, respostas completas) so aparecem em desenvolvimento.

### 5.3 Remover endpoints de teste do VtigerClient

**Arquivo a editar:** `JiraController.java`

**Endpoints a remover em producao:**
- `GET /jira/vtiger/retrieve` - Endpoint de debug
- `GET /jira/vtiger/listtypes` - Endpoint de debug
- `GET /jira/vtiger/describe` - Endpoint de debug
- `GET /jira/vtiger/query` - Endpoint de debug

**Alternativa:** Mover para um controller separado `VtigerDebugController` com `@IfBuildProfile("dev")` para que existam apenas em modo desenvolvimento.

---

## Ordem de Execucao Recomendada

| Prioridade | Fase | Estimativa |
|------------|------|-----------|
| 1 | 1.1 Excecoes customizadas + ExceptionMapper | Baixa complexidade |
| 2 | 2.1 Refatorar RaServicesImpl (metodos privados) | Baixa complexidade |
| 3 | 4.1 Testes de parsing (projections) | Media complexidade |
| 4 | 1.2 Remover logging sensivel | Baixa complexidade |
| 5 | 4.2 Testes de logica de decisao | Media complexidade |
| 6 | 3.1 Extrair metodo base no JiraClient | Baixa complexidade |
| ~~7~~ | ~~2.2 Extrair parsing para service~~ | CANCELADO |
| 8 | 5.1-5.3 Melhorias de producao | Baixa complexidade |
| 9 | 3.2 Migrar para REST Client (opcional) | Alta complexidade |

---

## Criterios de Conclusao

- Nenhum client retorna string de erro; todos lancam excecoes tipadas
- `RaServicesImpl.getRADataProjection` tem no maximo 25 linhas
- Cobertura de testes cobre todas as projections e a logica de decisao
- Logs em nivel INFO nao contem tokens, sessoes ou dados pessoais
- Endpoints de debug isolados do build de producao
