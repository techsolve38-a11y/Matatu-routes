/**
 * Normalise a phone number to E.164 ("+2547XXXXXXXX").
 * Accepts Kenyan local formats such as 0712345678, 712345678, 254712345678.
 * Numbers that already start with "+" are kept (other countries work too).
 */
export function toE164(raw: string): string {
  const s = raw.replace(/[\s\-().]/g, "");
  if (/^\+\d{8,15}$/.test(s)) return s;
  if (/^0[17]\d{8}$/.test(s)) return "+254" + s.slice(1);
  if (/^[17]\d{8}$/.test(s)) return "+254" + s;
  if (/^254[17]\d{8}$/.test(s)) return "+" + s;
  throw new Error(`"${raw}" is not a valid phone number. Use a format like 0712345678 or +254712345678.`);
}

/** Safaricom M-Pesa wants "2547XXXXXXXX" with no plus sign, and only Kenyan numbers. */
export function toMpesa(raw: string): string {
  const e164 = toE164(raw);
  if (!/^\+254[17]\d{8}$/.test(e164)) throw new Error(`${raw} is not a Kenyan mobile number, so M-Pesa cannot use it.`);
  return e164.slice(1);
}
