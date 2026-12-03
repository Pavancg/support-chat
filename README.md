# SupportChat: AI-first Customer Support Platform

An AI assistant answers an online store's customers from its help articles and can look up their orders.
When it cannot help, or the customer asks for a person, the conversation is handed to a human support agent
in a live chat. Built to explore the hard parts: ordering and idempotency, not losing events, cutting AI cost,
and behaviour under overload.

## Architecture

```
 customer app ──REST──► assistant-service (8200) ──RAG──► Qdrant (help articles)
                              │   │  └──────────────► Redis (answer cache)
                              │   └─ OpenAI (chat + embeddings), tools: orderStatus, handoverToAgent
                              │ handover (REST, idempotent on conversationId)
                              ▼
 customer / agent ──REST──► chat-service (8181) ──► PostgreSQL (channels, members, events, outbox)
                              │   ├── after commit ──► delivery-service (8190) ──WebSocket──► chat windows
                              │   └── outbox ───────► Kafka (supportchat.chat-events)
                              └── /actuator/prometheus ──► Prometheus (19090) ──► Grafana (13000)
```

| Module | What it does |
|---|---|
| `assistant-service` | AI assistant: Spring AI chat, RAG over help articles, order-status and handover tools, answer cache, failure-safe handover |
| `chat-service` | Live chat: channels, members, roles, ordered and idempotent events, back-pressure, Kafka outbox. Sub-modules: `protocol`, `data`, `extension`, `biz`, `controller`, `service` |
| `delivery-service` | Stand-in for a real-time delivery service: pushes saved events to browsers over WebSocket |
| `loadtest` | k6 scenarios: smoke, baseline, ramp, stress |
| `monitoring` | Prometheus config and the Grafana dashboard |

## Run it

Needs Docker Desktop, JDK 21 and Maven. Every terminal tab:

```
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
export PATH="$JAVA_HOME/bin:$PATH"
```

Ports are chosen so this project can run next to another local setup on the default ports:

| Service | Port on this machine |
|---|---|
| PostgreSQL | 15432 |
| Qdrant REST / gRPC | 16333 / 16334 |
| Redis | 16379 |
| Kafka | 19092 |
| Prometheus / Grafana | 19090 / 13000 |
| chat / delivery / assistant service | 8181 / 8190 / 8200 |

1. **Infrastructure:** `docker compose up -d`, then `docker ps` until `supportchat-postgres` is `(healthy)`.
   The first start creates the databases `chat` and `assistant` (user and password `support`).
2. **Build:** `mvn clean install`
3. **chat-service:** `mvn -pl chat-service/service spring-boot:run -Dspring-boot.run.profiles=dev`
4. **delivery-service:** `mvn -pl delivery-service spring-boot:run`
5. **assistant-service:** `export OPENAI_API_KEY=...` (type it in the terminal, never in a file), then
   `mvn -pl assistant-service spring-boot:run`

| What | Address |
|---|---|
| chat-service Swagger | http://localhost:8181/swagger-ui.html |
| assistant-service Swagger | http://localhost:8200/swagger-ui.html |
| delivery-service viewer | http://localhost:8190 |
| Grafana | http://localhost:13000 |

## Try it

In assistant-service Swagger:

1. `POST /v1/conversations` with `{"customerId":"cust-1"}`; note the `conversationId`.
2. `POST /v1/conversations/{id}/messages`:
   - `{"text":"How do I return an item?"}`: answer from `returns.md`, with sources.
   - `{"text":"Where is my order 1001?"}`: the model calls `orderStatus`; order 1001 is SHIPPED.
   - `{"text":"Where is order 2001?"}`: not found, because 2001 belongs to `cust-2`.
   - `{"text":"I want to talk to an agent"}`: the model calls `handoverToAgent`; status `HANDED_OVER` with `chatChannelId`.
3. A new conversation with the same first question returns `"cached": true` (`GET /v1/answer-cache/stats`).

Sample orders: `cust-1` has 1001 (shipped), 1002 (processing), 1003 (delivered); `cust-2` has 2001 (cancelled).

In chat-service Swagger, get tokens from `POST /dev/token`
(`{"subject":"assistant-service","roles":["SERVICE"]}` for service calls,
`{"subject":"cust-1","roles":[]}` for the customer), add an agent with `POST /v1/channels/{id}/members`
(`{"participantId":"agent-1","role":"AGENT"}`), and send messages with `POST /v1/channels/{id}/events`
(`{"eventId":"<new uuid>","type":"MESSAGE","payload":{"text":"hello"}}`).

Watch Kafka events:

```
docker exec -it supportchat-kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:19092 \
  --topic supportchat.chat-events --from-beginning --property print.key=true --property print.headers=true
```

## Failure scenarios worth trying

| Stop | Expected |
|---|---|
| chat-service during a handover | Handover stays `HANDOVER_PENDING`; the retry job completes it after restart |
| Kafka | Sends still succeed; `event_outbox` rows wait, then publish when Kafka is back |
| Redis | Answers still arrive (`cached: false`); `errors` rises in the cache stats |
| Two identical handovers at once | Same channel returned to both (201 and 200) |
| `k6 run -e SCENARIO=stress loadtest/send-messages.js` | Excess sends get 503 + Retry-After; accepted sends stay fast |

## Load test

```
k6 run -e SCENARIO=ramp loadtest/send-messages.js     # up to 400 sends/sec
k6 run -e SCENARIO=stress loadtest/send-messages.js   # up to 2,000 sends/sec
```

Start chat-service quietly for load tests:
`-Dspring-boot.run.arguments="--spring.jpa.show-sql=false --logging.level.com.example.supportchat=WARN"`.

## Deploy to AWS EKS

`deploy/eks/cluster.yaml` creates the cluster with eksctl: 2 × t4g.medium Graviton nodes across 2 AZs, OIDC for IRSA,
the EBS CSI driver and an IAM role for the AWS Load Balancer Controller. `deploy/k8s/` holds the workloads:
PostgreSQL, Kafka, Redis and Qdrant as StatefulSets on encrypted gp3 EBS volumes, the three services with
startup/readiness/liveness probes, and one shared internet-facing ALB created from three Ingresses.

Two placeholders must be filled in before applying:

- `ACCOUNT_ID` in `deploy/k8s/2*.yaml`: your AWS account ID (the ECR registry).
- `MY_IP` in `deploy/k8s/30-ingress.yaml`: the only IP allowed through the ALB.

Secrets are never stored in the repo. Create them in the cluster:

```
kubectl -n supportchat create secret generic supportchat-secrets \
  --from-literal=DB_USERNAME=support --from-literal=DB_PASSWORD=<password> \
  --from-literal=CHAT_JWT_SECRET=$(openssl rand -hex 32) --from-literal=OPENAI_API_KEY=$OPENAI_API_KEY
```

Tear down in this order, because the ALB and EBS volumes are created by in-cluster controllers rather than by eksctl:
delete the Ingresses, then the namespace, then `eksctl delete cluster -f deploy/eks/cluster.yaml --wait`, then the ECR repositories.
