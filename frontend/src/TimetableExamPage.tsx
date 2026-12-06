import { useCallback, useEffect, useMemo, useState, type FormEvent } from 'react';
import { CalendarClock, Check, CircleAlert, ClipboardList, DoorOpen, LoaderCircle, Plus, RefreshCw, X } from 'lucide-react';
import { api, dateLabel } from './lib/api';

type Props = { token: string; permissions: string[]; yearId: string; yearOpen: boolean; onNotice: (message: string) => void };
type SchoolClass = { id: string; name: string; classLevelCode: string; classLevelLabel: string; seriesLabel: string | null };
type Assignment = { id: string; schoolClassId: string; className: string; subjectName: string; teacherName: string; active: boolean };
type Room = { id: string; code: string; name: string; capacity: number | null; active: boolean };
type Slot = { id: string; academicYearId: string; schoolClassId: string; className: string; teacherAssignmentId: string; subjectName: string; teacherUserId: string; teacherName: string; roomId: string | null; roomCode: string | null; roomName: string | null; weekday: number; startTime: string; endTime: string; status: string; publishedAt: string | null };
type Assessment = { id: string; teacherAssignmentId: string; schoolClassId: string; className: string; subjectName: string; teacherName: string; title: string; assessmentType: string; assessmentDate: string; status: string };
type Supervisor = { id: string; username: string; firstName: string; lastName: string };
type Exam = { id: string; assessmentId: string; academicYearId: string; schoolClassId: string; className: string; subjectName: string; teacherName: string; assessmentTitle: string; assessmentType: string; roomId: string; roomCode: string; roomName: string; examDate: string; startTime: string; endTime: string; status: string; candidateCount: number; supervisors: string; instructions: string | null };
type Candidate = { enrollmentId: string; enrollmentNumber: string; studentNumber: string; firstName: string; lastName: string; attendanceStatus: string; attendanceNote: string | null };
type Section = 'timetable' | 'rooms' | 'exams';
const weekdays = ['Lundi', 'Mardi', 'Mercredi', 'Jeudi', 'Vendredi', 'Samedi'];
const weekdayName = (day: number) => weekdays[day - 1] ?? 'Jour inconnu';
const examTypeName = (type: string) => type === 'COMPOSITION' ? 'Composition' : type === 'EXAMEN_BLANC' ? 'Examen blanc' : type;
const statusName = (status: string) => ({ DRAFT: 'Brouillon', PUBLISHED: 'Publié', COMPLETED: 'Terminé', CANCELLED: 'Annulé' }[status] ?? status);
const attendanceName = (status: string) => ({ REGISTERED: 'Non émargé', PRESENT: 'Présent', ABSENT: 'Absent', LATE: 'En retard', EXCUSED: 'Absence excusée' }[status] ?? status);

