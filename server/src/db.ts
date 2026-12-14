import Database from "better-sqlite3";
import fs from "node:fs";
import path from "node:path";
import { randomUUID } from "node:crypto";
import type Anthropic from "@anthropic-ai/sdk";
import { config } from "./config.js";

fs.mkdirSync(path.dirname(config.dbPath), { recursive: true });
export const db = new Database(config.dbPath);
db.pragma("journal_mode = WAL");
db.pragma("foreign_keys = ON");

db.exec(`
CREATE TABLE IF NOT EXISTS agents (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  instructions TEXT NOT NULL DEFAULT '',
  history TEXT NOT NULL DEFAULT '[]',
  pending_turn TEXT,
  container_id TEXT,
  created_at TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS chat_items (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  agent_id TEXT NOT NULL REFERENCES agents(id) ON DELETE CASCADE,
  kind TEXT NOT NULL,          -- user | assistant | action | notice
  text TEXT NOT NULL,
  action_id TEXT,
  created_at TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS actions (
  id TEXT PRIMARY KEY,
  agent_id TEXT NOT NULL REFERENCES agents(id) ON DELETE CASCADE,
  tool_use_id TEXT NOT NULL,
  tool_name TEXT NOT NULL,
  input TEXT NOT NULL,
  summary TEXT NOT NULL,
  status TEXT NOT NULL,        -- pending | approved | declined | done | failed
  result TEXT,
  created_at TEXT NOT NULL,
  resolved_at TEXT
);
CREATE TABLE IF NOT EXISTS inbox (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  channel TEXT NOT NULL,       -- sms | whatsapp | email | mpesa
  from_addr TEXT,
  to_addr TEXT,
  subject TEXT,
  body TEXT NOT NULL,
  created_at TEXT NOT NULL,
  is_read INTEGER NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS payments (
  id TEXT PRIMARY KEY,         -- CheckoutRequestID (collect) or ConversationID (send)
  agent_id TEXT,
  kind TEXT NOT NULL,          -- collect | send
  phone TEXT NOT NULL,
  amount INTEGER NOT NULL,
  reason TEXT,
  status TEXT NOT NULL,        -- pending | success | failed
  result_desc TEXT,
  receipt TEXT,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL
);
`);

const now = () => new Date().toISOString();

// ---------- agents ----------

export interface AgentRow {
  id: string;
  name: string;
  instructions: string;
  history: string;
  pending_turn: string | null;
  container_id: string | null;
  created_at: string;
}

/** Tool results gathered for an assistant turn that is waiting on approvals. */
export interface PendingTurn {
  /** tool_use ids in the order the model issued them */
  order: string[];
  /** results already known, keyed by tool_use id */
  results: Record<string, { content: string; is_error?: boolean }>;
}

export const agents = {
  list(): Pick<AgentRow, "id" | "name" | "instructions" | "created_at">[] {
    return db.prepare("SELECT id, name, instructions, created_at FROM agents ORDER BY created_at").all() as any;
  },
  get(id: string): AgentRow | undefined {
    return db.prepare("SELECT * FROM agents WHERE id = ?").get(id) as AgentRow | undefined;
  },
  create(name: string, instructions: string): AgentRow {
    const id = randomUUID();
    db.prepare("INSERT INTO agents (id, name, instructions, created_at) VALUES (?, ?, ?, ?)").run(
      id,
      name,
      instructions,
      now(),
    );
    return agents.get(id)!;
  },
  update(id: string, fields: { name?: string; instructions?: string }) {
    const a = agents.get(id);
    if (!a) return;
    db.prepare("UPDATE agents SET name = ?, instructions = ? WHERE id = ?").run(
      fields.name ?? a.name,
      fields.instructions ?? a.instructions,
      id,
    );
  },
  remove(id: string) {
    db.prepare("DELETE FROM agents WHERE id = ?").run(id);
  },
  history(id: string): Anthropic.Beta.BetaMessageParam[] {
    return JSON.parse(agents.get(id)?.history ?? "[]");
  },
  saveHistory(id: string, history: Anthropic.Beta.BetaMessageParam[]) {
    db.prepare("UPDATE agents SET history = ? WHERE id = ?").run(JSON.stringify(history), id);
  },
  pendingTurn(id: string): PendingTurn | null {
    const raw = agents.get(id)?.pending_turn;
    return raw ? JSON.parse(raw) : null;
  },
  savePendingTurn(id: string, turn: PendingTurn | null) {
    db.prepare("UPDATE agents SET pending_turn = ? WHERE id = ?").run(turn ? JSON.stringify(turn) : null, id);
  },
  setContainer(id: string, containerId: string | null) {
    db.prepare("UPDATE agents SET container_id = ? WHERE id = ?").run(containerId, id);
  },
  clearConversation(id: string) {
    db.prepare("UPDATE agents SET history = '[]', pending_turn = NULL, container_id = NULL WHERE id = ?").run(id);
    db.prepare("DELETE FROM chat_items WHERE agent_id = ?").run(id);
    db.prepare("UPDATE actions SET status = 'declined', resolved_at = ? WHERE agent_id = ? AND status = 'pending'").run(
      now(),
      id,
    );
  },
};

// ---------- chat transcript shown in the app ----------

export interface ChatItem {
  id: number;
  agent_id: string;
  kind: "user" | "assistant" | "action" | "notice";
  text: string;
  action_id: string | null;
  created_at: string;
  /** For kind "action": pending | approved | declined | done | failed */
  action_status?: string | null;
  action_result?: string | null;
}

