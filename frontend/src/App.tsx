import { useCallback, useEffect, useMemo, useState, type FormEvent } from 'react';
import {
  Activity, ArrowDownLeft, ArrowUpRight, Banknote, BookOpen, CalendarClock, CalendarDays, ClipboardCheck, ClipboardList,
  Check, ChevronDown, CircleAlert, FileText, GraduationCap, LayoutDashboard,
  LoaderCircle, LogOut, Menu, Plus, ReceiptText, RefreshCw, Search, Settings, ShieldCheck,
  TrendingUp, Wallet, X,
} from 'lucide-react';
import {
  api, dateLabel, money, type AcademicYear, type Charge, type FeeSchedule,
  type Payment, type Session,
} from './lib/api';
import StudentsPage from './StudentsPage';
import PedagogyPage from './PedagogyPage';
import GradebookPage from './GradebookPage';
import ClassCouncilPage from './ClassCouncilPage';
import AttendancePage from './AttendancePage';
import TimetableExamPage from './TimetableExamPage';
import AdminPage from './AdminPage';

type Tab = 'overview' | 'charges' | 'payments' | 'schedules' | 'students' | 'pedagogy' | 'gradebook' | 'council' | 'schoolLife' | 'scheduling' | 'admin';
type Receipt = Record<string, unknown>;

const tabs: { id: Tab; label: string; icon: typeof LayoutDashboard }[] = [
  { id: 'overview', label: 'Vue d’ensemble', icon: LayoutDashboard },
  { id: 'charges', label: 'Créances élèves', icon: Wallet },
  { id: 'payments', label: 'Encaissements', icon: Banknote },
  { id: 'schedules', label: 'Barèmes des frais', icon: BookOpen },
];

function readSession(): Session | null {
  try {
    const raw = localStorage.getItem('astra-school-session');
    return raw ? JSON.parse(raw) as Session : null;
  } catch { return null; }
}

function initialTabFor(session: Session | null): Tab {
  if (!session) return 'overview';
  const roles = session.roles ?? [];
  const permissions = new Set(session.permissions ?? []);
  if (roles.includes('SECRETAIRE') && permissions.has('STUDENT_READ') && permissions.has('ENROLLMENT_READ')) return 'students';
  if (roles.includes('SURVEILLANT_GENERAL') && (permissions.has('ATTENDANCE_READ') || permissions.has('DISCIPLINE_READ'))) return 'schoolLife';
  if (roles.includes('CENSEUR') && permissions.has('CLASS_MANAGE')) return 'pedagogy';
  if (roles.includes('ENSEIGNANT') && (permissions.has('GRADE_ENTRY') || permissions.has('GRADE_READ'))) return 'gradebook';
  if (roles.includes('PROVISEUR') && permissions.has('ANNUAL_RESULT_READ')) return 'council';
  if (roles.includes('ADMINISTRATEUR') && permissions.has('USER_READ')) return 'admin';
  if (roles.includes('ECONOME') || roles.includes('PROMOTEUR')) return 'overview';
  if (permissions.has('STUDENT_READ') && permissions.has('ENROLLMENT_READ')) return 'students';
  if (permissions.has('CLASS_MANAGE') || permissions.has('TEACHER_ASSIGNMENT_READ')) return 'pedagogy';
  if (permissions.has('GRADE_ENTRY') || permissions.has('GRADE_READ')) return 'gradebook';
  if (permissions.has('ATTENDANCE_READ') || permissions.has('DISCIPLINE_READ')) return 'schoolLife';
  if (permissions.has('SCHEDULE_READ') || permissions.has('EXAM_READ')) return 'scheduling';
  if (permissions.has('ESTABLISHMENT_READ') || permissions.has('USER_READ')) return 'admin';
  return 'overview';
}

function Login({ onLogin }: { onLogin: (session: Session) => void }) {
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);

  async function submit(event: FormEvent) {
    event.preventDefault();
    setError('');
    setLoading(true);
    try {
      const result = await api<Session>('/auth/login', '', {
        method: 'POST',
        headers: {},
        body: JSON.stringify({ username, password }),
      });
      localStorage.setItem('astra-school-session', JSON.stringify(result));
      onLogin(result);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Connexion impossible. Vérifiez vos identifiants.');
    } finally { setLoading(false); }
  }

  return (
    <main className="login-shell">
      <section className="login-panel">
        <div className="brand-lockup">
          <div className="brand-icon"><GraduationCap size={27} /></div>
          <div><strong>Astra-School</strong><span>GESTION SCOLAIRE</span></div>
        </div>
        <div className="login-intro">
          <span className="eyebrow">ESPACE ÉTABLISSEMENT</span>
          <h1>Connectez-vous à votre espace de gestion.</h1>
          <p>Accédez aux opérations financières sécurisées de votre établissement.</p>
        </div>
        <form className="login-form" onSubmit={submit}>
          <label>Identifiant<input autoComplete="username" value={username} onChange={e => setUsername(e.target.value)} required placeholder="Votre identifiant" /></label>
          <label>Mot de passe<input type="password" autoComplete="current-password" value={password} onChange={e => setPassword(e.target.value)} required placeholder="Votre mot de passe" /></label>
          {error && <div className="alert alert-error"><CircleAlert size={17} />{error}</div>}
          <button className="btn btn-primary btn-wide" disabled={loading}>
            {loading ? <LoaderCircle className="spin" size={18} /> : <ShieldCheck size={18} />}
            {loading ? 'Connexion…' : 'Se connecter'}
          </button>
        </form>
        <div className="login-foot"><ShieldCheck size={15} /> Connexion sécurisée sur le réseau de l’établissement</div>
      </section>
      <aside className="login-aside">
        <div className="aside-orb orb-one" /><div className="aside-orb orb-two" />
        <div className="aside-content">
          <span className="aside-kicker">ASTRA-SCHOOL FINANCE</span>
          <h2>Une gestion financière claire, structurée et traçable.</h2>
          <p>Suivez les frais scolaires, les paiements partiels et les reçus depuis un espace unique.</p>
          <div className="aside-feature"><span><Wallet size={18} /></span><div><b>Suivi des créances</b><small>Soldes et règlements par élève</small></div></div>
          <div className="aside-feature"><span><ReceiptText size={18} /></span><div><b>Encaissements sécurisés</b><small>Historique et reçus numérotés</small></div></div>
          <div className="aside-feature"><span><Activity size={18} /></span><div><b>Fonctionnement local</b><small>Conçu pour le réseau de l’établissement</small></div></div>
        </div>
      </aside>
    </main>
  );
}