export default function TimetableExamPage({ token, permissions, yearId, yearOpen, onNotice }: Props) {
  const can = (p: string) => permissions.includes(p);
  const canReadSchedule = can('SCHEDULE_READ');
  const canManageSchedule = can('SCHEDULE_MANAGE') && yearOpen;
  const canReadExams = can('EXAM_READ');
  const canManageExams = can('EXAM_MANAGE') && yearOpen;
  const canManageAttendance = can('EXAM_ATTENDANCE_MANAGE');
  const [section, setSection] = useState<Section>(canReadSchedule ? 'timetable' : 'exams');
  const [classes, setClasses] = useState<SchoolClass[]>([]);
  const [classId, setClassId] = useState('');
  const [assignments, setAssignments] = useState<Assignment[]>([]);
  const [rooms, setRooms] = useState<Room[]>([]);
  const [slots, setSlots] = useState<Slot[]>([]);
  const [assessments, setAssessments] = useState<Assessment[]>([]);
  const [supervisors, setSupervisors] = useState<Supervisor[]>([]);
  const [exams, setExams] = useState<Exam[]>([]);
  const [selectedExamId, setSelectedExamId] = useState('');
  const [candidates, setCandidates] = useState<Candidate[]>([]);
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const [modal, setModal] = useState<null | 'slot' | 'room' | 'exam'>(null);
  const [editSlot, setEditSlot] = useState<Slot | null>(null);
  const [selectedSupervisors, setSelectedSupervisors] = useState<string[]>([]);
  const [editExam, setEditExam] = useState<Exam | null>(null);

  const load = useCallback(async () => {
    if (!yearId) { setClasses([]); setSlots([]); setExams([]); return; }
    setLoading(true); setError('');
    const jobs: Promise<unknown>[] = [];
    if (can('CLASS_MANAGE') || can('ENROLLMENT_READ') || can('TEACHER_ASSIGNMENT_READ')) {
      jobs.push(api<SchoolClass[]>('/pedagogy/classes?academicYearId=' + yearId, token).then(setClasses));
    }
    if (canReadSchedule) jobs.push(api<Room[]>('/pedagogy/timetable/rooms?activeOnly=false', token).then(setRooms));
    if (canReadSchedule && can('TEACHER_ASSIGNMENT_READ')) {
      jobs.push(api<Assignment[]>('/pedagogy/teacher-assignments?academicYearId=' + yearId, token).then(setAssignments));
    }
    if (canReadSchedule) jobs.push(api<Slot[]>('/pedagogy/timetable?academicYearId=' + yearId + (classId ? '&schoolClassId=' + classId : ''), token).then(setSlots));
    if (canReadExams) {
      jobs.push(api<Exam[]>('/pedagogy/exams?academicYearId=' + yearId + (classId ? '&schoolClassId=' + classId : ''), token).then(rows => {
        setExams(rows); setSelectedExamId(current => rows.some(row => row.id === current) ? current : rows[0]?.id ?? '');
      }));
      if (canManageExams || can('ASSESSMENT_READ')) {
        jobs.push(api<Assessment[]>('/pedagogy/assessments?academicYearId=' + yearId, token).then(setAssessments));
      } else {
        setAssessments([]);
      }
    }
    if (canManageExams) jobs.push(api<Supervisor[]>('/pedagogy/teachers/exam-supervisors', token).then(setSupervisors));
    try { await Promise.all(jobs); }
    catch (e) { setError(e instanceof Error ? e.message : 'Impossible de charger les emplois du temps et examens.'); }
    finally { setLoading(false); }
  }, [token, yearId, classId, canReadSchedule, canReadExams, canManageExams, permissions]);

  const loadCandidates = useCallback(async () => {
    if (!selectedExamId || !canReadExams) { setCandidates([]); return; }
    try { setCandidates(await api<Candidate[]>('/pedagogy/exams/sessions/' + selectedExamId + '/candidates', token)); }
    catch (e) { setError(e instanceof Error ? e.message : 'Impossible de charger la liste des candidats.'); }
  }, [selectedExamId, token, canReadExams]);

  useEffect(() => { void load(); }, [load]);
  useEffect(() => { void loadCandidates(); }, [loadCandidates]);

  const visibleSlots = useMemo(() => [...slots].sort((a, b) => a.weekday - b.weekday || a.startTime.localeCompare(b.startTime)), [slots]);
  const planifiableAssessments = assessments.filter(a => ['COMPOSITION', 'EXAMEN_BLANC'].includes(a.assessmentType) && ['DRAFT', 'OPEN'].includes(a.status));
  const activeRooms = rooms.filter(room => room.active);

  function openSlot(slot?: Slot) { setEditSlot(slot ?? null); setModal('slot'); }
  function closeModal() { setModal(null); setEditSlot(null); setEditExam(null); }
  async function submitSlot(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); const data = new FormData(event.currentTarget); setSaving(true); setError('');
    const body = { teacherAssignmentId: data.get('teacherAssignmentId'), roomId: data.get('roomId') || null,
      weekday: Number(data.get('weekday')), startTime: data.get('startTime') + ':00', endTime: data.get('endTime') + ':00' };
    try {
      if (editSlot) {
        await api('/pedagogy/timetable/entries/' + editSlot.id, token, { method: 'PATCH', body: JSON.stringify(body) });
        onNotice('Brouillon d’emploi du temps modifié.');
      } else {
        await api('/pedagogy/timetable/entries', token, { method: 'POST', body: JSON.stringify(body) });
        onNotice('Créneau ajouté en brouillon. Vérifiez les conflits avant publication.');
      }
      closeModal(); await load();
    } catch (e) { setError(e instanceof Error ? e.message : 'Enregistrement du créneau impossible.'); }
    finally { setSaving(false); }
  }
  async function submitRoom(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); const data = new FormData(event.currentTarget); setSaving(true); setError('');
    try {
      await api('/pedagogy/timetable/rooms', token, { method: 'POST', body: JSON.stringify({
        code: data.get('code'), name: data.get('name'), capacity: data.get('capacity') ? Number(data.get('capacity')) : null,
      }) });
      closeModal(); onNotice('Salle créée.'); await load();
    } catch (e) { setError(e instanceof Error ? e.message : 'Création de la salle impossible.'); }
    finally { setSaving(false); }
  }
  async function submitExam(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); const data = new FormData(event.currentTarget); setSaving(true); setError('');
    try {
      const body = {
        assessmentId: data.get('assessmentId'), roomId: data.get('roomId'),
        startTime: data.get('startTime') + ':00', endTime: data.get('endTime') + ':00',
        instructions: data.get('instructions') || null, supervisorIds: selectedSupervisors,
      };
      if (editExam) {
        await api('/pedagogy/exams/sessions/' + editExam.id, token, { method: 'PATCH', body: JSON.stringify(body) });
        onNotice('Brouillon d’épreuve modifié.');
      } else {
        await api('/pedagogy/exams/sessions', token, { method: 'POST', body: JSON.stringify(body) });
        onNotice('Épreuve planifiée. La liste des candidats a été constituée automatiquement.');
      }
      closeModal(); setSelectedSupervisors([]); await load();
    } catch (e) { setError(e instanceof Error ? e.message : 'Planification impossible.'); }
    finally { setSaving(false); }
  }
  async function postAction(path: string, message: string, body?: unknown, method: 'POST' | 'PUT' = 'POST') {
    setError('');
    try { await api(path, token, { method, ...(body ? { body: JSON.stringify(body) } : {}) }); onNotice(message); await load(); }
    catch (e) { setError(e instanceof Error ? e.message : 'Opération impossible.'); }
  }
  async function cancelSlot(slot: Slot) {
    const reason = window.prompt('Motif obligatoire de l’annulation du créneau :');
    if (reason?.trim()) await postAction('/pedagogy/timetable/entries/' + slot.id + '/cancel', 'Créneau annulé avec motif.', { reason: reason.trim() });
  }
  async function openExamEdit(exam: Exam) {
    setError('');
    try {
      const ids = await api<string[]>('/pedagogy/exams/sessions/' + exam.id + '/supervisors', token);
      setEditExam(exam); setSelectedSupervisors(ids); setModal('exam');
    } catch (e) { setError(e instanceof Error ? e.message : 'Impossible de charger les surveillants.'); }
  }
  async function cancelExam(exam: Exam) {
    const reason = window.prompt('Motif obligatoire de l’annulation de l’épreuve :');
    if (reason?.trim()) await postAction('/pedagogy/exams/sessions/' + exam.id + '/cancel', 'Épreuve annulée avec motif.', { reason: reason.trim() });
  }
  async function deactivateRoom(room: Room) {
    if (window.confirm('Désactiver la salle ' + room.name + ' ?')) await postAction('/pedagogy/timetable/rooms/' + room.id + '/deactivate', 'Salle désactivée.');
  }
  async function markAttendance(candidate: Candidate, status: string) {
    let note: string | null = null;
    if (status === 'EXCUSED') { note = window.prompt('Motif obligatoire de l’absence excusée :')?.trim() || null; if (!note) return; }
    await postAction('/pedagogy/exams/sessions/' + selectedExamId + '/candidates/' + candidate.enrollmentId + '/attendance',
      'Émargement enregistré.', { status, note }, 'PUT');
    await loadCandidates();
  }

  const selectedExam = exams.find(exam => exam.id === selectedExamId) ?? null;
  const completedAttendance = candidates.filter(candidate => candidate.attendanceStatus !== 'REGISTERED').length;

  return <section className="pedagogy-page timetable-exam-page">
    <div className="welcome-row"><div><div className="eyebrow">ORGANISATION DES COURS ET ÉPREUVES</div><h2>Emplois du temps et examens</h2><p>Planifiez les cours hebdomadaires, les compositions et les examens blancs, puis suivez l’émargement.</p></div><button className="btn btn-secondary" onClick={() => void load()}><RefreshCw size={15}/> Actualiser</button></div>
    {!yearOpen && <div className="alert alert-info">Année scolaire clôturée : les données restent consultables, mais aucune planification ni publication n’est autorisée.</div>}
    {error && <div className="alert alert-error"><CircleAlert size={16}/>{error}<button onClick={() => setError('')} aria-label="Fermer"><X size={15}/></button></div>}
    <div className="pedagogy-tabs" role="tablist" aria-label="Emplois du temps et examens">
      {canReadSchedule && <button role="tab" aria-selected={section === 'timetable'} className={section === 'timetable' ? 'active' : ''} onClick={() => setSection('timetable')}>Emploi du temps</button>}
      {canReadSchedule && <button role="tab" aria-selected={section === 'rooms'} className={section === 'rooms' ? 'active' : ''} onClick={() => setSection('rooms')}>Salles</button>}
      {canReadExams && <button role="tab" aria-selected={section === 'exams'} className={section === 'exams' ? 'active' : ''} onClick={() => setSection('exams')}>Compositions et examens blancs</button>}
    </div>
    <section className="panel timetable-filter">
      <label>Filtrer par classe<select value={classId} onChange={e => setClassId(e.target.value)}><option value="">Toutes les classes</option>{classes.map(item => <option key={item.id} value={item.id}>{item.classLevelLabel} · {item.name}{item.seriesLabel ? ' · ' + item.seriesLabel : ''}</option>)}</select></label>
      <span>{classes.length} classe(s) disponibles pour cette année</span>
    </section>
    {loading && <div className="loading-line"><LoaderCircle className="spin" size={16}/> Chargement des données…</div>}

    {section === 'timetable' && canReadSchedule && <section className="panel table-panel">
      <div className="panel-heading panel-heading-wrap"><div><h3>Créneaux hebdomadaires</h3><p>Les cours sont affichés du lundi au samedi. Les conflits sont contrôlés par le serveur.</p></div>{canManageSchedule && <button className="btn btn-primary" onClick={() => openSlot()}><Plus size={15}/> Ajouter un cours</button>}</div>
      {!visibleSlots.length && !loading ? <div className="empty-state"><CalendarClock size={24}/><b>Aucun créneau défini</b><span>Créez les affectations pédagogiques avant de construire l’emploi du temps.</span></div> :
      <div className="table-wrap"><table><thead><tr><th>JOUR</th><th>HEURE</th><th>CLASSE</th><th>MATIÈRE</th><th>ENSEIGNANT</th><th>SALLE</th><th>STATUT</th><th>ACTIONS</th></tr></thead><tbody>
        {visibleSlots.map(slot => <tr key={slot.id}><td><b>{weekdayName(slot.weekday)}</b></td><td>{slot.startTime.slice(0,5)} – {slot.endTime.slice(0,5)}</td><td>{slot.className}</td><td>{slot.subjectName}</td><td>{slot.teacherName}</td><td>{slot.roomName ?? 'À définir'}</td><td><span className={'status-pill ' + (slot.status === 'PUBLISHED' ? 'status-success' : 'status-warning')}>{statusName(slot.status)}</span></td><td><div className="row-actions">{canManageSchedule && slot.status === 'DRAFT' && <><button className="btn btn-small btn-secondary" onClick={() => openSlot(slot)}>Modifier</button><button className="btn btn-small btn-primary" onClick={() => void postAction('/pedagogy/timetable/entries/' + slot.id + '/publish', 'Créneau publié.')}>Publier</button></>}{canManageSchedule && <button className="btn btn-small btn-danger" onClick={() => void cancelSlot(slot)}>Annuler</button>}</div></td></tr>)}
      </tbody></table></div>}
    </section>}

    {section === 'rooms' && canReadSchedule && <section className="panel table-panel">
      <div className="panel-heading panel-heading-wrap"><div><h3>Salles et capacités</h3><p>Une salle active peut être affectée à un cours ou une épreuve.</p></div>{canManageSchedule && <button className="btn btn-primary" onClick={() => setModal('room')}><Plus size={15}/> Nouvelle salle</button>}</div>
      {!rooms.length && !loading ? <div className="empty-state"><DoorOpen size={24}/><b>Aucune salle enregistrée</b><span>Ajoutez les salles et leur capacité d’accueil.</span></div> :
      <div className="table-wrap"><table><thead><tr><th>CODE</th><th>SALLE</th><th>CAPACITÉ</th><th>STATUT</th><th>ACTION</th></tr></thead><tbody>{rooms.map(room => <tr key={room.id}><td>{room.code}</td><td><b>{room.name}</b></td><td>{room.capacity ?? 'Non définie'}</td><td><span className={'status-pill ' + (room.active ? 'status-success' : 'status-neutral')}>{room.active ? 'Active' : 'Inactive'}</span></td><td>{canManageSchedule && room.active && <button className="btn btn-small btn-danger" onClick={() => void deactivateRoom(room)}>Désactiver</button>}</td></tr>)}</tbody></table></div>}
    </section>}

    {section === 'exams' && canReadExams && <section className="exam-workspace">
      <section className="panel table-panel">
        <div className="panel-heading panel-heading-wrap"><div><h3>Calendrier des épreuves</h3><p>La date provient de l’évaluation pédagogique liée à la composition.</p></div>{canManageExams && <button className="btn btn-primary" onClick={() => { setEditExam(null); setSelectedSupervisors([]); setModal('exam'); }} disabled={!planifiableAssessments.length || !activeRooms.length || !supervisors.length}><Plus size={15}/> Planifier une épreuve</button>}</div>
        {!exams.length && !loading ? <div className="empty-state"><ClipboardList size={24}/><b>Aucune composition planifiée</b><span>Créez d’abord une évaluation de type composition ou examen blanc dans le cahier de notes.</span></div> :
        <div className="table-wrap"><table><thead><tr><th>DATE / HEURE</th><th>CLASSE</th><th>ÉPREUVE</th><th>SALLE</th><th>CANDIDATS</th><th>SURVEILLANTS</th><th>STATUT</th><th>ACTIONS</th></tr></thead><tbody>
          {exams.map(exam => <tr key={exam.id}><td><b>{dateLabel(exam.examDate)}</b><small className="table-sub">{exam.startTime.slice(0,5)} – {exam.endTime.slice(0,5)}</small></td><td>{exam.className}</td><td><b>{exam.assessmentTitle}</b><small className="table-sub">{exam.subjectName} · {examTypeName(exam.assessmentType)}</small></td><td>{exam.roomCode} · {exam.roomName}</td><td>{exam.candidateCount}</td><td>{exam.supervisors || '—'}</td><td><span className={'status-pill ' + (exam.status === 'PUBLISHED' ? 'status-success' : exam.status === 'DRAFT' ? 'status-warning' : 'status-neutral')}>{statusName(exam.status)}</span></td><td><div className="row-actions"><button className="btn btn-small btn-secondary" onClick={() => setSelectedExamId(exam.id)}>Candidats</button>{canManageExams && exam.status === 'DRAFT' && <><button className="btn btn-small btn-secondary" onClick={() => void openExamEdit(exam)}>Modifier</button><button className="btn btn-small btn-primary" onClick={() => void postAction('/pedagogy/exams/sessions/' + exam.id + '/publish', 'Épreuve publiée.')}>Publier</button></>}{canManageExams && exam.status === 'PUBLISHED' && <button className="btn btn-small btn-secondary" onClick={() => { if (window.confirm('Clôturer cette épreuve ? Tous les candidats doivent avoir un statut d’émargement.')) void postAction('/pedagogy/exams/sessions/' + exam.id + '/complete', 'Épreuve clôturée.'); }}>Clôturer</button>}{canManageExams && ['DRAFT','PUBLISHED'].includes(exam.status) && <button className="btn btn-small btn-danger" onClick={() => void cancelExam(exam)}>Annuler</button>}</div></td></tr>)}
        </tbody></table></div>}
      </section>
      {selectedExam && <section className="panel table-panel">
        <div className="panel-heading"><div><h3>Liste des candidats</h3><p>{selectedExam.assessmentTitle} · {selectedExam.className} · {completedAttendance}/{candidates.length} émargé(s)</p></div><span className="status-pill status-info">{candidates.length} candidat(s)</span></div>
        {!candidates.length ? <div className="empty-state"><b>Aucun candidat</b><span>La liste a été constituée lors de la planification de l’épreuve.</span></div> :
        <div className="table-wrap"><table><thead><tr><th>N° ÉLÈVE</th><th>CANDIDAT</th><th>ÉMARGEMENT</th><th>OBSERVATION</th><th>ACTION</th></tr></thead><tbody>{candidates.map(candidate => <tr key={candidate.enrollmentId}><td>{candidate.studentNumber}</td><td><b>{candidate.lastName} {candidate.firstName}</b><small className="table-sub">{candidate.enrollmentNumber}</small></td><td><span className={'status-pill ' + (candidate.attendanceStatus === 'PRESENT' ? 'status-success' : candidate.attendanceStatus === 'REGISTERED' ? 'status-warning' : 'status-neutral')}>{attendanceName(candidate.attendanceStatus)}</span></td><td>{candidate.attendanceNote ?? '—'}</td><td>{canManageAttendance && selectedExam.status === 'PUBLISHED' && <select aria-label={'Émargement de ' + candidate.lastName} value={candidate.attendanceStatus} onChange={e => void markAttendance(candidate, e.target.value)}><option value="REGISTERED" disabled>Non émargé</option><option value="PRESENT">Présent</option><option value="ABSENT">Absent</option><option value="LATE">En retard</option><option value="EXCUSED">Absence excusée</option></select>}</td></tr>)}</tbody></table></div>}
      </section>}
    </section>}

    {modal && <div className="modal-backdrop" role="presentation" onMouseDown={e => { if (e.target === e.currentTarget) closeModal(); }}>
      <form className="modal-card timetable-modal" onSubmit={modal === 'slot' ? submitSlot : modal === 'room' ? submitRoom : submitExam}>
        <div className="modal-head"><div><span className="eyebrow">ORGANISATION SCOLAIRE</span><h2>{modal === 'slot' ? (editSlot ? 'Modifier le créneau' : 'Ajouter un cours') : modal === 'room' ? 'Nouvelle salle' : editExam ? 'Modifier le brouillon d’épreuve' : 'Planifier une épreuve'}</h2></div><button type="button" className="icon-button" onClick={closeModal} aria-label="Fermer"><X size={18}/></button></div>
        {modal === 'slot' && <>
          <label>Affectation pédagogique<select name="teacherAssignmentId" required defaultValue={editSlot?.teacherAssignmentId ?? ''}><option value="">Choisir une affectation</option>{assignments.filter(item => item.active).map(item => <option key={item.id} value={item.id}>{item.className} · {item.subjectName} · {item.teacherName}</option>)}</select></label>
          <label>Salle<select name="roomId" defaultValue={editSlot?.roomId ?? ''}><option value="">Salle non définie</option>{activeRooms.map(room => <option key={room.id} value={room.id}>{room.code} · {room.name}{room.capacity ? ' (' + room.capacity + ' places)' : ''}</option>)}</select></label>
          <label>Jour<select name="weekday" required defaultValue={String(editSlot?.weekday ?? 1)}>{weekdays.map((day, index) => <option key={day} value={index + 1}>{day}</option>)}</select></label>
          <div className="form-grid"><label>Début<input name="startTime" type="time" required defaultValue={editSlot?.startTime.slice(0,5) ?? '08:00'}/></label><label>Fin<input name="endTime" type="time" required defaultValue={editSlot?.endTime.slice(0,5) ?? '09:00'}/></label></div>
        </>}
        {modal === 'room' && <>
          <label>Code de salle<input name="code" required maxLength={30} placeholder="SALLE-01"/></label>
          <label>Nom de la salle<input name="name" required maxLength={100} placeholder="Salle 1"/></label>
          <label>Capacité maximale<input name="capacity" type="number" min="1" max="32767" placeholder="Ex. 45"/></label>
        </>}
        {modal === 'exam' && <>
          <label>Évaluation (composition / examen blanc)<select name="assessmentId" required defaultValue={editExam?.assessmentId ?? ''}><option value="">Choisir une évaluation</option>{assessments.filter(item => planifiableAssessments.some(option => option.id === item.id) || item.id === editExam?.assessmentId).map(item => <option key={item.id} value={item.id}>{dateLabel(item.assessmentDate)} · {item.className} · {item.subjectName} · {item.title} ({examTypeName(item.assessmentType)})</option>)}</select></label>
          <label>Salle<select name="roomId" required defaultValue={editExam?.roomId ?? ''}><option value="">Choisir une salle</option>{activeRooms.map(room => <option key={room.id} value={room.id}>{room.code} · {room.name}{room.capacity ? ' (' + room.capacity + ' places)' : ''}</option>)}</select></label>
          <div className="form-grid"><label>Début<input name="startTime" type="time" required defaultValue={editExam?.startTime.slice(0,5) ?? '08:00'}/></label><label>Fin<input name="endTime" type="time" required defaultValue={editExam?.endTime.slice(0,5) ?? '10:00'}/></label></div>
          <label>Surveillants (enseignants ou surveillants généraux)<select multiple value={selectedSupervisors} onChange={e => setSelectedSupervisors(Array.from(e.target.selectedOptions, option => option.value))} required size={Math.min(5, Math.max(3, supervisors.length))}>{supervisors.map(person => <option key={person.id} value={person.id}>{person.lastName} {person.firstName} · {person.username}</option>)}</select><small className="form-help">Maintenez Ctrl (Windows/Linux) ou Commande (Mac) pour sélectionner plusieurs personnes.</small></label>
          <label>Consignes (facultatif)<textarea name="instructions" rows={3} maxLength={2000} defaultValue={editExam?.instructions ?? ''} placeholder="Consignes particulières à l’attention des candidats…"/></label>
        </>}
        <div className="modal-actions"><button type="button" className="btn btn-secondary" onClick={closeModal}>Annuler</button><button className="btn btn-primary" disabled={saving || (modal === 'exam' && selectedSupervisors.length === 0)}>{saving ? <LoaderCircle className="spin" size={15}/> : <Check size={15}/>} Enregistrer</button></div>
      </form>
    </div>}
  </section>;
}
