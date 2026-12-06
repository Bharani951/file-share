import { useQueryClient, useSuspenseQuery } from "@tanstack/react-query";
import {
  Link,
  createFileRoute,
  type ErrorComponentProps,
} from "@tanstack/react-router";
import { useState } from "react";
import { ErrorAlert } from "../components/ErrorAlert";
import { DownloadIcon, HourglassIcon, SearchIcon } from "../components/Icons";
import {
  ApiError,
  api,
  fileInfoQueryOptions,
  fileKeys,
  isGone,
} from "../lib/api";
import {
  fileExtension,
  formatAbout,
  formatBytes,
  formatCountdown,
  formatDateTime,
  typeLabel,
} from "../lib/format";
import { useNow } from "../lib/useNow";

export const Route = createFileRoute("/f/$code")({
  // Runs BEFORE the page renders: fetch the file info (or reuse the cache).
  // A 404 or 410 here makes the router show errorComponent instead.
  loader: ({ context, params }) =>
    context.queryClient.ensureQueryData(fileInfoQueryOptions(params.code)),
  component: DownloadPage,
  errorComponent: DownloadError,
  pendingComponent: () => (
    <main className="shell page page-narrow">
      <div className="skeleton" aria-label="Loading the file details" />
    </main>
  ),
});

function DownloadPage() {
  const { code } = Route.useParams();
  const queryClient = useQueryClient();
  const query = useSuspenseQuery(fileInfoQueryOptions(code));
  const now = useNow(1000);
  const [starting, setStarting] = useState(false);
  const info = query.data;

  // The countdown uses the server's secondsLeft, counted down from when we received it.
  // So a wrong clock on this computer can't make it lie.
  const deadline = query.dataUpdatedAt + info.secondsLeft * 1000;
  const secondsLeft = Math.max(0, Math.ceil((deadline - now) / 1000));

  // Expired while the page was open: time ran out, last download used, or the server now says 410.
  if (secondsLeft === 0 || info.downloadsLeft === 0 || isGone(query.error)) {
    return <ExpiredView code={code} />;
  }

  const totalSeconds = Math.max(
    1,
    (Date.parse(info.expiresAt) - Date.parse(info.createdAt)) / 1000,
  );
  const timePercent = Math.max(
    2,
    Math.round((secondsLeft / totalSeconds) * 100),
  );
  const limited = info.maxDownloads !== null;

  async function download() {
    setStarting(true);
    try {
      // Ask once more right before downloading, so we don't send the browser to a 410.
      const fresh = await queryClient.fetchQuery({
        ...fileInfoQueryOptions(code),
        staleTime: 0,
      });
      if (fresh.secondsLeft > 0 && fresh.downloadsLeft !== 0) {
        // The browser opens the URL, sees "Content-Disposition: attachment" and saves the file.
        window.location.assign(api.downloadUrl(code));
        // The server counted the download: refresh "downloads left" shortly after.
        window.setTimeout(
          () =>
            queryClient.invalidateQueries({ queryKey: fileKeys.detail(code) }),
          1500,
        );
      }
    } catch {
      // 410/404: the query now holds the error and this page switches to the expired view.
    } finally {
      setStarting(false);
    }
  }

  return (
    <main className="shell page page-narrow">
      <p className="muted" style={{ fontSize: 15 }}>
        Someone shared a file with you.
      </p>

      <section className="label-card" aria-label="Shared file">
        <div className="label-band">
          <span>Ready to download</span>
          <span className="tag">LINK {code}</span>
        </div>

        <div className="file-head">
          <span className="file-tile large">{fileExtension(info.name)}</span>
          <div style={{ minWidth: 0 }}>
            <h1>{info.name}</h1>
            <p className="muted" style={{ marginTop: 4, fontSize: 15 }}>
              <span className="mono">{formatBytes(info.size)}</span> ·{" "}
              {typeLabel(info.type)}
            </p>
          </div>
        </div>

        <div className="meters">
          <div className="meter-cell">
            <span className="eyebrow">Expires in</span>
            <span className="big-number" aria-live="off">
              {formatCountdown(secondsLeft)}
            </span>
            <div className="meter thin" aria-hidden="true">
              <div
                className="meter-fill"
                style={{ width: `${timePercent}%` }}
              />
            </div>
            <span className="muted" style={{ fontSize: 14 }}>
              {formatAbout(secondsLeft)} · until{" "}
              {formatDateTime(info.expiresAt)}
            </span>
          </div>

          <div className="meter-cell">
            <span className="eyebrow">Downloads left</span>
            {limited ? (
              <>
                <span className="big-number">
                  {info.downloadsLeft}
                  <small> of {info.maxDownloads}</small>
                </span>
                <div
                  className="slots"
                  aria-hidden="true"
                  style={
                    { "--count": info.maxDownloads } as React.CSSProperties
                  }
                >
                  {Array.from({ length: info.maxDownloads ?? 0 }, (_, i) => (
                    <span
                      key={i}
                      className={`slot${i < (info.downloadsLeft ?? 0) ? " left" : ""}`}
                    />
                  ))}
                </div>
                <span className="muted" style={{ fontSize: 14 }}>
                  {(info.maxDownloads ?? 0) - (info.downloadsLeft ?? 0)} already
                  used
                </span>
              </>
            ) : (
              <>
                <span className="big-number">Unlimited</span>
                <span className="muted" style={{ fontSize: 14 }}>
                  Until the time runs out
                </span>
              </>
            )}
          </div>
        </div>

        <div className="download-action">
          <button
            type="button"
            className="btn btn-primary btn-block"
            onClick={download}
            disabled={starting}
          >
            <DownloadIcon size={20} />
            {starting ? "Starting download…" : "Download file"}
          </button>
          <p>
            {limited
              ? `This uses 1 of the ${info.downloadsLeft} downloads left. `
              : "Downloads are unlimited until the time runs out. "}
            The file is saved to your device and never opens in the browser.
          </p>
        </div>
      </section>

      <p className="muted" style={{ fontSize: 15 }}>
        Want to send a file too?{" "}
        <Link to="/" style={{ color: "var(--ink)", fontWeight: 600 }}>
          Upload one
        </Link>
      </p>
    </main>
  );
}

