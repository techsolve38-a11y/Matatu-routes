import express, { type Request, type Response, type NextFunction } from "express";
import { timingSafeEqual } from "node:crypto";
import { z } from "zod";
import { config, enabled } from "./config.js";
import { agents, actions, chat, inbox, payments } from "./db.js";
import { isBusy, resolveAction, sendUserMessage } from "./agent.js";
import { handleB2cResult, handleStkCallback } from "./integrations/mpesa.js";
import { listEmails } from "./integrations/email.js";

const app = express();
app.disable("x-powered-by");
app.use(express.json({ limit: "1mb" }));
app.use(express.urlencoded({ extended: false, limit: "1mb" }));

function safeEqual(a: string, b: string): boolean {
  const x = Buffer.from(a);
  const y = Buffer.from(b);
  return x.length === y.length && timingSafeEqual(x, y);
}

// ---------- app API (Bearer token) ----------

const api = express.Router();
api.use((req: Request, res: Response, next: NextFunction) => {
  const header = req.get("authorization") ?? "";
  const token = header.startsWith("Bearer ") ? header.slice(7) : "";
  if (!token || !safeEqual(token, config.appToken)) {
    res.status(401).json({ error: "Wrong or missing app token." });
    return;
  }
  next();
});

const agentBody = z.object({
  name: z.string().trim().min(1).max(60),
  instructions: z.string().max(8000).default(""),
});

function agentOr404(req: Request, res: Response) {
  const a = agents.get(String(req.params.id));
  if (!a) res.status(404).json({ error: "No such agent." });
  return a;
}

api.get("/status", (_req, res) => {
  res.json({ owner: config.ownerName, model: config.model, capabilities: enabled });
});

api.get("/agents", (_req, res) => {
  res.json(
    agents.list().map((a) => ({ ...a, busy: isBusy(a.id), pending_actions: actions.pendingFor(a.id).length })),
  );
});

api.post("/agents", (req, res) => {
  const body = agentBody.safeParse(req.body);
  if (!body.success) return void res.status(400).json({ error: body.error.message });
  const a = agents.create(body.data.name, body.data.instructions);
  res.status(201).json({ id: a.id, name: a.name, instructions: a.instructions, created_at: a.created_at });
});

api.patch("/agents/:id", (req, res) => {
  if (!agentOr404(req, res)) return;
  const body = agentBody.partial().safeParse(req.body);
  if (!body.success) return void res.status(400).json({ error: body.error.message });
  agents.update(String(req.params.id), body.data);
  res.json({ ok: true });
});

api.delete("/agents/:id", (req, res) => {
  if (!agentOr404(req, res)) return;
  agents.remove(String(req.params.id));
  res.json({ ok: true });
});

api.post("/agents/:id/reset", (req, res) => {
  if (!agentOr404(req, res)) return;
  if (isBusy(String(req.params.id))) return void res.status(409).json({ error: "The agent is working. Try again when it's done." });
  agents.clearConversation(String(req.params.id));
  res.json({ ok: true });
});

api.get("/agents/:id/chat", (req, res) => {
  const a = agentOr404(req, res);
  if (!a) return;
  const after = Number(req.query.after ?? 0) || 0;
  res.json({
    items: chat.list(a.id, after),
    busy: isBusy(a.id),
    pending_actions: actions.pendingFor(a.id).map((x) => ({ id: x.id, summary: x.summary, tool: x.tool_name })),
  });
});

api.post("/agents/:id/messages", (req, res) => {
  const a = agentOr404(req, res);
  if (!a) return;
  const body = z.object({ text: z.string().trim().min(1).max(20000) }).safeParse(req.body);
  if (!body.success) return void res.status(400).json({ error: "Message text is required." });
  sendUserMessage(a.id, body.data.text).catch((err) => console.error("agent run failed", err));
  res.status(202).json({ ok: true });
});

api.get("/actions/pending", (_req, res) => {
  res.json(actions.allPending().map((x) => ({ id: x.id, agent_id: x.agent_id, summary: x.summary, tool: x.tool_name })));
});

