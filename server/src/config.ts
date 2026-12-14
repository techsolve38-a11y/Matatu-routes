import "dotenv/config";

function opt(name: string): string | undefined {
  const v = process.env[name];
  return v && v.trim() !== "" ? v.trim() : undefined;
}

function req(name: string): string {
  const v = opt(name);
  if (!v) throw new Error(`Missing required environment variable ${name} (see .env.example)`);
  return v;
}

export const config = {
  port: Number(opt("PORT") ?? 8080),
  /** Public https URL of this server, used for SMS / WhatsApp / M-Pesa callbacks. */
  publicUrl: opt("PUBLIC_URL"),
  /** Token the Android app sends as "Authorization: Bearer <token>". */
  appToken: req("APP_TOKEN"),
  /** Shared secret that must appear as ?key=... on provider webhook URLs. */
  webhookKey: req("WEBHOOK_KEY"),
  dbPath: opt("DB_PATH") ?? "data/wakala.db",
  ownerName: opt("OWNER_NAME") ?? "the owner",
  timezone: opt("TIMEZONE") ?? "Africa/Nairobi",

  model: opt("CLAUDE_MODEL") ?? "claude-opus-5-5",
  effort: (opt("CLAUDE_EFFORT") ?? "medium") as "low" | "medium" | "high" | "xhigh" | "max",

  africasTalking: {
    username: opt("AT_USERNAME"),
    apiKey: opt("AT_API_KEY"),
    senderId: opt("AT_SENDER_ID"),
    /** "sandbox" uses Africa's Talking's test environment. */
    sandbox: (opt("AT_USERNAME") ?? "") === "sandbox",
  },

  twilio: {
    accountSid: opt("TWILIO_ACCOUNT_SID"),
    authToken: opt("TWILIO_AUTH_TOKEN"),
    /** e.g. "whatsapp:+14155238886" */
    whatsappFrom: opt("TWILIO_WHATSAPP_FROM"),
  },

  mpesa: {
    env: (opt("MPESA_ENV") ?? "sandbox") as "sandbox" | "production",
    consumerKey: opt("MPESA_CONSUMER_KEY"),
    consumerSecret: opt("MPESA_CONSUMER_SECRET"),
    /** Paybill / till number used for STK push (Lipa na M-Pesa Online). */
    shortcode: opt("MPESA_SHORTCODE"),
    passkey: opt("MPESA_PASSKEY"),
    /** "CustomerPayBillOnline" for paybill, "CustomerBuyGoodsOnline" for till. */
    transactionType: opt("MPESA_TRANSACTION_TYPE") ?? "CustomerPayBillOnline",
    /** B2C (sending money) settings. Optional. */
    b2cShortcode: opt("MPESA_B2C_SHORTCODE"),
    initiatorName: opt("MPESA_INITIATOR_NAME"),
    securityCredential: opt("MPESA_SECURITY_CREDENTIAL"),
    /** Hard cap on any single payment the agent may make or request, in KES. */
    maxAmount: Number(opt("MPESA_MAX_AMOUNT") ?? 5000),
  },

  email: {
    address: opt("EMAIL_ADDRESS"),
    password: opt("EMAIL_PASSWORD"),
    smtpHost: opt("SMTP_HOST"),
    smtpPort: Number(opt("SMTP_PORT") ?? 465),
    imapHost: opt("IMAP_HOST"),
    imapPort: Number(opt("IMAP_PORT") ?? 993),
  },
};

export const enabled = {
  sms: !!(config.africasTalking.username && config.africasTalking.apiKey),
  whatsapp: !!(config.twilio.accountSid && config.twilio.authToken && config.twilio.whatsappFrom),
  mpesaCollect: !!(
    config.mpesa.consumerKey &&
    config.mpesa.consumerSecret &&
    config.mpesa.shortcode &&
    config.mpesa.passkey &&
    config.publicUrl
  ),
  mpesaSend: !!(
    config.mpesa.consumerKey &&
    config.mpesa.consumerSecret &&
    config.mpesa.b2cShortcode &&
    config.mpesa.initiatorName &&
    config.mpesa.securityCredential &&
    config.publicUrl
  ),
  emailSend: !!(config.email.address && config.email.password && config.email.smtpHost),
  emailRead: !!(config.email.address && config.email.password && config.email.imapHost),
};