function StatCard({ label, value, hint, icon: Icon, tone }: {
  label: string; value: string; hint: string; icon: typeof Wallet; tone: string;
}) {
  return <article className="stat-card">
    <div className={`stat-icon ${tone}`}><Icon size={19} /></div>
    <div className="stat-label">{label}</div>
    <div className="stat-value">{value}</div>
    <div className="stat-hint">{hint}</div>
  </article>;
}

export default function App() {
  const [session, setSession] = useState<Session | null>(() => readSession());
  const [tab, setTab] = useState<Tab>(() => initialTabFor(readSession()));
  const [years, setYears] = useState<AcademicYear[]>([]);
  const [yearId, setYearId] = useState('');
  const [charges, setCharges] = useState<Charge[]>([]);
  const [payments, setPayments] = useState<Payment[]>([]);
  const [schedules, setSchedules] = useState<FeeSchedule[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [search, setSearch] = useState('');
  const [paymentCharge, setPaymentCharge] = useState<Charge | null>(null);
  const [receipt, setReceipt] = useState<Receipt | null>(null);
  const [cancelTarget, setCancelTarget] = useState<Payment | null>(null);
  const [mobileNav, setMobileNav] = useState(false);
  const [showScheduleForm, setShowScheduleForm] = useState(false);
  const [showPasswordForm, setShowPasswordForm] = useState(() => !!readSession()?.mustChangePassword);

  const can = (permission: string) => !!session?.permissions.includes(permission);
  const canViewStudentDirectory = can('STUDENT_READ') && can('ENROLLMENT_READ')
    && (!session?.roles.includes('ENSEIGNANT') || session.roles.some(role => role !== 'ENSEIGNANT'));
  const canReadFinance = can('PAYMENT_READ') || can('FINANCE_OVERVIEW');
  const canCreatePayment = can('PAYMENT_CREATE');
  const canCancelPayment = can('PAYMENT_CANCEL');
  const canConfigureFees = can('FEE_CONFIGURE');
  const canViewPedagogy = can('CLASS_MANAGE') || can('ENROLLMENT_READ') || can('TEACHER_ASSIGNMENT_READ') || can('SUBJECT_CATALOG_READ') || can('SUBJECT_COEFFICIENT_READ');
  const canViewGradebook = can('ACADEMIC_PERIOD_READ') || can('ASSESSMENT_READ') || can('GRADE_READ') || can('GRADING_POLICY_READ') || (can('REPORT_CARD_READ') && can('ENROLLMENT_READ'));
  const canViewCouncil = can('ANNUAL_RESULT_READ') && (can('ENROLLMENT_READ') || can('TEACHER_ASSIGNMENT_READ') || can('CLASS_MANAGE'));
  const canViewSchoolLife = can('ATTENDANCE_READ') || can('DISCIPLINE_READ');
  const canViewScheduling = can('SCHEDULE_READ') || can('EXAM_READ');
  const canViewAdmin = ['ESTABLISHMENT_READ','ESTABLISHMENT_UPDATE','ACADEMIC_YEAR_READ','ACADEMIC_YEAR_MANAGE','USER_READ'].some(can);

  const loadData = useCallback(async () => {
    if (!session) return;
    setLoading(true); setError('');
    try {
      const yearList = await api<AcademicYear[]>('/academic-years', session.accessToken);
      setYears(yearList);
      const selected = yearId && yearList.some(y => y.id === yearId) ? yearId : (yearList.find(y => y.active)?.id ?? yearList[0]?.id ?? '');
      setYearId(selected);
      if (canReadFinance) {
        const [chargeList, paymentList, scheduleList] = await Promise.all([
          api<Charge[]>(`/finance/charges${selected ? `?academicYearId=${selected}` : ''}`, session.accessToken),
          api<Payment[]>(`/finance/payments${selected ? `?academicYearId=${selected}` : ''}`, session.accessToken),
          api<FeeSchedule[]>(`/finance/fee-schedules${selected ? `?academicYearId=${selected}` : ''}`, session.accessToken),
        ]);
        setCharges(chargeList); setPayments(paymentList); setSchedules(scheduleList);
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Impossible de charger les données financières.');
    } finally { setLoading(false); }
  }, [session, yearId]);

  useEffect(() => { void loadData(); }, [loadData]);
  useEffect(() => { if (session?.mustChangePassword) setShowPasswordForm(true); }, [session?.mustChangePassword]);

  const filteredCharges = useMemo(() => {
    const q = search.trim().toLowerCase();
    return charges.filter(c => !q || [c.student_number, c.first_name, c.last_name, c.fee_label].some(v => String(v ?? '').toLowerCase().includes(q)));
  }, [charges, search]);
  const filteredPayments = useMemo(() => {
    const q = search.trim().toLowerCase();
    return payments.filter(p => !q || [p.payment_number, p.receipt_number, p.payment_method].some(v => String(v ?? '').toLowerCase().includes(q)));
  }, [payments, search]);

  const totals = useMemo(() => {
    const due = charges.reduce((s, c) => s + Number(c.amount_due), 0);
    const paid = charges.reduce((s, c) => s + Number(c.amount_paid), 0);
    const balance = charges.reduce((s, c) => s + Number(c.balance), 0);
    const collected = payments.filter(p => p.status === 'CONFIRMED').reduce((s, p) => s + Number(p.amount), 0);
    return { due, paid, balance, collected, unpaid: charges.filter(c => Number(c.balance) > 0).length };
  }, [charges, payments]);

  async function generateCharges() {
    if (!session || !yearId) return;
    setError(''); setNotice('');
    try {
      const result = await api<{ created: number }>(`/finance/academic-years/${yearId}/generate-charges`, session.accessToken, { method: 'POST' });
      setNotice(`${result.created} nouvelle(s) créance(s) générée(s). Les frais déjà créés n’ont pas été dupliqués.`);
      await loadData();
    } catch (e) { setError(e instanceof Error ? e.message : 'Génération impossible.'); }
  }

  async function openReceipt(paymentId: string) {
    if (!session) return;
    try { setReceipt(await api<Receipt>(`/finance/payments/${paymentId}/receipt`, session.accessToken)); }
    catch (e) { setError(e instanceof Error ? e.message : 'Reçu indisponible.'); }
  }

  async function cancelPayment(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!session || !cancelTarget) return;
    const reason = String(new FormData(event.currentTarget).get('reason') ?? '').trim();
    try {
      await api(`/finance/payments/${cancelTarget.id}/cancel`, session.accessToken, { method: 'POST', body: JSON.stringify({ reason }) });
      setCancelTarget(null); setNotice('Paiement annulé. Le reçu et la trace d’annulation sont conservés.');
      await loadData();
    } catch (e) { setError(e instanceof Error ? e.message : 'Annulation impossible.'); }
  }

  async function changePassword(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!session) return;
    const data = new FormData(event.currentTarget);
    const currentPassword = String(data.get('currentPassword') ?? '');
    const newPassword = String(data.get('newPassword') ?? '');
    try {
      await api('/auth/change-password', session.accessToken, {
        method: 'POST', body: JSON.stringify({ currentPassword, newPassword }),
      });
      const updated = { ...session, mustChangePassword: false };
      localStorage.setItem('astra-school-session', JSON.stringify(updated));
      setSession(updated); setShowPasswordForm(false);
      setNotice('Mot de passe modifié avec succès.');
    } catch (e) { setError(e instanceof Error ? e.message : 'Modification du mot de passe impossible.'); }
  }

  async function createSchedule(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!session || !yearId) return;
    const data = new FormData(event.currentTarget);
    try {
      await api('/finance/fee-schedules', session.accessToken, {
        method: 'POST',
        body: JSON.stringify({
          academicYearId: yearId, feeCode: data.get('feeCode'),
          classLevelId: null, amount: Number(data.get('amount')),
          dueDate: data.get('dueDate') || null, mandatory: data.get('mandatory') === 'on',
        }),
      });
      setShowScheduleForm(false); setNotice('Barème créé avec succès.'); await loadData();
    } catch (e) { setError(e instanceof Error ? e.message : 'Création du barème impossible.'); }
  }

  function logout() {
    localStorage.removeItem('astra-school-session'); setSession(null);
    setCharges([]); setPayments([]); setSchedules([]); setYears([]);
  }

  if (!session) return <Login onLogin={nextSession => { setSession(nextSession); setTab(initialTabFor(nextSession)); }} />;

  const activeYear = years.find(y => y.id === yearId);
  const pageTitle = tab === 'students' ? 'Gestion des élèves' : tab === 'pedagogy' ? 'Organisation pédagogique' : tab === 'gradebook' ? 'Périodes, évaluations et notes' : tab === 'council' ? 'Conseils de classe' : tab === 'schoolLife' ? 'Vie scolaire' : tab === 'scheduling' ? 'Emplois du temps et examens' : tab === 'admin' ? 'Administration du logiciel' : (tabs.find(t => t.id === tab)?.label ?? 'Vue d’ensemble');

  return <div className="app-layout">
    <aside className={`sidebar ${mobileNav ? 'sidebar-open' : ''}`}>
      <div className="sidebar-brand"><div className="brand-icon"><GraduationCap size={23} /></div><div><strong>Astra-School</strong><small>GESTION SCOLAIRE</small></div><button className="icon-button sidebar-close" onClick={() => setMobileNav(false)} aria-label="Fermer le menu"><X size={18} /></button></div>
      <div className="school-switch"><span className="school-avatar">AS</span><div><b>Établissement</b><small>Administration scolaire</small></div><ChevronDown size={15} /></div>
      {canViewStudentDirectory || canViewPedagogy || canViewGradebook || canViewSchoolLife || canViewScheduling ? <><div className="nav-caption">ESPACE SCOLAIRE</div><nav className="side-nav">
        {canViewStudentDirectory && <button className={"nav-item " + (tab === 'students' ? 'active' : '')} onClick={() => { setTab('students'); setMobileNav(false); }}><GraduationCap size={18}/><span>Élèves et inscriptions</span>{tab === 'students' && <span className="nav-active-dot"/>}</button>}
        {canViewPedagogy && <button className={"nav-item " + (tab === 'pedagogy' ? 'active' : '')} onClick={() => { setTab('pedagogy'); setMobileNav(false); }}><BookOpen size={18}/><span>Organisation pédagogique</span>{tab === 'pedagogy' && <span className="nav-active-dot"/>}</button>}
        {canViewGradebook && <button className={"nav-item " + (tab === 'gradebook' ? 'active' : '')} onClick={() => { setTab('gradebook'); setMobileNav(false); }}><ClipboardList size={18}/><span>Périodes et notes</span>{tab === 'gradebook' && <span className="nav-active-dot"/>}</button>}
        {canViewCouncil && <button className={"nav-item " + (tab === 'council' ? 'active' : '')} onClick={() => { setTab('council'); setMobileNav(false); }}><ShieldCheck size={18}/><span>Conseils de classe</span>{tab === 'council' && <span className="nav-active-dot"/>}</button>}
        {canViewSchoolLife && <button className={"nav-item " + (tab === 'schoolLife' ? 'active' : '')} onClick={() => { setTab('schoolLife'); setMobileNav(false); }}><ClipboardCheck size={18}/><span>Vie scolaire</span>{tab === 'schoolLife' && <span className="nav-active-dot"/>}</button>}
        {canViewScheduling && <button className={"nav-item " + (tab === 'scheduling' ? 'active' : '')} onClick={() => { setTab('scheduling'); setMobileNav(false); }}><CalendarClock size={18}/><span>Emplois du temps et examens</span>{tab === 'scheduling' && <span className="nav-active-dot"/>}</button>}
      </nav></> : null}
      {canViewAdmin && <><div className="nav-caption">CONFIGURATION</div><nav className="side-nav"><button className={"nav-item " + (tab === 'admin' ? 'active' : '')} onClick={() => { setTab('admin'); setMobileNav(false); }}><Settings size={18}/><span>Administration</span>{tab === 'admin' && <span className="nav-active-dot"/>}</button></nav></>}
      <div className="nav-caption">ESPACE FINANCIER</div>
      <nav className="side-nav">
        {tabs.filter(t => t.id === 'overview' ? canReadFinance : t.id === 'charges' ? canReadFinance : t.id === 'payments' ? canReadFinance : canConfigureFees || can('FINANCE_OVERVIEW')).map(item => {
          const Icon = item.icon;
          return <button key={item.id} className={`nav-item ${tab === item.id ? 'active' : ''}`} onClick={() => { setTab(item.id); setMobileNav(false); }}>
            <Icon size={18} /><span>{item.label}</span>{tab === item.id && <span className="nav-active-dot" />}
          </button>;
        })}
      </nav>
      <div className="sidebar-bottom">
        <div className="local-status"><span className="online-dot" /><div><b>Serveur local</b><small>Réseau de l’établissement</small></div></div>
        <div className="profile-row"><div className="profile-avatar">{session.username.slice(0, 1).toUpperCase()}</div><div className="profile-info"><b>{session.username}</b><small>{session.roles.map(r => r.replaceAll('_', ' ')).join(', ')}</small></div><button className="icon-button" onClick={() => setShowPasswordForm(true)} title="Modifier le mot de passe" aria-label="Modifier le mot de passe"><ShieldCheck size={16} /></button><button className="icon-button" onClick={logout} title="Déconnexion" aria-label="Déconnexion"><LogOut size={17} /></button></div>
      </div>
    </aside>

    {mobileNav && <button className="mobile-scrim" onClick={() => setMobileNav(false)} aria-label="Fermer le menu" />}
    <main className="main-area">
      <header className="topbar">
        <div className="topbar-left"><button className="icon-button mobile-menu" onClick={() => setMobileNav(true)} aria-label="Ouvrir le menu"><Menu size={20} /></button><div><div className="breadcrumb">Astra-School <span>/</span> {tab === 'students' || tab === 'schoolLife' ? 'Vie scolaire' : tab === 'pedagogy' || tab === 'gradebook' || tab === 'council' || tab === 'scheduling' ? 'Pédagogie' : tab === 'admin' ? 'Configuration' : 'Finances'}</div><h1>{pageTitle}</h1></div></div>
        <div className="topbar-actions">
          <label className="year-select"><CalendarDays size={16} /><select value={yearId} onChange={e => setYearId(e.target.value)} aria-label="Année scolaire">{years.map(y => <option key={y.id} value={y.id}>{y.label}{y.status === 'OPEN' ? ' · En cours' : ''}</option>)}</select><ChevronDown size={14} /></label>
          <div className="topbar-avatar">{session.username.slice(0, 1).toUpperCase()}</div>
        </div>
      </header>

      <div className="page-content">
        {error && <div className="alert alert-error page-alert"><CircleAlert size={17} /><span>{error}</span><button onClick={() => setError('')} aria-label="Fermer"><X size={16} /></button></div>}
        {notice && <div className="alert alert-success page-alert"><Check size={17} /><span>{notice}</span><button onClick={() => setNotice('')} aria-label="Fermer"><X size={16} /></button></div>}
        {session.mustChangePassword && <div className="alert alert-warning page-alert"><ShieldCheck size={17} /><span>Votre compte doit modifier son mot de passe avant de poursuivre les opérations.</span><button className="btn btn-secondary btn-small" onClick={() => setShowPasswordForm(true)}>Modifier maintenant</button></div>}
        {loading && <div className="loading-line"><LoaderCircle className="spin" size={16} /> Actualisation des données…</div>}

        {tab === 'students' && canViewStudentDirectory && <StudentsPage token={session.accessToken} permissions={session.permissions} years={years} yearId={yearId} onNotice={setNotice} />}
        {tab === 'pedagogy' && <PedagogyPage token={session.accessToken} permissions={session.permissions} yearId={yearId} onNotice={setNotice} />}
        {tab === 'gradebook' && <GradebookPage token={session.accessToken} permissions={session.permissions} roles={session.roles} yearId={yearId} onNotice={setNotice} />}
        {tab === 'council' && <ClassCouncilPage token={session.accessToken} permissions={session.permissions} yearId={yearId} onNotice={setNotice} />}
        {tab === 'schoolLife' && <AttendancePage token={session.accessToken} permissions={session.permissions} yearId={yearId} yearOpen={activeYear?.status === 'OPEN'} onNotice={setNotice} />}
        {tab === 'scheduling' && <TimetableExamPage token={session.accessToken} permissions={session.permissions} yearId={yearId} yearOpen={activeYear?.status === 'OPEN'} onNotice={setNotice} />}
        {tab === 'admin' && <AdminPage token={session.accessToken} permissions={session.permissions} onNotice={setNotice} />}

        {tab === 'overview' && <section>
          <div className="welcome-row"><div><div className="eyebrow">SUIVI FINANCIER</div><h2>Bonjour, {session.username}</h2><p>Voici la situation financière de {activeYear?.label ?? 'l’année scolaire sélectionnée'}.</p></div><button className="btn btn-secondary" onClick={() => void loadData()}><RefreshCw size={16} /> Actualiser</button></div>
          <div className="stats-grid">
            <StatCard label="Total des créances" value={money(totals.due)} hint={`${charges.length} ligne(s) de frais`} icon={FileText} tone="blue" />
            <StatCard label="Montant encaissé" value={money(totals.paid)} hint="Paiements confirmés affectés" icon={ArrowDownLeft} tone="green" />
            <StatCard label="Reste à recouvrer" value={money(totals.balance)} hint={`${totals.unpaid} créance(s) avec solde`} icon={TrendingUp} tone="orange" />
            <StatCard label="Encaissements confirmés" value={money(totals.collected)} hint={`${payments.filter(p => p.status === 'CONFIRMED').length} paiement(s) confirmé(s)`} icon={Banknote} tone="violet" />
          </div>
          <div className="content-grid">
            <section className="panel">
              <div className="panel-heading"><div><h3>Derniers encaissements</h3><p>Historique récent des règlements</p></div><button className="text-button" onClick={() => setTab('payments')}>Tout voir <ArrowUpRight size={15} /></button></div>
              {payments.length === 0 ? <EmptyState title="Aucun encaissement" detail="Les paiements enregistrés apparaîtront ici." /> : <div className="compact-list">{payments.slice(0, 5).map(p => <div className="compact-row" key={p.id}><div className="compact-icon"><ReceiptText size={17} /></div><div className="compact-main"><b>{p.payment_number}</b><small>{p.receipt_number ?? 'Reçu en attente'} · {dateLabel(p.paid_at)}</small></div><div className="compact-amount">{money(p.amount)}<StatusPill status={p.status} /></div></div>)}</div>}
            </section>
            <section className="panel">
              <div className="panel-heading"><div><h3>Créances à suivre</h3><p>Élèves ayant un solde restant</p></div><button className="text-button" onClick={() => setTab('charges')}>Voir les créances <ArrowUpRight size={15} /></button></div>
              {charges.filter(c => Number(c.balance) > 0).length === 0 ? <EmptyState title="Aucun solde restant" detail="Toutes les créances affichées sont réglées." /> : <div className="compact-list">{charges.filter(c => Number(c.balance) > 0).slice(0, 5).map(c => <div className="compact-row" key={c.id}><div className="student-avatar">{c.first_name?.slice(0,1)}{c.last_name?.slice(0,1)}</div><div className="compact-main"><b>{c.last_name} {c.first_name}</b><small>{c.student_number} · {c.fee_label}</small></div><div className="compact-amount">{money(c.balance)}<span className="status-pill status-warning">À régler</span></div></div>)}</div>}
            </section>
          </div>
          <div className="panel quick-panel"><div><h3>Opérations de l’année</h3><p>Les frais obligatoires sont générés une seule fois par inscription active.</p></div><div className="quick-actions">{canConfigureFees && <button className="btn btn-primary" onClick={() => void generateCharges()} disabled={activeYear?.status !== 'OPEN' || !yearId}><RefreshCw size={16} /> Générer les créances</button>}<button className="btn btn-secondary" onClick={() => setTab('charges')}>Consulter les créances</button></div></div>
        </section>}

        {tab === 'charges' && <section className="panel table-panel">
          <div className="panel-heading panel-heading-wrap"><div><h3>Créances des élèves</h3><p>Montants dus, paiements affectés et soldes restants</p></div><div className="heading-actions"><div className="search-box"><Search size={16} /><input value={search} onChange={e => setSearch(e.target.value)} placeholder="Rechercher un élève…" /></div>{canConfigureFees && <button className="btn btn-primary" disabled={activeYear?.status !== 'OPEN'} onClick={() => void generateCharges()}><RefreshCw size={16} /> Générer</button>}</div></div>
          <div className="table-wrap"><table><thead><tr><th>ÉLÈVE</th><th>TYPE DE FRAIS</th><th>À PAYER</th><th>RÉGLÉ</th><th>SOLDE</th><th>ÉCHÉANCE</th><th>ÉTAT</th><th /></tr></thead><tbody>
            {filteredCharges.map(c => <tr key={c.id}><td><div className="table-person"><div className="student-avatar">{c.first_name?.slice(0,1)}{c.last_name?.slice(0,1)}</div><div><b>{c.last_name} {c.first_name}</b><small>{c.student_number}</small></div></div></td><td>{c.fee_label}</td><td>{money(c.amount_due)}</td><td className="amount-green">{money(c.amount_paid)}</td><td className="amount-strong">{money(c.balance)}</td><td>{dateLabel(c.due_date)}</td><td><StatusPill status={Number(c.balance) <= 0 ? 'PAID' : Number(c.amount_paid) > 0 ? 'PARTIAL' : c.status} /></td><td>{canCreatePayment && Number(c.balance) > 0 && <button className="btn btn-small btn-secondary" onClick={() => setPaymentCharge(c)}><Plus size={14} /> Encaisser</button>}</td></tr>)}
          </tbody></table>{filteredCharges.length === 0 && <EmptyState title="Aucune créance trouvée" detail="Essayez une autre recherche ou générez les créances de l’année." />}</div>
        </section>}

        {tab === 'payments' && <section className="panel table-panel">
          <div className="panel-heading panel-heading-wrap"><div><h3>Historique des encaissements</h3><p>Paiements de l’année scolaire sélectionnée · Chaque paiement confirmé est associé à un reçu numéroté.</p></div><div className="search-box"><Search size={16} /><input value={search} onChange={e => setSearch(e.target.value)} placeholder="N° paiement, reçu, mode…" /></div></div>
          <div className="table-wrap"><table><thead><tr><th>RÉFÉRENCE</th><th>DATE</th><th>MODE</th><th>MONTANT</th><th>REÇU</th><th>ÉTAT</th><th>ACTIONS</th></tr></thead><tbody>
            {filteredPayments.map(p => <tr key={p.id}><td><b>{p.payment_number}</b></td><td>{dateLabel(p.paid_at)}</td><td>{paymentMethod(p.payment_method)}</td><td className="amount-strong">{money(p.amount)}</td><td>{p.receipt_number ?? '—'}</td><td><StatusPill status={p.status} /></td><td><div className="row-actions">{p.receipt_id && <button className="icon-action" onClick={() => void openReceipt(p.id)} title="Consulter le reçu"><ReceiptText size={16} /></button>}{canCancelPayment && p.status === 'CONFIRMED' && <button className="icon-action danger-action" onClick={() => setCancelTarget(p)} title="Annuler le paiement"><X size={16} /></button>}</div></td></tr>)}
          </tbody></table>{filteredPayments.length === 0 && <EmptyState title="Aucun paiement trouvé" detail="Les encaissements apparaîtront dans cet historique." />}</div>
        </section>}

        {tab === 'schedules' && <section className="panel table-panel">
          <div className="panel-heading panel-heading-wrap"><div><h3>Barèmes des frais</h3><p>Tarifs définis pour l’année scolaire sélectionnée</p></div>{canConfigureFees && <button className="btn btn-primary" disabled={activeYear?.status !== 'OPEN'} onClick={() => setShowScheduleForm(true)}><Plus size={17} /> Nouveau barème</button>}</div>
          <div className="rule-note"><ShieldCheck size={17} /><span><b>Règles automatiques :</b> la scolarité concerne uniquement les élèves non réguliers. La tenue scolaire et la masse de garantie concernent tous les élèves.</span></div>
          <div className="table-wrap"><table><thead><tr><th>TYPE DE FRAIS</th><th>NIVEAU</th><th>MONTANT</th><th>ÉCHÉANCE</th><th>GÉNÉRATION</th></tr></thead><tbody>
            {schedules.map(s => <tr key={s.id}><td><b>{s.fee_label}</b><small className="table-sub">{s.fee_code}</small></td><td>{s.class_level_code ?? 'Tous les niveaux'}</td><td className="amount-strong">{money(s.amount)}</td><td>{dateLabel(s.due_date)}</td><td><StatusPill status={s.is_mandatory ? 'MANDATORY' : 'OPTIONAL'} /></td></tr>)}
          </tbody></table>{schedules.length === 0 && <EmptyState title="Aucun barème configuré" detail="Créez les tarifs de l’année avant de générer les créances." />}</div>
        </section>}
      </div>
      <footer className="page-footer"><span>Astra-School · Gestion financière</span><span>Mode établissement · Réseau local</span></footer>
    </main>

    {showPasswordForm && <div className="modal-backdrop" role="presentation"><form className="modal-card" onSubmit={changePassword}><div className="modal-head"><div><span className="eyebrow">SÉCURITÉ DU COMPTE</span><h2>Modifier le mot de passe</h2></div>{!session.mustChangePassword && <button type="button" className="icon-button" onClick={() => setShowPasswordForm(false)}><X size={18} /></button>}</div><p className="modal-description">Choisissez un mot de passe d’au moins 12 caractères. Votre mot de passe actuel est requis.</p><label>Mot de passe actuel<input name="currentPassword" type="password" required autoComplete="current-password" /></label><label>Nouveau mot de passe<input name="newPassword" type="password" required minLength={12} maxLength={72} autoComplete="new-password" /></label><div className="modal-actions">{!session.mustChangePassword && <button type="button" className="btn btn-secondary" onClick={() => setShowPasswordForm(false)}>Annuler</button>}<button className="btn btn-primary"><ShieldCheck size={16} /> Enregistrer le nouveau mot de passe</button></div></form></div>}
    {paymentCharge && <PaymentModal charge={paymentCharge} token={session.accessToken} onClose={() => setPaymentCharge(null)} onSuccess={async () => { setPaymentCharge(null); setNotice('Encaissement enregistré et reçu émis.'); await loadData(); }} />}
    {cancelTarget && <div className="modal-backdrop" role="presentation"><form className="modal-card" onSubmit={cancelPayment}><div className="modal-head"><div><span className="eyebrow">OPÉRATION SENSIBLE</span><h2>Annuler le paiement</h2></div><button type="button" className="icon-button" onClick={() => setCancelTarget(null)}><X size={18} /></button></div><div className="alert alert-warning">Cette action conserve le paiement et son reçu, mais le montant ne sera plus comptabilisé dans les soldes.</div><div className="modal-summary"><b>{cancelTarget.payment_number}</b><strong>{money(cancelTarget.amount)}</strong></div><label>Motif obligatoire<textarea name="reason" required minLength={3} maxLength={1000} placeholder="Expliquez la raison de l’annulation…" /></label><div className="modal-actions"><button type="button" className="btn btn-secondary" onClick={() => setCancelTarget(null)}>Retour</button><button className="btn btn-danger">Confirmer l’annulation</button></div></form></div>}
    {showScheduleForm && <div className="modal-backdrop" role="presentation"><form className="modal-card" onSubmit={createSchedule}><div className="modal-head"><div><span className="eyebrow">PARAMÉTRAGE FINANCIER</span><h2>Nouveau barème</h2></div><button type="button" className="icon-button" onClick={() => setShowScheduleForm(false)}><X size={18} /></button></div><p className="modal-description">Ce barème s’appliquera à tous les niveaux. Les frais de scolarité ne seront facturés qu’aux élèves non réguliers.</p><label>Type de frais<select name="feeCode" required><option value="SCOLARITE">Scolarité · Non réguliers uniquement</option><option value="TENUE_SCOLAIRE">Tenue scolaire · Tous les élèves</option><option value="MASSE_GARANTIE">Masse de garantie · Tous les élèves</option></select></label><label>Montant (F CFA)<input name="amount" type="number" min="0.01" step="1" required placeholder="Ex. 150000" /></label><label>Date limite de paiement<input name="dueDate" type="date" /></label><label className="check-label"><input type="checkbox" name="mandatory" defaultChecked /> Frais obligatoires (générés automatiquement)</label><div className="modal-actions"><button type="button" className="btn btn-secondary" onClick={() => setShowScheduleForm(false)}>Annuler</button><button className="btn btn-primary"><Check size={16} /> Créer le barème</button></div></form></div>}
    {receipt && <div className="modal-backdrop" role="presentation"><div className="modal-card receipt-modal"><div className="modal-head"><div><span className="eyebrow">JUSTIFICATIF D’ENCAISSEMENT</span><h2>Détail du reçu</h2></div><button className="icon-button" onClick={() => setReceipt(null)}><X size={18} /></button></div><div className="receipt-heading"><div className="brand-icon"><GraduationCap size={23} /></div><div><b>{String(receipt.receipt_number ?? 'Reçu')}</b><small>{dateLabel(String(receipt.issued_at ?? ''))}</small></div></div><pre className="receipt-json">{JSON.stringify(receipt.document_snapshot ?? receipt, null, 2)}</pre><div className="alert alert-info">Le reçu est consultable sous forme de données enregistrées. Sa mise en page imprimable sera ajoutée au module de documents, qui reste différé.</div><div className="modal-actions"><button className="btn btn-primary" onClick={() => setReceipt(null)}>Fermer</button></div></div></div>}
  </div>;
}

