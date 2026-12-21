# Quiz Master: manual deployment guide

Written 2026-12-20. Follow it top to bottom on a fresh Ubuntu 24.04 server. Result: the site runs at `https://your-domain` with the React app, the API on the same address, PostgreSQL, daily backups and HTTPS.

What you need: one Linux server (2 vCPU, 4 GB RAM, 40 GB disk is enough to start), a domain name pointed at the server's IP (an `A` record), SSH access with sudo.

Never put real passwords or keys in Git. Every secret below is new for each environment (test and production get different ones).

---

## 1. Install the software

```bash
sudo apt update && sudo apt -y upgrade
sudo apt -y install openjdk-17-jre-headless postgresql nginx certbot python3-certbot-nginx git curl
# Node.js 20 (only to build the frontend; you can also build on your laptop and copy the build folder)
curl -fsSL https://deb.nodesource.com/setup_20.x | sudo -E bash - && sudo apt -y install nodejs
```

## 2. Create the database

```bash
sudo -u postgres psql <<'SQL'
CREATE USER quizmaster_app WITH PASSWORD 'PUT-A-NEW-LONG-PASSWORD-HERE';
CREATE DATABASE quizmaster OWNER quizmaster_app;
SQL
sudo -u postgres psql -d quizmaster -c "GRANT ALL ON SCHEMA public TO quizmaster_app;"
```

The app creates all tables itself on first start (Flyway migrations V1–V20). V19 needs the `pg_trgm` extension; if the app user may not create extensions, run once:

```bash
sudo -u postgres psql -d quizmaster -c "CREATE SCHEMA IF NOT EXISTS ext AUTHORIZATION quizmaster_app; CREATE EXTENSION IF NOT EXISTS pg_trgm SCHEMA ext;"
```

## 3. Get the code and build it

```bash
sudo useradd -r -m -d /opt/quizmaster quizmaster
sudo -u quizmaster git clone https://github.com/vishwa334/<repo>.git /opt/quizmaster/src
cd /opt/quizmaster/src
sudo -u quizmaster git checkout test      # UAT; use main for production

# Backend jar
cd quiz-master-backend
sudo -u quizmaster ./mvnw -q -DskipTests package
sudo -u quizmaster cp target/quiz-master-backend-0.0.1-SNAPSHOT.jar /opt/quizmaster/app.jar

# Frontend
cd ../quiz-master-frontend
sudo -u quizmaster npm ci
sudo -u quizmaster env CI=false npm run build
sudo mkdir -p /var/www/quizmaster && sudo cp -r build/* /var/www/quizmaster/
```

## 4. Settings file

```bash
sudo -u quizmaster cp /opt/quizmaster/src/quiz-master-backend/.env.production.example /opt/quizmaster/.env
sudo chmod 600 /opt/quizmaster/.env
sudo -u quizmaster nano /opt/quizmaster/.env
```

Fill in at least (use `.env.test.example` for the test server):

| Setting | Value |
|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/quizmaster` |
| `DB_USERNAME` / `DB_PASSWORD` | the user and password from step 2 |
| `JWT_SECRET` | output of `openssl rand -base64 48` |
| `CREDENTIALS_KEY` | output of `openssl rand -base64 32` |
| `CORS_ALLOWED_ORIGINS`, `APP_PUBLIC_BASE_URL` | `https://your-domain` |
| `FORWARD_HEADERS_STRATEGY` | `framework` (Nginx is in front) |
| `APP_ENV` | `production` (refuses demo payments) or `test` |
| `FRONTEND_INDEX_PATH` | `/var/www/quizmaster/index.html` (SEO tags on public pages) |
| `MEDIA_DIR` | `/opt/quizmaster/media` |
| `ADMIN_USERNAME`, `ADMIN_PASSWORD`, `ADMIN_EMAIL` | first platform admin (only created if none exists; password 12+ characters) |
| Email | `MAIL_PROVIDER` plus that provider's keys (Gmail app password, SES, SendGrid or Cloudflare) |
| Payments | `STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET`, `STRIPE_PUBLISHABLE_KEY` (production must have them; test may leave them empty = demo mode) |

