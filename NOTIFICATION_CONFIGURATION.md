# SmartBuy AI — Alert Notification Configuration Guide

## 1. Provisioned Notification Routing
Notifications are configured in:
- [contact-points.yml](monitoring/grafana/provisioning/alerting/contact-points.yml): Email contact points (`smartbuy-critical-email`, `smartbuy-warning-email`) with `disableResolveMessage: false` so recovery notifications are delivered automatically.
- [notification-policies.yml](monitoring/grafana/provisioning/alerting/notification-policies.yml):
  - `severity = critical` -> `smartbuy-critical-email` (`group_wait: 10s`, `group_interval: 2m`, `repeat_interval: 1h`)
  - `severity = warning` -> `smartbuy-warning-email` (`group_wait: 30s`, `group_interval: 5m`, `repeat_interval: 4h`)
- [message-templates.yml](monitoring/grafana/provisioning/alerting/message-templates.yml): Structured `[STATUS][SEVERITY]` alert templates.

Grouping (`group_by: [alertname, component]`) plus `group_interval` and `repeat_interval` prevent alert storms and duplicate spam.

---

## 2. Securing Credentials
All SMTP credentials, recipient addresses, and optional Telegram tokens live strictly in `.env` (never committed to Git). See [.env.example](.env.example).

---

## 3. Configuring Gmail SMTP (App Password)
1. Enable **2-Step Verification** on the Google account used for alert sending.
2. Open **Google Account -> Security -> App passwords** and generate a 16-character App Password for `Mail`.
3. Update `.env` on your host/server:
   ```dotenv
   GF_SMTP_ENABLED=true
   GF_SMTP_HOST=smtp.gmail.com:587
   GF_SMTP_USER=your-alerts-sender@gmail.com
   GF_SMTP_PASSWORD=<16-char-app-password>
   GF_SMTP_FROM_ADDRESS=your-alerts-sender@gmail.com
   GF_SMTP_FROM_NAME=SmartBuy AI SRE Alerts
   GF_SMTP_STARTTLS_POLICY=MandatoryStartTLS
   ALERT_EMAIL_RECIPIENTS=oncall-team@yourdomain.com
   ```
4. Recreate only Grafana (`docker compose --profile monitoring up -d grafana`).

---

## 4. Optional Telegram Notifications
1. Create a bot with `@BotFather` to obtain `TELEGRAM_BOT_TOKEN` and retrieve your target `TELEGRAM_CHAT_ID`.
2. Add `TELEGRAM_BOT_TOKEN` and `TELEGRAM_CHAT_ID` to `.env`.
3. Copy [contact-points-telegram.yml.example](monitoring/grafana/templates/contact-points-telegram.yml.example) into `monitoring/grafana/provisioning/alerting/contact-points-telegram.yml` (kept untracked or referenced privately), add a route or multi-receiver in `notification-policies.yml`, and restart Grafana (`docker compose --profile monitoring restart grafana`).

*(Note: Keep unconfigured `.yml` Telegram files out of `monitoring/grafana/provisioning/alerting/` because Grafana validates all `.yml` files in that folder at startup.)*
