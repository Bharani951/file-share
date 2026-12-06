import { useMutation, useQueries, useQueryClient } from "@tanstack/react-query";
import {
  createColumnHelper,
  createSortedRowModel,
  rowSortingFeature,
  sortFn_alphanumeric,
  tableFeatures,
  useTable,
} from "@tanstack/react-table";
import { useMemo } from "react";
import { api, fileInfoQueryOptions, fileKeys, isGone } from "../lib/api";
import { fileExtension, formatBytes, formatTimeLeft } from "../lib/format";
import {
  recentUploads,
  useRecentUploads,
  type RecentUpload,
} from "../lib/recentUploads";
import { useNow } from "../lib/useNow";
import { CopyButton } from "./CopyButton";
import { CopyIcon, TrashIcon, XIcon } from "./Icons";

type Status = "Active" | "Expired" | "Deleted";

/** One table row: the saved upload plus what we know about it right now. */
type Row = {
  upload: RecentUpload;
  name: string;
  size: number;
  status: Status;
  secondsLeft: number; // 0 when expired or deleted
  downloads: string; // "3 of 5", "Unlimited", "—"
  fresh: boolean; // uploaded in the last minute: highlighted
};

// 1. Features: only sorting.
const features = tableFeatures({
  rowSortingFeature,
  sortedRowModel: createSortedRowModel(),
  sortFns: { alphanumeric: sortFn_alphanumeric },
});

// 2. Columns, defined once outside the component.
const helper = createColumnHelper<typeof features, Row>();

const columns = helper.columns([
  helper.accessor("name", {
    header: "File",
    cell: ({ row }) => <FileCell row={row.original} />,
  }),
  helper.accessor("size", {
    header: "Size",
    cell: (info) => formatBytes(info.getValue()),
  }),
  helper.accessor("status", {
    header: "Status",
    enableSorting: false,
    cell: (info) => (
      <span className={`badge ${info.getValue().toLowerCase()}`}>
        {info.getValue()}
      </span>
    ),
  }),
  helper.accessor("secondsLeft", {
    header: "Time left",
    cell: (info) =>
      info.getValue() > 0 ? formatTimeLeft(info.getValue()) : "—",
  }),
  helper.accessor("downloads", {
    header: "Downloads left",
    enableSorting: false,
  }),
  helper.display({
    id: "actions",
    header: () => <span className="sr-only">Actions</span>,
    cell: ({ row }) => <RowActions row={row.original} />,
  }),
]);

