import { createFileRoute } from "@tanstack/react-router";

export const Route = createFileRoute("/")({
  component: () => (
    <main className="shell page">
      <h1>File Share</h1>
    </main>
  ),
});
