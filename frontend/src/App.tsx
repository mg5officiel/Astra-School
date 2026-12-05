import { GraduationCap, Wifi, ShieldCheck } from 'lucide-react'

export default function App() {
  return (
    <main className="app-shell">
      <section className="welcome-card">
        <div className="brand-mark"><GraduationCap size={30} strokeWidth={1.8} /></div>
        <p className="eyebrow">GESTION SCOLAIRE</p>
        <h1>Astra-School</h1>
        <p className="subtitle">Le socle de gestion de votre établissement, sur votre réseau local.</p>
        <div className="status-list">
          <div><Wifi size={17} /><span>Mode réseau local prévu</span></div>
          <div><ShieldCheck size={17} /><span>Accès sécurisé en préparation</span></div>
        </div>
        <p className="notice">Initialisation du projet — les modules seront activés progressivement.</p>
      </section>
    </main>
  )
}
