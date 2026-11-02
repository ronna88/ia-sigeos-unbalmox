# Deploy na VPS com Docker + CI/CD com GitHub Actions

Guia para colocar o projeto `mpe-unb-sigeos-ia` (Quarkus 3.x, Java 17) rodando em um container Docker na sua VPS, com deploy automatico via GitHub Actions a cada push na branch `main`.

---

## Visao Geral

```
[Push na main] --> [GitHub Actions] --> [Build + Push imagem no GHCR] --> [SSH na VPS] --> [Pull + Restart container]
```

**Pre-requisito:** o codigo do projeto deve estar no repositorio GitHub antes de executar qualquer passo deste guia.

---

## Parte 1 - Preparar a VPS

### 1.1 Instalar Docker

```bash
# Ubuntu/Debian
sudo apt update
sudo apt install -y docker.io docker-compose-plugin
sudo systemctl enable docker
sudo systemctl start docker

# Adicionar seu usuario ao grupo docker (para rodar sem sudo)
sudo usermod -aG docker $USER
# Sair e entrar novamente para aplicar
```

### 1.2 Criar diretorio do projeto

```bash
mkdir -p ~/sigeos-ia
```

### 1.3 Criar arquivo de variaveis de ambiente

Crie o arquivo `~/sigeos-ia/.env` com os valores reais das suas credenciais:

```bash
nano ~/sigeos-ia/.env
```

Conteudo:

```env
# Jira
JIRA_INSTANCE=seu-instance
JIRA_USERNAME=seu-email@example.com
JIRA_API_TOKEN=seu-token-jira
JIRA_PROJECT_KEY=sua-chave

# Grid (plugin Jira)
GRID_API_URL=https://api.grid.com/v1/
GRID_API_KEY=sua-api-key-grid
GRID_ID=seu-grid-id
GRID_ACCOUNT_ID=seu-account-id

# Vtiger
# false = nao cria cotacao no Vtiger (so para teste local; padrao true)
VTIGER_ENABLED=true
VTIGER_URL=https://seu-vtiger.com
VTIGER_USERNAME=seu-usuario-vtiger
VTIGER_ACCESS_KEY=sua-access-key-vtiger
VTIGER_ACCOUNT_ID=seu-account-id-vtiger

# Trakis (almoxarifado) - integracao opcional, desligada por padrao
ALMOX_ENABLED=false
# Use o nome do container da UnB na rede compartilhada, nunca http://almox-app:3000
ALMOX_URL=http://unb-almox-app-1:3000/api/v1
ALMOX_TOKEN=token-do-perfil-API_IA
# Timeout (s) das chamadas ao Trakis (padrao 5)
ALMOX_TIMEOUT_SECONDS=5
# Chave do header X-Reprocess-Key da rota POST /almox?chave=RA-xxx. Vazia = rota desligada (403)
ALMOX_REPROCESS_KEY=gere-uma-chave-longa-e-aleatoria

# WhatsApp (Wuzapi)
WHATSAPP_URL=http://localhost:8081/chat/send/text
WHATSAPP_TOKEN=seu-token-wuzapi
# Um ou mais destinatarios, separados por virgula
WHATSAPP_PHONE=5561999999999,5561888888888

# Ollama (LLM)
OLLAMA_API_KEY=sua-key
OLLAMA_MODEL=llama3.1
```

Proteja o arquivo:

```bash
chmod 600 ~/sigeos-ia/.env
```

### 1.4 Criar docker-compose.yml na VPS

```bash
nano ~/sigeos-ia/docker-compose.yml
```

Conteudo:

```yaml
services:
  sigeos-ia:
    image: ghcr.io/SEU_USUARIO_GITHUB/mpe-unb-sigeos-ia:latest
    container_name: sigeos-ia
    expose:
      - "8080"
    env_file:
      - .env
    restart: unless-stopped
    networks:
      - npm_network

networks:
  npm_network:
    external: true
```

> Substitua `SEU_USUARIO_GITHUB` pelo seu username do GitHub (em minusculas).

> **Nota:** o container usa `expose` (porta interna) em vez de `ports` (porta no host). O acesso externo e gerenciado pelo Nginx Proxy Manager (NPM). No NPM, crie um Proxy Host apontando para `sigeos-ia:8080`. A rede `npm_network` deve ser a mesma rede Docker onde o NPM esta rodando — ajuste o nome se necessario (verifique com `docker network ls`).

