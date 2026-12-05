import { useEffect, useRef, useState, type ReactNode } from "react";

type CopyButtonProps = {
  text: string; // what goes on the clipboard
  children: ReactNode; // the button's content: it never changes
  className?: string;
  label?: string; // aria-label, for icon-only buttons
  title?: string;
};

/**
 * Copies `text`, then shows a small "Copied" bubble above itself for 1.5 s.
 * The button keeps its size and label, so nothing on the page jumps (same rule as P02).
 */
export function CopyButton({
  text,
  children,
  className = "btn",
  label,
  title,
}: CopyButtonProps) {
  const [copied, setCopied] = useState(false);
  const timer = useRef<number | undefined>(undefined);

  useEffect(() => () => window.clearTimeout(timer.current), []);

  async function copy() {
    try {
      await navigator.clipboard.writeText(text);
    } catch {
      return; // clipboard blocked (not localhost/HTTPS): do nothing rather than lie
    }
    setCopied(true);
    window.clearTimeout(timer.current);
    timer.current = window.setTimeout(() => setCopied(false), 1500);
  }

  return (
    <span className="copy-wrap">
      <button
        type="button"
        className={className}
        onClick={copy}
        aria-label={label}
        title={title}
      >
        {children}
      </button>
      <span
        className="copy-tip"
        data-show={copied}
        role="status"
        aria-live="polite"
      >
        {copied ? "Copied" : ""}
      </span>
    </span>
  );
}
