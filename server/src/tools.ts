import type Anthropic from "@anthropic-ai/sdk";
import { z } from "zod";
import { enabled } from "./config.js";
import { inbox, payments } from "./db.js";
import { sendSms } from "./integrations/sms.js";
import { sendWhatsApp } from "./integrations/whatsapp.js";
import { sendEmail, listEmails, readEmail } from "./integrations/email.js";
import { requestPayment, sendMoney } from "./integrations/mpesa.js";

export interface ToolContext {
  agentId: string;
}

interface AgentTool<S extends z.ZodTypeAny> {
  definition: Anthropic.Beta.BetaTool;
  schema: S;
  /** true: the owner must approve in the app before this runs. */
  needsApproval: boolean;
  /** One line shown on the approval card. */
  summarize: (input: z.infer<S>) => string;
  run: (ctx: ToolContext, input: z.infer<S>) => Promise<string>;
  available: () => boolean;
}

function tool<S extends z.ZodTypeAny>(t: AgentTool<S>): AgentTool<S> {
  return t;
}

const phone = { type: "string", description: "Phone number, e.g. 0712345678 or +254712345678" } as const;

const allTools = [
  tool({
    available: () => enabled.sms,
    needsApproval: true,
    definition: {
      name: "send_sms",
      description:
        "Send a text message (SMS) from the agent's phone number. The owner approves each message before it is sent, so write the final text.",
      input_schema: {
        type: "object",
        properties: { to: phone, message: { type: "string", description: "Message text. Keep under 160 characters when possible." } },
        required: ["to", "message"],
      },
    },
    schema: z.object({ to: z.string().min(1), message: z.string().min(1).max(918) }),
    summarize: (i) => `Send SMS to ${i.to}:\n"${i.message}"`,
    run: async (_c, i) => sendSms(i.to, i.message),
  }),
  tool({
    available: () => enabled.whatsapp,
    needsApproval: true,
    definition: {
      name: "send_whatsapp",
      description:
        "Send a WhatsApp message from the agent's WhatsApp number. Free-form messages only reach people who messaged the agent in the last 24 hours. The owner approves each message.",
      input_schema: {
        type: "object",
        properties: { to: phone, message: { type: "string" } },
        required: ["to", "message"],
      },
    },
    schema: z.object({ to: z.string().min(1), message: z.string().min(1).max(4000) }),
    summarize: (i) => `Send WhatsApp to ${i.to}:\n"${i.message}"`,
    run: async (_c, i) => sendWhatsApp(i.to, i.message),
  }),
  tool({
    available: () => enabled.emailSend,
    needsApproval: true,
    definition: {
      name: "send_email",
      description: "Send an email from the agent's email address. The owner approves each email before it is sent.",
      input_schema: {
        type: "object",
        properties: {
          to: { type: "string", description: "Recipient address(es), comma separated" },
          cc: { type: "string", description: "Optional CC address(es)" },
          subject: { type: "string" },
          body: { type: "string", description: "Plain-text body" },
        },
        required: ["to", "subject", "body"],
      },
    },
    schema: z.object({ to: z.string().min(3), cc: z.string().optional(), subject: z.string(), body: z.string() }),
    summarize: (i) => `Send email to ${i.to}${i.cc ? ` (cc ${i.cc})` : ""}\nSubject: ${i.subject}\n\n${i.body}`,
    run: async (_c, i) => sendEmail(i.to, i.subject, i.body, i.cc),
  }),
  tool({
    available: () => enabled.emailRead,
    needsApproval: false,
    definition: {
      name: "list_emails",
      description: "List recent emails in the agent's inbox, newest first, optionally filtered by a search word.",
      input_schema: {
        type: "object",
        properties: {
          limit: { type: "integer", description: "How many, 1-25 (default 10)" },
          search: { type: "string", description: "Optional word to match in sender, subject or body" },
        },
      },
    },
    schema: z.object({ limit: z.number().int().min(1).max(25).optional(), search: z.string().optional() }),
    summarize: () => "List emails",
    run: async (_c, i) => JSON.stringify(await listEmails(i.limit ?? 10, i.search)),
  }),
  tool({
    available: () => enabled.emailRead,
    needsApproval: false,
    definition: {
      name: "read_email",
      description: "Read the full text of one email, using the uid from list_emails.",
      input_schema: { type: "object", properties: { uid: { type: "integer" } }, required: ["uid"] },
    },
    schema: z.object({ uid: z.number().int() }),
    summarize: (i) => `Read email ${i.uid}`,
    run: async (_c, i) => readEmail(i.uid),
  }),
  tool({
    available: () => true,
    needsApproval: false,
    definition: {
      name: "read_inbox",
      description:
        "Read messages and events the agent has received: incoming SMS, WhatsApp messages and M-Pesa payment results. Newest first.",
      input_schema: {
        type: "object",
        properties: {
          channel: { type: "string", enum: ["sms", "whatsapp", "mpesa", "email"] },
          unread_only: { type: "boolean" },
          limit: { type: "integer", description: "1-50, default 20" },
        },
      },
    },
    schema: z.object({
      channel: z.enum(["sms", "whatsapp", "mpesa", "email"]).optional(),
      unread_only: z.boolean().optional(),
      limit: z.number().int().min(1).max(50).optional(),
    }),
    summarize: () => "Read inbox",
    run: async (_c, i) => {
      const items = inbox.list({ channel: i.channel, unreadOnly: i.unread_only, limit: i.limit ?? 20 });
      inbox.markRead(items.map((x) => x.id));
      if (items.length === 0) return "The inbox has no matching messages.";
      return JSON.stringify(
        items.map((x) => ({ channel: x.channel, from: x.from_addr, subject: x.subject, text: x.body, received: x.created_at })),
      );
    },
  }),
  tool({
    available: () => enabled.mpesaCollect,
    needsApproval: true,
    definition: {
      name: "mpesa_request_payment",
      description:
        "Ask someone to pay via M-Pesa: a prompt appears on their phone and they enter their PIN to pay into the owner's paybill or till. The owner approves first.",
      input_schema: {
        type: "object",
        properties: {
          phone,
          amount: { type: "integer", description: "Amount in Kenyan shillings (whole number)" },
          reference: { type: "string", description: "Account reference, up to 12 characters" },
          description: { type: "string", description: "Short description, up to 13 characters" },
        },
        required: ["phone", "amount", "reference", "description"],
      },
    },
    schema: z.object({ phone: z.string(), amount: z.number().int().positive(), reference: z.string(), description: z.string() }),
    summarize: (i) => `Request KES ${i.amount} from ${i.phone} via M-Pesa\nReference: ${i.reference} (${i.description})`,
    run: async (c, i) => requestPayment(c.agentId, i.phone, i.amount, i.reference, i.description),
  }),
  tool({
    available: () => enabled.mpesaSend,
    needsApproval: true,
    definition: {
      name: "mpesa_send_money",
      description: "Send money from the owner's M-Pesa business account to a phone number. The owner approves first.",
      input_schema: {
        type: "object",
        properties: {
          phone,
          amount: { type: "integer", description: "Amount in Kenyan shillings (whole number)" },
          remarks: { type: "string", description: "What the payment is for" },
        },
        required: ["phone", "amount", "remarks"],
      },
    },
    schema: z.object({ phone: z.string(), amount: z.number().int().positive(), remarks: z.string() }),
    summarize: (i) => `SEND KES ${i.amount} to ${i.phone} via M-Pesa\nFor: ${i.remarks}`,
    run: async (c, i) => sendMoney(c.agentId, i.phone, i.amount, i.remarks),
  }),
  tool({
    available: () => enabled.mpesaCollect || enabled.mpesaSend,
    needsApproval: false,
    definition: {
      name: "mpesa_payment_status",
      description: "Check M-Pesa payments: one payment by id, or the most recent ones if no id is given.",
      input_schema: { type: "object", properties: { payment_id: { type: "string" } } },
    },
    schema: z.object({ payment_id: z.string().optional() }),
    summarize: () => "Check payments",
    run: async (_c, i) => {
      if (i.payment_id) {
        const p = payments.get(i.payment_id);
        return p ? JSON.stringify(p) : `No payment with id ${i.payment_id}.`;
      }
      return JSON.stringify(payments.list(10));
    },
  }),
];

