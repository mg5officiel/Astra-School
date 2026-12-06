import { useCallback, useEffect, useMemo, useState, type FormEvent } from 'react';
import { Check, CircleAlert, GraduationCap, LoaderCircle, Plus, RefreshCw, X } from 'lucide-react';
import { api } from './lib/api';

type Props = { token: string; permissions: string[]; yearId: string; onNotice: (message: string) => void };
type ClassRow = { id: string; name: string; classLevelCode: string; classLevelLabel: string; seriesCode: string | null; seriesLabel: string | null; capacity: number | null; activeEnrollmentCount: number };
type Subject = { id: string; code: string; name: string };
type Teacher = { id: string; username: string; firstName: string; lastName: string };
type Level = { id: string; code: string; label: string };
type Series = { id: string; code: string; label: string };
type Assignment = { id: string; className: string; subjectName: string; teacherName: string; weeklyHours: number | null; active: boolean };
type Coefficient = { id: string; className: string; subjectCode: string; subjectName: string; coefficient: number; active: boolean };
type References = { classLevels: Level[]; series: Series[]; subjects: Subject[] };
type Section = 'classes' | 'subjects' | 'assignments' | 'coefficients';

export default function PedagogyPage({ token, permissions, yearId, onNotice }: Props) {
  const can = (p: string) => permissions.includes(p);
  const viewClasses = can('CLASS_MANAGE') || can('ENROLLMENT_READ') || can('TEACHER_ASSIGNMENT_READ');
  const viewSubjects = can('SUBJECT_CATALOG_READ') || can('SUBJECT_CATALOG_MANAGE') || can('TEACHER_ASSIGNMENT_READ') || can('SUBJECT_COEFFICIENT_READ');
  const viewAssignments = can('TEACHER_ASSIGNMENT_READ');
  const viewCoefficients = can('SUBJECT_COEFFICIENT_READ');
  const [section, setSection] = useState<Section>(can('CLASS_MANAGE') || can('ENROLLMENT_READ') ? 'classes' : viewSubjects ? 'subjects' : viewAssignments ? 'assignments' : 'coefficients');
  const [classes, setClasses] = useState<ClassRow[]>([]);
  const [subjects, setSubjects] = useState<Subject[]>([]);
  const [teachers, setTeachers] = useState<Teacher[]>([]);
  const [levels, setLevels] = useState<Level[]>([]);
  const [series, setSeries] = useState<Series[]>([]);
  const [assignments, setAssignments] = useState<Assignment[]>([]);
  const [coefficients, setCoefficients] = useState<Coefficient[]>([]);
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const [modal, setModal] = useState<null | 'class' | 'subject' | 'assignment' | 'coefficient'>(null);
  const [editSubject, setEditSubject] = useState<Subject | null>(null);
  const [editCoefficient, setEditCoefficient] = useState<Coefficient | null>(null);

  const load = useCallback(async () => {
    if (!yearId) return;
    setLoading(true); setError('');
    const tasks: Promise<unknown>[] = [];
    if (viewClasses) tasks.push(api<ClassRow[]>('/pedagogy/classes?academicYearId=' + yearId, token).then(setClasses));
    if (viewSubjects) tasks.push(api<Subject[]>('/pedagogy/subjects', token).then(setSubjects));
    if (can('CLASS_MANAGE') || can('TEACHER_ASSIGNMENT_READ') || can('SUBJECT_CATALOG_READ')) {
      tasks.push(api<References>('/pedagogy/references', token).then(refs => {
        setLevels(refs.classLevels); setSeries(refs.series);
        if (!viewSubjects) setSubjects(refs.subjects);
      }));
    }
    if (can('TEACHER_ASSIGNMENT_MANAGE')) tasks.push(api<Teacher[]>('/pedagogy/teachers', token).then(setTeachers));
    if (viewAssignments) tasks.push(api<Assignment[]>('/pedagogy/teacher-assignments?academicYearId=' + yearId, token).then(setAssignments));
    if (viewCoefficients) tasks.push(api<Coefficient[]>('/pedagogy/subject-coefficients?academicYearId=' + yearId, token).then(setCoefficients));
    try { await Promise.all(tasks); }
    catch (e) { setError(e instanceof Error ? e.message : 'Impossible de charger les données pédagogiques.'); }
    finally { setLoading(false); }
  }, [token, yearId, viewClasses, viewSubjects, viewAssignments, viewCoefficients, permissions]);

  useEffect(() => { void load(); }, [load]);

  const sections = useMemo(() => [
    ...(viewClasses ? [{ id: 'classes' as Section, label: 'Classes' }] : []),
    ...(viewSubjects ? [{ id: 'subjects' as Section, label: 'Matières' }] : []),
    ...(viewAssignments ? [{ id: 'assignments' as Section, label: 'Affectations' }] : []),
    ...(viewCoefficients ? [{ id: 'coefficients' as Section, label: 'Coefficients' }] : []),
  ], [viewClasses, viewSubjects, viewAssignments, viewCoefficients]);

  useEffect(() => {
    if (!sections.some(x => x.id === section) && sections[0]) setSection(sections[0].id);
  }, [sections, section]);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); setSaving(true); setError('');
    const data = new FormData(event.currentTarget);
    try {
      if (modal === 'class') {
        await api('/pedagogy/classes', token, { method: 'POST', body: JSON.stringify({
          academicYearId: yearId, classLevelId: data.get('classLevelId'), seriesId: data.get('seriesId') || null,
          name: data.get('name'), capacity: data.get('capacity') ? Number(data.get('capacity')) : null,
        }) });
        onNotice('Classe créée avec succès.');
      } else if (modal === 'subject') {
        const body = { code: String(data.get('code') || '').trim(), name: String(data.get('name') || '').trim() };
        if (editSubject) {
          await api('/pedagogy/subjects/' + editSubject.id, token, { method: 'PATCH', body: JSON.stringify(body) });
          onNotice('Matière modifiée avec succès.');
        } else {
          await api('/pedagogy/subjects', token, { method: 'POST', body: JSON.stringify(body) });
          onNotice('Matière créée avec succès.');
        }
      } else if (modal === 'assignment') {
        await api('/pedagogy/teacher-assignments', token, { method: 'POST', body: JSON.stringify({
          academicYearId: yearId, schoolClassId: data.get('schoolClassId'), subjectId: data.get('subjectId'),
          teacherUserId: data.get('teacherUserId'), weeklyHours: data.get('weeklyHours') ? Number(data.get('weeklyHours')) : null,
        }) });
        onNotice('Affectation créée avec succès.');
      } else if (modal === 'coefficient') {
        if (editCoefficient) {
          await api('/pedagogy/subject-coefficients/' + editCoefficient.id, token, {
            method: 'PATCH', body: JSON.stringify({ coefficient: Number(data.get('coefficient')) }),
          });
          onNotice('Coefficient mis à jour.');
        } else {
          await api('/pedagogy/subject-coefficients', token, { method: 'POST', body: JSON.stringify({
            academicYearId: yearId, schoolClassId: data.get('schoolClassId'),
            subjectId: data.get('subjectId'), coefficient: Number(data.get('coefficient')),
          }) });
          onNotice('Coefficient créé avec succès.');
        }
      }
      closeModal(); await load();
    } catch (e) { setError(e instanceof Error ? e.message : 'Enregistrement impossible.'); }
    finally { setSaving(false); }
  }

  async function action(path: string, message: string) {
    setError('');
    try { await api(path, token, { method: 'POST' }); onNotice(message); await load(); }
    catch (e) { setError(e instanceof Error ? e.message : 'Opération impossible.'); }
  }
  function closeModal() { setModal(null); setEditSubject(null); setEditCoefficient(null); }

  return <section className="pedagogy-page">
    <div className="welcome-row">
      <div><div className="eyebrow">ORGANISATION PÉDAGOGIQUE</div><h2>Classes, matières et enseignements</h2>
        <p>Configurez les structures pédagogiques et les responsabilités de l’année sélectionnée.</p></div>
      <div className="heading-actions">
        <button className="btn btn-secondary" onClick={() => void load()}><RefreshCw size={15}/> Actualiser</button>
        {section === 'classes' && can('CLASS_MANAGE') && <button className="btn btn-primary" onClick={() => setModal('class')}><Plus size={15}/> Nouvelle classe</button>}
        {section === 'subjects' && can('SUBJECT_CATALOG_MANAGE') && <button className="btn btn-primary" onClick={() => setModal('subject')}><Plus size={15}/> Nouvelle matière</button>}
        {section === 'assignments' && can('TEACHER_ASSIGNMENT_MANAGE') && <button className="btn btn-primary" onClick={() => setModal('assignment')}><Plus size={15}/> Nouvelle affectation</button>}
        {section === 'coefficients' && can('SUBJECT_COEFFICIENT_MANAGE') && <button className="btn btn-primary" onClick={() => setModal('coefficient')}><Plus size={15}/> Nouveau coefficient</button>}
      </div>
    </div>
    <div className="pedagogy-tabs" role="tablist" aria-label="Modules pédagogiques">
      {sections.map(x => <button key={x.id} role="tab" aria-selected={section === x.id}
        className={section === x.id ? 'active' : ''} onClick={() => setSection(x.id)}>{x.label}</button>)}
    </div>
    {error && <div className="alert alert-error"><CircleAlert size={16}/>{error}<button onClick={() => setError('')} aria-label="Fermer"><X size={15}/></button></div>}
    {loading && <div className="loading-line"><LoaderCircle className="spin" size={16}/> Chargement des données pédagogiques…</div>}

    {section === 'classes' && <section className="panel table-panel">
      <div className="panel-heading"><div><h3>Classes de l’année</h3><p>{classes.length} classe(s) active(s) · capacité et effectif actuel</p></div></div>
      {!classes.length && !loading ? <Empty title="Aucune classe configurée" detail="Créez les classes de cette année scolaire pour commencer."/> :
      <div className="table-wrap"><table><thead><tr><th>CLASSE</th><th>NIVEAU</th><th>SÉRIE</th><th>EFFECTIF</th><th>CAPACITÉ</th>{can('CLASS_MANAGE') && <th>ACTIONS</th>}</tr></thead><tbody>
        {classes.map(x => <tr key={x.id}><td><b className="pedagogy-strong">{x.name}</b></td><td>{x.classLevelLabel}</td><td>{x.seriesLabel || 'Commune / sans série'}</td><td>{x.activeEnrollmentCount}</td><td>{x.capacity ?? 'Non définie'}</td>
          {can('CLASS_MANAGE') && <td><button className="btn btn-danger btn-small" onClick={() => void action('/pedagogy/classes/' + x.id + '/deactivate', 'Classe désactivée.')}>Désactiver</button></td>}</tr>)}
      </tbody></table></div>}
    </section>}

    {section === 'subjects' && <section className="panel table-panel">
      <div className="panel-heading"><div><h3>Catalogue des matières</h3><p>{subjects.length} matière(s) active(s) disponibles pour les affectations et coefficients</p></div></div>
      {!subjects.length && !loading ? <Empty title="Aucune matière dans le catalogue" detail="Ajoutez les disciplines enseignées dans l’établissement."/> :
      <div className="table-wrap"><table><thead><tr><th>CODE</th><th>MATIÈRE</th>{can('SUBJECT_CATALOG_MANAGE') && <th>ACTIONS</th>}</tr></thead><tbody>
        {subjects.map(x => <tr key={x.id}><td><span className="status-pill status-info">{x.code}</span></td><td><b className="pedagogy-strong">{x.name}</b></td>
          {can('SUBJECT_CATALOG_MANAGE') && <td><div className="row-actions"><button className="btn btn-secondary btn-small" onClick={() => {setEditSubject(x);setModal('subject');}}>Modifier</button><button className="btn btn-danger btn-small" onClick={() => void action('/pedagogy/subjects/' + x.id + '/deactivate', 'Matière désactivée.')}>Désactiver</button></div></td>}</tr>)}
      </tbody></table></div>}
    </section>}

    {section === 'assignments' && <section className="panel table-panel">
      <div className="panel-heading"><div><h3>Affectations des enseignants</h3><p>Chaque affectation relie un enseignant, une classe et une matière.</p></div></div>
      {!assignments.length && !loading ? <Empty title="Aucune affectation" detail="Affectez les enseignants aux classes et disciplines de l’année."/> :
      <div className="table-wrap"><table><thead><tr><th>CLASSE</th><th>MATIÈRE</th><th>ENSEIGNANT</th><th>HEURES / SEMAINE</th><th>STATUT</th>{can('TEACHER_ASSIGNMENT_MANAGE') && <th>ACTIONS</th>}</tr></thead><tbody>
        {assignments.map(x => <tr key={x.id}><td>{x.className}</td><td>{x.subjectName}</td><td><b className="pedagogy-strong">{x.teacherName}</b></td><td>{x.weeklyHours ?? '—'}</td><td><span className={'status-pill ' + (x.active ? 'status-success' : 'status-neutral')}>{x.active ? 'Active' : 'Inactive'}</span></td>
          {can('TEACHER_ASSIGNMENT_MANAGE') && <td>{x.active && <button className="btn btn-danger btn-small" onClick={() => void action('/pedagogy/teacher-assignments/' + x.id + '/deactivate', 'Affectation désactivée.')}>Désactiver</button>}</td>}</tr>)}
      </tbody></table></div>}
    </section>}

    {section === 'coefficients' && <section className="panel table-panel">
      <div className="panel-heading"><div><h3>Coefficients par classe et matière</h3><p>Les coefficients deviennent immuables après utilisation dans les notes.</p></div></div>
      {!coefficients.length && !loading ? <Empty title="Aucun coefficient configuré" detail="Définissez les coefficients des disciplines pour chaque classe."/> :
      <div className="table-wrap"><table><thead><tr><th>CLASSE</th><th>CODE</th><th>MATIÈRE</th><th>COEFFICIENT</th><th>STATUT</th>{can('SUBJECT_COEFFICIENT_MANAGE') && <th>ACTIONS</th>}</tr></thead><tbody>
        {coefficients.map(x => <tr key={x.id}><td>{x.className}</td><td>{x.subjectCode}</td><td><b className="pedagogy-strong">{x.subjectName}</b></td><td>{x.coefficient}</td><td><span className={'status-pill ' + (x.active ? 'status-success' : 'status-neutral')}>{x.active ? 'Actif' : 'Inactif'}</span></td>
          {can('SUBJECT_COEFFICIENT_MANAGE') && <td><div className="row-actions">{x.active && <><button className="btn btn-secondary btn-small" onClick={() => {setEditCoefficient(x);setModal('coefficient');}}>Modifier</button><button className="btn btn-danger btn-small" onClick={() => void action('/pedagogy/subject-coefficients/' + x.id + '/deactivate', 'Coefficient désactivé.')}>Désactiver</button></>}</div></td>}</tr>)}
      </tbody></table></div>}
    </section>}

    {modal && <div className="modal-backdrop" role="presentation" onMouseDown={e => {if (e.target === e.currentTarget) closeModal();}}>
      <form className="modal-card pedagogy-modal" onSubmit={submit}>
        <div className="modal-head"><div><div className="eyebrow">CONFIGURATION PÉDAGOGIQUE</div><h2>{modal === 'class' ? 'Créer une classe' : modal === 'subject' ? (editSubject ? 'Modifier la matière' : 'Nouvelle matière') : modal === 'assignment' ? 'Nouvelle affectation' : 'Coefficient de matière'}</h2></div>
          <button type="button" className="icon-button" onClick={closeModal} aria-label="Fermer"><X size={18}/></button></div>
        {modal === 'class' && <>
          <label>Niveau<select name="classLevelId" required defaultValue=""><option value="" disabled>Choisir un niveau</option>{levels.map(x => <option key={x.id} value={x.id}>{x.label} ({x.code})</option>)}</select></label>
          <label>Série (facultative)<select name="seriesId" defaultValue=""><option value="">Aucune série</option>{series.map(x => <option key={x.id} value={x.id}>{x.code} · {x.label}</option>)}</select></label>
          <label>Nom de la classe<input name="name" required maxLength={100} placeholder="10e A, 11e TSE..." /></label>
          <label>Capacité maximale (facultative)<input name="capacity" type="number" min="1" max="32767" placeholder="Ex. 45" /></label>
        </>}
        {modal === 'subject' && <>
          <label>Code matière<input name="code" required maxLength={30} pattern="[A-Za-z0-9_-]+" defaultValue={editSubject?.code || ''} placeholder="MATH" /></label>
          <label>Intitulé<input name="name" required maxLength={120} defaultValue={editSubject?.name || ''} placeholder="Mathématiques" /></label>
        </>}
        {modal === 'assignment' && <>
          <p className="modal-description">Seuls les comptes actifs possédant le rôle Enseignant sont proposés.</p>
          <label>Classe<select name="schoolClassId" required defaultValue=""><option value="" disabled>Choisir une classe</option>{classes.map(x => <option key={x.id} value={x.id}>{x.classLevelLabel} {x.seriesCode ? '· ' + x.seriesCode : ''} · {x.name}</option>)}</select></label>
          <label>Matière<select name="subjectId" required defaultValue=""><option value="" disabled>Choisir une matière</option>{subjects.map(x => <option key={x.id} value={x.id}>{x.name} ({x.code})</option>)}</select></label>
          <label>Enseignant<select name="teacherUserId" required defaultValue=""><option value="" disabled>Choisir un enseignant</option>{teachers.map(x => <option key={x.id} value={x.id}>{x.lastName} {x.firstName} · {x.username}</option>)}</select></label>
          <label>Volume horaire hebdomadaire (facultatif)<input name="weeklyHours" type="number" min="0.5" max="99" step="0.5" placeholder="Ex. 4" /></label>
        </>}
        {modal === 'coefficient' && <>
          {!editCoefficient && <>
            <label>Classe<select name="schoolClassId" required defaultValue=""><option value="" disabled>Choisir une classe</option>{classes.map(x => <option key={x.id} value={x.id}>{x.classLevelLabel} · {x.name}</option>)}</select></label>
            <label>Matière<select name="subjectId" required defaultValue=""><option value="" disabled>Choisir une matière</option>{subjects.map(x => <option key={x.id} value={x.id}>{x.name} ({x.code})</option>)}</select></label>
          </>}
          {editCoefficient && <p className="modal-description">{editCoefficient.className} · {editCoefficient.subjectName}</p>}
          <label>Coefficient<input name="coefficient" type="number" required min="0.01" max="9999" step="0.01" defaultValue={editCoefficient?.coefficient ?? 1}/></label>
        </>}
        <div className="modal-actions"><button type="button" className="btn btn-secondary" onClick={closeModal}>Annuler</button>
          <button className="btn btn-primary" disabled={saving}>{saving ? <LoaderCircle className="spin" size={15}/> : <Check size={15}/>} Enregistrer</button></div>
      </form>
    </div>}
  </section>;
}

function Empty({ title, detail }: { title: string; detail: string }) {
  return <div className="empty-state"><div className="empty-icon"><GraduationCap size={20}/></div><b>{title}</b><p>{detail}</p></div>;
}
