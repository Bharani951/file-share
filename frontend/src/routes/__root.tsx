import type { QueryClient } from "@tanstack/react-query";
import {
  Link,
  Outlet,
  createRootRouteWithContext,
} from "@tanstack/react-router";
import { BackendStatus } from "../components/BackendStatus";
import { Logo } from "../components/Icons";
import "../styles.css";

// What every route receives in `context` (set in main.tsx).
type RouterContext = {
  queryClient: QueryClient;
};

export const Route = createRootRouteWithContext<RouterContext>()({
  component: RootLayout,
  notFoundComponent: NotFoundPage,
});

function RootLayout() {
  return (
    <>
      <header className="site-header">
        <div className="shell">
          <Link to="/" className="brand">
            <Logo />
            File Share
          </Link>
          <BackendStatus />
        </div>
      </header>
      <Outlet /> {/* the current page renders here */}
      <footer className="shell site-footer">
        Files are deleted automatically when their link expires. No accounts, no
        cookies, no tracking.
      </footer>
    </>
  );
}

function NotFoundPage() {
  return (
    <main className="shell page page-narrow">
      <section className="end-card not-found">
        <h1>Page not found</h1>
        <p>There is nothing at this address.</p>
        <Link to="/" className="btn btn-primary">
          Share a file
        </Link>
      </section>
    </main>
  );
}
