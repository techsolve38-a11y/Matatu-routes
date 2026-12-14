import { config, enabled } from "../config.js";
import { toE164 } from "./phone.js";

/**
 * Send a WhatsApp message through Twilio.
 * WhatsApp only allows free-form messages within 24 hours of the person's last
 * message to you; outside that window Twilio needs an approved template.
 */
export async function sendWhatsApp(to: string, message: string): Promise<string> {
  if (!enabled.whatsapp) throw new Error("WhatsApp is not set up on the server (TWILIO_* settings).");
  const tw = config.twilio;
  const res = await fetch(`https://api.twilio.com/2010-04-01/Accounts/${tw.accountSid}/Messages.json`, {
    method: "POST",
    headers: {
      Authorization: "Basic " + Buffer.from(`${tw.accountSid}:${tw.authToken}`).toString("base64"),
      "Content-Type": "application/x-www-form-urlencoded",
    },
    body: new URLSearchParams({ From: tw.whatsappFrom!, To: `whatsapp:${toE164(to)}`, Body: message }),
  });
  const data = (await res.json()) as any;
  if (!res.ok) throw new Error(`Twilio error ${res.status}: ${data?.message ?? JSON.stringify(data)}`);
  return `WhatsApp message queued to ${toE164(to)} (status ${data.status}).`;
}
