import './App.css'
import AircraftPage from './AircraftPage.tsx'
import PortfolioPage from './PortfolioPage.tsx'
import SheetReviewPage from './SheetReviewPage.tsx'
import { useHashRoute } from './useHashRoute.ts'

export default function App() {
  const route = useHashRoute()

  return (
    <main className={route.page === 'sheet' ? 'page wide' : 'page'}>
      <p className="banner" role="note">
        Demo: synthetic data only. There is no sign-in yet, so reviewer names are not verified.
      </p>
      {route.page === 'portfolio' && <PortfolioPage />}
      {route.page === 'aircraft' && <AircraftPage key={route.msn} msn={route.msn} />}
      {route.page === 'sheet' && (
        <SheetReviewPage key={route.documentId} msn={route.msn} documentId={route.documentId} />
      )}
    </main>
  )
}
