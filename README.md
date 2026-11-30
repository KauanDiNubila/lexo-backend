# Lexo — Plataforma Jurídica em Microserviços

![CI](https://github.com/KauanDiNubila/lexo-backend/actions/workflows/ci.yml/badge.svg)
![Java](https://img.shields.io/badge/Java-21-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.4-6DB33F)
![Spring Cloud](https://img.shields.io/badge/Spring%20Cloud-2024.0-6DB33F)
![Kafka](https://img.shields.io/badge/Apache%20Kafka-231F20)
![RabbitMQ](https://img.shields.io/badge/RabbitMQ-FF6600)
![React](https://img.shields.io/badge/React-Vite%20%2B%20TS-61DAFB)
![Gemini](https://img.shields.io/badge/IA-Google%20Gemini-8E75FF)
![Docker](https://img.shields.io/badge/Docker-Compose-2496ED)
![OpenAPI](https://img.shields.io/badge/OpenAPI-Swagger%20UI-85EA2D)

**SaaS de gestão para escritórios de advocacia**, construído como uma **arquitetura de microserviços** com Java 21, Spring Boot 3.4 e Spring Cloud — com **frontend em React**, **portal do cliente** e recursos de **IA de verdade** (Google Gemini).

O projeto nasceu como um monólito (porte de um backend Next.js/TypeScript) e foi **decomposto incrementalmente** (estratégia *strangler*) até **zerar o monólito**: hoje cada domínio é um serviço independente, com seu próprio banco, comunicando-se de forma síncrona (Feign) e assíncrona (Kafka e RabbitMQ).

---

## Destaques

- **9 microserviços** com service discovery (Eureka), API Gateway e banco-por-serviço (PostgreSQL).
- **Segurança distribuída**: o gateway valida o JWT e injeta identidade em headers de confiança; anti-spoofing e isolamento multi-tenant em toda query.
- **Resiliência**: *circuit breaker* (Resilience4j) com *fallback* nas chamadas entre serviços — a queda de um serviço não derruba os outros.
- **Observabilidade**: *tracing* distribuído (Micrometer + Zipkin) — uma requisição é rastreável de ponta a ponta, incluindo os saltos Feign.
- **Mensageria**: eventos de domínio (Kafka) para auditoria *event-driven* e fila de e-mails (RabbitMQ) com *retry* + *dead-letter queue*.
- **Lexo IA (real)**: resumo de processo, assistente jurídico (chat) e rascunho de petição via **Google Gemini**, num microserviço dedicado — com *fallback* heurístico que roda **sem chave e custo zero**.
- **Portal do cliente**: link público (*magic link*, sem login) onde o cliente acompanha processos, prazos, andamentos e financeiro em tempo real.
- **Documentação de API navegável**: Swagger UI de cada serviço, agregado num único ponto no gateway — testa endpoints protegidos direto pelo navegador, com o mesmo JWT que a aplicação usa.
- **Zero duplicação entre serviços**: segurança, contrato de erro, eventos de domínio e filas de e-mail vivem em três bibliotecas compartilhadas (`lexo-common`, `lexo-messaging`, `lexo-signing`), não copiadas em cada microserviço.
- **Frontend completo** (React + Vite + TypeScript): landing page, app do escritório e portal, no mesmo repositório.

---

## Arquitetura

```mermaid
flowchart TB
    FE["Frontend React + Portal do cliente"] --> GW["API Gateway :8090<br/>valida JWT · injeta X-User-* · roteia"]
    GW -. descobre .-> EUREKA["Eureka :8761"]

    GW --> AUTH["auth :8082"]
    GW --> CLI["cliente :8083"]
    GW --> PROC["processo :8086"]
    GW --> FIN["financeiro :8081"]
    GW --> IA["ia :8087"]
    GW --> AUD["auditoria :8084"]

    AUTH --> DBA[("lexo_auth")]
    CLI --> DBC[("lexo_cliente")]
    PROC --> DBP[("lexo_processo")]
    FIN --> DBF[("lexo_financeiro")]
    AUD --> DBAU[("lexo_auditoria")]

    PROC -- Feign --> CLI
    PROC -- Feign --> AUTH
    FIN -- Feign --> CLI
    FIN -- Feign --> PROC
    CLI -- Feign portal --> PROC
    CLI -- Feign portal --> FIN

    CLI -- eventos --> KAFKA[["Apache Kafka"]]
    PROC -- eventos --> KAFKA
    KAFKA --> AUD
    AUTH -- email --> RABBIT[["RabbitMQ + DLQ"]]
    PROC -- email --> RABBIT
    RABBIT --> NOT["notificacao :8085"]
    CLI -. cache .-> REDIS[["Redis"]]
    PROC -. cache .-> REDIS
    GW -. rate limit .-> REDIS
    IA --> GEMINI["Google Gemini"]
```

**Por que estas decisões?**

- **Microserviços** — para exercitar arquitetura distribuída (discovery, gateway, resiliência, observabilidade). Para um produto real em estágio inicial, um monólito modular seria mais pragmático; aqui o objetivo é dominar os padrões.
- **Banco por serviço** — cada serviço evolui e escala de forma independente; o custo é não ter `JOIN` entre domínios, resolvido com Feign (síncrono) e eventos (assíncrono).
- **Kafka *e* RabbitMQ** — Kafka é um *log de eventos* durável para vários consumidores (auditoria); RabbitMQ é uma *fila de tarefas* com retry/DLQ para trabalho pontual (e-mail).
- **Autenticação no gateway** — o JWT é validado uma vez na borda, que injeta a identidade nos serviços; eles não revalidam o token e permanecem simples e stateless.

### Arquitetura interna dos serviços

Cada serviço segue a arquitetura hexagonal (portas e adaptadores). O domínio não conhece framework; a
aplicação orquestra casos de uso através de portas; os adaptadores falam com o mundo (HTTP, filas, banco,
Gemini, Redis, SMTP).

```
app.lexo
├── domain/                  # regras e tipos do negócio, Java puro
├── application/
│   ├── port/in/             # casos de uso (o que o serviço oferece)
│   ├── port/out/            # o que o serviço precisa do mundo
│   └── service/             # implementação dos casos de uso (único lugar com @Transactional)
├── adapter/
│   ├── in/                  # web, event, schedule, queue, gateway: traduzem para os casos de uso
│   └── out/                 # persistence, gemini, redis, mail, jwt: implementam as portas de saída
└── config/                  # configuração do Spring, CORS, segredos
```

As regras de dependência são checadas por testes de arquitetura (ArchUnit) em cada serviço: o domínio não
importa Spring nem JPA, a aplicação não importa adaptadores, e adaptadores de entrada e de saída não se
enxergam. A migração foi feita serviço a serviço, com os testes de comportamento escritos antes e rodando
sem alteração depois. As decisões estão em [`docs/adr`](docs/adr/README.md). O `api-gateway` mantém as
portas reativas (`Mono`), porque roda sobre Netty.

### Serviços

| Serviço | Porta | Banco | Responsabilidade |
|---------|-------|-------|------------------|
| **discovery-server** | 8761 | — | Eureka: registro e descoberta de serviços |
| **api-gateway** | 8090 | — | Porta de entrada única; valida JWT e roteia |
| **auth-service** | 8082 | `lexo-auth-db` (5434) | Autenticação, usuários, organizações, senha, 2FA, equipe |
| **cliente-service** | 8083 | `lexo-cliente-db` (5435) | Clientes (CPF/CNPJ) + agregação do portal do cliente |
| **processo-service** | 8086 | `lexo-processo-db` (5437) | Processos, agenda (prazos) e andamentos |
| **financeiro-service** | 8081 | `lexo-financeiro-db` (5438) | Honorários |
| **auditoria-service** | 8084 | `lexo-auditoria-db` (5436) | Log de auditoria (consome eventos do Kafka) |
| **notificacao-service** | 8085 | — | Envio de e-mails (consome fila do RabbitMQ) |
| **ia-service** | 8087 | — | Recursos de IA (resumo, chat, petição) via Google Gemini |

---

## Padrões de comunicação

| Padrão | Tecnologia | Onde |
|--------|-----------|------|
| **Síncrono** | OpenFeign + Resilience4j (circuit breaker) | processo → cliente/auth; financeiro → cliente/processo; cliente → processo/financeiro (portal) |
| **Eventos de domínio** | Apache Kafka | cliente e processo **publicam** (`CLIENTE_CRIADO`, `PROCESSO_CRIADO`); auditoria **consome** |
| **Filas de tarefas** | RabbitMQ (retry + dead-letter queue) | auth e processo **enfileiram** e-mails; notificacao **consome** |
| **Cache** | Redis | cache de leitura (chave por tenant) + rate limiting (geral no gateway + login/IA) |
| **Autenticação interna** | Header `X-Internal-Key` | protege os endpoints `/internal/**` (serviço-a-serviço) |

### Cache (Redis)

Os serviços de leitura mais pesada (cliente e processo) usam **cache-aside** com Redis:
na primeira leitura o resultado é gravado no cache com **chave por organização**
(`organizationId`) e **TTL** configurável; nas escritas (criar/atualizar/excluir) o
cache daquela organização é **invalidado** (`@CacheEvict`), evitando servir dado
desatualizado. Como a chave inclui o *tenant*, um escritório nunca lê o cache de
outro. O Redis também mantém o **rate limiting**: geral no gateway (token bucket por IP,
à frente de toda rota) e específico de login/IA (contador por e-mail/organização) —
compartilhado entre todas as instâncias de cada serviço.

---

## Segurança distribuída

- O **gateway** é o único ponto que valida o **JWT** (HS256, segredo compartilhado).
- Após validar, injeta a identidade em headers de confiança: `X-User-Id`, `X-Org-Id`, `X-User-Role`, `X-User-Name`, `X-User-Email`.
- Os serviços **confiam nesses headers** (via `HeaderAuthenticationFilter`) — não revalidam o token.
- **Headers assinados**: o gateway assina a identidade com HMAC (`X-Gateway-Sig` + `X-Gateway-Ts`, janela de tempo curta); cada serviço verifica a assinatura antes de confiar nos headers — um header forjado sem a chave do gateway, ou reenviado fora da janela, é recusado.
- **Anti-spoofing**: o gateway **remove** quaisquer headers `X-User-*` enviados pelo cliente antes de rotear.
- **Multi-tenancy**: toda query filtra por `organizationId` — um escritório nunca vê dados de outro.
- **Serviço-a-serviço**: os endpoints `/internal/**` exigem uma chave interna (`X-Internal-Key`).
- **Seguro por padrão**: o gateway e o auth-service **recusam iniciar** com o segredo default do JWT fora do profile `dev` — em qualquer outro ambiente é obrigatório definir `AUTH_SECRET`.
- **Rate limiting geral no gateway**: *token bucket* (Redis) por IP, à frente de toda rota — barra flood e scraping antes mesmo da autenticação, cobrindo os endpoints que não têm um limite próprio.
- **Proteção da IA**: as rotas `/api/ia/**` exigem passagem pelo gateway autenticado (header `X-Org-Id`) e têm **rate limit por organização** — evita abuso e estouro de cota do provedor de IA.

---

## Lexo IA

Um microserviço dedicado (`ia-service`) que integra o **Google Gemini** (free tier). Sem chave configurada, ele responde com um *fallback* heurístico — o produto **funciona e demonstra a arquitetura com custo zero**, e "liga" a IA real ao definir a variável `GEMINI_API_KEY`.

| Recurso | Rota | O que faz |
|---------|------|-----------|
| **Resumir processo** | `POST /api/ia/resumir-processo` | Resume o processo (status + prazos) para o advogado |
| **Assistente jurídico** | `POST /api/ia/chat` | Chat multi-turno, com contexto opcional de processo |
| **Rascunho de petição** | `POST /api/ia/rascunhar-peticao` | Gera a minuta de uma peça, com placeholders para revisão |

> Chave gratuita em [aistudio.google.com](https://aistudio.google.com). Modelo padrão: `gemini-2.5-flash`.

---

## Documentação da API

Cada um dos 6 serviços de negócio (auth, cliente, processo, financeiro, auditoria e ia) gera sua própria especificação OpenAPI a partir dos controllers
(springdoc), sem anotação manual em endpoint nenhum. O gateway agrega as seis num Swagger UI só:

**http://localhost:8090/swagger-ui.html**

Em produção o Swagger vem desligado: o `docker-compose.prod.yml` define `SPRINGDOC_API_DOCS_ENABLED` e
`SPRINGDOC_SWAGGER_UI_ENABLED` como `false` para todos os serviços. Só o ambiente de desenvolvimento o serve.

O seletor no topo troca entre os serviços. O botão **Authorize** aceita o `accessToken` de
`POST /api/auth/login` — como cada spec declara o gateway como `servers`, testar por ali passa de
verdade pelo `AutenticacaoGatewayFilter`, então o Bearer descrito na doc é o mesmo que a aplicação usa
(não uma simulação: o gateway traduz o token para os headers assinados que os serviços entendem).
Rotas `/internal/**` (serviço-a-serviço, protegidas por `X-Internal-Key`) ficam fora da doc pública,
já que o gateway nem as roteia.

---

## Frontend (`/frontend`)

SPA em **React + Vite + TypeScript**, tema claro/escuro, componentes shadcn/ui, que consome o backend via gateway:

- **Landing page** pública e **app do escritório** — dashboard com KPIs reais, clientes, processos, agenda, financeiro (com relatório por período), equipe e configurações (organização, perfil, senha, 2FA e auditoria).
- **Lexo IA**: chat jurídico e rascunho de petição na mesma tela, em abas; respostas renderizadas em markdown.
- **Convite de equipe por e-mail**: quem convida define o papel; o convidado recebe um link (`/convite/:token`) que expira, ativa a conta e cai direto no login.
- **Portal do cliente**: página pública `/portal/:token` onde o cliente acompanha processos, prazos, andamentos e situação financeira — sem login.
- Menu lateral recolhível, monocromático (cor reservada para ação primária, não para navegação), com transição suave entre landing e login.
- Código dividido por rota — quem abre a landing não baixa o bundle do app nem a biblioteca 3D do fundo animado.

```bash
cd frontend
npm install
npm run dev          # http://localhost:5180
```

---

## Stack

| Camada | Tecnologia |
|--------|-----------|
| Backend | Java 21 · Spring Boot 3.4 · Spring Cloud 2024 (Eureka, Gateway, OpenFeign, LoadBalancer) |
| Resiliência / Observabilidade | Resilience4j (circuit breaker) · Micrometer Tracing + Zipkin |
| Bancos | PostgreSQL (um por serviço) · Redis (cache/rate limit) |
| Mensageria | Apache Kafka (KRaft) · RabbitMQ (retry + DLQ) |
| Segurança | JWT (jjwt) · BCrypt · TOTP (2FA) |
| IA | Google Gemini (free tier) com fallback heurístico |
| Documentação | springdoc-openapi (Swagger UI agregado no gateway) |
| Frontend | React · Vite · TypeScript · Tailwind CSS · shadcn/ui · lucide-react |
| Build / Testes | Maven (multi-módulo) · JUnit 5 · MockMvc · H2 |

---

## Como rodar

### Opção 1 — Docker (recomendado): sobe TUDO com um comando

Requer apenas **Docker**. Constrói e sobe os 9 microserviços + infraestrutura + frontend.

```bash
docker compose up -d --build
```

Aguarde ~1-2 min (registro no Eureka) e acesse:

- **Frontend**: http://localhost:3000
- **Gateway**: http://localhost:8090 · **Eureka**: http://localhost:8761
- **Zipkin**: http://localhost:9411 · **Mailpit**: http://localhost:8025 · **RabbitMQ**: http://localhost:15673 (guest/guest)

```bash
docker compose down            # para tudo
docker compose down -v         # para tudo e apaga os dados dos bancos
```

> **Lexo IA**: para ligar a IA real, exporte `GEMINI_API_KEY` antes do `up` (senão roda em modo mock):
> `export GEMINI_API_KEY=sua-chave` (ou coloque num arquivo `.env` na raiz).

> `scripts/dev-up.sh` faz o mesmo `docker compose up -d`, espera o gateway responder em
> `/actuator/health` e mostra o status de cada container — útil pra não ficar checando na mão.

### Opção 2 — Local sem containers (Windows)

Sobe a infra no Docker e os serviços como jars (útil para desenvolver). Requer JDK 21 e os jars compilados (`mvn -DskipTests package`).

```powershell
powershell -ExecutionPolicy Bypass -File scripts\start-all.ps1   # infra + Eureka + serviços + gateway + frontend
powershell -ExecutionPolicy Bypass -File scripts\stop-all.ps1    # derruba os processos (mantém o Docker)
```

### Opção 3 — Manual (passo a passo)

#### 1. Infraestrutura (Docker)

O `docker compose up -d` sem argumentos sobe também os serviços e o frontend. Para subir só a infraestrutura:

```bash
docker compose up -d auth-db cliente-db processo-db financeiro-db auditoria-db redis kafka rabbitmq zipkin mailpit
```

#### 2. Compile

```bash
mvn clean package
```

#### 3. Suba os serviços (Eureka primeiro)

Defina o profile `dev` antes (o gateway e o auth-service recusam iniciar com o segredo default fora de `dev`):
`export SPRING_PROFILES_ACTIVE=dev` (Linux/Mac) · `$env:SPRING_PROFILES_ACTIVE="dev"` (PowerShell).

```bash
java -jar discovery-server/target/discovery-server-0.1.0.jar       # 8761 (primeiro!)
java -jar api-gateway/target/api-gateway-0.1.0.jar                 # 8090
java -jar auth-service/target/auth-service-0.1.0.jar               # 8082
java -jar cliente-service/target/cliente-service-0.1.0.jar         # 8083
java -jar processo-service/target/processo-service-0.1.0.jar       # 8086
java -jar financeiro-service/target/financeiro-service-0.1.0.jar   # 8081
java -jar auditoria-service/target/auditoria-service-0.1.0.jar     # 8084
java -jar notificacao-service/target/notificacao-service-0.1.0.jar # 8085
java -jar ia-service/target/ia-service-0.1.0.jar                   # 8087
```

#### 4. (Opcional) Ligue a IA real

```bash
# Windows (variável de ambiente do usuário) — depois reinicie o ia-service:
setx GEMINI_API_KEY "sua-chave-do-aistudio"
```

Sem a chave, a Lexo IA roda em modo *fallback* (mock) — nada quebra.

#### 5. Use a API (tudo pelo gateway, porta 8090)

```bash
# Registrar (rota pública)
curl -X POST http://localhost:8090/api/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"organizationName":"Meu Escritorio","name":"Ana","email":"ana@x.com",
       "password":"senha12345","confirmPassword":"senha12345"}'

# Usar o token retornado nas rotas protegidas
curl http://localhost:8090/api/clientes -H "Authorization: Bearer <TOKEN>"
```

Painéis úteis: **Eureka** (8761) · **Zipkin** (9411) · **Mailpit** (8025) · **RabbitMQ** (15673, guest/guest).

---

## Deploy

Stack de produção separada (`docker-compose.prod.yml`), só com o Caddy publicando porta —
TLS automático via Let's Encrypt, segredos obrigatórios (o Compose recusa subir sem eles) e
os serviços recusando iniciar com a chave de assinatura default fora do profile `dev`.
Passo a passo completo em [`docs/deploy.md`](docs/deploy.md).

---

## Portas

| Porta | O quê |
|-------|-------|
| 8090 | API Gateway (entrada única) |
| 8081–8087 | Serviços (financeiro, auth, cliente, auditoria, notificacao, processo, ia) |
| 8761 | Eureka |
| 3000 | Frontend (Docker) |
| 5180 | Frontend (Vite, `npm run dev`) |
| 5434–5438 | PostgreSQL (um por serviço) |
| 6380 | Redis · 9094 Kafka · 5673/15673 RabbitMQ · 9411 Zipkin · 1025/8025 Mailpit |

---

## Testes

```bash
mvn test
```

Os testes de domínio e de casos de uso rodam em memória, com fakes. Os de comportamento e de integração
sobem a aplicação de verdade com **Testcontainers** (Postgres, Kafka, RabbitMQ e Redis, conforme o
serviço), então **precisam do Docker rodando**. Cada serviço tem também um teste de arquitetura (ArchUnit).
O `api-gateway` é testado só por HTTP: gateway real com as rotas de produção, Redis em contêiner e um
serviço de destino simulado.

---

## Estrutura

```
lexo-backend/
├── pom.xml                 # POM pai (multi-módulo + BOM Spring Cloud)
├── docker-compose.yml      # infraestrutura
├── scripts/                # dev-up / start-all / stop-all
├── lexo-signing/           # assinatura HMAC dos headers e chave de corte de sessão (JDK puro)
├── lexo-messaging/         # contratos de evento, tarefa de e-mail e topologia das filas
├── lexo-common/            # segurança, contrato de erro, paginação, BaseEntity, OpenAPI
├── docs/adr/               # decisões de arquitetura (índice em docs/adr/README.md)
├── discovery-server/       # Eureka
├── api-gateway/            # Spring Cloud Gateway + validação de JWT
├── auth-service/           # autenticação, usuários, 2FA
├── cliente-service/        # clientes + portal do cliente
├── processo-service/       # processos, agenda, andamentos
├── financeiro-service/     # honorários
├── auditoria-service/      # auditoria (event-driven)
├── notificacao-service/    # e-mails (consumidor RabbitMQ)
├── ia-service/             # IA (Google Gemini)
└── frontend/               # SPA React + Vite + TypeScript
```

---

## Roadmap

- Config Server centralizado.
- Captura de publicações (DJe) → geração automática de prazos.
- Jurimetria (relatórios/BI) e integração de cobrança (PIX/boleto).