Leave `SECURITY_API_ENABLED` unset (off). The Phase 16 security layer is not finished.

## 5. Run the backend as a service

```bash
sudo tee /etc/systemd/system/quizmaster.service >/dev/null <<'EOF'
[Unit]
Description=Quiz Master backend
After=network.target postgresql.service

[Service]
User=quizmaster
WorkingDirectory=/opt/quizmaster
EnvironmentFile=/opt/quizmaster/.env
ExecStart=/usr/bin/java -Xms512m -Xmx1g -jar /opt/quizmaster/app.jar
Restart=on-failure
RestartSec=10

[Install]
WantedBy=multi-user.target
EOF
sudo systemctl daemon-reload
sudo systemctl enable --now quizmaster
sudo journalctl -u quizmaster -f      # wait for "Started QuizMasterBackendApplication"
```

## 6. Nginx and HTTPS

```bash
sudo tee /etc/nginx/sites-available/quizmaster >/dev/null <<'EOF'
server {
    listen 80;
    server_name your-domain;
    client_max_body_size 25m;
    root /var/www/quizmaster;

    # API and server-rendered public pages go to the backend
    location /api/        { proxy_pass http://127.0.0.1:8081; include /etc/nginx/proxy_params; }
    location = /sitemap.xml { proxy_pass http://127.0.0.1:8081; include /etc/nginx/proxy_params; }
    location = /robots.txt  { proxy_pass http://127.0.0.1:8081; include /etc/nginx/proxy_params; }
    # Signed-in screens with similar addresses stay in the React app (checked first)
    location ~ ^/creator/(dashboard|earnings|link|profile)/?$ { try_files $uri /index.html; }
    # Public pages the backend serves with SEO tags: /quiz/{slug}, /creator/{slug}, /explore, /learn, /learn/{list}, /learn/{kind}/{slug}
    location ~ ^/(quiz|creator)/[^/]+/?$ { proxy_pass http://127.0.0.1:8081; include /etc/nginx/proxy_params; }
    location ~ ^/(explore|learn)(/[^/]+){0,2}/?$ { proxy_pass http://127.0.0.1:8081; include /etc/nginx/proxy_params; }

    # Everything else is the React app
    location / { try_files $uri /index.html; }
}
EOF
sudo ln -s /etc/nginx/sites-available/quizmaster /etc/nginx/sites-enabled/
sudo rm -f /etc/nginx/sites-enabled/default
sudo nginx -t && sudo systemctl reload nginx
sudo certbot --nginx -d your-domain      # HTTPS certificate, renews itself
```

Firewall: `sudo ufw allow OpenSSH && sudo ufw allow 'Nginx Full' && sudo ufw enable` (port 8081 stays closed to the outside).

## 7. Stripe webhook (production)

In the Stripe dashboard add the endpoint `https://your-domain/api/payments/stripe/webhook` with the 8 events listed in `docs/quiz-master-audit/specs/PHASE11_SPEC.md`, and put its signing secret in `STRIPE_WEBHOOK_SECRET`.

## 8. Daily backups

```bash
sudo mkdir -p /var/backups/quizmaster && sudo chown postgres /var/backups/quizmaster
sudo tee /etc/cron.d/quizmaster-backup >/dev/null <<'EOF'
30 2 * * * postgres pg_dump -Fc quizmaster -f /var/backups/quizmaster/quizmaster-$(date +\%F).dump && find /var/backups/quizmaster -name '*.dump' -mtime +14 -delete
EOF
```

Copy the backups off the server regularly (and `/opt/quizmaster/media`). Restore test: `pg_restore -d quizmaster_restore_test /var/backups/quizmaster/<file>.dump`.

## 9. Check it works

1. `https://your-domain` shows the home page; `https://your-domain/api/public/home/quizzes` returns JSON.
2. Sign in as the admin from step 4; change the password.
3. Admin > Email settings: send a test email.
4. Create a college, a teacher and a student; take a quiz; open the result card PDF.
5. `https://your-domain/sitemap.xml` loads.

## 10. Updating to a new version

