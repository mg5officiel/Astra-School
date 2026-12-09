import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { api, dateLabel } from './lib/api';
import { Check, CircleAlert, ClipboardCheck, LoaderCircle, Plus, RefreshCw, ShieldAlert, X } from 'lucide-react';

type Props = { token: string; permissions: string[]; yearId: string; yearOpen: boolean; onNotice: (message: string) => void };
type SchoolClass = { id: string; name: string; classLevelCode: string; classLevelLabel: string; seriesLabel: string | null };
type AttendanceRow = {
  id: string | null; enrollmentId: string; studentNumber: string; firstName: string; lastName: string;
  attendanceDate: string | null; session: string | null; status: string | null; lateMinutes: number | null;
  justified: boolean; justification: string | null; recordedAt: string | null;
};
type AttendanceDraft = { status: string; lateMinutes: string; justified: boolean; justification: string };
type Incident = {
  id: string; enrollmentId: string; studentNumber: string; firstName: string; lastName: string;
  incidentDate: string; incidentType: string; description: string; measureTaken: string | null;
  startDate: string | null; endDate: string | null; guardianNotified: boolean;
  status: string; recordedAt: string; reviewComment: string | null;
};
const today = () => {
  const now = new Date();
  return new Date(now.getTime() - now.getTimezoneOffset() * 60000).toISOString().slice(0, 10);
};
const statusLabel = (status: string | null) => ({
  PRESENT: 'Présent', ABSENT: 'Absent', LATE: 'En retard',
}[status ?? ''] ?? 'Non renseigné');
const incidentLabel = (type: string) => ({
  OBSERVATION: 'Observation', WARNING: 'Avertissement',
  TEMPORARY_EXCLUSION: 'Exclusion temporaire', OTHER: 'Autre',
}[type] ?? type);
const emptyDraft = (row?: AttendanceRow): AttendanceDraft => ({
  status: row?.status ?? '', lateMinutes: row?.lateMinutes == null ? '' : String(row.lateMinutes),
  justified: row?.justified ?? false, justification: row?.justification ?? '',
});

