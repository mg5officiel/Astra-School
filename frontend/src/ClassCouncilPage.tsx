import { useCallback, useEffect, useState } from 'react';
import { CircleAlert, ClipboardCheck, LoaderCircle, RefreshCw, ShieldCheck, X } from 'lucide-react';
import { api } from './lib/api';

type Props = { token: string; permissions: string[]; yearId: string; onNotice: (message: string) => void };
type SchoolClass = { id: string; name: string; classLevelCode: string; classLevelLabel: string; seriesCode: string | null; seriesLabel: string | null; activeEnrollmentCount: number };
type ResultRow = {
  rank: number; enrollmentId: string; annualReportCardId: string; studentNumber: string;
  firstName: string; lastName: string; generalAverage: number; gradeScale: number;
  averageOnTwenty: number; appreciation: string; decisionId: string | null;
  proposedOutcome: string | null; decisionStatus: string | null; publishedAt: string;
};
type Preview = {
  enrollmentId: string; student: { studentNumber: string; firstName: string; lastName: string };
  className: string; classLevelCode: string; annualReportCardId: string;
  generalAverage: number; averageOnTwenty: number; recommendation: string;
  passThreshold: number; repeatMinimum: number; ruleAppliedAutomatically: boolean; note: string;
};
const outcomes = [
  { value: 'PASS', label: 'Passage en classe supérieure' },
  { value: 'REPEAT', label: 'Redoublement' },
  { value: 'EXCLUSION_PROPOSED', label: "Proposition d’exclusion à transmettre à l’autorité" },
  { value: 'PENDING_COUNCIL', label: 'À délibérer par le conseil' },
];
const outcomeLabel = (value: string | null) => outcomes.find(x => x.value === value)?.label ?? value ?? 'Non renseignée';
const statusLabel = (value: string | null) => ({ PROPOSED: 'En attente de validation', APPROVED: 'Approuvée', REJECTED: 'Rejetée', SUBMITTED_TO_AUTHORITY: 'Transmise à l’autorité' }[value ?? ''] ?? 'Aucune décision');

