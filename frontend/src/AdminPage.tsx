import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Building2, CalendarDays, Check, CircleAlert, LoaderCircle, Plus, RefreshCw, Save, Shield, UserCog, UserPlus, X } from 'lucide-react';
import { api, dateLabel, type AcademicYear } from './lib/api';

type Props = { token: string; permissions: string[]; onNotice: (message: string) => void };
type Section = 'establishment' | 'years' | 'users';
type Profile = { name: string; slogan: string | null; logoPath: string | null; address: string | null; phone: string | null; email: string | null; academyName: string | null; capName: string | null; country: string; additionalInformation: Record<string, unknown> };
type Role = { code: string; label: string; permissionCount: number };
type User = { id: string; username: string; firstName: string; lastName: string; email: string | null; phone: string | null; enabled: boolean; mustChangePassword: boolean; roles: string[]; createdAt: string };

const emptyProfile: Profile = { name: '', slogan: '', logoPath: '', address: '', phone: '', email: '', academyName: '', capName: '', country: 'Mali', additionalInformation: {} };
const statusLabel = (status: string) => ({ PLANNED: 'Planifiée', OPEN: 'Ouverte', CLOSED: 'Clôturée' }[status] ?? status);

export default function AdminPage({ token, permissions, onNotice }: Props) {
  const can = (p: string) => permissions.includes(p);
  const canReadProfile = can('ESTABLISHMENT_READ') || can('ESTABLISHMENT_UPDATE');
  const canUpdateProfile = can('ESTABLISHMENT_UPDATE');
  const canReadYears = can('ACADEMIC_YEAR_READ') || can('ACADEMIC_YEAR_MANAGE');
  const canManageYears = can('ACADEMIC_YEAR_MANAGE');
  const canReadUsers = can('USER_READ');
  const canCreateUsers = can('USER_CREATE');
  const canUpdateUsers = can('USER_UPDATE');
  const canDisableUsers = can('USER_DISABLE');
  const canAssignRoles = can('ROLE_ASSIGN');
  const firstSection: Section = canReadProfile ? 'establishment' : canReadYears ? 'years' : 'users';
  const [section, setSection] = useState<Section>(firstSection);
  const [profile, setProfile] = useState<Profile>(emptyProfile);
  const [years, setYears] = useState<AcademicYear[]>([]);
  const [users, setUsers] = useState<User[]>([]);
  const [roles, setRoles] = useState<Role[]>([]);
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const [showYearForm, setShowYearForm] = useState(false);
  const [showUserForm, setShowUserForm] = useState(false);
  const [roleTarget, setRoleTarget] = useState<User | null>(null);
  const [roleSelection, setRoleSelection] = useState<string[]>([]);

  const load = useCallback(async () => {
    setLoading(true); setError('');
    try {
      const jobs: Promise<unknown>[] = [];
      if (canReadProfile) jobs.push(api<Profile>('/establishment', token).then(setProfile));
      if (canReadYears) jobs.push(api<AcademicYear[]>('/academic-years', token).then(setYears));
      if (canReadUsers) {
        jobs.push(api<User[]>('/admin/users', token).then(setUsers));
        jobs.push(api<Role[]>('/admin/roles', token).then(setRoles));
      }
      await Promise.all(jobs);
    } catch (e) { setError(e instanceof Error ? e.message : 'Chargement de l’administration impossible.'); }
    finally { setLoading(false); }
  }, [token, canReadProfile, canReadYears, canReadUsers]);

  useEffect(() => { void load(); }, [load]);

  async function saveProfile(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); const data = new FormData(event.currentTarget); setSaving(true); setError('');
    const body = {
      name: data.get('name'), slogan: data.get('slogan'), logoPath: data.get('logoPath'),
      address: data.get('address'), phone: data.get('phone'), email: data.get('email'),
      academyName: data.get('academyName'), capName: data.get('capName'),
      country: data.get('country'), additionalInformation: profile.additionalInformation ?? {},
    };
    try {
      const updated = await api<Profile>('/establishment', token, { method: 'PUT', body: JSON.stringify(body) });
      setProfile(updated); onNotice('Profil de l’établissement enregistré.');
    } catch (e) { setError(e instanceof Error ? e.message : 'Enregistrement du profil impossible.'); }
    finally { setSaving(false); }
  }

  async function createYear(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); const data = new FormData(event.currentTarget); setSaving(true); setError('');
    try {
      await api('/academic-years', token, { method: 'POST', body: JSON.stringify({
        label: data.get('label'), startDate: data.get('startDate'), endDate: data.get('endDate'),
      }) });
      setShowYearForm(false); onNotice('Année scolaire créée au statut planifié.'); await load();
    } catch (e) { setError(e instanceof Error ? e.message : 'Création de l’année impossible.'); }
    finally { setSaving(false); }
  }

  async function changeYearStatus(year: AcademicYear, status: 'OPEN' | 'CLOSED') {
    const message = status === 'OPEN'
      ? 'Ouvrir cette année scolaire ? Une seule année peut être ouverte à la fois.'
      : 'Clôturer définitivement cette année ? Les opérations ordinaires ne pourront plus être effectuées.';
    if (!window.confirm(message)) return;
    setError('');
    try {
      await api('/academic-years/' + year.id + '/status', token, { method: 'PATCH', body: JSON.stringify({ status }) });
      onNotice(status === 'OPEN' ? 'Année scolaire ouverte.' : 'Année scolaire clôturée.'); await load();
    } catch (e) { setError(e instanceof Error ? e.message : 'Changement de statut impossible.'); }
  }

  async function createUser(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); const data = new FormData(event.currentTarget); setSaving(true); setError('');
    const selectedRoles = data.getAll('roles').map(String);
    if (!selectedRoles.length) { setError('Attribuez au moins un rôle au nouveau compte.'); return; }
    try {
      await api('/admin/users', token, { method: 'POST', body: JSON.stringify({
        username: data.get('username'), temporaryPassword: data.get('temporaryPassword'),
        firstName: data.get('firstName'), lastName: data.get('lastName'),
        email: data.get('email') || null, phone: data.get('phone') || null, roles: selectedRoles,
      }) });
      setShowUserForm(false); onNotice('Compte utilisateur créé. Le changement du mot de passe sera exigé à sa première connexion.'); await load();
    } catch (e) { setError(e instanceof Error ? e.message : 'Création du compte impossible.'); }
    finally { setSaving(false); }
  }

  async function updateUser(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); if (!roleTarget) return;
    const data = new FormData(event.currentTarget);
    if (canAssignRoles && !roleSelection.length) { setError('Un compte doit conserver au moins un rôle.'); return; }
    setSaving(true); setError('');
    try {
      if (canUpdateUsers) await api('/admin/users/' + roleTarget.id, token, { method: 'PATCH', body: JSON.stringify({
        firstName: data.get('firstName'), lastName: data.get('lastName'),
        email: data.get('email'), phone: data.get('phone'),
      }) });
      if (canAssignRoles) await api('/admin/users/' + roleTarget.id + '/roles', token, {
        method: 'PUT', body: JSON.stringify({ roles: roleSelection }),
      });
      setRoleTarget(null); onNotice('Compte utilisateur mis à jour.'); await load();
    } catch (e) { setError(e instanceof Error ? e.message : 'Modification du compte impossible.'); }
    finally { setSaving(false); }
  }

  async function setUserEnabled(user: User, enabled: boolean) {
    if (!window.confirm((enabled ? 'Réactiver' : 'Désactiver') + ' le compte de ' + user.firstName + ' ' + user.lastName + ' ?')) return;
    try {
      await api('/admin/users/' + user.id + '/' + (enabled ? 'enable' : 'disable'), token, { method: 'POST' });
      onNotice(enabled ? 'Compte réactivé.' : 'Compte désactivé.'); await load();
    } catch (e) { setError(e instanceof Error ? e.message : 'Opération sur le compte impossible.'); }
  }

  const activeAdmins = users.filter(user => user.enabled && user.roles.includes('ADMINISTRATEUR')).length;

  return <section className="admin-page">
    <div className="welcome-row"><div><div className="eyebrow">PARAMÈTRES ET GOUVERNANCE</div><h2>Administration du logiciel</h2><p>Configurez l’établissement, les années scolaires et les comptes d’accès.</p></div><button className="btn btn-secondary" onClick={() => void load()}><RefreshCw size={15}/> Actualiser</button></div>
    {error && <div className="alert alert-error"><CircleAlert size={16}/>{error}<button onClick={() => setError('')} aria-label="Fermer"><X size={15}/></button></div>}
    <div className="admin-tabs" role="tablist" aria-label="Administration">
      {canReadProfile && <button role="tab" aria-selected={section === 'establishment'} className={section === 'establishment' ? 'active' : ''} onClick={() => setSection('establishment')}><Building2 size={16}/> Établissement</button>}
      {canReadYears && <button role="tab" aria-selected={section === 'years'} className={section === 'years' ? 'active' : ''} onClick={() => setSection('years')}><CalendarDays size={16}/> Années scolaires</button>}
      {canReadUsers && <button role="tab" aria-selected={section === 'users'} className={section === 'users' ? 'active' : ''} onClick={() => setSection('users')}><UserCog size={16}/> Utilisateurs et rôles</button>}
    </div>
    {loading && <div className="loading-line"><LoaderCircle className="spin" size={16}/> Chargement…</div>}

    {section === 'establishment' && canReadProfile && <section className="panel admin-panel">
      <div className="panel-heading"><div><h3>Identité de l’établissement</h3><p>Ces informations serviront aux futurs documents officiels et à leur en-tête.</p></div><span className="status-pill status-info">Établissement unique</span></div>
      <form className="admin-form" onSubmit={saveProfile}>
        <div className="form-grid"><label>Nom officiel<input name="name" required maxLength={180} value={(profile.name ?? '')} onChange={e => setProfile(current => ({ ...current, name: e.target.value }))}/></label><label>Devise / slogan<input name="slogan" maxLength={220} value={(profile.slogan ?? '')} onChange={e => setProfile(current => ({ ...current, slogan: e.target.value }))}/></label></div>
        <label>Chemin local du logo (sur le serveur)<input name="logoPath" maxLength={500} value={(profile.logoPath ?? '')} onChange={e => setProfile(current => ({ ...current, logoPath: e.target.value }))} placeholder="/opt/astra-school/uploads/logo.png"/><small>Le téléversement sécurisé du fichier logo sera ajouté avec la gestion des fichiers locaux.</small></label>
        <label>Adresse de l’établissement<textarea name="address" rows={2} maxLength={4000} value={(profile.address ?? '')} onChange={e => setProfile(current => ({ ...current, address: e.target.value }))}/></label>
        <div className="form-grid"><label>Téléphone<input name="phone" maxLength={40} value={(profile.phone ?? '')} onChange={e => setProfile(current => ({ ...current, phone: e.target.value }))}/></label><label>Adresse e-mail<input name="email" type="email" maxLength={180} value={(profile.email ?? '')} onChange={e => setProfile(current => ({ ...current, email: e.target.value }))}/></label></div>
        <div className="form-grid"><label>Académie d’Enseignement<input name="academyName" maxLength={180} value={(profile.academyName ?? '')} onChange={e => setProfile(current => ({ ...current, academyName: e.target.value }))}/></label><label>CAP<input name="capName" maxLength={180} value={(profile.capName ?? '')} onChange={e => setProfile(current => ({ ...current, capName: e.target.value }))}/></label></div>
        <label>Pays<input name="country" required maxLength={100} value={profile.country || 'Mali'} onChange={e => setProfile(current => ({ ...current, country: e.target.value }))}/></label>
        {canUpdateProfile && <div className="modal-actions"><button className="btn btn-primary" disabled={saving}>{saving ? <LoaderCircle className="spin" size={15}/> : <Save size={15}/>} Enregistrer le profil</button></div>}
        {!canUpdateProfile && <p className="form-help">Vous disposez d’un accès en lecture seule à ces informations.</p>}
      </form>
    </section>}

    {section === 'years' && canReadYears && <section className="panel table-panel">
      <div className="panel-heading panel-heading-wrap"><div><h3>Calendrier scolaire</h3><p>Une seule année scolaire peut être ouverte. Une année clôturée reste consultable.</p></div>{canManageYears && <button className="btn btn-primary" onClick={() => setShowYearForm(true)}><Plus size={15}/> Nouvelle année</button>}</div>
      {!years.length && !loading ? <div className="empty-state"><CalendarDays size={24}/><b>Aucune année scolaire</b><span>Créez la première année scolaire pour commencer la configuration pédagogique.</span></div> :
      <div className="table-wrap"><table><thead><tr><th>ANNÉE</th><th>DATE DE DÉBUT</th><th>DATE DE FIN</th><th>STATUT</th><th>ACTIONS</th></tr></thead><tbody>{years.map(year => <tr key={year.id}><td><b>{year.label}</b>{year.active && <small className="table-sub">Année active</small>}</td><td>{dateLabel(year.startDate)}</td><td>{dateLabel(year.endDate)}</td><td><span className={'status-pill ' + (year.status === 'OPEN' ? 'status-success' : year.status === 'CLOSED' ? 'status-neutral' : 'status-warning')}>{statusLabel(year.status)}</span></td><td><div className="row-actions">{canManageYears && year.status === 'PLANNED' && <button className="btn btn-small btn-primary" onClick={() => void changeYearStatus(year, 'OPEN')}>Ouvrir</button>}{canManageYears && year.status === 'OPEN' && <button className="btn btn-small btn-danger" onClick={() => void changeYearStatus(year, 'CLOSED')}>Clôturer</button>}</div></td></tr>)}</tbody></table></div>}
    </section>}

    {section === 'users' && canReadUsers && <section className="panel table-panel">
      <div className="panel-heading panel-heading-wrap"><div><h3>Comptes et rôles</h3><p>{users.length} compte(s) · {activeAdmins} administrateur(s) actif(s). Les rôles déterminent les permissions fonctionnelles.</p></div>{canCreateUsers && <button className="btn btn-primary" onClick={() => setShowUserForm(true)}><UserPlus size={15}/> Créer un compte</button>}</div>
      {!users.length && !loading ? <div className="empty-state"><UserCog size={24}/><b>Aucun compte utilisateur</b><span>Initialisez le premier administrateur depuis la procédure d’installation.</span></div> :
      <div className="table-wrap"><table><thead><tr><th>UTILISATEUR</th><th>IDENTIFIANT</th><th>RÔLES</th><th>STATUT</th><th>ACTIONS</th></tr></thead><tbody>{users.map(user => <tr key={user.id}><td><b>{user.lastName} {user.firstName}</b><small className="table-sub">{user.email || user.phone || 'Coordonnées non renseignées'}</small></td><td>{user.username}</td><td><div className="role-chips">{user.roles.map(role => <span key={role}>{role.replaceAll('_', ' ')}</span>)}</div></td><td><span className={'status-pill ' + (user.enabled ? 'status-success' : 'status-neutral')}>{user.enabled ? 'Actif' : 'Désactivé'}</span>{user.mustChangePassword && <small className="table-sub">Mot de passe à changer</small>}</td><td><div className="row-actions">{(canUpdateUsers || canAssignRoles) && <button className="btn btn-small btn-secondary" onClick={() => { setRoleTarget(user); setRoleSelection(user.roles); }}>Modifier</button>}{canDisableUsers && <button className={'btn btn-small ' + (user.enabled ? 'btn-danger' : 'btn-primary')} onClick={() => void setUserEnabled(user, !user.enabled)}>{user.enabled ? 'Désactiver' : 'Réactiver'}</button>}</div></td></tr>)}</tbody></table></div>}
    </section>}

    {showYearForm && <div className="modal-backdrop"><form className="modal-card admin-modal" onSubmit={createYear}><div className="modal-head"><div><span className="eyebrow">CALENDRIER SCOLAIRE</span><h2>Nouvelle année scolaire</h2></div><button type="button" className="icon-button" onClick={() => setShowYearForm(false)}><X size={18}/></button></div><label>Libellé<input name="label" required maxLength={20} placeholder="2026-2027"/></label><div className="form-grid"><label>Début<input name="startDate" type="date" required/></label><label>Fin<input name="endDate" type="date" required/></label></div><p className="form-help">La nouvelle année est créée en statut planifié. Son ouverture se fait séparément après vérification.</p><div className="modal-actions"><button type="button" className="btn btn-secondary" onClick={() => setShowYearForm(false)}>Annuler</button><button className="btn btn-primary" disabled={saving}>{saving ? <LoaderCircle className="spin" size={15}/> : <Check size={15}/>} Créer</button></div></form></div>}

    {showUserForm && <div className="modal-backdrop"><form className="modal-card admin-modal" onSubmit={createUser}><div className="modal-head"><div><span className="eyebrow">GESTION DES ACCÈS</span><h2>Nouveau compte</h2></div><button type="button" className="icon-button" onClick={() => setShowUserForm(false)}><X size={18}/></button></div><div className="form-grid"><label>Prénom<input name="firstName" required maxLength={100}/></label><label>Nom<input name="lastName" required maxLength={100}/></label></div><label>Identifiant<input name="username" required maxLength={80}/></label><label>Mot de passe temporaire<input name="temporaryPassword" type="password" required minLength={12} maxLength={72}/></label><div className="form-grid"><label>E-mail<input name="email" type="email" maxLength={180}/></label><label>Téléphone<input name="phone" maxLength={40}/></label></div><fieldset className="role-fieldset"><legend>Rôles attribués</legend>{roles.map(role => <label key={role.code} className="role-option"><input type="checkbox" name="roles" value={role.code} /> <span><b>{role.label}</b><small>{role.permissionCount} permissions</small></span></label>)}</fieldset><p className="form-help">Le changement du mot de passe sera obligatoire à la première connexion. N’attribuez que les rôles nécessaires à la fonction.</p><div className="modal-actions"><button type="button" className="btn btn-secondary" onClick={() => setShowUserForm(false)}>Annuler</button><button className="btn btn-primary" disabled={saving}>{saving ? <LoaderCircle className="spin" size={15}/> : <Check size={15}/>} Créer le compte</button></div></form></div>}

    {roleTarget && <div className="modal-backdrop"><form className="modal-card admin-modal" onSubmit={updateUser}><div className="modal-head"><div><span className="eyebrow">GESTION DES ACCÈS</span><h2>{roleTarget.lastName} {roleTarget.firstName}</h2></div><button type="button" className="icon-button" onClick={() => setRoleTarget(null)}><X size={18}/></button></div>{canUpdateUsers && <><div className="form-grid"><label>Prénom<input name="firstName" required defaultValue={roleTarget.firstName}/></label><label>Nom<input name="lastName" required defaultValue={roleTarget.lastName}/></label></div><div className="form-grid"><label>E-mail<input name="email" type="email" defaultValue={roleTarget.email ?? ''}/></label><label>Téléphone<input name="phone" defaultValue={roleTarget.phone ?? ''}/></label></div></>}{canAssignRoles && <fieldset className="role-fieldset"><legend>Rôles attribués</legend>{roles.map(role => <label key={role.code} className="role-option"><input type="checkbox" checked={roleSelection.includes(role.code)} onChange={e => setRoleSelection(current => e.target.checked ? [...current, role.code] : current.filter(code => code !== role.code))}/> <span><b>{role.label}</b><small>{role.permissionCount} permissions</small></span></label>)}</fieldset>}<p className="form-help">Les modifications de rôles sont immédiatement prises en compte lors des prochaines requêtes.</p><div className="modal-actions"><button type="button" className="btn btn-secondary" onClick={() => setRoleTarget(null)}>Fermer</button><button className="btn btn-primary" disabled={saving}>{saving ? <LoaderCircle className="spin" size={15}/> : <Check size={15}/>} Enregistrer</button></div></form></div>}
  </section>;
}