export const activeTools = allTools.filter((t) => t.available());
const byName = new Map(activeTools.map((t) => [t.definition.name, t]));

/** Tools Anthropic runs on its side: web search, web fetch and a code sandbox (the agent's "computer"). */
const serverTools: Anthropic.Beta.BetaToolUnion[] = [
  { type: "web_search_20260318", name: "web_search", max_uses: 5 },
  { type: "web_fetch_20260318", name: "web_fetch", max_uses: 5 },
  { type: "code_execution_20260521", name: "code_execution" },
];

export const toolDefinitions: Anthropic.Beta.BetaToolUnion[] = [
  ...activeTools.map((t) => t.definition),
  ...serverTools,
];

export function getTool(name: string) {
  return byName.get(name);
}

export type ValidatedCall =
  | { ok: true; tool: AgentTool<any>; input: any }
  | { ok: false; error: string };

export function validateCall(name: string, input: unknown): ValidatedCall {
  const t = byName.get(name);
  if (!t) return { ok: false, error: `Unknown tool ${name}.` };
  const parsed = t.schema.safeParse(input);
  if (!parsed.success) return { ok: false, error: `Invalid input for ${name}: ${parsed.error.message}` };
  return { ok: true, tool: t, input: parsed.data };
}

export function capabilitiesText(): string {
  const on = (b: boolean) => (b ? "on" : "off (not set up)");
  return [
    `SMS: ${on(enabled.sms)}`,
    `WhatsApp: ${on(enabled.whatsapp)}`,
    `Email sending: ${on(enabled.emailSend)}`,
    `Email reading: ${on(enabled.emailRead)}`,
    `M-Pesa payment requests: ${on(enabled.mpesaCollect)}`,
    `M-Pesa sending money: ${on(enabled.mpesaSend)}`,
    `Web search, web pages and a code sandbox: on`,
  ].join("\n");
}
