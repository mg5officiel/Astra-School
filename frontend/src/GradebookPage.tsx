import { useCallback, useEffect, useMemo, useState, type FormEvent, type ReactNode } from 'react';
import { Check, CircleAlert, ClipboardList, LoaderCircle, Plus, RefreshCw, Send, ShieldCheck, X } from 'lucide-react';
import { api } from './lib/api';

type Props = { token: string; permissions: string[]; roles: string[]; yearId: string; onNotice: (message: string) => void };
type Period = { id: string; academicYearId: string; code: string; label: string; periodType: string; sequenceNumber: number; startDate: string; endDate: string; status: string };
type Assignment = { id: string; schoolClassId: string; className: string; subjectId: string; subjectName: string; teacherUserId: string; teacherName: string; active: boolean };
type Assessment = { id: string; teacherAssignmentId: string; schoolClassId: string; className: string; subjectName: string; teacherName?: string; schoolPeriodId: string; periodLabel: string; title: string; assessmentType: string; assessmentDate: string; maxScore: number; coefficient: number; status: string };
type Grade = { enrollmentId: string; studentNumber: string; firstName: string; lastName: string; gradeId: string | null; score: number | null; status: string | null; comment: string | null; enteredAt: string | null; reviewedAt: string | null };
type Enrollment = { id: string; studentNumber: string; firstName: string; lastName: string; className: string; enrollmentStatus: string };
type QuarterlySubject = { subjectCode: string; subjectName: string; coefficient: number; classworkAverage: number | null; compositionAverage: number | null; average: number | null; weightedPoints?: number | null; validatedAssessments: number; pendingGrades: number };
type QuarterlyPreview = { alreadyPublished: boolean; establishmentConfigured: boolean; student: { studentNumber: string; firstName: string; lastName: string }; className: string; period: string; gradeScale: number; generalAverage: number | null; subjectsCounted: number; subjectsExpected: number; pendingGrades: number; subjects: QuarterlySubject[]; publishable: boolean; publicationBlockers: string[]; formula: string };
type AnnualPeriod = { reportCardId: string; code: string; label: string; sequenceNumber: number; average: number; publishedAt: string };
type AnnualPreview = { alreadyPublished: boolean; establishmentConfigured: boolean; publicationBlockers: string[]; student: { studentNumber: string; firstName: string; lastName: string }; className: string; gradeScale: number; generalAverage: number | null; availableTrimesters: AnnualPeriod[]; availableTrimesterCount: number; expectedTrimesterCount: number; yearClosed: boolean; publishable: boolean; formula: string };
type GradingPolicy = { academicYearId: string; gradeScale: number; roundingScale: number; roundingMode: 'HALF_UP' | 'HALF_EVEN' | 'DOWN'; missingGradePolicy: 'EXCLUDE' | 'BLOCK_PUBLICATION'; minimumSubjectCount: number; classworkWeight: number; compositionWeight: number; configured: boolean };
type Section = 'overview' | 'periods' | 'assessments' | 'grades' | 'policy' | 'reportCards';

