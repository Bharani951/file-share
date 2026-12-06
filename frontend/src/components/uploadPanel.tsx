import { useForm } from "@tanstack/react-form";
import { useMutation } from "@tanstack/react-query";
import { useRef, useState } from "react";
import {
  ApiError,
  api,
  type DownloadLimit,
  type Expiry,
  type UploadInput,
  type UploadProgress,
} from "../lib/api";
import { fileExtension, formatBytes } from "../lib/format";
import { recentUploads } from "../lib/recentUploads";
import { ChoiceGroup } from "./ChoiceGroup";
import { ALLOWED_TEXT, ErrorAlert } from "./ErrorAlert";
import { AlertIcon, CheckIcon, UploadIcon } from "./Icons";
import { ResultLabel } from "./ResultLabel";

// Client-side checks: fast feedback before a single byte is sent. The server checks again.
const MAX_BYTES = 100 * 1024 * 1024;
const ALLOWED_EXTENSIONS = [
  "pdf",
  "jpg",
  "jpeg",
  "png",
  "webp",
  "docx",
  "xlsx",
  "pptx",
  "txt",
];
const ACCEPT = ALLOWED_EXTENSIONS.map((ext) => `.${ext}`).join(",");

const EXPIRY_OPTIONS = [
  { value: "1h", label: "1 hour" },
  { value: "1d", label: "1 day" },
  { value: "7d", label: "7 days" },
] as const satisfies ReadonlyArray<{ value: Expiry; label: string }>;

const LIMIT_OPTIONS = [
  { value: "1", label: "1" },
  { value: "5", label: "5" },
  { value: "unlimited", label: "Unlimited" },
] as const satisfies ReadonlyArray<{ value: DownloadLimit; label: string }>;

function validateFile(file: File | null): string | undefined {
  if (!file) return undefined;
  if (file.size === 0) return `${file.name} is empty.`;
  if (file.size > MAX_BYTES)
    return `${file.name} is ${formatBytes(file.size)}. The limit is 100 MB per file.`;
  if (!ALLOWED_EXTENSIONS.includes(fileExtension(file.name).toLowerCase())) {
    return `${file.name} can’t be shared. ${ALLOWED_TEXT}`;
  }
  return undefined;
}

