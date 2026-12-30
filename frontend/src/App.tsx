import './App.css'
import AircraftPage from './AircraftPage.tsx'
import PortfolioPage from './PortfolioPage.tsx'
import { useHashRoute } from './useHashRoute.ts'

export default function App() {
  const route = useHashRoute()

  return (
    <main className="page">
      <p className="banner" role="note">
        Demo: synthetic data only. There is no sign-in yet, so reviewer names are not verified.
      </p>
      {route.page === 'aircraft' ? <AircraftPage key={route.msn} msn={route.msn} /> : <PortfolioPage />}
    </main>
  )
}