export default function GradebookPage({ token, permissions, roles, yearId, onNotice }: Props) {
  const can = (p: string) => permissions.includes(p);
  const canManagePeriods = can('ACADEMIC_PERIOD_MANAGE');
  const canReadPeriods = can('ACADEMIC_PERIOD_READ');
  const canReadAssessments = can('ASSESSMENT_READ');
  const canManageAssessments = can('ASSESSMENT_MANAGE');
  const canReadGrades = can('GRADE_READ');
  const canEnterGrades = can('GRADE_ENTRY');
  const canReviewGrades = can('GRADE_REVIEW');
  const canReadPolicy = can('GRADING_POLICY_READ');
  const canManagePolicy = can('GRADING_POLICY_MANAGE');
  const canReadReportCards = !roles.includes('ENSEIGNANT') && can('REPORT_CARD_READ') && can('ENROLLMENT_READ');
  const canPublishReportCards = can('REPORT_CARD_PUBLISH');
  const canViewPedagogicalOverview = can('GRADE_REVIEW') && canReadPeriods && canReadAssessments && canReadGrades;
  const [section, setSection] = useState<Section>(canViewPedagogicalOverview ? 'overview' : canReadPeriods ? 'periods' : canReadAssessments ? 'assessments' : canReadGrades ? 'grades' : canReadPolicy ? 'policy' : 'reportCards');
  const [periods, setPeriods] = useState<Period[]>([]);
  const [assignments, setAssignments] = useState<Assignment[]>([]);
  const [assessments, setAssessments] = useState<Assessment[]>([]);
  const [selectedAssessmentId, setSelectedAssessmentId] = useState('');
  const [grades, setGrades] = useState<Grade[]>([]);
  const [overviewGrades, setOverviewGrades] = useState<Record<string, Grade[]>>({});
  const [overviewLoading, setOverviewLoading] = useState(false);
  const [overviewError, setOverviewError] = useState('');
  const [policy, setPolicy] = useState<GradingPolicy | null>(null);
  const [enrollments, setEnrollments] = useState<Enrollment[]>([]);
  const [selectedEnrollmentId, setSelectedEnrollmentId] = useState('');
  const [selectedPeriodId, setSelectedPeriodId] = useState('');
  const [quarterlyPreview, setQuarterlyPreview] = useState<QuarterlyPreview | null>(null);
  const [annualPreview, setAnnualPreview] = useState<AnnualPreview | null>(null);
  const [publishedQuarterId, setPublishedQuarterId] = useState('');
  const [publishedAnnualId, setPublishedAnnualId] = useState('');
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const [periodForm, setPeriodForm] = useState(false);
  const [assessmentForm, setAssessmentForm] = useState(false);

  const selectedAssessment = assessments.find(x => x.id === selectedAssessmentId) ?? null;

  const load = useCallback(async () => {
    if (!yearId) return;
    setLoading(true); setError('');
    const jobs: Promise<unknown>[] = [];
    if (canReadPeriods || canReadReportCards) jobs.push(api<Period[]>('/pedagogy/periods?academicYearId=' + yearId, token).then(setPeriods));
    if (can('TEACHER_ASSIGNMENT_READ')) jobs.push(api<Assignment[]>('/pedagogy/teacher-assignments?academicYearId=' + yearId, token).then(setAssignments));
    if (canReadPolicy) jobs.push(api<GradingPolicy>('/pedagogy/grading-policy?academicYearId=' + yearId, token).then(setPolicy));
    if (canReadReportCards) jobs.push(api<Enrollment[]>('/enrollments?academicYearId=' + yearId, token).then(rows => {
      const active = rows.filter(x => x.enrollmentStatus === 'ACTIVE');
      setEnrollments(active);
      setSelectedEnrollmentId(current => active.some(x => x.id === current) ? current : active[0]?.id ?? '');
    }));
    if (canReadAssessments) jobs.push(api<Assessment[]>('/pedagogy/assessments?academicYearId=' + yearId, token).then(rows => {
      setAssessments(rows);
      setSelectedAssessmentId(current => rows.some(x => x.id === current) ? current : rows[0]?.id ?? '');
    }));
    try { await Promise.all(jobs); }
    catch (e) { setError(e instanceof Error ? e.message : 'Impossible de charger le cahier de notes.'); }
    finally { setLoading(false); }
  }, [token, yearId, canReadPeriods, canReadAssessments, canReadPolicy, canReadReportCards, permissions]);

  const loadGrades = useCallback(async () => {
    if (!selectedAssessmentId || !canReadGrades) { setGrades([]); return; }
    try {
      const rows = await api<Grade[]>('/pedagogy/assessments/' + selectedAssessmentId + '/grades', token);
      setGrades(rows);
    } catch (e) { setError(e instanceof Error ? e.message : 'Impossible de charger les notes.'); }
  }, [selectedAssessmentId, token, canReadGrades]);

  useEffect(() => { void load(); }, [load]);
  useEffect(() => { if (section === 'grades') void loadGrades(); }, [section, loadGrades]);

  useEffect(() => {
    if (section !== 'overview' || !canViewPedagogicalOverview) return;
    let cancelled = false;
    setOverviewLoading(true); setOverviewError('');
    (async () => {
      const entries: Array<readonly [string, Grade[]]> = [];
      for (let index = 0; index < assessments.length; index += 8) {
        const batch = assessments.slice(index, index + 8);
        const result = await Promise.all(batch.map(async assessment => {
          const rows = await api<Grade[]>('/pedagogy/assessments/' + assessment.id + '/grades', token);
          return [assessment.id, rows] as const;
        }));
        entries.push(...result);
      }
      return entries;
    })().then(entries => {
      if (!cancelled) setOverviewGrades(Object.fromEntries(entries));
    }).catch(e => {
      if (!cancelled) setOverviewError(e instanceof Error ? e.message : 'Impossible de charger le tableau de contrôle.');
    }).finally(() => { if (!cancelled) setOverviewLoading(false); });
    return () => { cancelled = true; };
  }, [section, assessments, token, canViewPedagogicalOverview]);

  const sections = useMemo(() => [
    ...(canViewPedagogicalOverview ? [{ id: 'overview' as Section, label: 'Tableau de contrôle' }] : []),
    ...(canReadPeriods ? [{ id: 'periods' as Section, label: 'Périodes scolaires' }] : []),
    ...(canReadAssessments ? [{ id: 'assessments' as Section, label: 'Évaluations' }] : []),
    ...(canReadGrades ? [{ id: 'grades' as Section, label: 'Saisie et contrôle des notes' }] : []),
    ...(canReadPolicy ? [{ id: 'policy' as Section, label: 'Règles de notation' }] : []),
    ...(canReadReportCards ? [{ id: 'reportCards' as Section, label: 'Aperçu des bulletins' }] : []),
  ], [canReadPeriods, canReadAssessments, canReadGrades, canReadPolicy, canReadReportCards, canViewPedagogicalOverview]);

  useEffect(() => { if (!sections.some(x => x.id === section) && sections[0]) setSection(sections[0].id); }, [sections, section]);

  async function savePolicy(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!policy || !canManagePolicy) return;
    setSaving(true); setError('');
    const form = new FormData(event.currentTarget);
    const payload: GradingPolicy = {
      academicYearId: yearId,
      gradeScale: Number(form.get('gradeScale')),
      roundingScale: Number(form.get('roundingScale')),
      roundingMode: String(form.get('roundingMode')) as GradingPolicy['roundingMode'],
      missingGradePolicy: String(form.get('missingGradePolicy')) as GradingPolicy['missingGradePolicy'],
      minimumSubjectCount: Number(form.get('minimumSubjectCount')),
      classworkWeight: Number(form.get('classworkWeight')),
      compositionWeight: Number(form.get('compositionWeight')),
      configured: true,
    };
    try {
      await api('/pedagogy/grading-policy', token, { method: 'PUT', body: JSON.stringify(payload) });
      setPolicy(payload);
      onNotice('Règles de notation enregistrées pour cette année scolaire.');
      await load();
    } catch (e) { setError(e instanceof Error ? e.message : 'Enregistrement des règles impossible.'); }
    finally { setSaving(false); }
  }

  async function loadQuarterlyPreview() {
    if (!selectedEnrollmentId || !selectedPeriodId) return;
    setSaving(true); setError(''); setQuarterlyPreview(null);
    try {
      const result = await api<QuarterlyPreview>('/pedagogy/report-cards/preview?enrollmentId=' + selectedEnrollmentId + '&schoolPeriodId=' + selectedPeriodId, token);
      setQuarterlyPreview(result);
    } catch (e) { setError(e instanceof Error ? e.message : 'Aperçu trimestriel indisponible.'); }
    finally { setSaving(false); }
  }

  async function loadAnnualPreview() {
    if (!selectedEnrollmentId) return;
    setSaving(true); setError(''); setAnnualPreview(null);
    try {
      const result = await api<AnnualPreview>('/pedagogy/report-cards/annual/preview?enrollmentId=' + selectedEnrollmentId, token);
      setAnnualPreview(result);
    } catch (e) { setError(e instanceof Error ? e.message : 'Aperçu annuel indisponible.'); }
    finally { setSaving(false); }
  }

  async function publishQuarterly() {
    if (!quarterlyPreview || !selectedEnrollmentId || !selectedPeriodId || !quarterlyPreview.publishable) return;
    setSaving(true); setError('');
    try {
      const result = await api<{ id: string }>('/pedagogy/report-cards/publish?enrollmentId=' + selectedEnrollmentId + '&schoolPeriodId=' + selectedPeriodId, token, { method: 'POST' });
      setPublishedQuarterId(result.id); onNotice('Bulletin trimestriel publié et figé.');
      await loadQuarterlyPreview();
    } catch (e) { setError(e instanceof Error ? e.message : 'Publication trimestrielle refusée.'); }
    finally { setSaving(false); }
  }

  async function publishAnnual() {
    if (!annualPreview || !selectedEnrollmentId || !annualPreview.publishable) return;
    setSaving(true); setError('');
    try {
      const result = await api<{ id: string }>('/pedagogy/report-cards/annual/publish?enrollmentId=' + selectedEnrollmentId, token, { method: 'POST' });
      setPublishedAnnualId(result.id); onNotice('Bulletin annuel publié et figé.');
      await loadAnnualPreview();
    } catch (e) { setError(e instanceof Error ? e.message : 'Publication annuelle refusée.'); }
    finally { setSaving(false); }
  }

  async function createPeriod(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); setSaving(true); setError('');
    const form = new FormData(event.currentTarget);
    try {
      await api('/pedagogy/periods', token, { method: 'POST', body: JSON.stringify({
        academicYearId: yearId, code: form.get('code'), label: form.get('label'),
        periodType: 'TRIMESTER', sequenceNumber: Number(form.get('sequenceNumber')),
        startDate: form.get('startDate'), endDate: form.get('endDate'),
      }) });
      setPeriodForm(false); onNotice('Trimestre créé.'); await load();
    } catch (e) { setError(e instanceof Error ? e.message : 'Création du trimestre impossible.'); }
    finally { setSaving(false); }
  }

  async function createAssessment(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); setSaving(true); setError('');
    const form = new FormData(event.currentTarget);
    try {
      await api('/pedagogy/assessments', token, { method: 'POST', body: JSON.stringify({
        teacherAssignmentId: form.get('teacherAssignmentId'), schoolPeriodId: form.get('schoolPeriodId'),
        title: form.get('title'), assessmentType: form.get('assessmentType'),
        assessmentDate: form.get('assessmentDate'), maxScore: Number(form.get('maxScore')),
        coefficient: Number(form.get('coefficient')),
      }) });
      setAssessmentForm(false); onNotice('Évaluation créée en brouillon.'); await load();
    } catch (e) { setError(e instanceof Error ? e.message : 'Création de l’évaluation impossible.'); }
    finally { setSaving(false); }
  }

  async function changePeriod(period: Period, status: 'OPEN' | 'CLOSED') {
    setError('');
    try {
      await api('/pedagogy/periods/' + period.id + '/status', token, { method: 'PATCH', body: JSON.stringify({ status }) });
      onNotice(status === 'OPEN' ? 'Trimestre ouvert.' : 'Trimestre clôturé.'); await load();
    } catch (e) { setError(e instanceof Error ? e.message : 'Changement de statut impossible.'); }
  }

  async function changeAssessment(assessment: Assessment, status: 'OPEN' | 'CLOSED') {
    setError('');
    try {
      await api('/pedagogy/assessments/' + assessment.id + '/status', token, { method: 'PATCH', body: JSON.stringify({ status }) });
      onNotice(status === 'OPEN' ? 'Évaluation ouverte.' : 'Évaluation clôturée.'); await load();
    } catch (e) { setError(e instanceof Error ? e.message : 'Changement de statut impossible.'); }
  }

  async function submitGrades() {
    if (!selectedAssessment) return;
    setSaving(true); setError('');
    try {
      const result = await api<{ submittedCount: number }>('/pedagogy/assessments/' + selectedAssessment.id + '/grades/submit', token, { method: 'POST' });
      onNotice(result.submittedCount + ' note(s) soumise(s) au Censeur.'); await loadGrades();
    } catch (e) { setError(e instanceof Error ? e.message : 'Soumission impossible.'); }
    finally { setSaving(false); }
  }

  async function saveGrade(enrollmentId: string, score: number, comment: string) {
    if (!selectedAssessment) return;
    setSaving(true); setError('');
    try {
      await api('/pedagogy/assessments/' + selectedAssessment.id + '/grades/' + enrollmentId, token, {
        method: 'PUT', body: JSON.stringify({ score, comment: comment || null }),
      });
      onNotice('Note enregistrée.'); await loadGrades();
    } catch (e) { setError(e instanceof Error ? e.message : 'Enregistrement de la note impossible.'); }
    finally { setSaving(false); }
  }

  async function reviewGrade(gradeId: string, status: 'VALIDATED' | 'REJECTED', comment: string) {
    setSaving(true); setError('');
    try {
      await api('/pedagogy/grades/' + gradeId + '/review', token, {
        method: 'PATCH', body: JSON.stringify({ status, comment: comment || null }),
      });
      onNotice(status === 'VALIDATED' ? 'Note validée.' : 'Note rejetée.'); await loadGrades();
    } catch (e) { setError(e instanceof Error ? e.message : 'Contrôle de la note impossible.'); }
    finally { setSaving(false); }
  }

  return <section className="pedagogy-page gradebook-page">
    <div className="welcome-row">
      <div><div className="eyebrow">SUIVI DES ENSEIGNEMENTS ET DES RÉSULTATS</div><h2>Périodes, évaluations et notes</h2>
        <p>Organisez les trimestres, suivez les évaluations et contrôlez la saisie des notes pour l’année sélectionnée.</p></div>
      <div className="heading-actions"><button className="btn btn-secondary" onClick={() => void load()}><RefreshCw size={15}/> Actualiser</button>
        {section === 'periods' && canManagePeriods && <button className="btn btn-primary" onClick={() => setPeriodForm(true)}><Plus size={15}/> Nouveau trimestre</button>}
        {section === 'assessments' && canManageAssessments && <button className="btn btn-primary" onClick={() => setAssessmentForm(true)}><Plus size={15}/> Nouvelle évaluation</button>}
      </div>
    </div>
    <div className="pedagogy-tabs" role="tablist" aria-label="Suivi pédagogique">
      {sections.map(x => <button key={x.id} role="tab" aria-selected={section === x.id} className={section === x.id ? 'active' : ''} onClick={() => setSection(x.id)}>{x.label}</button>)}
    </div>
    {error && <div className="alert alert-error"><CircleAlert size={16}/>{error}<button onClick={() => setError('')} aria-label="Fermer"><X size={15}/></button></div>}
    {loading && <div className="loading-line"><LoaderCircle className="spin" size={16}/> Chargement du suivi pédagogique…</div>}

    {section === 'overview' && <section className="gradebook-overview">
      <div className="overview-intro panel"><div><div className="eyebrow">PILOTAGE PÉDAGOGIQUE</div><h3>Tableau de contrôle du Censeur</h3><p>Vue consolidée des évaluations, des notes saisies et des validations pour l’année scolaire sélectionnée. Les données proviennent des listes de classe du serveur.</p></div><button className="btn btn-secondary" onClick={() => { setOverviewGrades({}); setSection('overview'); void load(); }}><RefreshCw size={15}/> Actualiser</button></div>
      {overviewError && <div className="alert alert-error"><CircleAlert size={16}/>{overviewError}</div>}
      {(overviewLoading || loading) && <div className="loading-line"><LoaderCircle className="spin" size={16}/> Consolidation des notes de toutes les évaluations…</div>}
      {(() => {
        const allRows = assessments.flatMap(a => overviewGrades[a.id] ?? []);
        const total = allRows.length;
        const validated = allRows.filter(g => g.status === 'VALIDATED').length;
        const entered = allRows.filter(g => g.status === 'ENTERED').length;
        const submitted = allRows.filter(g => g.status === 'SUBMITTED').length;
        const rejected = allRows.filter(g => g.status === 'REJECTED').length;
        const missing = allRows.filter(g => !g.status).length;
        const evaluated = Object.keys(overviewGrades).length;
        return <>
          <div className="overview-metrics">
            <Summary label="Évaluations de l’année" value={String(assessments.length)}/>
            <Summary label="Élèves-évaluations suivis" value={String(total)}/>
            <Summary label="Notes validées" value={validated + ' / ' + total}/>
            <Summary label="Saisies à soumettre" value={String(entered)}/>
            <Summary label="À examiner" value={String(submitted)}/>
            <Summary label="À corriger" value={String(rejected)}/>
            <Summary label="Non saisies" value={String(missing)}/>
          </div>
          <section className="panel table-panel"><div className="panel-heading"><div><h3>État des trimestres</h3><p>La clôture d’un trimestre reste une décision du Censeur ; ce tableau indique les éléments à vérifier.</p></div></div>
            {!periods.length ? <Empty title="Aucun trimestre configuré" detail="Créez les périodes scolaires pour suivre leur avancement."/> : <div className="table-wrap"><table><thead><tr><th>TRIMESTRE</th><th>STATUT</th><th>ÉVALUATIONS</th><th>ÉVALUATIONS CLÔTURÉES</th><th>NOTES VALIDÉES</th><th>À EXAMINER</th><th>À CORRIGER</th><th>NON SAISIES</th></tr></thead><tbody>
              {periods.filter(p => p.periodType === 'TRIMESTER').map(period => {
                const items = assessments.filter(a => a.schoolPeriodId === period.id);
                const rows = items.flatMap(a => overviewGrades[a.id] ?? []);
                const done = items.filter(a => a.status === 'CLOSED').length;
                const v = rows.filter(g => g.status === 'VALIDATED').length;
                const s = rows.filter(g => g.status === 'SUBMITTED').length;
                const r = rows.filter(g => g.status === 'REJECTED').length;
                const m = rows.filter(g => !g.status).length;
                const allLoaded = items.every(a => Object.prototype.hasOwnProperty.call(overviewGrades, a.id));
                return <tr key={period.id}><td><b className="pedagogy-strong">{period.label}</b><small className="table-sub">{period.code}</small></td><td><Pill status={period.status}/></td><td>{items.length}</td><td>{done} / {items.length}</td><td>{allLoaded ? v + ' / ' + rows.length : '…'}</td><td>{allLoaded ? s : '…'}</td><td>{allLoaded ? r : '…'}</td><td>{allLoaded ? m : '…'}</td></tr>;
              })}
            </tbody></table></div>}
          </section>
          <section className="panel table-panel"><div className="panel-heading"><div><h3>Évaluations à surveiller</h3><p>{assessments.length} évaluation(s) · {evaluated} liste(s) de classe chargée(s)</p></div></div>
            {!assessments.length ? <Empty title="Aucune évaluation" detail="Les évaluations apparaîtront après leur création."/> : <div className="table-wrap"><table><thead><tr><th>CLASSE / MATIÈRE</th><th>ÉVALUATION</th><th>TRIMESTRE</th><th>STATUT</th><th>NON SAISIES</th><th>SOUMISES</th><th>VALIDÉES</th><th>REJETÉES</th><th>ACTION</th></tr></thead><tbody>
              {assessments.map(a => {
                const rows = overviewGrades[a.id] ?? [];
                const loaded = Object.prototype.hasOwnProperty.call(overviewGrades, a.id);
                const count = (status: string | null) => rows.filter(g => g.status === status).length;
                return <tr key={a.id}><td><b className="pedagogy-strong">{a.className}</b><small className="table-sub">{a.subjectName}</small></td><td>{a.title}</td><td>{a.periodLabel}</td><td><Pill status={a.status}/></td><td>{loaded ? count(null) : '…'}</td><td>{loaded ? count('SUBMITTED') : '…'}</td><td>{loaded ? count('VALIDATED') : '…'}</td><td>{loaded ? count('REJECTED') : '…'}</td><td><button className="btn btn-secondary btn-small" onClick={() => { setSelectedAssessmentId(a.id); setSection('grades'); }}>Ouvrir le cahier</button></td></tr>;
              })}
            </tbody></table></div>}
          </section>
          <div className="rule-note"><ClipboardList size={17}/><span>Les compteurs décrivent l’état des saisies et validations. Ils ne remplacent pas les contrôles du bulletin : coefficients, matières attendues, politique de notes manquantes et clôture doivent être vérifiés dans l’aperçu du bulletin.</span></div>
        </>;
      })()}
    </section>}

    {section === 'periods' && <section className="panel table-panel">
      <div className="panel-heading"><div><h3>Calendrier trimestriel</h3><p>{periods.length} période(s) configurée(s) pour cette année</p></div></div>
      {!periods.length && !loading ? <Empty title="Aucun trimestre configuré" detail="Le Censeur peut créer les trimestres prévus au calendrier de l’établissement."/> :
      <div className="table-wrap"><table><thead><tr><th>TRIMESTRE</th><th>CODE</th><th>PÉRIODE</th><th>DATES</th><th>STATUT</th>{canManagePeriods && <th>ACTIONS</th>}</tr></thead><tbody>
        {periods.map(p => <tr key={p.id}><td><b className="pedagogy-strong">{p.sequenceNumber === 1 ? '1er' : p.sequenceNumber + 'e'} trimestre</b></td><td>{p.code}</td><td>{p.label}</td><td>{p.startDate} → {p.endDate}</td><td><Pill status={p.status}/></td>{canManagePeriods && <td><div className="row-actions">{p.status === 'PLANNED' && <button className="btn btn-primary btn-small" onClick={() => void changePeriod(p, 'OPEN')}>Ouvrir</button>}{p.status === 'OPEN' && <button className="btn btn-danger btn-small" onClick={() => void changePeriod(p, 'CLOSED')}>Clôturer</button>}</div></td>}</tr>)}
      </tbody></table></div>}
    </section>}

    {section === 'assessments' && <section className="panel table-panel">
      <div className="panel-heading"><div><h3>Évaluations de l’année</h3><p>{assessments.length} évaluation(s) · interrogations, devoirs, compositions et examens blancs</p></div></div>
      {!assessments.length && !loading ? <Empty title="Aucune évaluation" detail="Les évaluations apparaîtront après leur création par le Censeur."/> :
      <div className="table-wrap"><table><thead><tr><th>DATE</th><th>CLASSE / MATIÈRE</th><th>ÉVALUATION</th><th>TYPE</th><th>BARÈME</th><th>TRIMESTRE</th><th>STATUT</th>{canManageAssessments && <th>ACTIONS</th>}</tr></thead><tbody>
        {assessments.map(a => <tr key={a.id}><td>{a.assessmentDate}</td><td><b className="pedagogy-strong">{a.className}</b><small className="table-sub">{a.subjectName}</small></td><td>{a.title}</td><td>{assessmentType(a.assessmentType)}</td><td>{a.maxScore}</td><td>{a.periodLabel}</td><td><Pill status={a.status}/></td>
          {canManageAssessments && <td><div className="row-actions">{a.status === 'DRAFT' && <button className="btn btn-primary btn-small" onClick={() => void changeAssessment(a, 'OPEN')}>Ouvrir</button>}{a.status === 'OPEN' && <button className="btn btn-danger btn-small" onClick={() => void changeAssessment(a, 'CLOSED')}>Clôturer</button>}</div></td>}</tr>)}
      </tbody></table></div>}
    </section>}

    {section === 'policy' && <section className="panel grading-policy-panel">
      <div className="panel-heading"><div><h3>Paramètres de calcul des moyennes</h3><p>Ces règles s’appliquent à l’année scolaire sélectionnée et sont figées dès la première publication d’un bulletin.</p></div></div>
      {!policy && loading ? <div className="loading-line"><LoaderCircle className="spin" size={16}/> Chargement des règles…</div> :
      !policy ? <Empty title="Règles indisponibles" detail="Impossible de charger les paramètres de notation de cette année."/> :
      <form className="grading-policy-form" onSubmit={savePolicy}>
        <div className="rule-note"><ClipboardList size={17}/><span>Les valeurs initiales sont des paramètres de départ. Le Proviseur doit vérifier et configurer les règles applicables à l’établissement avant toute publication.</span></div>
        <div className="form-grid-two">
          <label>Barème général<input name="gradeScale" type="number" min="0.01" step="0.01" required defaultValue={policy.gradeScale}/><small>Exemple : 20 pour une notation sur 20.</small></label>
          <label>Nombre minimal de matières<input name="minimumSubjectCount" type="number" min="1" max="100" step="1" required defaultValue={policy.minimumSubjectCount}/><small>Seuil exigé pour calculer la moyenne générale.</small></label>
          <label>Poids du travail de classe<input name="classworkWeight" type="number" min="0.01" step="0.01" required defaultValue={policy.classworkWeight}/></label>
          <label>Poids de la composition<input name="compositionWeight" type="number" min="0.01" step="0.01" required defaultValue={policy.compositionWeight}/></label>
          <label>Décimales à conserver<select name="roundingScale" defaultValue={policy.roundingScale}><option value="0">0 décimale</option><option value="1">1 décimale</option><option value="2">2 décimales</option><option value="3">3 décimales</option><option value="4">4 décimales</option></select></label>
          <label>Mode d’arrondi<select name="roundingMode" defaultValue={policy.roundingMode}><option value="HALF_UP">Au plus proche (demi vers le haut)</option><option value="HALF_EVEN">Au plus proche (demi pair)</option><option value="DOWN">Troncature</option></select></label>
          <label>Notes manquantes<select name="missingGradePolicy" defaultValue={policy.missingGradePolicy}><option value="BLOCK_PUBLICATION">Bloquer la publication</option><option value="EXCLUDE">Exclure les notes manquantes du calcul</option></select></label>
        </div>
        <div className="rule-note"><ShieldCheck size={17}/><span>Après la publication d’un bulletin, ou après la clôture de l’année, le serveur interdit toute modification de ces paramètres. Les bulletins publiés conservent leur propre instantané.</span></div>
        {canManagePolicy ? <div className="modal-actions"><button className="btn btn-primary" disabled={saving || !yearId}>{saving ? <LoaderCircle className="spin" size={15}/> : <Check size={15}/>} Enregistrer les règles</button></div> :
          <div className="alert alert-info">Consultation seule : votre rôle ne permet pas de modifier les règles de notation.</div>}
      </form>}
    </section>}

    {section === 'reportCards' && <section className="gradebook-reporting">
      <section className="panel reporting-selector">
        <div className="panel-heading"><div><h3>Prévisualisation des bulletins</h3><p>Choisissez une inscription active puis un trimestre. Les calculs et contrôles proviennent du serveur.</p></div></div>
        <div className="reporting-controls">
          <label>Élève / classe<select value={selectedEnrollmentId} onChange={e => { setSelectedEnrollmentId(e.target.value); setQuarterlyPreview(null); setAnnualPreview(null); setPublishedQuarterId(''); setPublishedAnnualId(''); }}><option value="">Choisir un élève</option>{enrollments.map(e => <option key={e.id} value={e.id}>{e.studentNumber} · {e.lastName} {e.firstName} — {e.className}</option>)}</select></label>
          <label>Trimestre<select value={selectedPeriodId} onChange={e => { setSelectedPeriodId(e.target.value); setQuarterlyPreview(null); setPublishedQuarterId(''); }}><option value="">Choisir un trimestre</option>{periods.filter(p => p.periodType === 'TRIMESTER').map(p => <option key={p.id} value={p.id}>{p.label} · {p.status === 'CLOSED' ? 'Clôturé' : p.status === 'OPEN' ? 'Ouvert' : 'Planifié'}</option>)}</select></label>
          <div className="reporting-actions"><button className="btn btn-secondary" disabled={!selectedEnrollmentId || !selectedPeriodId || saving} onClick={() => void loadQuarterlyPreview()}>Aperçu trimestriel</button><button className="btn btn-primary" disabled={!selectedEnrollmentId || saving} onClick={() => void loadAnnualPreview()}>Aperçu annuel</button></div>
        </div>
        {!enrollments.length && <Empty title="Aucune inscription active" detail="Aucun élève actif n’est inscrit pour cette année scolaire."/>}
      </section>

      {quarterlyPreview && <section className="panel report-preview">
        <div className="panel-heading"><div><div className="eyebrow">APERÇU TRIMESTRIEL · NON IMPRIMABLE</div><h3>{quarterlyPreview.student.lastName} {quarterlyPreview.student.firstName}</h3><p>{quarterlyPreview.student.studentNumber} · {quarterlyPreview.className} · {quarterlyPreview.period}</p></div><div className="report-average"><small>Moyenne générale</small><strong>{formatAverage(quarterlyPreview.generalAverage)} / {quarterlyPreview.gradeScale}</strong></div></div>
        <div className="report-summary-grid"><Summary label="Matières calculées" value={quarterlyPreview.subjectsCounted + ' / ' + quarterlyPreview.subjectsExpected}/><Summary label="Notes en attente" value={String(quarterlyPreview.pendingGrades)}/><Summary label="Statut de publication" value={quarterlyPreview.publishable ? 'Prêt sous réserve de clôture' : 'Bloqué'}/></div>
        <div className="table-wrap"><table><thead><tr><th>MATIÈRE</th><th>MOY. CLASSE</th><th>COMPOSITION</th><th>COEFFICIENT</th><th>MOYENNE</th><th>POINTS PONDÉRÉS</th><th>NOTES VALIDÉES / EN ATTENTE</th></tr></thead><tbody>
          {quarterlyPreview.subjects.map(s => <tr key={s.subjectCode}><td><b className="pedagogy-strong">{s.subjectName}</b><small className="table-sub">{s.subjectCode}</small></td><td>{formatAverage(s.classworkAverage)}</td><td>{formatAverage(s.compositionAverage)}</td><td>{s.coefficient}</td><td><b>{formatAverage(s.average)}</b></td><td>{formatAverage(s.weightedPoints)}</td><td>{s.validatedAssessments} / {s.pendingGrades}</td></tr>)}
        </tbody></table></div>
        <div className="report-formula"><b>Formule appliquée</b><span>{quarterlyPreview.formula}</span><small>La moyenne générale est pondérée par les coefficients des matières. Les valeurs affichées sont calculées par le backend.</small></div>
        {!quarterlyPreview.publishable && <div className="alert alert-warning"><CircleAlert size={16}/><div><b>Publication bloquée</b><ul>{quarterlyPreview.publicationBlockers.map((b,i) => <li key={i}>{b}</li>)}</ul></div></div>}
        {quarterlyPreview.alreadyPublished && <div className="alert alert-info">Un bulletin existe déjà pour ce trimestre. Une seconde publication est interdite et le bulletin existant est conservé.</div>}
        {periods.find(p => p.id === selectedPeriodId)?.status !== 'CLOSED' && <div className="alert alert-warning"><CircleAlert size={16}/>Le trimestre doit être clôturé avant la publication.</div>}
        {publishedQuarterId && <div className="alert alert-success"><ShieldCheck size={16}/>Bulletin publié. Référence : {publishedQuarterId}</div>}
        {canPublishReportCards && <div className="modal-actions"><button className="btn btn-primary" disabled={saving || !quarterlyPreview.publishable || periods.find(p => p.id === selectedPeriodId)?.status !== 'CLOSED' || !!publishedQuarterId} onClick={() => void publishQuarterly()}>{saving ? <LoaderCircle className="spin" size={15}/> : <Check size={15}/>} Publier le bulletin trimestriel</button></div>}
        {!canPublishReportCards && <div className="alert alert-info">Consultation seule : votre rôle ne permet pas de publier les bulletins.</div>}
      </section>}

      {annualPreview && <section className="panel report-preview">
        <div className="panel-heading"><div><div className="eyebrow">APERÇU ANNUEL · NON IMPRIMABLE</div><h3>{annualPreview.student.lastName} {annualPreview.student.firstName}</h3><p>{annualPreview.student.studentNumber} · {annualPreview.className}</p></div><div className="report-average"><small>Moyenne annuelle</small><strong>{formatAverage(annualPreview.generalAverage)} / {annualPreview.gradeScale}</strong></div></div>
        <div className="report-summary-grid"><Summary label="Trimestres publiés" value={annualPreview.availableTrimesterCount + ' / ' + annualPreview.expectedTrimesterCount}/><Summary label="Année scolaire" value={annualPreview.yearClosed ? 'Clôturée' : 'En cours'}/><Summary label="Statut de publication" value={annualPreview.publishable ? 'Prêt' : 'Bloqué'}/></div>
        {!annualPreview.availableTrimesters.length ? <Empty title="Aucun bulletin trimestriel publié" detail="La moyenne annuelle ne peut être calculée sans au moins un bulletin trimestriel publié."/> : <div className="table-wrap"><table><thead><tr><th>TRIMESTRE</th><th>CODE</th><th>MOYENNE PUBLIÉE</th><th>DATE DE PUBLICATION</th></tr></thead><tbody>{annualPreview.availableTrimesters.map(p => <tr key={p.reportCardId}><td>{p.label}</td><td>{p.code}</td><td><b>{formatAverage(p.average)} / {annualPreview.gradeScale}</b></td><td>{p.publishedAt ? new Date(p.publishedAt).toLocaleDateString('fr-FR') : '—'}</td></tr>)}</tbody></table></div>}
        <div className="report-formula"><b>Formule appliquée</b><span>{annualPreview.formula}</span><small>Les trimestres absents ne sont ni remplacés par zéro ni comptés dans le diviseur.</small></div>
        {!annualPreview.publishable && <div className="alert alert-warning"><CircleAlert size={16}/><div><b>Publication annuelle bloquée</b><ul>{annualPreview.publicationBlockers.map((b,i) => <li key={i}>{b}</li>)}</ul></div></div>}
        {annualPreview.alreadyPublished && <div className="alert alert-info">Un bulletin annuel existe déjà pour cette inscription. Une seconde publication est interdite et le bulletin existant est conservé.</div>}
        {publishedAnnualId && <div className="alert alert-success"><ShieldCheck size={16}/>Bulletin annuel publié. Référence : {publishedAnnualId}</div>}
        {canPublishReportCards && <div className="modal-actions"><button className="btn btn-primary" disabled={saving || !annualPreview.publishable || !!publishedAnnualId} onClick={() => void publishAnnual()}>{saving ? <LoaderCircle className="spin" size={15}/> : <Check size={15}/>} Publier le bulletin annuel</button></div>}
        {!canPublishReportCards && <div className="alert alert-info">Consultation seule : votre rôle ne permet pas de publier les bulletins.</div>}
      </section>}
      <div className="rule-note"><ClipboardList size={17}/><span>Cette vue sert au contrôle pédagogique et à la consultation. Elle ne génère aucun PDF, aucune mise en page officielle et aucun document à imprimer.</span></div>
    </section>}

    {section === 'grades' && <section className="panel table-panel">
      <div className="panel-heading panel-heading-wrap"><div><h3>Cahier de notes</h3><p>La Secrétaire et les enseignants saisissent ; le Censeur contrôle et valide.</p></div>
        <div className="heading-actions"><select aria-label="Choisir une évaluation" value={selectedAssessmentId} onChange={e => setSelectedAssessmentId(e.target.value)}><option value="">Choisir une évaluation</option>{assessments.map(a => <option key={a.id} value={a.id}>{a.className} · {a.subjectName} · {a.title}</option>)}</select>
          {canEnterGrades && selectedAssessment?.status === 'OPEN' && <button className="btn btn-primary" onClick={() => void submitGrades()} disabled={saving}><Send size={15}/> Soumettre les notes</button>}</div>
      </div>
      {!canReadGrades ? <Empty title="Consultation des notes non autorisée" detail="Votre compte ne possède pas le droit de lecture des notes."/> :
      !selectedAssessment ? <Empty title="Sélectionnez une évaluation" detail="Choisissez une évaluation pour consulter la liste de classe et saisir ou contrôler les notes."/> :
      !grades.length && !loading ? <Empty title="Aucun élève actif dans cette classe" detail="Vérifiez les inscriptions de l’année scolaire."/> :
      <div className="table-wrap"><table><thead><tr><th>ÉLÈVE</th><th>NOTE / {selectedAssessment.maxScore}</th><th>STATUT</th><th>OBSERVATION</th><th>ACTIONS</th></tr></thead><tbody>
        {grades.map(g => <GradeRow key={g.enrollmentId} grade={g} maxScore={Number(selectedAssessment.maxScore)} canEnter={canEnterGrades && selectedAssessment.status === 'OPEN'} canReview={canReviewGrades} saving={saving} onSave={saveGrade} onReview={reviewGrade}/>)}
      </tbody></table></div>}
    </section>}

    {periodForm && <Modal title="Créer un trimestre" onClose={() => setPeriodForm(false)} onSubmit={createPeriod} saving={saving}>
      <label>Numéro du trimestre<select name="sequenceNumber" required defaultValue="1"><option value="1">1er trimestre</option><option value="2">2e trimestre</option><option value="3">3e trimestre</option></select></label>
      <label>Code<input name="code" required maxLength={30} placeholder="T1" /></label>
      <label>Intitulé<input name="label" required maxLength={100} placeholder="Premier trimestre" /></label>
      <label>Date de début<input name="startDate" type="date" required /></label>
      <label>Date de fin<input name="endDate" type="date" required /></label>
    </Modal>}
    {assessmentForm && <Modal title="Créer une évaluation" onClose={() => setAssessmentForm(false)} onSubmit={createAssessment} saving={saving}>
      <label>Affectation classe / matière<select name="teacherAssignmentId" required defaultValue=""><option value="" disabled>Choisir une affectation</option>{assignments.filter(a => a.active).map(a => <option key={a.id} value={a.id}>{a.className} · {a.subjectName} · {a.teacherName}</option>)}</select></label>
      <label>Trimestre<select name="schoolPeriodId" required defaultValue=""><option value="" disabled>Choisir un trimestre ouvert</option>{periods.filter(p => p.status === 'OPEN').map(p => <option key={p.id} value={p.id}>{p.label}</option>)}</select></label>
      <label>Intitulé<input name="title" required maxLength={180} placeholder="Devoir n°1" /></label>
      <label>Type<select name="assessmentType" required><option value="INTERROGATION">Interrogation</option><option value="DEVOIR">Devoir</option><option value="COMPOSITION">Composition</option><option value="EXAMEN_BLANC">Examen blanc</option><option value="AUTRE">Autre</option></select></label>
      <label>Date<input name="assessmentDate" type="date" required /></label>
      <div className="form-grid-two"><label>Barème<input name="maxScore" type="number" min="0.01" step="0.01" required defaultValue="20"/></label><label>Coefficient<input name="coefficient" type="number" min="0.01" step="0.01" required defaultValue="1"/></label></div>
    </Modal>}
  </section>;
}

