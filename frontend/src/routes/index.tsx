import { createFileRoute } from "@tanstack/react-router";
import { RecentUploads } from "../components/RecentUploads";
import { UploadPanel } from "../components/UploadPanel";

export const Route = createFileRoute("/")({
  component: UploadPage,
});

function UploadPage() {
  return (
    <main className="shell page">
      <section className="hero">
        <h1>Share a file that deletes itself.</h1>
        <p>
          Upload a file and get a link. The link stops working when its time
          runs out or its downloads are used up, and then the file is gone for
          good.
        </p>
      </section>
      <UploadPanel />
      <RecentUploads />
    </main>
  );
}