### 1.5 Configurar acesso SSH para o GitHub Actions

Na VPS, crie uma chave SSH dedicada para este projeto:

```bash
ssh-keygen -t ed25519 -f ~/.ssh/github_deploy_sigeos -N ""
cat ~/.ssh/github_deploy_sigeos.pub >> ~/.ssh/authorized_keys
cat ~/.ssh/github_deploy_sigeos
# Copie a chave privada (vai usar no passo 2.1)
```

> Use uma chave separada por projeto. Assim, revogar acesso de um projeto nao afeta os outros.

---

## Parte 2 - Configurar o GitHub

### 2.1 Adicionar Secrets no repositorio

Va em **Settings > Secrets and variables > Actions** e adicione:

| Secret | Valor |
|--------|-------|
| `VPS_HOST` | IP ou dominio da sua VPS |
| `VPS_USER` | Usuario SSH (ex: `ubuntu`, `root`) |
| `VPS_SSH_KEY` | Conteudo inteiro da chave privada `~/.ssh/github_deploy_sigeos` |
| `VPS_PORT` | Porta SSH (geralmente `22`) |

### 2.2 Habilitar GitHub Container Registry (GHCR)

O GHCR (GitHub Container Registry) e o registro de imagens Docker do proprio GitHub. As imagens ficam em `ghcr.io/SEU_USUARIO/mpe-unb-sigeos-ia` e aparecem na aba **Packages** do seu perfil.

**No GitHub Actions (push da imagem):** funciona automaticamente com o `GITHUB_TOKEN` gerado pelo workflow, desde que tenha a permissao `packages: write` (ja esta no workflow da Parte 3). Nao precisa configurar nada extra.

**Na VPS (pull da imagem):** depende da visibilidade do repositorio:

#### Repositorio publico

Nenhuma configuracao necessaria. A VPS consegue fazer `docker compose pull` sem autenticacao.

#### Repositorio privado

A VPS precisa se autenticar no GHCR para conseguir baixar a imagem. Isso e feito uma unica vez:

1. No GitHub, crie um **Personal Access Token (classic)**:
   - Va em **Settings > Developer settings > Personal access tokens > Tokens (classic)**
   - Clique em **Generate new token (classic)**
   - De um nome descritivo (ex: `vps-sigeos-ghcr`)
   - Permissao necessaria: marque apenas `read:packages`
   - Validade: recomendado **sem expiracao** para nao quebrar o deploy automatico
   - Clique em **Generate token** e copie o token gerado

2. Na VPS, faca login no GHCR com o token:
   ```bash
   echo "TOKEN_GERADO" | docker login ghcr.io -u SEU_USUARIO_GITHUB --password-stdin
   ```
   Substitua `TOKEN_GERADO` pelo token copiado e `SEU_USUARIO_GITHUB` pelo seu username (em minusculas).

3. Verifique que o login foi salvo:
   ```bash
   cat ~/.docker/config.json
   # Deve conter uma entrada para ghcr.io
   ```

As credenciais ficam salvas em `~/.docker/config.json` e todos os proximos `docker compose pull` funcionam automaticamente sem precisar repetir o login.

---

## Parte 3 - Criar o workflow no repositorio

Crie o arquivo `.github/workflows/deploy.yml` no repositorio e faca push na `main`:

```yaml
name: Build e Deploy

on:
  push:
    branches: [main]

env:
  IMAGE_NAME: ghcr.io/${{ github.repository_owner }}/mpe-unb-sigeos-ia
  IMAGE_TAG: ${{ github.sha }}

jobs:
  build:
    runs-on: ubuntu-latest
    permissions:
      contents: read
      packages: write

    steps:
      - name: Checkout
        uses: actions/checkout@v4

      - name: Setup Java 17
        uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: 17
          cache: maven

      - name: Build com Maven
        run: ./mvnw package -DskipTests

      - name: Login no GHCR
        uses: docker/login-action@v3
        with:
          registry: ghcr.io
          username: ${{ github.actor }}
          password: ${{ secrets.GITHUB_TOKEN }}

      - name: Build e Push da imagem Docker
        run: |
          docker build -f src/main/docker/Dockerfile.jvm -t $IMAGE_NAME:$IMAGE_TAG -t $IMAGE_NAME:latest .
          docker push $IMAGE_NAME:$IMAGE_TAG
          docker push $IMAGE_NAME:latest

  deploy:
    runs-on: ubuntu-latest
    needs: build

    steps:
      - name: Deploy na VPS via SSH
        uses: appleboy/ssh-action@v1
        with:
          host: ${{ secrets.VPS_HOST }}
          username: ${{ secrets.VPS_USER }}
          key: ${{ secrets.VPS_SSH_KEY }}
          port: ${{ secrets.VPS_PORT }}
          script: |
            cd ~/sigeos-ia
            docker compose pull
            docker compose up -d
            docker image prune -f
```