export function RecentUploads() {
  const uploads = useRecentUploads();
  const now = useNow(1000);

  // Ask the server about every upload that still looks alive, so "downloads left" and
  // "expired early (last download used)" stay true. useQueries = many queries at once.
  const live = uploads.filter(
    (u) => !u.deleted && Date.parse(u.expiresAt) > now,
  );
  const infos = useQueries({
    queries: live.map((u) => fileInfoQueryOptions(u.code)),
  });
  const infoByCode = new Map(live.map((u, i) => [u.code, infos[i]]));

  const rows: Row[] = uploads.map((upload) => {
    const info = infoByCode.get(upload.code);
    const timeLeft = Math.max(
      0,
      Math.floor((Date.parse(upload.expiresAt) - now) / 1000),
    );
    const status: Status = upload.deleted
      ? "Deleted"
      : timeLeft === 0 || isGone(info?.error)
        ? "Expired"
        : "Active";
    const max = upload.maxDownloads;
    const downloads =
      status !== "Active"
        ? "—"
        : max === null
          ? "Unlimited"
          : info?.data
            ? `${info.data.downloadsLeft} of ${max}`
            : `… of ${max}`;
    return {
      upload,
      name: upload.name,
      size: upload.size,
      status,
      secondsLeft: status === "Active" ? timeLeft : 0,
      downloads,
      fresh: now - Date.parse(upload.uploadedAt) < 60_000,
    };
  });

  const data = useMemo(() => rows, [JSON.stringify(rows)]); // stable unless something visible changed
  const table = useTable({ features, columns, data });

  return (
    <section className="panel" aria-labelledby="recent-title">
      <div className="panel-head">
        <div style={{ display: "flex", alignItems: "baseline", gap: 10 }}>
          <h2 id="recent-title">Your recent uploads</h2>
          {uploads.length > 0 && (
            <span className="mono muted" style={{ fontSize: 14 }}>
              {uploads.length}
            </span>
          )}
        </div>
        <div
          style={{
            display: "flex",
            alignItems: "center",
            gap: 8,
            flexWrap: "wrap",
          }}
        >
          <span className="muted" style={{ fontSize: 14 }}>
            Saved in this browser only
          </span>
          {uploads.length > 0 && (
            <button
              type="button"
              className="btn btn-ghost"
              onClick={() => {
                if (
                  window.confirm(
                    "Clear the list? Your files are not deleted, but you lose their delete codes.",
                  )
                ) {
                  recentUploads.clear();
                }
              }}
            >
              Clear list
            </button>
          )}
        </div>
      </div>

      {uploads.length === 0 ? (
        <div className="empty">
          <p>No uploads yet</p>
          <p>
            Files you upload in this browser will show up here, with their links
            and time left.
          </p>
        </div>
      ) : (
        <div className="table-wrap">
          <table className="uploads">
            <thead>
              {table.getHeaderGroups().map((group) => (
                <tr key={group.id}>
                  {group.headers.map((header) => {
                    const sorted = header.column.getIsSorted();
                    return (
                      <th
                        key={header.id}
                        className={`col-${header.column.id}`}
                        aria-sort={
                          sorted === "asc"
                            ? "ascending"
                            : sorted === "desc"
                              ? "descending"
                              : undefined
                        }
                      >
                        {header.column.getCanSort() ? (
                          <button
                            type="button"
                            className="sort"
                            onClick={header.column.getToggleSortingHandler()}
                          >
                            <table.FlexRender header={header} />
                            <span aria-hidden="true">
                              {sorted === "asc"
                                ? "↑"
                                : sorted === "desc"
                                  ? "↓"
                                  : ""}
                            </span>
                          </button>
                        ) : (
                          <table.FlexRender header={header} />
                        )}
                      </th>
                    );
                  })}
                </tr>
              ))}
            </thead>
            <tbody>
              {table.getRowModel().rows.map((row) => (
                <tr key={row.id} data-fresh={row.original.fresh}>
                  {row.getAllCells().map((cell) => (
                    <td key={cell.id} className={`col-${cell.column.id}`}>
                      <table.FlexRender cell={cell} />
                    </td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}

function FileCell({ row }: { row: Row }) {
  return (
    <div className="file-cell">
      <span className={`chip${row.status === "Active" ? "" : " gone"}`}>
        {fileExtension(row.name)}
      </span>
      <div style={{ minWidth: 0 }}>
        <p className="file-cell-name" title={row.name}>
          {row.name}
        </p>
        <p className="file-cell-code">/f/{row.upload.code}</p>
      </div>
    </div>
  );
}

function RowActions({ row }: { row: Row }) {
  const queryClient = useQueryClient();
  const { upload } = row;
  const active = row.status === "Active";

  const remove = useMutation({
    mutationFn: () => api.deleteFile(upload.code, upload.deleteCode),
    onSuccess: () => recentUploads.markDeleted(upload.code),
    onSettled: () =>
      queryClient.invalidateQueries({ queryKey: fileKeys.detail(upload.code) }),
  });

  return (
    <>
      {active ? (
        <CopyButton
          text={upload.url}
          className="icon-btn"
          label={`Copy link for ${upload.name}`}
          title="Copy link"
        >
          <CopyIcon />
        </CopyButton>
      ) : (
        <button
          type="button"
          className="icon-btn"
          disabled
          aria-label={`Copy link for ${upload.name}`}
        >
          <CopyIcon />
        </button>
      )}
      {active ? (
        <button
          type="button"
          className="icon-btn danger"
          aria-label={`Delete ${upload.name}`}
          title={remove.isError ? remove.error.message : "Delete file"}
          disabled={remove.isPending}
          onClick={() => {
            if (
              window.confirm(
                `Delete ${upload.name}? The link stops working right away.`,
              )
            )
              remove.mutate();
          }}
        >
          <TrashIcon />
        </button>
      ) : (
        <button
          type="button"
          className="icon-btn"
          aria-label={`Remove ${upload.name} from the list`}
          title="Remove from list"
          onClick={() => recentUploads.remove(upload.code)}
        >
          <XIcon />
        </button>
      )}
    </>
  );
}
