import { randomUUID } from "node:crypto";
import { config, enabled } from "../config.js";
import { payments } from "../db.js";
import { toMpesa } from "./phone.js";

const base = () =>
  config.mpesa.env === "production" ? "https://api.safaricom.co.ke" : "https://sandbox.safaricom.co.ke";

let cachedToken: { token: string; expires: number } | null = null;

async function accessToken(): Promise<string> {
  if (cachedToken && cachedToken.expires > Date.now() + 60_000) return cachedToken.token;
  const m = config.mpesa;
  const res = await fetch(`${base()}/oauth/v1/generate?grant_type=client_credentials`, {
    headers: { Authorization: "Basic " + Buffer.from(`${m.consumerKey}:${m.consumerSecret}`).toString("base64") },
  });
  if (!res.ok) throw new Error(`M-Pesa login failed (${res.status}): ${await res.text()}`);
  const data = (await res.json()) as { access_token: string; expires_in: string };
  cachedToken = { token: data.access_token, expires: Date.now() + Number(data.expires_in) * 1000 };
  return cachedToken.token;
}

/** Daraja wants a YYYYMMDDHHmmss timestamp in Kenyan time. */
function timestamp(): string {
  const parts = new Intl.DateTimeFormat("en-GB", {
    timeZone: "Africa/Nairobi",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
    hour12: false,
  }).formatToParts(new Date());
  const get = (t: string) => parts.find((p) => p.type === t)!.value;
  return `${get("year")}${get("month")}${get("day")}${get("hour") === "24" ? "00" : get("hour")}${get("minute")}${get("second")}`;
}

function checkAmount(amount: number) {
  if (!Number.isInteger(amount) || amount < 1) throw new Error("Amount must be a whole number of shillings, at least 1.");
  if (amount > config.mpesa.maxAmount) {
    throw new Error(`KES ${amount} is above this server's limit of KES ${config.mpesa.maxAmount} (MPESA_MAX_AMOUNT).`);
  }
}

const callbackUrl = (path: string) => `${config.publicUrl}${path}?key=${encodeURIComponent(config.webhookKey)}`;

/**
 * Lipa na M-Pesa Online (STK push): a payment prompt pops up on the payer's
 * phone and they enter their PIN to pay into the configured paybill or till.
 */
export async function requestPayment(
  agentId: string,
  phone: string,
  amount: number,
  reference: string,
  description: string,
): Promise<string> {
  if (!enabled.mpesaCollect) throw new Error("M-Pesa payment requests are not set up on the server (MPESA_* settings and PUBLIC_URL).");
  checkAmount(amount);
  const m = config.mpesa;
  const ts = timestamp();
  const payer = toMpesa(phone);
  const res = await fetch(`${base()}/mpesa/stkpush/v1/processrequest`, {
    method: "POST",
    headers: { Authorization: `Bearer ${await accessToken()}`, "Content-Type": "application/json" },
    body: JSON.stringify({
      BusinessShortCode: m.shortcode,
      Password: Buffer.from(`${m.shortcode}${m.passkey}${ts}`).toString("base64"),
      Timestamp: ts,
      TransactionType: m.transactionType,
      Amount: amount,
      PartyA: payer,
      PartyB: m.shortcode,
      PhoneNumber: payer,
      CallBackURL: callbackUrl("/webhooks/mpesa/stk"),
      AccountReference: reference.slice(0, 12) || "Wakala",
      TransactionDesc: description.slice(0, 13) || "Payment",
    }),
  });
  const data = (await res.json()) as any;
  if (!res.ok || data.ResponseCode !== "0") {
    throw new Error(`M-Pesa rejected the request: ${data.errorMessage ?? data.ResponseDescription ?? JSON.stringify(data)}`);
  }
  payments.create({
    id: data.CheckoutRequestID,
    agent_id: agentId,
    kind: "collect",
    phone: payer,
    amount,
    reason: description,
  });
  return `Payment prompt for KES ${amount} sent to ${payer}. Payment id ${data.CheckoutRequestID}. The result arrives when they enter their PIN or cancel; check it with mpesa_payment_status.`;
}

/** B2C: send money from the business shortcode to a phone number. */
export async function sendMoney(agentId: string, phone: string, amount: number, remarks: string): Promise<string> {
  if (!enabled.mpesaSend) throw new Error("Sending money is not set up on the server (MPESA_B2C_* / MPESA_INITIATOR_* settings and PUBLIC_URL).");
  checkAmount(amount);
  const m = config.mpesa;
  const to = toMpesa(phone);
  const originatorId = randomUUID();
  const res = await fetch(`${base()}/mpesa/b2c/v3/paymentrequest`, {
    method: "POST",
    headers: { Authorization: `Bearer ${await accessToken()}`, "Content-Type": "application/json" },
    body: JSON.stringify({
      OriginatorConversationID: originatorId,
      InitiatorName: m.initiatorName,
      SecurityCredential: m.securityCredential,
      CommandID: "BusinessPayment",
      Amount: amount,
      PartyA: m.b2cShortcode,
      PartyB: to,
      Remarks: remarks.slice(0, 100) || "Payment",
      QueueTimeOutURL: callbackUrl("/webhooks/mpesa/b2c/timeout"),
      ResultURL: callbackUrl("/webhooks/mpesa/b2c/result"),
      Occassion: "",
    }),
  });
  const data = (await res.json()) as any;
  if (!res.ok || data.ResponseCode !== "0") {
    throw new Error(`M-Pesa rejected the transfer: ${data.errorMessage ?? data.ResponseDescription ?? JSON.stringify(data)}`);
  }
  payments.create({ id: originatorId, agent_id: agentId, kind: "send", phone: to, amount, reason: remarks });
  return `Transfer of KES ${amount} to ${to} accepted by M-Pesa. Payment id ${originatorId}. Check the final result with mpesa_payment_status.`;
}

/** Handle the STK push callback body. Returns a human summary. */
export function handleStkCallback(body: any): string | null {
  const cb = body?.Body?.stkCallback;
  if (!cb?.CheckoutRequestID) return null;
  const items: { Name: string; Value?: unknown }[] = cb.CallbackMetadata?.Item ?? [];
  const receipt = items.find((i) => i.Name === "MpesaReceiptNumber")?.Value as string | undefined;
  const ok = Number(cb.ResultCode) === 0;
  payments.update(cb.CheckoutRequestID, ok ? "success" : "failed", String(cb.ResultDesc ?? ""), receipt ?? null);
  const p = payments.get(cb.CheckoutRequestID);
  return ok
    ? `Received KES ${p?.amount ?? "?"} from ${p?.phone ?? "?"} (receipt ${receipt}).`
    : `Payment request to ${p?.phone ?? "?"} for KES ${p?.amount ?? "?"} failed: ${cb.ResultDesc}`;
}

/** Handle the B2C result / timeout callback body. Returns a human summary. */
export function handleB2cResult(body: any): string | null {
  const r = body?.Result;
  if (!r?.OriginatorConversationID) return null;
  const ok = Number(r.ResultCode) === 0;
  payments.update(r.OriginatorConversationID, ok ? "success" : "failed", String(r.ResultDesc ?? ""), r.TransactionID ?? null);
  const p = payments.get(r.OriginatorConversationID);
  return ok
    ? `Sent KES ${p?.amount ?? "?"} to ${p?.phone ?? "?"} (transaction ${r.TransactionID}).`
    : `Transfer of KES ${p?.amount ?? "?"} to ${p?.phone ?? "?"} failed: ${r.ResultDesc}`;
}
