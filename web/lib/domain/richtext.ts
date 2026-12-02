/**
 * Light formatting for todo descriptions, the same rules as the phone (domain/RichText.kt):
 * `**bold**`, `*italic*`, `++underline++`, `~~strikethrough~~` inside a line, and `# heading` /
 * `- list item` at the start of one. Marks only count when they hug text, so "C++ and C++" is plain.
 */

export type InlineStyle = "bold" | "italic" | "underline" | "strike";
export type LineStyle = "heading" | "bullet";

export const INLINE: { id: InlineStyle; marker: string; label: string; key?: string }[] = [
  { id: "bold", marker: "**", label: "Bold", key: "b" },
  { id: "italic", marker: "*", label: "Italic", key: "i" },
  { id: "underline", marker: "++", label: "Underline", key: "u" },
  { id: "strike", marker: "~~", label: "Strikethrough" },
];
export const LINE: { id: LineStyle; prefix: string; label: string }[] = [
  { id: "heading", prefix: "# ", label: "Heading" },
  { id: "bullet", prefix: "- ", label: "List" },
];

export interface Edit { text: string; start: number; end: number }

const BOLD = /\*\*(?=\S)(.+?)(?<=\S)\*\*/g;
const ITALIC = /(?<![*\\])\*(?=[^\s*])(.+?)(?<=[^\s*])\*(?!\*)/g;
const UNDERLINE = /\+\+(?=\S)(.+?)(?<=\S)\+\+/g;
const STRIKE = /~~(?=\S)(.+?)(?<=\S)~~/g;

/** The text without marks, list dashes as "•": for one-line previews. */
export function plainText(text: string): string {
  return text.split("\n").map((line) => {
    let lead = "";
    if (line.startsWith("# ")) line = line.slice(2);
    else if (line.startsWith("- ")) { lead = "• "; line = line.slice(2); }
    // Italic last, after bold has gone, so "**" never reads as two italic marks.
    return lead + line.replace(BOLD, "$1").replace(UNDERLINE, "$1").replace(STRIKE, "$1").replace(ITALIC, "$1");
  }).join("\n");
}

const markerOf = (s: InlineStyle) => INLINE.find((x) => x.id === s)!.marker;
const prefixOf = (s: LineStyle) => LINE.find((x) => x.id === s)!.prefix;

/** How many '*' in a row from i going in dir. */
function starRun(text: string, i: number, dir: number): number {
  let n = 0;
  for (let j = i; j >= 0 && j < text.length && text[j] === "*"; j += dir) n++;
  return n;
}

const isWordChar = (ch: string) => /[\p{L}\p{N}]/u.test(ch);

function wordAt(text: string, start: number, end: number): [number, number] {
  if (start !== end) return [Math.min(start, end), Math.max(start, end)];
  let s = start, e = start;
  while (s > 0 && isWordChar(text[s - 1])) s--;
  while (e < text.length && isWordChar(text[e])) e++;
  return [s, e];
}

function selectedWithMarks(text: string, s: number, e: number, style: InlineStyle): boolean {
  const m = markerOf(style);
  if (e - s < m.length * 2 + 1) return false;
  const sel = text.slice(s, e);
  if (!sel.startsWith(m) || !sel.endsWith(m)) return false;
  if (style === "italic") return starRun(sel, 0, 1) % 2 === 1 && starRun(sel, sel.length - 1, -1) % 2 === 1;
  return true;
}

/** Where the opening mark starts, if [s, e) is wrapped in the style. */
function wrapped(text: string, s: number, e: number, style: InlineStyle): number | null {
  const m = markerOf(style);
  if (s < m.length || e + m.length > text.length) return null;
  if (style === "bold" || style === "italic") {
    const before = starRun(text, s - 1, -1), after = starRun(text, e, 1);
    const on = style === "bold" ? before >= 2 && after >= 2 : before % 2 === 1 && after % 2 === 1;
    return on ? s - m.length : null;
  }
  return text.startsWith(m, s - m.length) && text.startsWith(m, e) ? s - m.length : null;
}

export function isInlineActive(text: string, start: number, end: number, style: InlineStyle): boolean {
  const [s, e] = wordAt(text, start, end);
  return wrapped(text, s, e, style) != null || selectedWithMarks(text, s, e, style);
}

export function isLineActive(text: string, cursor: number, style: LineStyle): boolean {
  return text.startsWith(prefixOf(style), text.lastIndexOf("\n", cursor - 1) + 1);
}

/** Turns an inline style on or off for the selection, or the word at the cursor. */
export function toggleInline(text: string, start: number, end: number, style: InlineStyle): Edit {
  const m = markerOf(style);
  const [s0, e0] = wordAt(text, start, end);
  if (selectedWithMarks(text, s0, e0, style)) {
    const inner = text.slice(s0 + m.length, e0 - m.length);
    return { text: text.slice(0, s0) + inner + text.slice(e0), start: s0, end: s0 + inner.length };
  }
  const before = wrapped(text, s0, e0, style);
  if (before != null) {
    return { text: text.slice(0, before) + text.slice(before + m.length, e0) + text.slice(e0 + m.length), start: s0 - m.length, end: e0 - m.length };
  }
  if (s0 === e0) return { text: text.slice(0, s0) + m + m + text.slice(s0), start: s0 + m.length, end: s0 + m.length };
  let s = s0, e = e0;
  while (s < e && /\s/.test(text[s])) s++;
  while (e > s && /\s/.test(text[e - 1])) e--;
  if (s === e) return { text, start, end };
  return { text: text.slice(0, s) + m + text.slice(s, e) + m + text.slice(e), start: s + m.length, end: e + m.length };
}

/** Turns a line style on or off for every line the selection touches. */
export function toggleLine(text: string, start: number, end: number, style: LineStyle): Edit {
  const prefix = prefixOf(style);
  const s0 = Math.min(start, end), e0 = Math.max(start, end);
  const first = text.lastIndexOf("\n", s0 - 1) + 1;
  const lastEndRaw = text.indexOf("\n", e0);
  const lastEnd = lastEndRaw < 0 ? text.length : lastEndRaw;
  const lines = text.slice(first, lastEnd).split("\n");
  const allOn = lines.every((l) => l.startsWith(prefix));
  const changes: [number, number][] = [];
  let at = first;
  const changed = lines.map((line) => {
    const current = LINE.find((x) => line.startsWith(x.prefix));
    const stripped = current ? line.slice(current.prefix.length) : line;
    const next = allOn ? stripped : prefix + stripped;
    changes.push([at, next.length - line.length]);
    at += line.length + 1;
    return next;
  });
  const t = text.slice(0, first) + changed.join("\n") + text.slice(lastEnd);
  const map = (p: number) => {
    let shift = 0;
    for (const [lineAt, delta] of changes) {
      if (p < lineAt) break;
      if (p - lineAt < -delta) return lineAt + shift;
      shift += delta;
    }
    return p + shift;
  };
  const clamp = (n: number) => Math.max(0, Math.min(t.length, n));
  return { text: t, start: clamp(map(s0)), end: clamp(map(e0)) };
}
