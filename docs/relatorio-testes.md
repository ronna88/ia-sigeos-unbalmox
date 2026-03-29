# Relatorio de Testes - SIGEOS IA

**Data:** 2026-03-29
**Build:** SUCCESS
**Total de testes:** 30 | Falhas: 0 | Erros: 0 | Ignorados: 0

---

## Resumo por Classe

| Classe de Teste | Testes | Status | Tempo |
|----------------|--------|--------|-------|
| `RADataProjectionTest` | 15 | PASS | 0.106s |
| `ApprovalStatusProjectionTest` | 6 | PASS | 0.579s |
| `GridDataProjectionTest` | 4 | PASS | 0.107s |
| `RaServicesImplTest` | 5 | PASS | 1.976s |

---

## Detalhamento dos Testes

### RADataProjectionTest (15 testes)

Testa parsing do JSON do Jira (Atlassian Document Format) e extracao de dados.

| Teste | O que valida |
|-------|-------------|
| `extractPlainText_comTextoSimples` | Extrai texto de um unico bloco |
| `extractPlainText_comMultiplosBlocos` | Extrai texto de multiplos paragrafos com quebra de linha |
| `extractPlainText_comContentNull` | Retorna vazio quando content e null |
| `extractPlainText_comContentVazio` | Retorna vazio quando content e lista vazia |
| `extractPlainText_ignoraInlineNaoTexto` | Ignora inlineCards (links), extrai apenas texto |
| `extractSipac_presente` | Extrai numero SIPAC com acento (Numero SIPAC: 123) |
| `extractSipac_presenteSemAcento` | Extrai numero SIPAC sem acento (Numero sipac: 123) |
| `extractSipac_ausente` | Retorna "NAO" quando SIPAC nao esta presente |
| `extractSipac_comTextoAoRedor` | Extrai SIPAC mesmo com texto antes e depois |
| `extractOsChave_noTexto` | Extrai chave UNB-XXXXX do texto plano |
| `extractOsChave_emLinkInline` | Extrai chave da URL de um inlineCard (fallback) |
| `extractOsChave_ausente` | Retorna string vazia quando nao ha OS |
| `extractOsChave_prefereTextoSobreLink` | Prioriza texto sobre link quando ambos existem |
| `deserializacaoJson_completa` | Deserializa JSON completo do Jira com todos os campos |
| `deserializacaoJson_camposDesconhecidosIgnorados` | Campos extras no JSON nao quebram a deserializacao |

### GridDataProjectionTest (4 testes)

Testa deserializacao do JSON do Grid (materiais da requisicao).

| Teste | O que valida |
|-------|-------------|
| `deserializacao_completa` | Deserializa grid com multiplas rows, incluindo id_vtiger |
| `deserializacao_semIdVtiger` | Trata id_vtiger ausente como null |
| `deserializacao_rowsVazio` | Grid sem rows retorna lista vazia |
| `deserializacao_camposDesconhecidosIgnorados` | Campos extras no JSON sao ignorados |

### ApprovalStatusProjectionTest (6 testes)

Testa deserializacao do status de aprovacao do Jira Service Desk.

| Teste | O que valida |
|-------|-------------|
| `deserializacao_comValuesPendente` | Parseia approval com finalDecision=pending |
| `deserializacao_comValuesAprovado` | Parseia approval com finalDecision=approved |
| `deserializacao_comArrayVazio` | Values vazio retorna lista vazia |
| `fromJson_valido` | Metodo estatico fromJson funciona com JSON valido |
| `fromJson_jsonInvalido_retornaNull` | fromJson retorna null para JSON invalido |
| `fromJson_camposDesconhecidosIgnorados` | Campos extras (size, isLastPage, approvers) ignorados |

### RaServicesImplTest (5 testes)

Testa a logica de orquestracao do fluxo de aprovacao com mocks dos clients externos.

| Teste | O que valida |
|-------|-------------|
| `aprovacao_iaAprova_jiraPendente_criaVtiger` | IA aprova + Jira pending = aprova no Jira + cria cotacao Vtiger |
| `aprovacao_iaAprova_jiraJaAprovado_naoChamaVtiger` | IA aprova + Jira ja aprovado = nao chama Vtiger nem approveRequest |
| `rejeicao_iaRejeita_notificaWhatsApp` | IA rejeita = notifica WhatsApp, nao toca Jira/Vtiger |
| `respostaInesperada_lancaExcecao` | Resposta fora do padrao = IntegracaoException |
| `aprovacao_valuesVazio_naoChamaVtiger` | Approval com values vazio = nao chama Vtiger |

---

## Cobertura

| Area | Coberta |
|------|---------|
| Parsing de description (ADF) | Sim - extractPlainText, extractSipac, extractOsChave |
| Deserializacao de projections | Sim - RAData, Grid, ApprovalStatus |
| Fluxo de aprovacao (IA aprova) | Sim - com Jira pendente e ja aprovado |
| Fluxo de rejeicao (IA rejeita) | Sim - notificacao WhatsApp |
| Resposta inesperada da IA | Sim - lanca excecao |
| Tolerancia a campos desconhecidos | Sim - @JsonIgnoreProperties validado |

## Dependencias de Teste Adicionadas

- `quarkus-junit5-mockito` - Mockito integrado ao Quarkus para mocks dos clients
