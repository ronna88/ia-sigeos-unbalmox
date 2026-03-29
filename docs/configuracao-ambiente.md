# Configuracao do Ambiente - mpe-unb-sigeos-ia

## Variaveis de Ambiente

O projeto depende de variaveis de ambiente definidas no arquivo `.env` na raiz do projeto.

### Variaveis do Jira

| Variavel | Descricao | Exemplo |
|---|---|---|
| `JIRA_INSTANCE` | Subdominio da instancia Jira (sem aspas) | `unbsigeos` |
| `JIRA_USERNAME` | Email de autenticacao no Jira | `usuario@email.com` |
| `JIRA_API_TOKEN` | Token de API gerado no Jira | Gerar em: Jira > Profile > Security > API Tokens |
| `JIRA_PROJECT_KEY` | Chave do projeto no Jira | `RA` |

### Variaveis do Ollama Cloud

| Variavel | Descricao | Exemplo |
|---|---|---|
| `OLLAMA_API_KEY` | Chave de API do Ollama Cloud | Gerar em: https://ollama.com/settings/keys |
| `OLLAMA_MODEL` | Modelo a ser utilizado (opcional, default: `llama3.1`) | `gpt-oss:120b-cloud` |

## Modelo de IA

O modelo de chat utilizado e definido pela variavel `OLLAMA_MODEL`. Se nao informada, o valor padrao e `llama3.1`.

O modelo atual configurado no `.env` e **`gpt-oss:120b-cloud`**.

## Ollama Cloud

O projeto utiliza o **Ollama Cloud** (e nao uma instancia local). A configuracao envolve:

1. **URL base**: `https://ollama.com/api` — definida em `application.properties` na propriedade `quarkus.langchain4j.ollama.base-url`

2. **Autenticacao**: O Ollama Cloud exige um header `Authorization: Bearer <API_KEY>` em cada requisicao. Como a extensao `quarkus-langchain4j-ollama` nao possui uma propriedade nativa de API key, foi criada a classe `OllamaCloudAuthProvider` que implementa `ModelAuthProvider` e injeta o header automaticamente.

3. **Dev Services desabilitado**: A propriedade `quarkus.langchain4j.ollama.devservices.enabled=false` impede que o Quarkus tente subir um container Docker local do Ollama.

## Configuracao no IntelliJ

O IntelliJ **nao carrega automaticamente** o arquivo `.env`. Para configurar:

### Opcao 1: Manualmente
1. `Run > Edit Configurations...`
2. Selecionar a configuracao de execucao
3. Em **Environment variables**, adicionar cada variavel

### Opcao 2: Plugin EnvFile (recomendado)
1. Instalar o plugin **EnvFile** (Settings > Plugins)
2. Na configuracao de execucao, aba **EnvFile**, apontar para o arquivo `.env`

**Importante**: Os valores no `.env` devem estar **sem aspas**. Valores como `JIRA_INSTANCE="unbsigeos"` causam erro porque as aspas sao incluidas literalmente.

## Arquivos Relevantes

| Arquivo | Finalidade |
|---|---|
| `.env` | Variaveis de ambiente (nao commitar — contem credenciais) |
| `src/main/resources/application.properties` | Configuracoes do Quarkus, Jira e Ollama |
| `src/main/java/com/suxberger/ai/OllamaCloudAuthProvider.java` | Provider de autenticacao para o Ollama Cloud |
| `src/main/java/com/suxberger/jira/clients/JiraClient.java` | Cliente HTTP para a API do Jira |
| `pom.xml` | Dependencias Maven (inclui `quarkus-langchain4j-ollama`) |