> As variaveis `IMAGE_NAME` e `IMAGE_TAG` sao resolvidas automaticamente pelo GitHub Actions. `github.repository_owner` vira seu username e `github.sha` vira o hash do commit. Nao precisa configurar nada.

Ao fazer push deste arquivo na `main`, o workflow e disparado automaticamente e realiza o primeiro deploy.

---

## Parte 4 - Verificar o deploy

Apos o push do workflow, acompanhe a execucao em **Actions** no repositorio GitHub. Quando o workflow concluir com sucesso, verifique na VPS:

```bash
# Container rodando?
docker ps

# Logs da aplicacao
docker logs -f sigeos-ia

# Testar a API (via rede interna do Docker)
docker exec sigeos-ia curl -s http://localhost:8080/q/health
```

Se o NPM ja estiver configurado com o Proxy Host, teste tambem pelo dominio externo.

---

## Parte 5 - Comandos uteis na VPS

```bash
# Ver status do container
docker ps

# Ver logs em tempo real
docker logs -f sigeos-ia

# Reiniciar o container
cd ~/sigeos-ia && docker compose restart

# Parar o container
cd ~/sigeos-ia && docker compose down

# Atualizar manualmente (sem esperar o CI)
cd ~/sigeos-ia && docker compose pull && docker compose up -d

# Ver uso de recursos
docker stats sigeos-ia

# Ver qual rede Docker o NPM usa
docker network ls
```

---

## Parte 6 - Checklist

### Na VPS
- [ ] Docker instalado e rodando
- [ ] Diretorio `~/sigeos-ia` criado
- [ ] Arquivo `.env` com todas as variaveis preenchidas
- [ ] Arquivo `docker-compose.yml` criado (com `expose` e rede do NPM)
- [ ] Chave SSH dedicada criada e adicionada ao `authorized_keys`
- [ ] (Se repo privado) Login no GHCR feito com token pessoal

### No GitHub
- [ ] Codigo do projeto no repositorio
- [ ] Secrets configurados: `VPS_HOST`, `VPS_USER`, `VPS_SSH_KEY`, `VPS_PORT`
- [ ] Arquivo `.github/workflows/deploy.yml` commitado na `main`

### No NPM (Nginx Proxy Manager)
- [ ] Proxy Host criado apontando para `sigeos-ia:8080`
- [ ] SSL configurado (se aplicavel)

### Validacao
- [ ] Push na main dispara o workflow
- [ ] Workflow conclui com sucesso (verde) no GitHub Actions
- [ ] Imagem aparece em `https://github.com/SEU_USUARIO?tab=packages`
- [ ] Container rodando na VPS (`docker ps`)
- [ ] API respondendo pelo dominio configurado no NPM

---

## Troubleshooting

**Container nao inicia / reinicia em loop:**
```bash
docker logs sigeos-ia
```
Geralmente e variavel de ambiente faltando no `.env`.

**Erro de permissao no GHCR (403/denied):**
- Repo privado: faca `docker login ghcr.io` na VPS com um token pessoal (veja item 2.2)
- No workflow: verifique se `permissions.packages: write` esta presente

**Container nao acessivel pelo NPM:**
```bash
# Verificar se o container esta na mesma rede do NPM
docker inspect sigeos-ia --format '{{json .NetworkSettings.Networks}}' | python3 -m json.tool

# Listar redes disponiveis
docker network ls

# Se a rede estiver errada, ajuste o nome em docker-compose.yml e recrie:
cd ~/sigeos-ia && docker compose down && docker compose up -d
```

**Imagem muito grande:**
O Dockerfile.jvm gera uma imagem de ~400MB. Se quiser reduzir, considere o build nativo (`Dockerfile.native`), mas exige mais RAM no CI (~6GB).
