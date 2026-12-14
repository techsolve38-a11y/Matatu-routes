# Wakala: your own personal AI agents

Wakala ("agent" in Swahili) is a personal agent app in the style of Cue. You create agents on your Android phone and give them jobs in plain English or Swahili. Each agent can:

- **Chat** and reason through tasks (Claude)
- **Send and receive SMS** (Africa's Talking)
- **Send and receive WhatsApp messages** (Twilio)
- **Send and read email** (any SMTP/IMAP mailbox, such as Gmail)
- **Request M-Pesa payments** with an STK push, and **send money** with B2C (Safaricom Daraja)
- **Search the web, read web pages and run code** in its own sandbox computer

**You stay in control.** Every SMS, WhatsApp message, email and payment shows up in the app as a card with **Approve** and **Decline** buttons. Nothing goes out until you tap Approve. Reading messages, searching and checking payments happen without asking.

## How it fits together

```
 Android app (android/)  ──HTTPS──▶  Wakala server (server/)  ──▶  Claude API
   chat, approvals,                    agent loop, your keys,   ──▶  Africa's Talking (SMS)
   inbox, M-Pesa list                  database                 ──▶  Twilio (WhatsApp)
                                            ▲                   ──▶  Safaricom Daraja (M-Pesa)
                                            │                   ──▶  Your mailbox (SMTP/IMAP)
                          incoming SMS, WhatsApp and M-Pesa results (webhooks)
```

All API keys live on the server, never in the app, because anyone can pull secrets out of an APK.

## 1. Run the server

You need Node.js 22 or newer.

```bash
cd server
npm install
cp .env.example .env
# edit .env: at least ANTHROPIC_API_KEY, APP_TOKEN and WEBHOOK_KEY
npm start
```

- **ANTHROPIC_API_KEY**: create one at https://platform.claude.com under Settings > API keys. API use is billed separately from a Claude.ai subscription.
- **APP_TOKEN** and **WEBHOOK_KEY**: long random strings. Make each with `openssl rand -hex 24`.

Everything else is optional. Each feature switches on when its settings are filled in, and the app's Settings screen shows what's on.

### Hosting it

The phone has to reach the server, and SMS, WhatsApp and M-Pesa need a public **https** address to send results back. Two easy options:

- **Testing on your computer:** run a tunnel such as `cloudflared tunnel --url http://localhost:8080` or `ngrok http 8080`, and put the https address it prints in `PUBLIC_URL`.
- **Always on:** deploy `server/` to a small VPS or a host like Railway, Render or Fly.io with the included `Dockerfile`. Mount a volume at `/data` so the database survives redeploys, and set the variables from `.env.example` in the host's dashboard.

## 2. Set up each channel (optional)

Use `https://YOUR-SERVER/webhooks/...?key=YOUR_WEBHOOK_KEY` wherever a provider asks for a callback URL.

| Channel | What to sign up for | Callback URL to set at the provider |
|---|---|---|
| SMS | [Africa's Talking](https://africastalking.com). Start with the sandbox (`AT_USERNAME=sandbox`), then a live account and a shortcode or sender ID | Incoming messages: `/webhooks/sms?key=…` |
| WhatsApp | [Twilio WhatsApp](https://www.twilio.com/whatsapp). The Twilio sandbox works for testing | "When a message comes in": `/webhooks/whatsapp?key=…` |
| M-Pesa | [Safaricom Daraja](https://developer.safaricom.co.ke). Create an app for consumer key and secret. Sandbox shortcode 174379 and its passkey are on the Daraja test credentials page | None. The server sends its own callback URLs, built from `PUBLIC_URL` |
| Email | Any mailbox with SMTP and IMAP. For Gmail, turn on 2-step verification and create an **app password** for `EMAIL_PASSWORD` | None |

Things to know:

- **WhatsApp** only lets you send free-form messages to people who messaged your number in the last 24 hours. Outside that window, Twilio needs pre-approved message templates.
- **M-Pesa sending money (B2C)** needs a B2C-enabled shortcode, an initiator and a security credential from Safaricom. Receiving money (STK push) is much easier to get.
- **MPESA_MAX_AMOUNT** (default KES 5,000) caps every single payment, whatever the agent asks for.

## 3. Install the app

Build the APK yourself:

```bash
cd android
./gradlew assembleRelease
# APK: android/app/build/outputs/apk/release/app-release.apk
```

You need JDK 17 or newer and the Android SDK (`ANDROID_HOME`, or `sdk.dir` in `android/local.properties`). Or open `android/` in Android Studio and press Run.

Copy the APK to your phone and open it. Android asks you to allow installs from that source once. Then open **Settings** in the app, enter your server address and `APP_TOKEN`, tap **Test connection**, then **Save**.

This release build is signed with a debug key so it installs without extra setup. Sign it with your own key before putting it on the Play Store.

## Using it

- **Agents tab:** create several agents with different jobs, for example "Shop assistant: remind customers about unpaid orders, reply in Swahili" or "Travel planner". Each keeps its own conversation.
- **Chat:** ask for things like "Find the cheapest bus to Kisumu on Friday and email me the options" or "Ask 0712 345 678 to pay KES 1,500 for the delivery". Approve or decline each card.
- **Inbox tab:** incoming SMS, WhatsApp messages, emails and M-Pesa results. Agents can read these too, so you can say "check if Juma replied".
- **M-Pesa tab:** every payment request and transfer with its final M-Pesa status and receipt.

## What it doesn't do yet

- **No push notifications.** The app checks for updates while it's open. Firebase Cloud Messaging would let it buzz you when an agent needs approval.
- **Agents don't react to incoming messages on their own.** They read them when you ask. An "auto-reply" mode would be the next step.
- **One phone number and one mailbox are shared by all agents.** Cue gives each agent its own; that needs one provider number or mailbox per agent.
- **Single user.** One app token is shared by everyone who uses the server.
- **No voice calls.** Africa's Talking and Twilio both offer voice APIs if you want to add them.

## Project layout

```
server/                 Node.js + TypeScript agent server
  src/agent.ts          the agent loop and the approval logic
  src/tools.ts          the tools agents can use (and which need approval)
  src/integrations/     SMS, WhatsApp, M-Pesa and email clients
  src/index.ts          HTTP API for the app, and provider webhooks
  src/db.ts             SQLite storage
android/                Kotlin + Jetpack Compose app
  app/src/main/java/app/wakala/
    Api.kt              server client
    ui/                 Agents, Chat, Inbox, M-Pesa and Settings screens
```