function GradeRow({ grade, maxScore, canEnter, canReview, saving, onSave, onReview }: {
  grade: Grade; maxScore: number; canEnter: boolean; canReview: boolean; saving: boolean;
  onSave: (id: string, score: number, comment: string) => Promise<void>;
  onReview: (id: string, status: 'VALIDATED' | 'REJECTED', comment: string) => Promise<void>;
}) {
  const [score, setScore] = useState(grade.score == null ? '' : String(grade.score));
  const [comment, setComment] = useState(grade.comment ?? '');
  const [reason, setReason] = useState('');
  useEffect(() => { setScore(grade.score == null ? '' : String(grade.score)); setComment(grade.comment ?? ''); }, [grade.score, grade.comment]);
  return <tr><td><b className="pedagogy-strong">{grade.lastName} {grade.firstName}</b><small className="table-sub">{grade.studentNumber}</small></td>
    <td>{canEnter && (!grade.status || grade.status === 'ENTERED' || grade.status === 'REJECTED') ?
      <div className="grade-input"><input aria-label={'Note de ' + grade.lastName} type="number" min="0" max={maxScore} step="0.01" value={score} onChange={e => setScore(e.target.value)} placeholder="—"/><button className="btn btn-secondary btn-small" disabled={saving || score === '' || Number(score) < 0 || Number(score) > maxScore} onClick={() => void onSave(grade.enrollmentId, Number(score), comment)}>Enregistrer</button></div> :
      <b>{grade.score == null ? '—' : grade.score}</b>}</td>
    <td><Pill status={grade.status ?? 'NOT_ENTERED'}/></td>
    <td>{canEnter && grade.status !== 'VALIDATED' ? <input aria-label="Observation" value={comment} onChange={e => setComment(e.target.value)} maxLength={2000} placeholder="Observation"/> : (grade.comment || '—')}</td>
    <td>{canReview && grade.gradeId && grade.status === 'SUBMITTED' ? <div className="grade-review"><input aria-label="Motif de décision" value={reason} onChange={e => setReason(e.target.value)} placeholder="Commentaire / motif"/><div className="row-actions"><button className="btn btn-primary btn-small" disabled={saving} onClick={() => void onReview(grade.gradeId!, 'VALIDATED', reason)}>Valider</button><button className="btn btn-danger btn-small" disabled={saving || !reason.trim()} onClick={() => void onReview(grade.gradeId!, 'REJECTED', reason)}>Rejeter</button></div></div> : grade.reviewedAt ? 'Contrôlée' : '—'}</td>
  </tr>;
}