export function UploadPanel() {
  const fileInput = useRef<HTMLInputElement>(null);
  const controller = useRef<AbortController | null>(null);
  const [progress, setProgress] = useState<UploadProgress | null>(null);
  const [dragging, setDragging] = useState(false);
  const [lifetime, setLifetime] = useState("1 day");

  // A mutation = a request that CHANGES data on the server.
  const upload = useMutation({
    mutationFn: (input: UploadInput) => {
      controller.current = new AbortController();
      setProgress({ loaded: 0, total: input.file.size });
      return api.uploadFile(input, {
        onProgress: setProgress,
        signal: controller.current.signal,
      });
    },
    onSuccess: (result) => recentUploads.add(result),
    onError: (error) => {
      // The server refused the file itself: clear it so the drop zone asks for another one.
      if (
        error instanceof ApiError &&
        (error.status === 415 || error.status === 413)
      ) {
        form.setFieldValue("file", null);
      }
    },
  });

  const form = useForm({
    defaultValues: {
      file: null as File | null,
      expiry: "1d" as Expiry,
      maxDownloads: "5" as DownloadLimit,
    },
    onSubmit: async ({ value }) => {
      if (!value.file) return;
      setLifetime(
        EXPIRY_OPTIONS.find((o) => o.value === value.expiry)?.label ?? "",
      );
      try {
        await upload.mutateAsync({
          file: value.file,
          expiry: value.expiry,
          maxDownloads: value.maxDownloads,
        });
      } catch {
        // shown below from upload.error
      }
    },
  });

  function startOver() {
    upload.reset();
    form.reset();
    setProgress(null);
  }

  // ---------- Done: the label replaces the upload card ----------
  if (upload.isSuccess) {
    return (
      <section aria-label="Your link" style={{ display: "grid", gap: 16 }}>
        <ResultLabel
          key={upload.data.code}
          result={upload.data}
          lifetime={lifetime}
        />
        <div className="after-label">
          <button type="button" className="btn btn-small" onClick={startOver}>
            <UploadIcon />
            Upload another file
          </button>
          <span>This upload is also saved in “Your recent uploads” below.</span>
        </div>
      </section>
    );
  }

  const uploading = upload.isPending;
  const percent =
    progress && progress.total > 0
      ? Math.round((progress.loaded / progress.total) * 100)
      : 0;

  return (
    <form
      className="upload-card"
      aria-label="Upload a file"
      noValidate
      onSubmit={(event) => {
        event.preventDefault();
        void form.handleSubmit();
      }}
    >
      <div className="upload-main">
        <form.Field
          name="file"
          validators={{ onChange: ({ value }) => validateFile(value) }}
        >
          {(field) => {
            const file = field.state.value;
            const clientError = field.state.meta.errors[0] as
              string | undefined;
            const chooseFile = (chosen: File | undefined) => {
              if (!chosen) return;
              upload.reset(); // a new file clears the last server error
              field.handleChange(chosen);
            };

            return (
              <>
                {/* The real file picker: invisible, opened by the "Choose a file" button. */}
                <input
                  ref={fileInput}
                  type="file"
                  accept={ACCEPT}
                  className="sr-only"
                  tabIndex={-1}
                  aria-hidden="true"
                  onChange={(event) => {
                    chooseFile(event.target.files?.[0]);
                    event.target.value = ""; // so picking the same file again still fires onChange
                  }}
                />

                {uploading && file ? (
                  <div className="file-panel">
                    <FileRow file={file} />
                    <div style={{ display: "grid", gap: 8 }}>
                      <div className="meter-head">
                        <span style={{ fontWeight: 600 }}>
                          {percent < 100
                            ? `Uploading… ${percent}%`
                            : "Checking and saving the file…"}
                        </span>
                        <span className="mono muted">
                          {formatBytes(progress?.loaded ?? 0)} of{" "}
                          {formatBytes(file.size)}
                        </span>
                      </div>
                      <div
                        className="meter"
                        role="progressbar"
                        aria-label="Upload progress"
                        aria-valuemin={0}
                        aria-valuemax={100}
                        aria-valuenow={percent}
                      >
                        <div
                          className="meter-fill"
                          style={{ width: `${percent}%` }}
                        />
                      </div>
                    </div>
                    <button
                      type="button"
                      className="btn btn-small"
                      style={{ justifySelf: "start", alignSelf: "flex-start" }}
                      onClick={() => controller.current?.abort()}
                    >
                      Cancel upload
                    </button>
                  </div>
                ) : file && !clientError ? (
                  <div className="file-panel">
                    <FileRow file={file} />
                    <p className="check-line">
                      <CheckIcon size={18} />
                      Ready to upload. Under the 100 MB limit.
                    </p>
                    <button
                      type="button"
                      className="btn btn-link"
                      style={{ alignSelf: "flex-start" }}
                      onClick={() => fileInput.current?.click()}
                    >
                      Choose a different file
                    </button>
                  </div>
                ) : (
                  <div
                    className="dropzone"
                    data-dragging={dragging}
                    data-invalid={Boolean(clientError) || upload.isError}
                    onDragOver={(event) => {
                      event.preventDefault(); // allow dropping
                      setDragging(true);
                    }}
                    onDragLeave={() => setDragging(false)}
                    onDrop={(event) => {
                      event.preventDefault(); // stop the browser from opening the file
                      setDragging(false);
                      chooseFile(event.dataTransfer.files[0]);
                    }}
                  >
                    <span className="dropzone-icon">
                      <UploadIcon size={26} />
                    </span>
                    <p className="dropzone-title">
                      {clientError || upload.isError
                        ? "Drop another file"
                        : "Drop a file here"}
                    </p>
                    <button
                      type="button"
                      className="btn btn-small"
                      onClick={() => fileInput.current?.click()}
                    >
                      Choose a file
                    </button>
                    <p className="muted" style={{ fontSize: 14 }}>
                      PDF, JPG, PNG, WebP, DOCX, XLSX, PPTX or TXT · up to 100
                      MB
                    </p>
                  </div>
                )}

                {clientError && (
                  <div className="alert" role="alert">
                    <span className="alert-icon">
                      <AlertIcon />
                    </span>
                    <div>
                      <p className="alert-title">This file can’t be uploaded</p>
                      <p className="alert-body">{clientError}</p>
                    </div>
                  </div>
                )}
              </>
            );
          }}
        </form.Field>

        {upload.isError && <ErrorAlert error={upload.error} />}
      </div>

      <div className="upload-options" data-disabled={uploading}>
        <form.Field name="expiry">
          {(field) => (
            <ChoiceGroup
              legend="Link lasts"
              name="expiry"
              options={EXPIRY_OPTIONS}
              value={field.state.value}
              onChange={field.handleChange}
              disabled={uploading}
            />
          )}
        </form.Field>

        <form.Field name="maxDownloads">
          {(field) => (
            <ChoiceGroup
              legend="Download limit"
              name="maxDownloads"
              options={LIMIT_OPTIONS}
              value={field.state.value}
              onChange={field.handleChange}
              disabled={uploading}
            />
          )}
        </form.Field>

        <p className="muted" style={{ fontSize: 14 }}>
          The link stops at whichever comes first: the time or the last
          download.
        </p>

        <form.Subscribe
          selector={(state) => [state.values.file, state.canSubmit] as const}
        >
          {([file, canSubmit]) => (
            <div className="upload-submit">
              <button
                type="submit"
                className="btn btn-primary"
                disabled={!file || !canSubmit || uploading}
              >
                {uploading
                  ? percent < 100
                    ? `Uploading… ${percent}%`
                    : "Finishing…"
                  : "Upload and get link"}
              </button>
              <p>
                {uploading
                  ? "Keep this tab open until it finishes."
                  : file && canSubmit
                    ? "You get the link as soon as it finishes."
                    : "Choose a file first."}
              </p>
            </div>
          )}
        </form.Subscribe>
      </div>
    </form>
  );
}

function FileRow({ file }: { file: File }) {
  return (
    <div className="file-row">
      <span className="file-tile">{fileExtension(file.name)}</span>
      <div style={{ minWidth: 0, flex: 1 }}>
        <p className="file-row-name">{file.name}</p>
        <p className="mono muted" style={{ fontSize: 14 }}>
          {formatBytes(file.size)}
        </p>
      </div>
    </div>
  );
}
