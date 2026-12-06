import { ApiError } from "../lib/api";
import { AlertIcon } from "./Icons";

export const ALLOWED_TEXT =
  "Only PDF, JPG, PNG, WebP, DOCX, XLSX, PPTX and TXT files can be shared.";

/** One red message box for every API error (413, 415, 507, network, cancelled…). */
export function ErrorAlert({ error }: { error: Error }) {
  let title = "Something went wrong";
  let body = error.message;

  if (error instanceof ApiError) {
    title = error.title;
    if (error.status === 415) {
      // "setup.pdf can't be shared" + "Its name says PDF, but its content is a Windows program." + the list
      title = error.fileName
        ? `${error.fileName} can’t be shared`
        : error.title;
      body = `${error.message} ${ALLOWED_TEXT}`;
    }
  }

  return (
    <div className="alert" role="alert">
      <span className="alert-icon">
        <AlertIcon />
      </span>
      <div>
        <p className="alert-title">{title}</p>
        <p className="alert-body">{body}</p>
      </div>
    </div>
  );
}