function PaymentModal({ charge, token, onClose, onSuccess }: {
  charge: Charge; token: string; onClose: () => void; onSuccess: () => Promise<void>;
}) {
  const [amount, setAmount] = useState(String(Number(charge.balance)));
  const [method, setMethod] = useState('CASH');
  const [reference, setReference] = useState('');
  const [notes, setNotes] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  async function submit(event: FormEvent) {
    event.preventDefault(); setSaving(true); setError('');
    try {
      await api('/finance/payments', token, {
        method: 'POST',
        body: JSON.stringify({
          enrollmentId: charge.enrollment_id, amount: Number(amount), paymentMethod: method,
          reference: reference || null, notes: notes || null,
          allocations: [{ chargeId: charge.id, amount: Number(amount) }],
        }),
      });
      await onSuccess();
    } catch (e) { setError(e instanceof Error ? e.message : 'Encaissement impossible.'); }
    finally { setSaving(false); }
  }
  return <div className="modal-backdrop" role="presentation"><form className="modal-card" onSubmit={submit}><div className="modal-head"><div><span className="eyebrow">NOUVEL ENCAISSEMENT</span><h2>Enregistrer un paiement</h2></div><button type="button" className="icon-button" onClick={onClose}><X size={18} /></button></div><div className="student-payment-card"><div className="student-avatar large">{charge.first_name?.slice(0,1)}{charge.last_name?.slice(0,1)}</div><div><b>{charge.last_name} {charge.first_name}</b><small>{charge.student_number} · {charge.fee_label}</small></div><div className="student-balance"><small>Solde restant</small><b>{money(charge.balance)}</b></div></div><label>Montant encaissé (F CFA)<input type="number" min="1" max={Number(charge.balance)} step="1" required value={amount} onChange={e => setAmount(e.target.value)} /></label><div className="amount-shortcuts"><button type="button" onClick={() => setAmount(String(Number(charge.balance)))}>Solde total</button><button type="button" onClick={() => setAmount(String(Math.max(1, Math.floor(Number(charge.balance) / 2))))}>Moitié du solde</button></div><label>Mode de paiement<select value={method} onChange={e => setMethod(e.target.value)}><option value="CASH">Espèces</option><option value="MOBILE_MONEY">Mobile Money</option><option value="BANK_TRANSFER">Virement bancaire</option><option value="CHEQUE">Chèque</option><option value="OTHER">Autre</option></select></label><label>Référence (facultatif)<input value={reference} onChange={e => setReference(e.target.value)} maxLength={120} placeholder="Référence de transaction" /></label><label>Observation (facultatif)<textarea value={notes} onChange={e => setNotes(e.target.value)} maxLength={2000} placeholder="Commentaire sur le règlement…" /></label>{error && <div className="alert alert-error"><CircleAlert size={16} />{error}</div>}<div className="modal-actions"><button type="button" className="btn btn-secondary" onClick={onClose}>Annuler</button><button className="btn btn-primary" disabled={saving || Number(amount) <= 0 || Number(amount) > Number(charge.balance)}>{saving ? <LoaderCircle className="spin" size={17} /> : <Check size={17} />} Confirmer l’encaissement</button></div></form></div>;
}

function EmptyState({ title, detail }: { title: string; detail: string }) {
  return <div className="empty-state"><div className="empty-icon"><FileText size={22} /></div><b>{title}</b><p>{detail}</p></div>;
}
function StatusPill({ status }: { status: string }) {
  const map: Record<string, [string, string]> = {
    PAID: ['Réglé', 'status-success'], PARTIAL: ['Partiel', 'status-warning'],
    CONFIRMED: ['Confirmé', 'status-success'], CANCELLED: ['Annulé', 'status-danger'],
    MANDATORY: ['Obligatoire', 'status-info'], OPTIONAL: ['Facultatif', 'status-neutral'],
    ACTIVE: ['Actif', 'status-success'], OPEN: ['Ouvert', 'status-success'],
  };
  const [label, style] = map[status] ?? [status.replaceAll('_', ' '), 'status-neutral'];
  return <span className={`status-pill ${style}`}>{label}</span>;
}
function paymentMethod(method: string) {
  return ({ CASH: 'Espèces', MOBILE_MONEY: 'Mobile Money', BANK_TRANSFER: 'Virement', CHEQUE: 'Chèque', OTHER: 'Autre' } as Record<string, string>)[method] ?? method;
}