function Modal({ title, onClose, onSubmit, saving, children }: { title: string; onClose: () => void; onSubmit: (e: FormEvent<HTMLFormElement>) => void; saving: boolean; children: ReactNode }) {
  return <div className="modal-backdrop" role="presentation" onMouseDown={e => {if(e.target === e.currentTarget) onClose();}}>
    <form className="modal-card pedagogy-modal" onSubmit={onSubmit}><div className="modal-head"><div><div className="eyebrow">GESTION PÉDAGOGIQUE</div><h2>{title}</h2></div><button type="button" className="icon-button" onClick={onClose}><X size={18}/></button></div>
      {children}<div className="modal-actions"><button type="button" className="btn btn-secondary" onClick={onClose}>Annuler</button><button className="btn btn-primary" disabled={saving}>{saving ? <LoaderCircle className="spin" size={15}/> : <Check size={15}/>} Enregistrer</button></div></form>
  </div>;
}

function formatAverage(value: number | null | undefined) { return value == null ? '—' : Number(value).toLocaleString('fr-FR', { minimumFractionDigits: 2, maximumFractionDigits: 2 }); }
function Summary({ label, value }: { label: string; value: string }) { return <div className="report-summary-item"><small>{label}</small><b>{value}</b></div>; }
function Empty({ title, detail }: { title: string; detail: string }) {
  return <div className="empty-state"><div className="empty-icon"><ClipboardList size={20}/></div><b>{title}</b><p>{detail}</p></div>;
}
function Pill({ status }: { status: string }) {
  const map: Record<string, [string, string]> = {
    PLANNED: ['Planifiée', 'status-neutral'], OPEN: ['Ouverte', 'status-success'], CLOSED: ['Clôturée', 'status-danger'],
    DRAFT: ['Brouillon', 'status-neutral'], ENTERED: ['Saisie', 'status-info'], SUBMITTED: ['Soumise', 'status-warning'],
    VALIDATED: ['Validée', 'status-success'], REJECTED: ['À corriger', 'status-danger'], NOT_ENTERED: ['Non saisie', 'status-neutral'],
  };
  const [label, cls] = map[status] ?? [status, 'status-neutral'];
  return <span className={'status-pill ' + cls}>{label}</span>;
}
function assessmentType(value: string) {
  return ({ INTERROGATION: 'Interrogation', DEVOIR: 'Devoir', COMPOSITION: 'Composition', EXAMEN_BLANC: 'Examen blanc', AUTRE: 'Autre' } as Record<string,string>)[value] ?? value;
}
