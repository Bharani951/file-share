import { createFileRoute } from '@tanstack/react-router'

export const Route = createFileRoute('/f/$code')({
  component: RouteComponent,
})

function RouteComponent() {
  return <div>Hello "/f/$code"!</div>
}