api.post("/actions/:id", (req, res) => {
  const body = z.object({ approve: z.boolean(), note: z.string().max(2000).optional() }).safeParse(req.body);
  if (!body.success) return void res.status(400).json({ error: "Send {\"approve\": true|false}." });
  const action = actions.get(String(req.params.id));
  if (!action) return void res.status(404).json({ error: "No such action." });
  if (action.status !== "pending") return void res.status(409).json({ error: "This action was already handled." });
  resolveAction(action.id, body.data.approve, body.data.note).catch((err) => console.error("action failed", err));
  res.status(202).json({ ok: true });
});

api.get("/inbox", (req, res) => {
  const channel = typeof req.query.channel === "string" ? req.query.channel : undefined;
  res.json(inbox.list({ channel, limit: 100 }));
});

api.post("/inbox/read", (req, res) => {
  const body = z.object({ ids: z.array(z.number().int()) }).safeParse(req.body);
  if (!body.success) return void res.status(400).json({ error: "Send {\"ids\": [..]}." });
  inbox.markRead(body.data.ids);
  res.json({ ok: true });
});

api.get("/emails", async (_req, res) => {
  if (!enabled.emailRead) return void res.json([]);
  try {
    res.json(await listEmails(20));
  } catch (err) {
    res.status(502).json({ error: err instanceof Error ? err.message : String(err) });
  }
});

api.get("/payments", (_req, res) => {
  res.json(payments.list(100));
});

app.use("/api", api);

// ---------- provider webhooks (?key=WEBHOOK_KEY) ----------

const hooks = express.Router();
hooks.use((req: Request, res: Response, next: NextFunction) => {
  const key = typeof req.query.key === "string" ? req.query.key : "";
  if (!key || !safeEqual(key, config.webhookKey)) return void res.status(403).end();
  next();
});

// Africa's Talking incoming SMS: form fields from, to, text
hooks.post("/sms", (req, res) => {
  const { from, to, text } = req.body ?? {};
  if (from && typeof text === "string") inbox.add({ channel: "sms", from_addr: from, to_addr: to ?? null, subject: null, body: text });
  res.status(200).end();
});

// Twilio incoming WhatsApp: form fields From, To, Body
hooks.post("/whatsapp", (req, res) => {
  const { From, To, Body } = req.body ?? {};
  if (From && typeof Body === "string") {
    inbox.add({
      channel: "whatsapp",
      from_addr: String(From).replace(/^whatsapp:/, ""),
      to_addr: To ? String(To).replace(/^whatsapp:/, "") : null,
      subject: null,
      body: Body,
    });
  }
  res.type("text/xml").send("<Response></Response>");
});

// M-Pesa STK push result
hooks.post("/mpesa/stk", (req, res) => {
  const summary = handleStkCallback(req.body);
  if (summary) inbox.add({ channel: "mpesa", from_addr: "M-Pesa", to_addr: null, subject: "Payment request result", body: summary });
  res.json({ ResultCode: 0, ResultDesc: "Accepted" });
});

// M-Pesa B2C result and timeout
for (const path of ["/mpesa/b2c/result", "/mpesa/b2c/timeout"]) {
  hooks.post(path, (req, res) => {
    const summary = handleB2cResult(req.body);
    if (summary) inbox.add({ channel: "mpesa", from_addr: "M-Pesa", to_addr: null, subject: "Transfer result", body: summary });
    res.json({ ResultCode: 0, ResultDesc: "Accepted" });
  });
}

app.use("/webhooks", hooks);

app.get("/", (_req, res) => {
  res.type("text/plain").send("Wakala agent server is running.");
});

// ---------- start ----------

if (agents.list().length === 0) {
  agents.create("Wakala", "");
}

app.listen(config.port, () => {
  console.log(`Wakala server listening on port ${config.port}`);
  console.log("Capabilities:", enabled);
  if (!config.publicUrl) console.log("PUBLIC_URL is not set: M-Pesa and incoming message webhooks won't work until it is.");
});