function ExpiredView({ code }: { code: string }) {
  return (
    <main className="shell page page-narrow">
      <section className="label-card" aria-label="Expired link">
        <div className="label-band gone">
          <span>Link expired</span>
          <span className="tag">LINK {code}</span>
        </div>
        <div className="end-card">
          <div
            style={{
              display: "flex",
              alignItems: "center",
              gap: 16,
              flexWrap: "wrap",
            }}
          >
            <span className="round-icon">
              <HourglassIcon />
            </span>
            <span className="stamp" aria-hidden="true">
              EXPIRED
            </span>
          </div>
          <h1>This link has expired</h1>
          <p>
            Its time ran out or every download was used, so the file has been
            deleted. Ask the person who sent it for a new link.
          </p>
          <Link to="/" className="btn btn-primary">
            Share a file yourself
          </Link>
        </div>
      </section>
    </main>
  );
}

function NotFoundView({ code }: { code: string }) {
  return (
    <main className="shell page page-narrow">
      <section className="end-card not-found" aria-label="Link not found">
        <span className="round-icon">
          <SearchIcon />
        </span>
        <h1>Link not found</h1>
        <p>
          There’s no file at this address. Check that you copied the whole link.
          Codes are case-sensitive, so <span className="mono">aB3x</span> and{" "}
          <span className="mono">AB3X</span> are different links.
        </p>
        <p style={{ fontSize: 14 }}>
          You opened <span className="mono">/f/{code}</span>
        </p>
        <Link to="/" className="btn btn-primary">
          Share a file yourself
        </Link>
      </section>
    </main>
  );
}

function DownloadError({ error }: ErrorComponentProps) {
  const { code } = Route.useParams();
  if (error instanceof ApiError && error.status === 410)
    return <ExpiredView code={code} />;
  if (error instanceof ApiError && error.status === 404)
    return <NotFoundView code={code} />;
  return (
    <main className="shell page page-narrow">
      <ErrorAlert
        error={error instanceof Error ? error : new Error(String(error))}
      />
    </main>
  );
}
