import { Link } from "@tanstack/react-router";
import type { UploadResult } from "../lib/api";
import { fileExtension, formatBytes, formatDateTime } from "../lib/format";
import { CopyButton } from "./CopyButton";
import { CheckIcon, CopyIcon, FileIcon, KeyIcon } from "./Icons";

type ResultLabelProps = {
  result: UploadResult;
  lifetime: string; // "1 day": the option the user picked
};

/** The courier label that appears when the link is ready: the one bold thing on the page. */
export function ResultLabel({ result, lifetime }: ResultLabelProps) {
  const base = result.url
    .slice(0, -result.code.length)
    .replace(/^https?:\/\//, ""); // "localhost:3000/f/"

  return (
    <div className="label-card" role="status">
      <div className="label-band">
        <span style={{ display: "inline-flex", alignItems: "center", gap: 8 }}>
          <CheckIcon size={20} />
          Your link is ready
        </span>
        <span className="tag">
          EXPIRES {formatDateTime(result.expiresAt).toUpperCase()}
        </span>
      </div>

      <div className="label-row">
        <div className="label-section">
          <span className="eyebrow">Share link</span>
          <p className="share-link">
            <span className="base">{base}</span>
            <span className="code">{result.code}</span>
          </p>
          <div className="actions">
            <CopyButton text={result.url} className="btn btn-primary">
              <CopyIcon />
              Copy link
            </CopyButton>
            <Link to="/f/$code" params={{ code: result.code }} className="btn">
              Open download page
            </Link>
          </div>
          <p
            className="muted"
            style={{
              display: "flex",
              alignItems: "center",
              gap: 8,
              fontSize: 14,
            }}
          >
            <FileIcon />
            {result.name} · {formatBytes(result.size)} ·{" "}
            {fileExtension(result.name)}
          </p>
        </div>

        <div className="facts">
          <div className="fact">
            <span className="eyebrow">Link lasts</span>
            <span className="fact-value">{lifetime}</span>
            <span className="fact-note">
              until {formatDateTime(result.expiresAt)}
            </span>
          </div>
          <div className="fact">
            <span className="eyebrow">Downloads</span>
            <span className="fact-value">
              {result.maxDownloads ?? "Unlimited"}
            </span>
            <span className="fact-note">
              {result.maxDownloads
                ? "then the link expires"
                : "until the time runs out"}
            </span>
          </div>
        </div>
      </div>

      <div className="delete-code">
        <div className="delete-code-text">
          <span style={{ flex: "none", marginTop: 2 }}>
            <KeyIcon />
          </span>
          <div>
            <p style={{ fontWeight: 700 }}>Save your delete code</p>
            <p className="muted" style={{ fontSize: 15 }}>
              It’s shown only once. You need it to delete the file before it
              expires.
            </p>
          </div>
        </div>
        <div className="actions" style={{ alignItems: "center", gap: 8 }}>
          <code className="delete-code-value">{result.deleteCode}</code>
          <CopyButton text={result.deleteCode} className="btn btn-small">
            Copy code
          </CopyButton>
        </div>
      </div>
    </div>
  );
}
