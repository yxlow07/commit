"use client";

import { useLayoutEffect, useRef, useState, type ReactNode } from "react";
import { INLINE, LINE, isInlineActive, isLineActive, toggleInline, toggleLine, type Edit, type InlineStyle, type LineStyle } from "@/lib/domain/richtext";
import { fieldClass } from "./ui";

const GLYPHS: Record<InlineStyle | LineStyle, ReactNode> = {
  bold: <span className="font-black">B</span>,
  italic: <span className="font-medium italic">I</span>,
  underline: <span className="font-medium underline">U</span>,
  strike: <span className="font-medium line-through">S</span>,
  heading: <span className="font-black">H</span>,
  bullet: <span className="font-black">•</span>,
};

/**
 * The description: a 2-line box that grows, with light formatting (see lib/domain/richtext). The
 * format bar under it, or Ctrl+B / I / U, wraps the selection (or the word at the cursor) in marks.
 */
export function DescriptionField({ id, value, onChange, onSave }: { id: string; value: string; onChange: (text: string) => void; onSave: () => void }) {
  const ref = useRef<HTMLTextAreaElement>(null);
  const [sel, setSel] = useState<[number, number]>([0, 0]);
  // Selection to restore once React has written the new text.
  const pending = useRef<[number, number] | null>(null);
  useLayoutEffect(() => {
    const p = pending.current;
    if (p && ref.current) { ref.current.setSelectionRange(p[0], p[1]); pending.current = null; }
  });
  // Grow with the text, from 2 lines up.
  useLayoutEffect(() => {
    const el = ref.current;
    if (!el) return;
    el.style.height = "auto";
    el.style.height = `${el.scrollHeight}px`;
  }, [value]);

  const track = () => { const el = ref.current; if (el) setSel([el.selectionStart, el.selectionEnd]); };
  const apply = (edit: Edit) => {
    pending.current = [edit.start, edit.end];
    setSel([edit.start, edit.end]);
    onChange(edit.text);
    ref.current?.focus();
  };
  const current = (): [number, number] => { const el = ref.current; return el ? [el.selectionStart, el.selectionEnd] : sel; };
  const inline = (s: InlineStyle) => { const [a, b] = current(); apply(toggleInline(value, a, b, s)); };
  const line = (s: LineStyle) => { const [a, b] = current(); apply(toggleLine(value, a, b, s)); };

  return (
    <div className="flex flex-col gap-1.5">
      <label htmlFor={id} className="text-meta text-muted">Description</label>
      <textarea id={id} ref={ref} value={value} placeholder="Optional" rows={2}
        onChange={(e) => { onChange(e.target.value); track(); }} onSelect={track}
        onKeyDown={(e) => {
          const mod = e.ctrlKey || e.metaKey;
          if (e.key === "Enter" && mod) { e.preventDefault(); onSave(); return; }
          const hit = mod && !e.altKey && !e.shiftKey ? INLINE.find((x) => x.key === e.key.toLowerCase()) : undefined;
          if (hit) { e.preventDefault(); inline(hit.id); }
        }}
        className={`${fieldClass} h-auto resize-none overflow-hidden py-3 leading-normal`} />
      <div role="toolbar" aria-label="Formatting" aria-controls={id} className="-ml-1 flex flex-wrap gap-1">
        {INLINE.map((f) => {
          const on = isInlineActive(value, sel[0], sel[1], f.id);
          return (
            <button key={f.id} type="button" aria-pressed={on} aria-label={f.label}
              title={f.key ? `${f.label} (Ctrl+${f.key.toUpperCase()})` : f.label}
              onMouseDown={(e) => e.preventDefault()} onClick={() => inline(f.id)}
              className={`flex size-9 cursor-pointer items-center justify-center rounded-lg text-[17px] ${on ? "bg-ink text-on-ink" : "text-muted hover:bg-hover hover:text-ink"}`}>
              {GLYPHS[f.id]}
            </button>
          );
        })}
        {LINE.map((f) => {
          const on = isLineActive(value, sel[0], f.id);
          return (
            <button key={f.id} type="button" aria-pressed={on} aria-label={f.label} title={f.label}
              onMouseDown={(e) => e.preventDefault()} onClick={() => line(f.id)}
              className={`flex size-9 cursor-pointer items-center justify-center rounded-lg text-[17px] ${on ? "bg-ink text-on-ink" : "text-muted hover:bg-hover hover:text-ink"}`}>
              {GLYPHS[f.id]}
            </button>
          );
        })}
      </div>
    </div>
  );
}
