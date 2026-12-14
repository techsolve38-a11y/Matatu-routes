import nodemailer, { type Transporter } from "nodemailer";
import { ImapFlow } from "imapflow";
import { simpleParser } from "mailparser";
import { config, enabled } from "../config.js";

let transporter: Transporter | null = null;

export async function sendEmail(to: string, subject: string, body: string, cc?: string): Promise<string> {
  if (!enabled.emailSend) throw new Error("Email sending is not set up on the server (EMAIL_* / SMTP_* settings).");
  const e = config.email;
  transporter ??= nodemailer.createTransport({
    host: e.smtpHost,
    port: e.smtpPort,
    secure: e.smtpPort === 465,
    auth: { user: e.address, pass: e.password },
  });
  const info = await transporter.sendMail({ from: e.address, to, cc, subject, text: body });
  return `Email sent to ${to} (id ${info.messageId}).`;
}

export interface EmailSummary {
  uid: number;
  from: string;
  subject: string;
  date: string;
  preview: string;
}

function imapClient() {
  const e = config.email;
  return new ImapFlow({
    host: e.imapHost!,
    port: e.imapPort,
    secure: true,
    auth: { user: e.address!, pass: e.password! },
    logger: false,
  });
}

/** List recent messages in the inbox, newest first. Optional text search. */
export async function listEmails(limit = 10, search?: string): Promise<EmailSummary[]> {
  if (!enabled.emailRead) throw new Error("Email reading is not set up on the server (EMAIL_* / IMAP_* settings).");
  const client = imapClient();
  await client.connect();
  const lock = await client.getMailboxLock("INBOX");
  try {
    let uids: number[];
    if (search) {
      const found = await client.search({ or: [{ subject: search }, { from: search }, { body: search }] }, { uid: true });
      uids = Array.isArray(found) ? found : [];
    } else {
      const found = await client.search({ all: true }, { uid: true });
      uids = Array.isArray(found) ? found : [];
    }
    uids = uids.sort((a, b) => b - a).slice(0, Math.min(limit, 25));
    const out: EmailSummary[] = [];
    if (uids.length === 0) return out;
    for await (const msg of client.fetch(uids, { uid: true, source: true }, { uid: true })) {
      if (!msg.source) continue;
      const parsed = await simpleParser(msg.source);
      out.push({
        uid: msg.uid,
        from: parsed.from?.text ?? "",
        subject: parsed.subject ?? "(no subject)",
        date: parsed.date?.toISOString() ?? "",
        preview: (parsed.text ?? "").replace(/\s+/g, " ").slice(0, 200),
      });
    }
    return out.sort((a, b) => b.uid - a.uid);
  } finally {
    lock.release();
    await client.logout();
  }
}

/** Read the full text of one message by UID. */
export async function readEmail(uid: number): Promise<string> {
  if (!enabled.emailRead) throw new Error("Email reading is not set up on the server.");
  const client = imapClient();
  await client.connect();
  const lock = await client.getMailboxLock("INBOX");
  try {
    const msg = await client.fetchOne(String(uid), { source: true }, { uid: true });
    if (!msg || !msg.source) throw new Error(`No email with id ${uid}.`);
    const p = await simpleParser(msg.source);
    const text = (p.text ?? "").slice(0, 20000);
    return `From: ${p.from?.text ?? ""}\nTo: ${p.to ? (Array.isArray(p.to) ? p.to.map((t) => t.text).join(", ") : p.to.text) : ""}\nDate: ${p.date?.toISOString() ?? ""}\nSubject: ${p.subject ?? ""}\n\n${text}`;
  } finally {
    lock.release();
    await client.logout();
  }
}