export const chat = {
  add(agentId: string, kind: ChatItem["kind"], text: string, actionId: string | null = null): number {
    const r = db
      .prepare("INSERT INTO chat_items (agent_id, kind, text, action_id, created_at) VALUES (?, ?, ?, ?, ?)")
      .run(agentId, kind, text, actionId, now());
    return Number(r.lastInsertRowid);
  },
  list(agentId: string, afterId = 0): ChatItem[] {
    return db
      .prepare(
        `SELECT c.*, a.status AS action_status, a.result AS action_result
         FROM chat_items c LEFT JOIN actions a ON a.id = c.action_id
         WHERE c.agent_id = ? AND c.id > ? ORDER BY c.id`,
      )
      .all(agentId, afterId) as ChatItem[];
  },
};

// ---------- actions awaiting approval ----------

export interface ActionRow {
  id: string;
  agent_id: string;
  tool_use_id: string;
  tool_name: string;
  input: string;
  summary: string;
  status: "pending" | "approved" | "declined" | "done" | "failed";
  result: string | null;
  created_at: string;
  resolved_at: string | null;
}

export const actions = {
  create(agentId: string, toolUseId: string, toolName: string, input: unknown, summary: string): ActionRow {
    const id = randomUUID();
    db.prepare(
      "INSERT INTO actions (id, agent_id, tool_use_id, tool_name, input, summary, status, created_at) VALUES (?, ?, ?, ?, ?, ?, 'pending', ?)",
    ).run(id, agentId, toolUseId, toolName, JSON.stringify(input), summary, now());
    return actions.get(id)!;
  },
  get(id: string): ActionRow | undefined {
    return db.prepare("SELECT * FROM actions WHERE id = ?").get(id) as ActionRow | undefined;
  },
  pendingFor(agentId: string): ActionRow[] {
    return db
      .prepare("SELECT * FROM actions WHERE agent_id = ? AND status = 'pending' ORDER BY created_at")
      .all(agentId) as ActionRow[];
  },
  allPending(): ActionRow[] {
    return db.prepare("SELECT * FROM actions WHERE status = 'pending' ORDER BY created_at").all() as ActionRow[];
  },
  resolve(id: string, status: ActionRow["status"], result: string) {
    db.prepare("UPDATE actions SET status = ?, result = ?, resolved_at = ? WHERE id = ?").run(status, result, now(), id);
  },
  /** Atomically move pending -> approved/declined. Returns false if it was not pending. */
  claim(id: string, status: "approved" | "declined"): boolean {
    const r = db.prepare("UPDATE actions SET status = ? WHERE id = ? AND status = 'pending'").run(status, id);
    return r.changes === 1;
  },
};

// ---------- inbox (incoming messages and events) ----------

export interface InboxItem {
  id: number;
  channel: "sms" | "whatsapp" | "email" | "mpesa";
  from_addr: string | null;
  to_addr: string | null;
  subject: string | null;
  body: string;
  created_at: string;
  is_read: number;
}

export const inbox = {
  add(item: Omit<InboxItem, "id" | "created_at" | "is_read">): number {
    const r = db
      .prepare("INSERT INTO inbox (channel, from_addr, to_addr, subject, body, created_at) VALUES (?, ?, ?, ?, ?, ?)")
      .run(item.channel, item.from_addr, item.to_addr, item.subject, item.body, now());
    return Number(r.lastInsertRowid);
  },
  list(opts: { channel?: string; limit?: number; unreadOnly?: boolean } = {}): InboxItem[] {
    const where: string[] = [];
    const args: unknown[] = [];
    if (opts.channel) {
      where.push("channel = ?");
      args.push(opts.channel);
    }
    if (opts.unreadOnly) where.push("is_read = 0");
    const sql = `SELECT * FROM inbox ${where.length ? "WHERE " + where.join(" AND ") : ""} ORDER BY id DESC LIMIT ?`;
    args.push(opts.limit ?? 50);
    return db.prepare(sql).all(...args) as InboxItem[];
  },
  markRead(ids: number[]) {
    const stmt = db.prepare("UPDATE inbox SET is_read = 1 WHERE id = ?");
    for (const id of ids) stmt.run(id);
  },
};

// ---------- M-Pesa payments ----------

export interface PaymentRow {
  id: string;
  agent_id: string | null;
  kind: "collect" | "send";
  phone: string;
  amount: number;
  reason: string | null;
  status: "pending" | "success" | "failed";
  result_desc: string | null;
  receipt: string | null;
  created_at: string;
  updated_at: string;
}

export const payments = {
  create(p: Pick<PaymentRow, "id" | "agent_id" | "kind" | "phone" | "amount" | "reason">) {
    db.prepare(
      "INSERT INTO payments (id, agent_id, kind, phone, amount, reason, status, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, 'pending', ?, ?)",
    ).run(p.id, p.agent_id, p.kind, p.phone, p.amount, p.reason, now(), now());
  },
  update(id: string, status: PaymentRow["status"], resultDesc: string, receipt: string | null) {
    db.prepare("UPDATE payments SET status = ?, result_desc = ?, receipt = ?, updated_at = ? WHERE id = ?").run(
      status,
      resultDesc,
      receipt,
      now(),
      id,
    );
  },
  get(id: string): PaymentRow | undefined {
    return db.prepare("SELECT * FROM payments WHERE id = ?").get(id) as PaymentRow | undefined;
  },
  list(limit = 50): PaymentRow[] {
    return db.prepare("SELECT * FROM payments ORDER BY created_at DESC LIMIT ?").all(limit) as PaymentRow[];
  },
};
