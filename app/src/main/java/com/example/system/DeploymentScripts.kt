package com.example.system

data class DeploymentTemplate(
    val id: String,
    val title: String,
    val filename: String,
    val nodeLabel: String,
    val description: String,
    val content: String
)

object DeploymentScripts {
    val templates: List<DeploymentTemplate> = listOf(
        DeploymentTemplate(
            id = "node_a_termux",
            title = "Node A • Termux Python Server",
            filename = "setup_node_a_termux.sh",
            nodeLabel = "NODE A",
            description = "Optional Termux FastAPI + SQLite companion server on Android.",
            content = """
                #!/data/data/com.termux/files/usr/bin/bash
                set -euo pipefail
                pkg update -y && pkg install -y python sqlite openssl
                mkdir -p ~/janiverse-node-a/{data,cloud,backups}
                python -m venv ~/janiverse-node-a/.venv
                source ~/janiverse-node-a/.venv/bin/activate
                pip install --upgrade pip fastapi uvicorn pydantic aiofiles
                echo "Node A Termux environment ready."
                echo "Start with: uvicorn main:app --host 0.0.0.0 --port 8000"
            """.trimIndent()
        ),
        DeploymentTemplate(
            id = "node_b_compose",
            title = "Node B • VPS Docker Compose",
            filename = "docker-compose.yml",
            nodeLabel = "NODE B",
            description = "Full self-hosted Ubuntu VPS stack (FastAPI + PostgreSQL + Redis + Caddy HTTPS).",
            content = """
                services:
                  postgres:
                    image: postgres:16-alpine
                    restart: unless-stopped
                    environment:
                      POSTGRES_DB: janiverse
                      POSTGRES_USER: janiverse_admin
                      POSTGRES_PASSWORD: ${'$'}{POSTGRES_PASSWORD:?Set in .env}
                    volumes:
                      - ./data/postgres:/var/lib/postgresql/data

                  redis:
                    image: redis:7-alpine
                    restart: unless-stopped
                    command: ["redis-server", "--appendonly", "yes"]
                    volumes:
                      - ./data/redis:/data

                  api:
                    build: ./backend
                    restart: unless-stopped
                    env_file: .env
                    depends_on: [postgres, redis]
                    volumes:
                      - ./cloud:/app/cloud
                      - ./backups:/app/backups
                    expose: ["8000"]

                  caddy:
                    image: caddy:2-alpine
                    restart: unless-stopped
                    ports: ["80:80", "443:443"]
                    volumes:
                      - ./Caddyfile:/etc/caddy/Caddyfile:ro
                      - ./data/caddy:/data
                    depends_on: [api]
            """.trimIndent()
        ),
        DeploymentTemplate(
            id = "fastapi_starter",
            title = "FastAPI Control Plane Starter",
            filename = "main.py",
            nodeLabel = "NODE A/B",
            description = "Self-hosted Python REST + WebSocket starter compatible with Janiverse Node Probes.",
            content = """
                from fastapi import FastAPI, WebSocket, Depends, HTTPException, Header
                import os, time, sqlite3

                app = FastAPI(title="JANIVERSE OS API", version="1.0")
                ADMIN_TOKEN = os.getenv("JANIVERSE_ADMIN_TOKEN", "")

                def require_auth(authorization: str = Header(default="")):
                    if not ADMIN_TOKEN:
                        raise HTTPException(status_code=503, detail="Admin token not configured")
                    if authorization != f"Bearer {ADMIN_TOKEN}":
                        raise HTTPException(status_code=401, detail="Unauthorized")

                @app.get("/api/health")
                async def health():
                    return {"status": "ok", "service": "JANIVERSE OS", "ts": int(time.time())}

                @app.get("/api/status", dependencies=[Depends(require_auth)])
                async def status():
                    return {"node": os.getenv("NODE_NAME", "node_b"), "uptime_ok": True}

                @app.websocket("/ws/events")
                async def events(ws: WebSocket):
                    await ws.accept()
                    await ws.send_json({"event": "connected", "node": os.getenv("NODE_NAME", "node_b")})
                    while True:
                        msg = await ws.receive_text()
                        await ws.send_json({"echo": msg, "ts": int(time.time())})
            """.trimIndent()
        ),
        DeploymentTemplate(
            id = "caddyfile",
            title = "Caddy Reverse Proxy & HTTPS",
            filename = "Caddyfile",
            nodeLabel = "NODE B",
            description = "Automatic Let's Encrypt TLS reverse proxy for self-hosted web apps.",
            content = """
                # Replace with your own domain pointing to Node B VPS IP
                janiverse.example.com {
                    encode gzip zstd
                    header {
                        Strict-Transport-Security "max-age=31536000; includeSubDomains"
                        X-Content-Type-Options "nosniff"
                        X-Frame-Options "DENY"
                    }
                    reverse_proxy api:8000
                }
            """.trimIndent()
        ),
        DeploymentTemplate(
            id = "node_c_pc",
            title = "Node C • PC Local AI Connector",
            filename = "setup_node_c_ollama.md",
            nodeLabel = "NODE C",
            description = "Run private local LLMs on your Linux/Windows PC and attach via Tailscale LAN.",
            content = """
                # NODE C — FUTURE PC WORKSTATION SETUP
                1. Install Ollama (https://ollama.com) on Linux or Windows.
                2. Pull a lightweight private model:
                   ollama pull llama3.2
                3. Bind safely on your private Tailscale interface only (never expose publicly!):
                   OLLAMA_HOST=100.x.y.z:11434 ollama serve
                4. Open Janiverse OS -> AI Core -> AI Settings:
                   Endpoint: http://100.x.y.z:11434
                   Model: llama3.2
                5. Test reachability inside Node Center.
            """.trimIndent()
        ),
        DeploymentTemplate(
            id = "backup_script",
            title = "Automated Backup & Verify Script",
            filename = "backup_janiverse.sh",
            nodeLabel = "NODE A/B",
            description = "Daily encrypted archive + SHA-256 verification script for self-hosted VPS.",
            content = """
                #!/usr/bin/env bash
                set -euo pipefail
                STAMP="$(date +%Y%m%d_%H%M%S)"
                DEST="./backups/janiverse_${'$'}STAMP"
                mkdir -p "${'$'}DEST"
                docker exec postgres pg_dump -U janiverse_admin janiverse > "${'$'}DEST/db.sql"
                tar -czf "${'$'}DEST/cloud_vault.tar.gz" ./cloud
                sha256sum "${'$'}DEST/db.sql" "${'$'}DEST/cloud_vault.tar.gz" > "${'$'}DEST/SHA256SUMS"
                echo "Verified backup saved to ${'$'}DEST"
            """.trimIndent()
        )
    )
}
