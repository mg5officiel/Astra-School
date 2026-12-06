import { useCallback, useEffect, useMemo, useState, type FormEvent } from 'react';
import { api, dateLabel, type AcademicYear } from './lib/api';
import { Search, Plus, RefreshCw, UserRound, Users, GraduationCap, History, X, Check, LoaderCircle, CircleAlert, ArrowRightLeft, Archive, UserX, Pencil, Eye } from 'lucide-react';

type Props = { token: string; permissions: string[]; years: AcademicYear[]; yearId: string; onNotice: (message: string) => void };
type Student = { id:string; studentNumber:string; firstName:string; lastName:string; dateOfBirth:string|null; placeOfBirth:string|null; gender:string|null; nationality:string; address:string|null; phone:string|null; email:string|null; status:string };
type Enrollment = { id:string; studentId:string; studentNumber:string; firstName:string; lastName:string; academicYearId:string; academicYearLabel:string; schoolClassId:string; className:string; studentStatus:string; enrollmentDate:string; enrollmentNumber:string; enrollmentStatus:string; previousSchool:string|null };
type ClassOption = { id:string; academicYearId:string; name:string; classLevelCode:string; classLevelLabel:string; displayOrder:number; seriesCode:string|null; seriesLabel:string|null; capacity:number|null; activeEnrollmentCount:number };
type Guardian = { id:string; firstName:string; lastName:string; relationship:string; phone:string; email:string|null; address:string|null; profession:string|null; primary:boolean; receivesNotifications:boolean };
type History = { studentId:string; studentNumber:string; firstName:string; lastName:string; enrollments:{ enrollmentId:string; academicYearLabel:string; className:string; studentStatus:string; enrollmentStatus:string; enrollmentDate:string; enrollmentNumber:string; previousSchool:string|null; classChanges:{fromClass:string;toClass:string;reason:string;changedBy:string;changedAt:string}[] }[] };
type Lifecycle = { id:string; academicYear:string|null; eventType:string; reason:string; destinationSchool:string|null; effectiveDate:string|null; recordedBy:string; recordedAt:string };
type RepeatHistory = {
  reviewed:boolean; reviewNote:string|null; reviewedBy:string|null; reviewedAt:string|null;
  entries:{id:string;classLevelId:string;classLevelCode:string;classLevelLabel:string;schoolYearLabel:string;previousSchool:string;notes:string|null;recordedBy:string;recordedAt:string;voided:boolean;voidReason:string|null;voidedBy:string|null;voidedAt:string|null}[];
  classLevels:{id:string;code:string;label:string;displayOrder:number}[];
};
const field = (v: string|null|undefined) => v || '—';