export default function ClassCouncilPage({ token, permissions, yearId, onNotice }: Props) {
  const can = (p: string) => permissions.includes(p);
  const canRead = can('ANNUAL_RESULT_READ');
  const canPropose = can('ANNUAL_DECISION_PROPOSE');
  const canReview = can('ANNUAL_DECISION_REVIEW');
  const [classes, setClasses] = useState<SchoolClass[]>([]);
  const [classId, setClassId] = useState('');
  const [rows, setRows] = useState<ResultRow[]>([]);
  const [selectedEnrollment, setSelectedEnrollment] = useState('');
  const [preview, setPreview] = useState<Preview | null>(null);
  const [outcome, setOutcome] = useState('PASS');
  const [councilComment, setCouncilComment] = useState('');
  const [reviewComment, setReviewComment] = useState('');
  const [reviewTarget, setReviewTarget] = useState<ResultRow | null>(null);
  const [reviewStatus, setReviewStatus] = useState('APPROVED');
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  const loadClasses = useCallback(async () => {
    if (!yearId || !canRead) return;
    setLoading(true); setError('');
    try {
      const result = await api<SchoolClass[]>('/pedagogy/classes?academicYearId=' + yearId, token);
      setClasses(result);
      setClassId(current => result.some(x => x.id === current) ? current : result[0]?.id ?? '');
    } catch (e) { setError(e instanceof Error ? e.message : 'Impossible de charger les classes.'); }
    finally { setLoading(false); }
  }, [yearId, token, canRead]);

  const loadResults = useCallback(async () => {
    if (!yearId || !classId || !canRead) { setRows([]); return; }
    setLoading(true); setError('');
    try {
      const result = await api<ResultRow[]>('/pedagogy/annual-results?academicYearId=' + yearId + '&schoolClassId=' + classId, token);
      setRows(result);
    } catch (e) { setError(e instanceof Error ? e.message : 'Impossible de charger le classement annuel.'); }
    finally { setLoading(false); }
  }, [yearId, classId, token, canRead]);

  useEffect(() => { void loadClasses(); }, [loadClasses]);
  useEffect(() => { void loadResults(); setPreview(null); setSelectedEnrollment(''); }, [loadResults]);

  async function openPreview(enrollmentId: string) {
    setSelectedEnrollment(enrollmentId); setPreview(null); setError('');
    try {
      const result = await api<Preview>('/pedagogy/annual-decisions/preview?enrollmentId=' + enrollmentId, token);
      setPreview(result); setOutcome(result.recommendation);
    } catch (e) { setError(e instanceof Error ? e.message : 'Prévisualisation de la décision indisponible.'); }
  }

  async function propose() {
    if (!preview || !councilComment.trim() || !canPropose) return;
    setSaving(true); setError('');
    try {
      await api('/pedagogy/annual-decisions?enrollmentId=' + preview.enrollmentId, token, {
        method: 'POST', body: JSON.stringify({ outcome, councilComment: councilComment.trim() }),
      });
      onNotice('Proposition du conseil enregistrée.'); setCouncilComment(''); await loadResults(); await openPreview(preview.enrollmentId);
    } catch (e) { setError(e instanceof Error ? e.message : 'Enregistrement de la proposition impossible.'); }
    finally { setSaving(false); }
  }

  async function review() {
    if (!reviewTarget?.decisionId || !reviewComment.trim() || !canReview) return;
    setSaving(true); setError('');
    try {
      await api('/pedagogy/annual-decisions/' + reviewTarget.decisionId + '/review', token, {
        method: 'PATCH', body: JSON.stringify({ status: reviewStatus, comment: reviewComment.trim() }),
      });
      onNotice(reviewStatus === 'APPROVED' ? 'Décision approuvée.' : reviewStatus === 'REJECTED' ? 'Proposition rejetée.' : 'Proposition transmise à l’autorité compétente.');
      setReviewTarget(null); setReviewComment(''); await loadResults();
      if (selectedEnrollment) await openPreview(selectedEnrollment);
    } catch (e) { setError(e instanceof Error ? e.message : 'Validation de la décision impossible.'); }
    finally { setSaving(false); }
  }

  const pending = rows.filter(x => x.decisionStatus === 'PROPOSED' || x.decisionStatus === 'REJECTED').length;
  const approved = rows.filter(x => x.decisionStatus === 'APPROVED').length;
  const toAuthority = rows.filter(x => x.decisionStatus === 'SUBMITTED_TO_AUTHORITY').length;

  return <section className="pedagogy-page council-page">
    <div className="welcome-row"><div><div className="eyebrow">DÉLIBÉRATIONS ET ORIENTATION</div><h2>Conseils de classe et décisions annuelles</h2><p>Consultez les résultats annuels publiés, examinez les propositions et conservez la trace des délibérations.</p></div>
      <button className="btn btn-secondary" onClick={() => { void loadClasses(); void loadResults(); }}><RefreshCw size={15}/> Actualiser</button></div>
    {error && <div className="alert alert-error"><CircleAlert size={16}/>{error}<button onClick={() => setError('')} aria-label="Fermer"><X size={15}/></button></div>}
    {loading && <div className="loading-line"><LoaderCircle className="spin" size={16}/> Chargement des résultats et décisions…</div>}
    <section className="panel council-selector"><label>Classe de l’année<select value={classId} onChange={e => setClassId(e.target.value)}><option value="">Choisir une classe</option>{classes.map(x => <option key={x.id} value={x.id}>{x.name} · {x.classLevelLabel}{x.seriesLabel ? ' · ' + x.seriesLabel : ''}</option>)}</select></label></section>
    <div className="overview-metrics council-metrics">
      <div className="report-summary-item"><span>Bulletins annuels classés</span><strong>{rows.length}</strong></div>
      <div className="report-summary-item"><span>Propositions à traiter</span><strong>{pending}</strong></div>
      <div className="report-summary-item"><span>Décisions approuvées</span><strong>{approved}</strong></div>
      <div className="report-summary-item"><span>Transmises à l’autorité</span><strong>{toAuthority}</strong></div>
    </div>
    <section className="panel table-panel"><div className="panel-heading"><div><h3>Classement annuel et délibérations</h3><p>Seuls les élèves ayant un bulletin annuel publié apparaissent ici. Les ex æquo partagent le même rang.</p></div></div>
      {!rows.length && !loading ? <div className="empty-state"><ClipboardCheck size={24}/><b>Aucun résultat annuel publié</b><span>Les élèves apparaîtront après la publication de leurs bulletins annuels.</span></div> :
      <div className="table-wrap"><table><thead><tr><th>RANG</th><th>ÉLÈVE</th><th>MOYENNE / 20</th><th>APPRÉCIATION</th><th>PROPOSITION</th><th>ÉTAT</th><th>ACTION</th></tr></thead><tbody>
        {rows.map(row => <tr key={row.enrollmentId}><td><b>{row.rank}</b></td><td><b>{row.lastName} {row.firstName}</b><small className="table-sub">{row.studentNumber}</small></td><td>{Number(row.averageOnTwenty).toFixed(2)}</td><td>{row.appreciation}</td><td>{outcomeLabel(row.proposedOutcome)}</td><td>{statusLabel(row.decisionStatus)}</td><td><div className="row-actions"><button className="btn btn-secondary btn-small" onClick={() => void openPreview(row.enrollmentId)}>Examiner</button>{canReview && row.decisionId && row.proposedOutcome !== 'PENDING_COUNCIL' && (row.decisionStatus === 'PROPOSED' || row.decisionStatus === 'REJECTED') && <button className="btn btn-primary btn-small" onClick={() => { setReviewTarget(row); setReviewStatus(row.proposedOutcome === 'EXCLUSION_PROPOSED' ? 'SUBMITTED_TO_AUTHORITY' : 'APPROVED'); }}>Délibérer</button>}</div></td></tr>)}
      </tbody></table></div>}
    </section>
    {preview && <section className="panel council-preview"><div className="panel-heading"><div><div className="eyebrow">DOSSIER DE DÉLIBÉRATION</div><h3>{preview.student.lastName} {preview.student.firstName} · {preview.className}</h3><p>Matricule {preview.student.studentNumber} · Bulletin annuel publié</p></div></div>
      <div className="overview-metrics"><div className="report-summary-item"><span>Moyenne annuelle</span><strong>{Number(preview.averageOnTwenty).toFixed(2)} / 20</strong></div><div className="report-summary-item"><span>Seuil passage</span><strong>{preview.passThreshold} / 20</strong></div><div className="report-summary-item"><span>Seuil redoublement</span><strong>{preview.repeatMinimum} / 20</strong></div><div className="report-summary-item"><span>Recommandation</span><strong>{outcomeLabel(preview.recommendation)}</strong></div></div>
      <p className="rule-note">{preview.note}</p>
      {canPropose && <div className="council-proposal"><label>Proposition du conseil<select value={outcome} onChange={e => setOutcome(e.target.value)}>{outcomes.map(x => <option key={x.value} value={x.value}>{x.label}</option>)}</select></label><label>Motivation de la délibération<textarea rows={3} value={councilComment} onChange={e => setCouncilComment(e.target.value)} placeholder="Saisissez les éléments examinés par le conseil…"/></label><button className="btn btn-primary" disabled={saving || !councilComment.trim()} onClick={() => void propose()}>Enregistrer la proposition</button></div>}
    </section>}
    {reviewTarget && <div className="modal-backdrop" onMouseDown={e => { if (e.target === e.currentTarget) setReviewTarget(null); }}><section className="modal-card" role="dialog" aria-modal="true" aria-labelledby="council-review-title"><div className="modal-heading"><div><div className="eyebrow">VALIDATION DE LA DIRECTION</div><h3 id="council-review-title">Décision du Proviseur</h3></div><button className="icon-btn" onClick={() => setReviewTarget(null)} aria-label="Fermer"><X size={18}/></button></div><p>{reviewTarget.lastName} {reviewTarget.firstName} · {outcomeLabel(reviewTarget.proposedOutcome)}</p><label>Décision<select value={reviewStatus} onChange={e => setReviewStatus(e.target.value)}>{(reviewTarget.proposedOutcome === 'EXCLUSION_PROPOSED' ? [{value:'SUBMITTED_TO_AUTHORITY',label:'Transmettre à l’autorité'},{value:'REJECTED',label:'Rejeter'}] : [{value:'APPROVED',label:'Approuver'},{value:'REJECTED',label:'Rejeter'}]).map(x => <option key={x.value} value={x.value}>{x.label}</option>)}</select></label><label>Commentaire obligatoire<textarea rows={3} value={reviewComment} onChange={e => setReviewComment(e.target.value)} placeholder="Motif ou référence de la délibération…"/></label><div className="modal-actions"><button className="btn btn-secondary" onClick={() => setReviewTarget(null)}>Annuler</button><button className="btn btn-primary" disabled={saving || !reviewComment.trim()} onClick={() => void review()}>Confirmer la décision</button></div></section></div>}
  </section>;
}
