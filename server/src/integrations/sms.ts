import { config, enabled } from "../config.js";
import { toE164 } from "./phone.js";

/** Send an SMS through Africa's Talking. */
export async function sendSms(to: string, message: string): Promise<string> {
  if (!enabled.sms) throw new Error("SMS is not set up on the server (AT_USERNAME / AT_API_KEY).");
  const at = config.africasTalking;
  const url = at.sandbox
    ? "https://api.sandbox.africastalking.com/version1/messaging"
    : "https://api.africastalking.com/version1/messaging";
  const body = new URLSearchParams({ username: at.username!, to: toE164(to), message });
  if (at.senderId) body.set("from", at.senderId);

  const res = await fetch(url, {
    method: "POST",
    headers: {
      apiKey: at.apiKey!,
      Accept: "application/json",
      "Content-Type": "application/x-www-form-urlencoded",
    },
    body,
  });
  const text = await res.text();
  if (!res.ok) throw new Error(`Africa's Talking error ${res.status}: ${text}`);
  const data = JSON.parse(text);
  const r = data?.SMSMessageData?.Recipients?.[0];
  if (!r) throw new Error(`SMS not sent: ${data?.SMSMessageData?.Message ?? text}`);
  if (r.statusCode !== 100 && r.statusCode !== 101 && r.statusCode !== 102) {
    throw new Error(`SMS to ${r.number} failed: ${r.status}`);
  }
  return `SMS sent to ${r.number} (${r.status}, cost ${r.cost}).`;
}