export default function StudentManagement({ token, permissions, years, yearId, onNotice }: Props) {
  const can = (p:string) => permissions.includes(p);
  const [students,setStudents]=useState<Student[]>([]);
  const [enrollments,setEnrollments]=useState<Enrollment[]>([]);
  const [classes,setClasses]=useState<ClassOption[]>([]);
  const [search,setSearch]=useState('');
  const [loading,setLoading]=useState(false);
  const [error,setError]=useState('');
  const [modal,setModal]=useState<'create'|'edit'|'enroll'|'progress'|'transfer'|'departure'|'archive'|'guardian'|'repeat'|null>(null);
  const [selected,setSelected]=useState<Student|null>(null);
  const [selectedEnrollment,setSelectedEnrollment]=useState<Enrollment|null>(null);
  const [guardians,setGuardians]=useState<Guardian[]>([]);
  const [history,setHistory]=useState<History|null>(null);
  const [events,setEvents]=useState<Lifecycle[]>([]);
  const [repeatHistory,setRepeatHistory]=useState<RepeatHistory|null>(null);
  const [repeatReviewNote,setRepeatReviewNote]=useState('');
  const [detailLoading,setDetailLoading]=useState(false);
  const [targetYearId,setTargetYearId]=useState('');
  const [saving,setSaving]=useState(false);

  const load = useCallback(async () => {
    setLoading(true); setError('');
    try {
      const [ss,ee]=await Promise.all([
        api<Student[]>(`/students${search.trim()? `?search=${encodeURIComponent(search.trim())}` : ''}`,token),
        api<Enrollment[]>('/enrollments',token)
      ]);
      setStudents(ss); setEnrollments(ee);
    } catch(e) { setError(e instanceof Error?e.message:'Impossible de charger les dossiers élèves.'); }
    finally { setLoading(false); }
  },[token,search]);
  useEffect(()=>{void load();},[load]);

  const visibleStudents=useMemo(()=>{
    const q=search.trim().toLocaleLowerCase('fr');
    if(!q)return students;
    return students.filter(s=>[s.studentNumber,s.firstName,s.lastName,s.phone].some(v=>(v??'').toLocaleLowerCase('fr').includes(q)));
  },[students,search]);
  const yearEnrollments=useMemo(()=>enrollments.filter(e=>e.academicYearId===yearId),[enrollments,yearId]);
  const activeStudents=students.filter(s=>s.status==='ACTIVE').length;

  async function openDetail(student:Student) {
    setSelected(student); setModal(null); setDetailLoading(true); setError('');
    try {
      const [g,h,l,rh]=await Promise.all([
        api<Guardian[]>(`/students/${student.id}/guardians`,token),
        api<History>(`/students/${student.id}/academic-history`,token),
        api<Lifecycle[]>(`/students/${student.id}/lifecycle-events`,token),
        api<RepeatHistory>(`/students/${student.id}/repeat-history`,token)
      ]);
      setGuardians(g);setHistory(h);setEvents(l);setRepeatHistory(rh);setRepeatReviewNote(rh.reviewNote??'');
    } catch(e){setError(e instanceof Error?e.message:'Impossible de charger le dossier complet.');}
    finally{setDetailLoading(false);}
  }
  async function loadClasses(academicYearId:string) {
    if(!academicYearId){setClasses([]);return;}
    try{setClasses(await api<ClassOption[]>(`/school-classes?academicYearId=${academicYearId}`,token));}
    catch(e){setError(e instanceof Error?e.message:'Impossible de charger les classes.');}
  }
  function startEnrollment(student:Student) { setSelected(student);setTargetYearId(yearId);void loadClasses(yearId);setModal('enroll'); }
  function startProgression(enrollment:Enrollment) {
    setSelectedEnrollment(enrollment);setSelected(students.find(s=>s.id===enrollment.studentId)??null);
    const next=years.find(y=>y.status==='OPEN'&&y.id!==enrollment.academicYearId);
    setTargetYearId(next?.id??'');if(next)void loadClasses(next.id);setModal('progress');
  }
  async function submitStudent(event:FormEvent<HTMLFormElement>) {
    event.preventDefault();if(!selected&&modal==='edit')return;
    const d=new FormData(event.currentTarget);
    const payload={firstName:d.get('firstName'),lastName:d.get('lastName'),dateOfBirth:d.get('dateOfBirth')||null,placeOfBirth:d.get('placeOfBirth')||null,gender:d.get('gender')||null,nationality:d.get('nationality')||'Malienne',address:d.get('address')||null,phone:d.get('phone')||null,email:d.get('email')||null};
    setSaving(true);setError('');
    try{
      if(modal==='edit'&&selected)await api(`/students/${selected.id}`,token,{method:'PUT',body:JSON.stringify(payload)});
      else await api('/students',token,{method:'POST',body:JSON.stringify(payload)});
      setModal(null);onNotice(modal==='edit'?'Dossier élève mis à jour.':'Dossier élève créé.');await load();
    }catch(e){setError(e instanceof Error?e.message:'Enregistrement impossible.');}finally{setSaving(false);}
  }
  async function submitEnrollment(event:FormEvent<HTMLFormElement>,progression=false) {
    event.preventDefault();if(!selected)return;
    const d=new FormData(event.currentTarget);const targetClass=String(d.get('schoolClassId')||'');
    const enrollmentNumber=String(d.get('enrollmentNumber')||'').trim();
    setSaving(true);setError('');
    try{
      if(progression&&selectedEnrollment){
        await api(`/enrollments/${selectedEnrollment.id}/progression`,token,{method:'POST',body:JSON.stringify({targetAcademicYearId:targetYearId,targetClassId:targetClass,enrollmentNumber,enrollmentDate:d.get('enrollmentDate')||null})});
      }else{
        await api('/enrollments',token,{method:'POST',body:JSON.stringify({studentId:selected.id,academicYearId:targetYearId,schoolClassId:targetClass,studentStatus:d.get('studentStatus'),enrollmentNumber,enrollmentDate:d.get('enrollmentDate')||null,previousSchool:d.get('previousSchool')||null})});
      }
      setModal(null);onNotice(progression?'Passage annuel enregistré.':'Inscription enregistrée.');await load();
    }catch(e){setError(e instanceof Error?e.message:'Opération impossible.');}finally{setSaving(false);}
  }
  async function submitRepeatHistory(event:FormEvent<HTMLFormElement>) {
    event.preventDefault();if(!selected)return;const d=new FormData(event.currentTarget);
    setSaving(true);setError('');
    try{
      await api(`/students/${selected.id}/repeat-history`,token,{method:'POST',body:JSON.stringify({
        classLevelId:d.get('classLevelId'),schoolYearLabel:d.get('schoolYearLabel'),
        previousSchool:d.get('previousSchool'),notes:d.get('notes')||null
      })});
      setModal(null);onNotice('Redoublement antérieur ajouté au dossier. La vérification doit être renouvelée.');await openDetail(selected);
    }catch(e){setError(e instanceof Error?e.message:'Ajout du redoublement impossible.');}finally{setSaving(false);}
  }
  async function verifyRepeatHistory(reviewed:boolean) {
    if(!selected||!repeatReviewNote.trim())return;
    setSaving(true);setError('');
    try{
      await api(`/students/${selected.id}/repeat-history/review`,token,{method:'PUT',body:JSON.stringify({reviewed,note:repeatReviewNote.trim()})});
      onNotice(reviewed?'Historique des redoublements vérifié.':'Vérification de l’historique rouverte.');
      await openDetail(selected);
    }catch(e){setError(e instanceof Error?e.message:'Vérification impossible.');}finally{setSaving(false);}
  }
  async function voidRepeatHistory(historyId:string) {
    if(!selected)return;const reason=window.prompt('Motif obligatoire de l’annulation de cette entrée :');
    if(!reason?.trim())return;
    setSaving(true);setError('');
    try{
      await api(`/students/${selected.id}/repeat-history/${historyId}/void`,token,{method:'POST',body:JSON.stringify({reason:reason.trim()})});
      onNotice('Entrée d’historique annulée ; une nouvelle vérification est requise.');await openDetail(selected);
    }catch(e){setError(e instanceof Error?e.message:'Annulation impossible.');}finally{setSaving(false);}
  }

  async function submitGuardian(event:FormEvent<HTMLFormElement>) {
    event.preventDefault();if(!selected)return;const d=new FormData(event.currentTarget);
    setSaving(true);setError('');
    try{
      await api(`/students/${selected.id}/guardians`,token,{method:'POST',body:JSON.stringify({firstName:d.get('firstName'),lastName:d.get('lastName'),relationship:d.get('relationship'),phone:d.get('phone'),email:d.get('email')||null,address:d.get('address')||null,profession:d.get('profession')||null,primary:d.get('primary')==='on',receivesNotifications:d.get('receivesNotifications')==='on'})});
      setModal(null);onNotice('Responsable légal ajouté au dossier.');await openDetail(selected);
    }catch(e){setError(e instanceof Error?e.message:'Ajout du responsable impossible.');}finally{setSaving(false);}
  }
  async function submitAction(event:FormEvent<HTMLFormElement>) {
    event.preventDefault();const d=new FormData(event.currentTarget);if(!selected)return;
    setSaving(true);setError('');
    try{
      if(modal==='transfer'&&selectedEnrollment)await api(`/enrollments/${selectedEnrollment.id}/transfer`,token,{method:'POST',body:JSON.stringify({targetClassId:d.get('schoolClassId'),reason:d.get('reason')})});
      if(modal==='departure')await api(`/students/${selected.id}/departure`,token,{method:'POST',body:JSON.stringify({type:d.get('type'),reason:d.get('reason'),destinationSchool:d.get('destinationSchool')||null,effectiveDate:d.get('effectiveDate')||null})});
      if(modal==='archive')await api(`/students/${selected.id}/archive`,token,{method:'POST',body:JSON.stringify({reason:d.get('reason')})});
      setModal(null);onNotice('Opération enregistrée avec traçabilité.');await load();await openDetail(selected);
    }catch(e){setError(e instanceof Error?e.message:'Opération impossible.');}finally{setSaving(false);}
  }
  async function cancelEnrollment(enrollment:Enrollment) {
    const reason=window.prompt('Motif obligatoire de l’annulation de cette inscription :');
    if(!reason?.trim())return;
    try{await api(`/enrollments/${enrollment.id}/cancel`,token,{method:'POST',body:JSON.stringify({reason:reason.trim()})});onNotice('Inscription annulée.');await load();}
    catch(e){setError(e instanceof Error?e.message:'Annulation impossible.');}
  }

  return <section className="students-page">
    <div className="welcome-row"><div><div className="eyebrow">DOSSIERS ET PARCOURS SCOLAIRES</div><h2>Gestion des élèves</h2><p>Matricules, inscriptions annuelles, responsables légaux et historique.</p></div><div className="heading-actions"><button className="btn btn-secondary" onClick={()=>void load()}><RefreshCw size={15}/> Actualiser</button>{can('STUDENT_CREATE')&&<button className="btn btn-primary" onClick={()=>{setSelected(null);setModal('create');}}><Plus size={16}/> Nouvel élève</button>}</div></div>
    {error&&<div className="alert alert-error page-alert"><CircleAlert size={16}/><span>{error}</span><button onClick={()=>setError('')}><X size={15}/></button></div>}
    <div className="stats-grid students-stats">
      <article className="stat-card"><div className="stat-icon blue"><UserRound size={18}/></div><div className="stat-label">Dossiers enregistrés</div><div className="stat-value">{students.length}</div><div className="stat-hint">Matricules conservés dans le temps</div></article>
      <article className="stat-card"><div className="stat-icon green"><Users size={18}/></div><div className="stat-label">Dossiers actifs</div><div className="stat-value">{activeStudents}</div><div className="stat-hint">Élèves non transférés et non archivés</div></article>
      <article className="stat-card"><div className="stat-icon violet"><GraduationCap size={18}/></div><div className="stat-label">Inscriptions de l’année</div><div className="stat-value">{yearEnrollments.filter(e=>e.enrollmentStatus==='ACTIVE').length}</div><div className="stat-hint">{years.find(y=>y.id===yearId)?.label??'Année sélectionnée'}</div></article>
      <article className="stat-card"><div className="stat-icon orange"><History size={18}/></div><div className="stat-label">Admissions non régulières</div><div className="stat-value">{yearEnrollments.filter(e=>e.studentStatus==='NON_REGULIER'&&e.enrollmentStatus==='ACTIVE').length}</div><div className="stat-hint">Scolarité applicable selon le statut</div></article>
    </div>
    <div className="panel table-panel">
      <div className="panel-heading panel-heading-wrap"><div><h3>Répertoire des élèves</h3><p>Recherche par matricule, nom, prénom ou téléphone</p></div><div className="search-box"><Search size={16}/><input value={search} onChange={e=>setSearch(e.target.value)} placeholder="Rechercher un élève…"/></div></div>
      {loading&&<div className="loading-line"><LoaderCircle className="spin" size={16}/> Chargement des dossiers…</div>}
      <div className="table-wrap"><table><thead><tr><th>ÉLÈVE</th><th>MATRICULE</th><th>DATE DE NAISSANCE</th><th>TÉLÉPHONE</th><th>STATUT</th><th>INSCRIPTION ({years.find(y=>y.id===yearId)?.label??'année'})</th><th>ACTIONS</th></tr></thead><tbody>
        {visibleStudents.map(s=>{const e=yearEnrollments.find(x=>x.studentId===s.id&&x.enrollmentStatus==='ACTIVE');return <tr key={s.id}><td><div className="table-person"><div className="student-avatar">{s.firstName.slice(0,1)}{s.lastName.slice(0,1)}</div><div><b>{s.lastName} {s.firstName}</b><small>{field(s.placeOfBirth)}</small></div></div></td><td><b>{s.studentNumber}</b></td><td>{dateLabel(s.dateOfBirth)}</td><td>{field(s.phone)}</td><td><span className={`status-pill ${s.status==='ACTIVE'?'status-success':s.status==='ARCHIVED'?'status-neutral':'status-warning'}`}>{s.status==='ACTIVE'?'Actif':s.status==='ARCHIVED'?'Archivé':s.status==='TRANSFERRED'?'Transféré':'Retiré'}</span></td><td>{e?<><b>{e.className}</b><small className="table-sub">{e.studentStatus==='REGULIER'?'Régulier':'Non régulier'}</small></>:'—'}</td><td><div className="row-actions"><button className="icon-action" title="Ouvrir le dossier" onClick={()=>void openDetail(s)}><Eye size={16}/></button>{can('STUDENT_UPDATE')&&<button className="icon-action" title="Modifier" onClick={()=>{setSelected(s);setModal('edit');}}><Pencil size={15}/></button>}{can('ENROLLMENT_MANAGE')&&s.status==='ACTIVE'&&!e&&<button className="btn btn-small btn-secondary" onClick={()=>startEnrollment(s)}>Inscrire</button>}</div></td></tr>})}
      </tbody></table>{!loading&&visibleStudents.length===0&&<div className="empty-state"><div className="empty-icon"><UserRound size={22}/></div><b>{search?'Aucun résultat':'Aucun élève enregistré'}</b><p>{search?'Modifiez les termes de recherche.':'Créez un dossier élève pour commencer les admissions.'}</p></div>}</div>
    </div>

    {selected&& !modal && <div className="modal-backdrop" role="presentation" onMouseDown={e=>{if(e.target===e.currentTarget)setSelected(null);}}><div className="modal-card student-detail-modal"><div className="modal-head"><div><span className="eyebrow">DOSSIER INDIVIDUEL · {selected.studentNumber}</span><h2>{selected.lastName} {selected.firstName}</h2></div><button className="icon-button" onClick={()=>setSelected(null)}><X size={18}/></button></div>
      {detailLoading?<div className="loading-line"><LoaderCircle className="spin" size={16}/> Chargement du dossier…</div>:<>
      <div className="student-detail-grid"><div><small>Naissance</small><b>{dateLabel(selected.dateOfBirth)} · {field(selected.placeOfBirth)}</b></div><div><small>Genre / nationalité</small><b>{field(selected.gender)} · {field(selected.nationality)}</b></div><div><small>Téléphone</small><b>{field(selected.phone)}</b></div><div><small>E-mail</small><b>{field(selected.email)}</b></div><div><small>Adresse</small><b>{field(selected.address)}</b></div><div><small>État du dossier</small><b>{selected.status}</b></div></div>
      <div className="student-section-head"><div><h3>Responsables légaux</h3><p>Liens et coordonnées associés à cet élève</p></div>{can('STUDENT_UPDATE')&&selected.status==='ACTIVE'&&<button className="btn btn-secondary btn-small" onClick={()=>setModal('guardian')}><Plus size={14}/> Ajouter</button>}</div>
      {guardians.length===0?<p className="muted-line">Aucun responsable légal renseigné.</p>:guardians.map(g=><div className="guardian-row" key={g.id}><div><b>{g.lastName} {g.firstName}</b><small>{g.relationship} · {g.phone}{g.primary?' · Responsable principal':''}</small></div><span className="status-pill status-info">{g.receivesNotifications?'Notifications':'Sans notifications'}</span></div>)}
      <div className="student-section-head"><div><h3>Parcours scolaire</h3><p>Inscriptions conservées année par année</p></div></div>
      {!history?.enrollments.length?<p className="muted-line">Aucune inscription historique.</p>:history.enrollments.map(h=><div className="history-row" key={h.enrollmentId}><div><b>{h.academicYearLabel} · {h.className}</b><small>{h.enrollmentNumber} · {h.studentStatus==='REGULIER'?'Régulier':'Non régulier'} · {h.enrollmentStatus}</small>{h.classChanges.map((c,i)=><small key={i}>Changement : {c.fromClass} → {c.toClass} · {c.reason}</small>)}</div><div className="row-actions">{can('ENROLLMENT_MANAGE')&&h.enrollmentStatus==='ACTIVE'&&<button className="btn btn-small btn-secondary" onClick={()=>{const e=enrollments.find(x=>x.id===h.enrollmentId);if(e){setSelectedEnrollment(e);setTargetYearId(e.academicYearId);void loadClasses(e.academicYearId);setModal('transfer');}}}><ArrowRightLeft size={13}/> Transférer</button>}{can('ENROLLMENT_MANAGE')&&h.enrollmentStatus==='ACTIVE'&&<button className="btn btn-small btn-secondary" onClick={()=>{const e=enrollments.find(x=>x.id===h.enrollmentId);if(e)void cancelEnrollment(e);}}>Annuler</button>}{can('ENROLLMENT_MANAGE')&&h.enrollmentStatus==='ACTIVE'&&years.find(y=>y.id===enrollments.find(e=>e.id===h.enrollmentId)?.academicYearId)?.status==='CLOSED'&&<button className="btn btn-small btn-primary" onClick={()=>{const e=enrollments.find(x=>x.id===h.enrollmentId);if(e)startProgression(e);}}>Passage annuel</button>}</div></div>)}
      <div className="student-section-head"><div><h3>Historique des redoublements antérieurs</h3><p>Redoublements effectués dans les établissements précédents, avant l’arrivée dans Astra-School</p></div>{can('STUDENT_REPEAT_HISTORY_MANAGE')&&selected.status==='ACTIVE'&&<button className="btn btn-secondary btn-small" onClick={()=>setModal('repeat')}><Plus size={14}/> Ajouter</button>}</div>
      <div className="history-row"><div><b>Vérification du dossier</b><small>{repeatHistory?.reviewed?'Historique vérifié':'Historique non vérifié'}</small>{repeatHistory?.reviewed&&<small>{repeatHistory.reviewedBy} · {dateLabel(repeatHistory.reviewedAt?.slice(0,10)??null)} · {repeatHistory.reviewNote}</small>}</div><span className={`status-pill ${repeatHistory?.reviewed?'status-success':'status-warning'}`}>{repeatHistory?.reviewed?'Vérifié':'À vérifier'}</span></div>
      {!repeatHistory?.entries.length?<p className="muted-line">Aucun redoublement antérieur déclaré. Vérifiez tout de même les bulletins et certificats de l’établissement précédent avant de confirmer.</p>:repeatHistory.entries.map(entry=><div className="history-row" key={entry.id}><div><b>{entry.classLevelLabel} · {entry.schoolYearLabel}</b><small>{entry.previousSchool} · Saisi par {entry.recordedBy}</small>{entry.notes&&<small>{entry.notes}</small>}{entry.voided&&<small>Annulé : {entry.voidReason}</small>}</div><div className="row-actions">{!entry.voided&&can('STUDENT_REPEAT_HISTORY_MANAGE')&&<button className="btn btn-small btn-secondary" onClick={()=>void voidRepeatHistory(entry.id)}>Annuler l’entrée</button>}</div></div>)}
      {can('STUDENT_REPEAT_HISTORY_MANAGE')&&selected.status==='ACTIVE'&&<div className="council-proposal repeat-policy-form"><label>Note de vérification (obligatoire)<textarea rows={2} value={repeatReviewNote} onChange={e=>setRepeatReviewNote(e.target.value)} placeholder="Ex. : bulletins antérieurs consultés, nombre de redoublements confirmé…"/></label><div className="row-actions"><button className="btn btn-primary btn-small" disabled={saving||!repeatReviewNote.trim()} onClick={()=>void verifyRepeatHistory(true)}>Confirmer l’historique vérifié</button>{repeatHistory?.reviewed&&<button className="btn btn-secondary btn-small" disabled={saving||!repeatReviewNote.trim()} onClick={()=>void verifyRepeatHistory(false)}>Rouvrir la vérification</button>}</div></div>}
      <div className="student-section-head"><div><h3>Départs et archivage</h3><p>Événements administratifs et motifs enregistrés</p></div><div className="row-actions">{can('ENROLLMENT_MANAGE')&&selected.status==='ACTIVE'&&<button className="btn btn-small btn-secondary" onClick={()=>setModal('departure')}><UserX size={13}/> Départ</button>}{can('STUDENT_ARCHIVE')&&selected.status==='ACTIVE'&&<button className="btn btn-small btn-secondary" onClick={()=>setModal('archive')}><Archive size={13}/> Archiver</button>}</div></div>
      {events.map(ev=><div className="history-row" key={ev.id}><div><b>{ev.eventType==='EXTERNAL_TRANSFER'?'Transfert externe':ev.eventType==='WITHDRAWAL'?'Retrait définitif':'Archivage'}</b><small>{ev.reason} · {dateLabel(ev.effectiveDate)} · {ev.recordedBy}</small>{ev.destinationSchool&&<small>Destination : {ev.destinationSchool}</small>}</div></div>)}
      </>}
      <div className="modal-actions"><button className="btn btn-secondary" onClick={()=>setSelected(null)}>Fermer</button></div>
    </div></div>}

    {modal&&<div className="modal-backdrop" role="presentation"><form className="modal-card student-form-modal" onSubmit={modal==='create'||modal==='edit'?submitStudent:modal==='enroll'?e=>void submitEnrollment(e):modal==='progress'?e=>void submitEnrollment(e,true):modal==='guardian'?submitGuardian:modal==='repeat'?submitRepeatHistory:submitAction}>
      <div className="modal-head"><div><span className="eyebrow">GESTION DES ÉLÈVES</span><h2>{({create:'Nouveau dossier élève',edit:'Modifier le dossier',enroll:'Nouvelle admission',progress:'Passage en classe supérieure',transfer:'Transfert de classe',departure:'Départ définitif',archive:'Archiver le dossier',guardian:'Ajouter un responsable légal',repeat:'Ajouter un redoublement antérieur'} as const)[modal]}</h2></div><button type="button" className="icon-button" onClick={()=>setModal(null)}><X size={18}/></button></div>
      {(modal==='create'||modal==='edit')&&<><div className="form-grid"><label>Prénom<input name="firstName" required defaultValue={modal==='edit'?selected?.firstName:''}/></label><label>Nom<input name="lastName" required defaultValue={modal==='edit'?selected?.lastName:''}/></label><label>Date de naissance<input name="dateOfBirth" type="date" defaultValue={modal==='edit'?selected?.dateOfBirth??'':''}/></label><label>Lieu de naissance<input name="placeOfBirth" defaultValue={modal==='edit'?selected?.placeOfBirth??'':''}/></label><label>Genre<select name="gender" defaultValue={modal==='edit'?selected?.gender??'':''}><option value="">Non précisé</option><option value="M">Masculin</option><option value="F">Féminin</option><option value="OTHER">Autre</option></select></label><label>Nationalité<input name="nationality" defaultValue={modal==='edit'?selected?.nationality??'Malienne':'Malienne'}/></label><label>Téléphone<input name="phone" defaultValue={modal==='edit'?selected?.phone??'':''}/></label><label>E-mail<input name="email" type="email" defaultValue={modal==='edit'?selected?.email??'':''}/></label><label className="span-two">Adresse<textarea name="address" defaultValue={modal==='edit'?selected?.address??'':''}/></label></div><p className="modal-description">Le matricule est généré automatiquement par le serveur et ne peut pas être modifié.</p></>}
      {(modal==='enroll'||modal==='progress')&&<><p className="modal-description">{selected?.studentNumber} · {selected?.lastName} {selected?.firstName}. {modal==='progress'?'La décision annuelle doit déjà être approuvée par le conseil.':'Une admission initiale ordinaire se fait uniquement en 10e. Pour un élève venant d’un autre établissement, renseignez son établissement précédent.'}</p><label>Année scolaire<select value={targetYearId} onChange={e=>{setTargetYearId(e.target.value);void loadClasses(e.target.value);}} required>{years.filter(y=>modal==='progress'?y.status==='OPEN':y.status==='OPEN').map(y=><option key={y.id} value={y.id}>{y.label}</option>)}</select></label><label>Classe<select name="schoolClassId" required><option value="">Choisir une classe</option>{classes.map(c=><option key={c.id} value={c.id}>{c.classLevelLabel}{c.seriesLabel?' · '+c.seriesLabel:''} · {c.name} ({c.activeEnrollmentCount}{c.capacity!==null?'/'+c.capacity:' inscrits'})</option>)}</select></label><label>Numéro d’inscription<input name="enrollmentNumber" required maxLength={50} placeholder="INS-2026-0001"/></label><label>Date d’inscription<input name="enrollmentDate" type="date"/></label>{modal==='enroll'&&<><label>Statut de l’élève<select name="studentStatus"><option value="REGULIER">Régulier</option><option value="NON_REGULIER">Non régulier</option></select></label><label>Établissement précédent (obligatoire pour une admission en 11e ou 12e)<input name="previousSchool" maxLength={180}/></label></>}</>}
      {modal==='repeat'&&<div className="form-grid"><label>Niveau redoublé<select name="classLevelId" required><option value="">Choisir le niveau</option>{repeatHistory?.classLevels.map(level=><option key={level.id} value={level.id}>{level.label}</option>)}</select></label><label>Année scolaire du redoublement<input name="schoolYearLabel" required maxLength={30} placeholder="2023-2024"/></label><label className="span-two">Établissement précédent<input name="previousSchool" required maxLength={180}/></label><label className="span-two">Précisions / référence du justificatif<textarea name="notes" maxLength={1000}/></label><p className="modal-description span-two">Une entrée ajoutée rouvre automatiquement la vérification. Les redoublements annulés restent visibles dans l’historique d’audit.</p></div>}
      {modal==='guardian'&&<div className="form-grid"><label>Prénom<input name="firstName" required/></label><label>Nom<input name="lastName" required/></label><label>Lien de parenté<input name="relationship" required placeholder="Père, mère, tuteur…"/></label><label>Téléphone<input name="phone" required/></label><label>E-mail<input name="email" type="email"/></label><label>Profession<input name="profession"/></label><label className="span-two">Adresse<input name="address"/></label><label className="check-label"><input type="checkbox" name="primary"/> Responsable principal</label><label className="check-label"><input type="checkbox" name="receivesNotifications" defaultChecked/> Reçoit les notifications</label></div>}
      {modal==='transfer'&&<><label>Classe de destination<select name="schoolClassId" required><option value="">Choisir une classe</option>{classes.map(c=><option key={c.id} value={c.id}>{c.classLevelLabel} · {c.name} ({c.activeEnrollmentCount}{c.capacity!==null?'/'+c.capacity:''})</option>)}</select></label><label>Motif du transfert<textarea name="reason" required minLength={3}/></label></>}
      {modal==='departure'&&<><label>Type de départ<select name="type"><option value="EXTERNAL_TRANSFER">Transfert vers un autre établissement</option><option value="WITHDRAWAL">Retrait définitif</option></select></label><label>Motif obligatoire<textarea name="reason" required minLength={3}/></label><label>Établissement de destination (transfert externe)<input name="destinationSchool"/></label><label>Date d’effet<input name="effectiveDate" type="date"/></label></>}
      {modal==='archive'&&<><div className="alert alert-warning">L’archivage est réservé au Proviseur et à l’Administrateur. Le dossier ne doit avoir aucune inscription active.</div><label>Motif d’archivage<textarea name="reason" required minLength={3}/></label></>}
      <div className="modal-actions"><button type="button" className="btn btn-secondary" onClick={()=>setModal(null)}>Annuler</button><button className="btn btn-primary" disabled={saving}>{saving?<LoaderCircle className="spin" size={16}/>:<Check size={16}/>} Enregistrer</button></div>
    </form></div>}
  </section>;
}