```bash
cd /opt/quizmaster/src && sudo -u quizmaster git pull
sudo -u postgres pg_dump -Fc quizmaster -f /var/backups/quizmaster/before-update-$(date +%F-%H%M).dump   # always back up first
cd quiz-master-backend && sudo -u quizmaster ./mvnw -q -DskipTests package && sudo -u quizmaster cp target/quiz-master-backend-0.0.1-SNAPSHOT.jar /opt/quizmaster/app.jar
cd ../quiz-master-frontend && sudo -u quizmaster npm ci && sudo -u quizmaster env CI=false npm run build && sudo rm -rf /var/www/quizmaster/* && sudo cp -r build/* /var/www/quizmaster/
sudo systemctl restart quizmaster     # new migrations run on start
```

After the first update with Phase 14 code, everyone must sign in again once (token format changed).

## Running it on your own Windows PC (development)

1. Install Java 17, Node.js 20, PostgreSQL 18. Create the database as in step 2 (pgAdmin or psql).
2. Copy `quiz-master-backend\.env.example` to `quiz-master-backend\.env` and fill in the database, `JWT_SECRET`, `CREDENTIALS_KEY`, admin settings.
3. Backend (Git Bash): `cd quiz-master-backend && set -a && . ./.env && set +a && ./mvnw spring-boot:run` → http://localhost:8081
4. Frontend: `cd quiz-master-frontend && npm install && npm start` → http://localhost:3000 (calls to `/api` go to 8081 automatically).

## Uploads on Render: Cloudflare R2

Render's disk is wiped on every restart and deploy, so images, PDF notes and report exports saved to a folder (`MEDIA_DIR`) would disappear. Keep them in Cloudflare R2 instead (S3-compatible, no egress fee). The database (Neon) only stores the file names; the bytes live in the bucket.

1. In the Cloudflare dashboard open R2 and create a bucket (for example `quizmaster-uploads`). Leave public access off: the backend serves every file itself and applies the access rules.
2. Note your Account ID (R2 overview page, right side).
3. R2 > Manage API tokens > Create API token. Permission: **Object Read & Write**. Under "Specify bucket(s)" choose only that bucket. Create it and copy the Access Key ID and Secret Access Key now (the secret is shown once).
4. In Render open the backend service > Environment and add:

| Variable | Value |
|---|---|
| `STORAGE_TYPE` | `r2` |
| `R2_ACCOUNT_ID` | your Cloudflare account ID |
| `R2_ACCESS_KEY_ID` | from step 3 |
| `R2_SECRET_ACCESS_KEY` | from step 3 |
| `R2_BUCKET` | the bucket name |

   `R2_ENDPOINT` is optional (only for a bucket in an EU/FedRAMP jurisdiction, for example `https://<account>.eu.r2.cloudflarestorage.com`). `MEDIA_DIR` is not used when `STORAGE_TYPE=r2`.
5. Save; Render redeploys. If one of the four required settings is missing, the backend refuses to start and names it in the log.
6. Check: upload an image in Admin > Media, restart the service from Render, and open the image again. It must still load.

Notes:
- Files already saved on local disk are **not** migrated. Re-upload them, or copy the files in the old folder into the bucket under the same names (for example with `rclone`) before switching.
- Leaving `STORAGE_TYPE` unset (or `local`) keeps the current behaviour: files go to `MEDIA_DIR`.
- Report exports expire after 7 days; the hourly clean-up removes the objects too. You can also add an R2 lifecycle rule if you want a second safety net.
- Never commit the access keys. Rotate them in Cloudflare if they leak.

## Known limits at this version

- Phase 16 API encryption layer: parts 16.2–16.3 are built but switched off; the rest is not built. Leave `SECURITY_API_ENABLED` off.
- Hindi PDFs need the server's Java to include its text layout engine (standard OpenJDK 17 does); check one certificate after deploying.
- Optional: `EXAM_AUTOSAVE_ASYNC_COMMIT=true` only if exam saves are slow under heavy load (risk explained in `.env.example`).
- Before going live: rotate the old MySQL password that is in the Git history.