export default function AttendancePage({ token, permissions, yearId, yearOpen, onNotice }: Props) {
  const can = (p: string) => permissions.includes(p);
  const canReadAttendance = can('ATTENDANCE_READ');
  const canManageAttendance = can('ATTENDANCE_MANAGE');
  const canReadDiscipline = can('DISCIPLINE_READ');
  const canManageDiscipline = can('DISCIPLINE_MANAGE');
  const canReviewDiscipline = can('DISCIPLINE_REVIEW');
  const [classes, setClasses] = useState<SchoolClass[]>([]);
  const [classId, setClassId] = useState('');
  const [date, setDate] = useState(today);
  const [session, setSession] = useState('MORNING');
  const [rows, setRows] = useState<AttendanceRow[]>([]);
  const [drafts, setDrafts] = useState<Record<string, AttendanceDraft>>({});
  const [incidents, setIncidents] = useState<Incident[]>([]);
  const [loading, setLoading] = useState(false);
  const [savingId, setSavingId] = useState('');
  const [error, setError] = useState('');
  const [showIncidentForm, setShowIncidentForm] = useState(false);
  const [incidentSaving, setIncidentSaving] = useState(false);
  const [incidentType, setIncidentType] = useState('WARNING');
  const [guardianNotified, setGuardianNotified] = useState(false);

  const loadClasses = useCallback(async () => {
    if (!yearId) { setClasses([]); setClassId(''); return; }
    try {
      const result = await api<SchoolClass[]>('/pedagogy/classes?academicYearId=' + yearId, token);
      setClasses(result);
      setClassId(current => result.some(item => item.id === current) ? current : result[0]?.id ?? '');
    } catch (e) { setError(e instanceof Error ? e.message : 'Impossible de charger les classes.'); }
  }, [yearId, token]);

  const loadAttendance = useCallback(async () => {
    if (!canReadAttendance || !yearId || !classId) { setRows([]); setDrafts({}); return; }
    const result = await api<AttendanceRow[]>(
      `/school-life/classes/${classId}/attendance?academicYearId=${yearId}&date=${date}&session=${session}`, token);
    setRows(result);
    setDrafts(Object.fromEntries(result.map(row => [row.enrollmentId, emptyDraft(row)])));
  }, [canReadAttendance, yearId, classId, date, session, token]);

  const loadIncidents = useCallback(async () => {
    if (!canReadDiscipline || !yearId || !classId) { setIncidents([]); return; }
    const result = await api<Incident[]>(
      `/school-life/classes/${classId}/discipline-incidents?academicYearId=${yearId}`, token);
    setIncidents(result);
  }, [canReadDiscipline, yearId, classId, token]);

  const refresh = useCallback(async () => {
    if (!yearId || !classId) return;
    setLoading(true); setError('');
    try { await Promise.all([loadAttendance(), loadIncidents()]); }
    catch (e) { setError(e instanceof Error ? e.message : 'Impossible de charger la vie scolaire.'); }
    finally { setLoading(false); }
  }, [yearId, classId, loadAttendance, loadIncidents]);

  useEffect(() => { void loadClasses(); }, [loadClasses]);
  useEffect(() => { void refresh(); }, [refresh]);

  async function saveAttendance(row: AttendanceRow) {
    const draft = drafts[row.enrollmentId];
    if (!draft?.status) { setError('Choisissez un statut de présence avant l’enregistrement.'); return; }
    setSavingId(row.enrollmentId); setError('');
    try {
      await api('/school-life/attendance', token, {
        method: 'PUT',
        body: JSON.stringify({
          enrollmentId: row.enrollmentId, attendanceDate: date, session,
          status: draft.status,
          lateMinutes: draft.status === 'LATE' ? Number(draft.lateMinutes) : null,
          justified: draft.justified,
          justification: draft.justified ? draft.justification.trim() : null,
        }),
      });
      onNotice(`Présence de ${row.lastName} ${row.firstName} enregistrée.`);
      await loadAttendance();
    } catch (e) { setError(e instanceof Error ? e.message : 'Enregistrement de la présence impossible.'); }
    finally { setSavingId(''); }
  }

  async function createIncident(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    setIncidentSaving(true); setError('');
    try {
      await api('/school-life/discipline-incidents', token, {
        method: 'POST',
        body: JSON.stringify({
          enrollmentId: form.get('enrollmentId'), incidentDate: form.get('incidentDate'),
          incidentType: form.get('incidentType'), description: form.get('description'),
          measureTaken: form.get('measureTaken') || null,
          startDate: form.get('startDate') || null, endDate: form.get('endDate') || null,
          guardianNotified: form.get('guardianNotified') === 'on',
          guardianNotificationNote: form.get('guardianNotificationNote') || null,
        }),
      });
      setShowIncidentForm(false); onNotice('Incident disciplinaire consigné avec traçabilité.');
      await loadIncidents();
    } catch (e) { setError(e instanceof Error ? e.message : 'Enregistrement de l’incident impossible.'); }
    finally { setIncidentSaving(false); }
  }

  async function reviewIncident(incident: Incident, status: 'REVIEWED' | 'CANCELLED') {
    const comment = window.prompt(status === 'REVIEWED'
      ? 'Commentaire obligatoire de la direction :'
      : 'Motif obligatoire de l’annulation :');
    if (!comment?.trim()) return;
    setSavingId(incident.id); setError('');
    try {
      await api(`/school-life/discipline-incidents/${incident.id}/review`, token, {
        method: 'PATCH', body: JSON.stringify({ status, comment: comment.trim() }),
      });
      onNotice(status === 'REVIEWED' ? 'Incident examiné par la direction.' : 'Incident annulé avec motif.');
      await loadIncidents();
    } catch (e) { setError(e instanceof Error ? e.message : 'Mise à jour disciplinaire impossible.'); }
    finally { setSavingId(''); }
  }

  const presentCount = rows.filter(row => drafts[row.enrollmentId]?.status === 'PRESENT').length;
  const absentCount = rows.filter(row => drafts[row.enrollmentId]?.status === 'ABSENT').length;
  const lateCount = rows.filter(row => drafts[row.enrollmentId]?.status === 'LATE').length;
  const unrecordedCount = rows.filter(row => !drafts[row.enrollmentId]?.status).length;

  return <section className="pedagogy-page attendance-page">
    <div className="welcome-row"><div><div className="eyebrow">SUIVI QUOTIDIEN</div><h2>Vie scolaire</h2><p>Registre des présences, retards et suivi disciplinaire par classe et année scolaire.</p></div><button className="btn btn-secondary" onClick={() => void refresh()}><RefreshCw size={15}/> Actualiser</button></div>
    {error && <div className="alert alert-error"><CircleAlert size={16}/>{error}<button onClick={() => setError('')} aria-label="Fermer"><X size={15}/></button></div>}
    <section className="panel attendance-filters">
      <label>Classe<select value={classId} onChange={e => setClassId(e.target.value)}><option value="">Choisir une classe</option>{classes.map(item => <option key={item.id} value={item.id}>{item.name} · {item.classLevelLabel}{item.seriesLabel ? ' · ' + item.seriesLabel : ''}</option>)}</select></label>
      {canReadAttendance && <><label>Date<input type="date" value={date} onChange={e => setDate(e.target.value)}/></label><label>Séance<select value={session} onChange={e => setSession(e.target.value)}><option value="MORNING">Matin</option><option value="AFTERNOON">Après-midi</option></select></label></>}
    </section>
    {!yearOpen && <div className="alert alert-info">Année scolaire clôturée : consultation autorisée, mais aucune nouvelle présence ou mesure disciplinaire ne peut être enregistrée.</div>}
    {loading && <div className="loading-line"><LoaderCircle className="spin" size={16}/> Chargement de la vie scolaire…</div>}
    {canReadAttendance && <section className="panel table-panel">
      <div className="panel-heading"><div><h3>Registre des présences</h3><p>{dateLabel(date)} · {session === 'MORNING' ? 'Matin' : 'Après-midi'} · Une saisie par élève</p></div></div>
      <div className="overview-metrics attendance-metrics">
        <div className="report-summary-item"><span>Présents</span><strong>{presentCount}</strong></div>
        <div className="report-summary-item"><span>Absents</span><strong>{absentCount}</strong></div>
        <div className="report-summary-item"><span>Retards</span><strong>{lateCount}</strong></div>
        <div className="report-summary-item"><span>Non renseignés</span><strong>{unrecordedCount}</strong></div>
      </div>
      {!rows.length && !loading ? <div className="empty-state"><ClipboardCheck size={24}/><b>Aucun élève dans cette classe</b><span>Les élèves actifs de la classe apparaîtront ici.</span></div> :
      <div className="table-wrap"><table><thead><tr><th>ÉLÈVE</th><th>STATUT</th><th>RETARD (MIN)</th><th>JUSTIFICATION</th><th>ACTION</th></tr></thead><tbody>
        {rows.map(row => { const draft = drafts[row.enrollmentId] ?? emptyDraft(row); return <tr key={row.enrollmentId}>
          <td><b>{row.lastName} {row.firstName}</b><small className="table-sub">{row.studentNumber}</small></td>
          <td><select value={draft.status} disabled={!canManageAttendance} onChange={e => setDrafts(current => ({ ...current, [row.enrollmentId]: { ...draft, status: e.target.value, lateMinutes: e.target.value === 'LATE' ? draft.lateMinutes : '', justified: e.target.value === 'ABSENT' || e.target.value === 'LATE' ? draft.justified : false, justification: e.target.value === 'ABSENT' || e.target.value === 'LATE' ? draft.justification : '' } }))}><option value="">Non renseigné</option><option value="PRESENT">Présent</option><option value="ABSENT">Absent</option><option value="LATE">En retard</option></select></td>
          <td><input type="number" min="1" max="600" value={draft.lateMinutes} disabled={!canManageAttendance || draft.status !== 'LATE'} onChange={e => setDrafts(current => ({ ...current, [row.enrollmentId]: { ...draft, lateMinutes: e.target.value } }))}/></td>
          <td>{(draft.status === 'ABSENT' || draft.status === 'LATE') && canManageAttendance ? <div className="attendance-justification"><label className="check-label"><input type="checkbox" checked={draft.justified} onChange={e => setDrafts(current => ({ ...current, [row.enrollmentId]: { ...draft, justified: e.target.checked } }))}/> Justifié</label>{draft.justified && <input value={draft.justification} onChange={e => setDrafts(current => ({ ...current, [row.enrollmentId]: { ...draft, justification: e.target.value } }))} placeholder="Motif de justification"/>}</div> : <span>{row.justified ? row.justification : '—'}</span>}</td>
          <td>{canManageAttendance ? <button className="btn btn-small btn-primary" disabled={!yearOpen || savingId === row.enrollmentId || !draft.status || (draft.status === 'LATE' && Number(draft.lateMinutes) <= 0) || (draft.justified && !draft.justification.trim())} onClick={() => void saveAttendance(row)}>{savingId === row.enrollmentId ? <LoaderCircle className="spin" size={14}/> : <Check size={14}/>} Enregistrer</button> : <span className={`status-pill ${row.status === 'PRESENT' ? 'status-success' : row.status === 'ABSENT' ? 'status-danger' : row.status === 'LATE' ? 'status-warning' : 'status-neutral'}`}>{statusLabel(row.status)}</span>}</td>
        </tr>; })}
      </tbody></table></div>}
    </section>}
    {canReadDiscipline && <section className="panel table-panel">
      <div className="panel-heading panel-heading-wrap"><div><h3>Incidents et suivi disciplinaire</h3><p>Les mesures restent humaines et ne sont jamais générées automatiquement à partir des absences.</p></div>{canManageDiscipline && <button className="btn btn-primary" onClick={() => { setIncidentType('WARNING'); setGuardianNotified(false); setShowIncidentForm(true); }} disabled={!yearOpen || !rows.length}><Plus size={15}/> Consigner un incident</button>}</div>
      {!incidents.length && !loading ? <div className="empty-state"><ShieldAlert size={24}/><b>Aucun incident consigné</b><span>Les incidents de cette classe apparaîtront ici.</span></div> :
      <div className="table-wrap"><table><thead><tr><th>DATE</th><th>ÉLÈVE</th><th>TYPE</th><th>DESCRIPTION / MESURE</th><th>ÉTAT</th><th>ACTION</th></tr></thead><tbody>
        {incidents.map(item => <tr key={item.id}><td>{dateLabel(item.incidentDate)}</td><td><b>{item.lastName} {item.firstName}</b><small className="table-sub">{item.studentNumber}</small></td><td>{incidentLabel(item.incidentType)}{item.startDate && <small className="table-sub">{dateLabel(item.startDate)} au {dateLabel(item.endDate)}</small>}</td><td>{item.description}<small className="table-sub">{item.measureTaken ?? 'Aucune mesure précisée'}</small></td><td><span className={`status-pill ${item.status === 'REVIEWED' ? 'status-success' : item.status === 'CANCELLED' ? 'status-neutral' : 'status-warning'}`}>{item.status === 'RECORDED' ? 'À examiner' : item.status === 'REVIEWED' ? 'Examiné' : 'Annulé'}</span></td><td><div className="row-actions">{canReviewDiscipline && item.status === 'RECORDED' && <><button className="btn btn-small btn-primary" disabled={savingId === item.id} onClick={() => void reviewIncident(item, 'REVIEWED')}>Examiner</button><button className="btn btn-small btn-secondary" disabled={savingId === item.id} onClick={() => void reviewIncident(item, 'CANCELLED')}>Annuler</button></>}</div></td></tr>)}
      </tbody></table></div>}
    </section>}
    {showIncidentForm && <div className="modal-backdrop" role="presentation"><form className="modal-card" onSubmit={createIncident}>
      <div className="modal-head"><div><span className="eyebrow">VIE SCOLAIRE</span><h2>Consigner un incident</h2></div><button type="button" className="icon-button" onClick={() => setShowIncidentForm(false)}><X size={18}/></button></div>
      <label>Élève<select name="enrollmentId" required><option value="">Choisir un élève</option>{rows.map(row => <option key={row.enrollmentId} value={row.enrollmentId}>{row.lastName} {row.firstName} · {row.studentNumber}</option>)}</select></label>
      <label>Date de l’incident<input name="incidentDate" type="date" defaultValue={date} required/></label>
      <label>Type<select name="incidentType" value={incidentType} onChange={e => setIncidentType(e.target.value)}><option value="OBSERVATION">Observation</option><option value="WARNING">Avertissement</option><option value="TEMPORARY_EXCLUSION">Exclusion temporaire</option><option value="OTHER">Autre</option></select></label>
      <label>Description factuelle<textarea name="description" required minLength={3} maxLength={4000}/></label>
      <label>Mesure prise (facultatif)<textarea name="measureTaken" maxLength={2000}/></label>
      <div className="form-grid"><label>Date de début<input name="startDate" type="date" required={incidentType === 'TEMPORARY_EXCLUSION'}/></label><label>Date de fin<input name="endDate" type="date" required={incidentType === 'TEMPORARY_EXCLUSION'}/></label></div>
      <label className="check-label"><input type="checkbox" name="guardianNotified" checked={guardianNotified} onChange={e => setGuardianNotified(e.target.checked)}/> Responsable légal informé</label>
      <label>Mode / contenu de l’information au responsable<input name="guardianNotificationNote" maxLength={1000} required={guardianNotified}/></label>
      <div className="modal-actions"><button type="button" className="btn btn-secondary" onClick={() => setShowIncidentForm(false)}>Annuler</button><button className="btn btn-primary" disabled={incidentSaving}>{incidentSaving ? <LoaderCircle className="spin" size={16}/> : <Check size={16}/>} Enregistrer</button></div>
    </form></div>}
  </section>;
}
