# Going live

One small server runs everything. Each channel starts as `simulated`, so switch them on one at a time.

## 1. Get these

| What | Why | Free to start? |
|---|---|---|
| A domain | HTTPS, and sending email from your own address | No, about 10 to 15 euro a year |
| A server with 4 GB of memory and Docker | Runs the service | No, check the current price |
| A Resend account | Email | Yes, up to 100 a day |
| Two VAPID keys | Browser push | Yes, no account needed |
| A Claude API key, if an AI should write the drafts | Drafts | No, paid by use. Without it a few plain rules write them |
| A paid Twilio account and a number | Texts | No. The free trial can't send your own words to an Irish number |

## 2. Start it

1. Point the domain at the server's address.
2. On the server:

   ```bash
   git clone https://github.com/nitishjoshi00/fault-tolerant-notification-system
   cd fault-tolerant-notification-system/deploy
   cp .env.example .env
   nano .env
   docker compose up -d --build
   ```

3. Fill in `SITE`, `DB_PASSWORD` and `ADMIN_KEY` first and leave the rest alone. If you switch a provider on later and forget its key, the app refuses to start and `docker compose logs app` says which one is missing.
4. Open the site and press **For real**. It says that the server is in test mode.
5. Open `/admin.html` and enter the admin key.

## 3. Switch on push

1. Run `npx web-push generate-vapid-keys`.
2. Put both keys in `.env`, set `VAPID_SUBJECT` to `mailto:` and your address, and set `PUSH_PROVIDER=webpush`.
3. Run `docker compose up -d`, then allow push on the page and send one.

On an iPhone, add the page to the Home Screen first. Safari only allows push there.

## 4. Switch on email

1. Make an API key at Resend. Until your domain is verified there, you can send from `onboarding@resend.dev`, but only to the address of your own Resend account.
2. For everybody else, add your domain at Resend and copy its DNS records.
3. Set `EMAIL_PROVIDER=resend`, `RESEND_API_KEY` and `RESEND_FROM`, then run `docker compose up -d`.
4. At Resend, open Webhooks and add `https://your-domain/hooks/resend` with the events `email.bounced` and `email.complained`. Put its secret in `RESEND_WEBHOOK_SECRET`. Without it, nobody hears about an email that comes back.

## 5. Switch on texts, last

1. Set a spending alert at Twilio before anything else.
2. Allow only Ireland under Twilio's geographic permissions.
3. Set `SMS_PROVIDER=twilio` and the three `TWILIO_` values, then run `docker compose up -d`.

Twilio reports texts that never arrive to `/hooks/twilio`. The app gives it that address with every text, so there is nothing to set.

The service allows 50 texts a month, codes included. Change `app.limits.per-month.sms` to raise it.

## 6. Switch on the AI drafts, if you want them

Set `DRAFTS_PROVIDER=claude` and `CLAUDE_API_KEY`. Set a monthly limit in the Claude Console as well. Demo accounts never use it, because anybody can open one.

## 7. Before you share the link

- Send yourself one of each, on a real phone.
- Switch a channel off on the dashboard, send one, wait for the DLQ, and send it again.
- Set `ALERT_WEBHOOK_URL`, so you hear about the DLQ.
- Copy the database somewhere every night: `docker compose exec postgres pg_dump -U notifications notificationdb`.

Never put `.env` in git. It is ignored already.
