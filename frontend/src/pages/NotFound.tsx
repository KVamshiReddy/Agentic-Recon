import { Link } from 'react-router'
import { Empty } from '../components/ui'

export function NotFoundPage() {
  return (
    <Empty title="Page not found">
      <Link to="/" className="text-accent-text hover:underline">
        Back to the overview
      </Link>
    </Empty>
  )
}
