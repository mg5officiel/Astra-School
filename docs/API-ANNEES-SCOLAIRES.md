# API des années scolaires

Base URL locale : `/api`. Toutes les routes nécessitent un JWT Bearer valide.

## Lister les années scolaires

`GET /api/academic-years`

Permission : `ACADEMIC_YEAR_READ`.

Retourne les années par date de début décroissante.

## Créer une année scolaire

`POST /api/academic-years`

Permission : `ACADEMIC_YEAR_MANAGE`.

```json
{
  "label": "2026-2027",
  "startDate": "2026-10-01",
  "endDate": "2027-06-30"
}
```

L'année est créée avec le statut `PLANNED`. Les dates doivent être cohérentes et le libellé unique.

## Ouvrir ou clôturer une année

`PATCH /api/academic-years/{id}/status`

Permission : `ACADEMIC_YEAR_MANAGE`.

Pour ouvrir :

```json
{ "status": "OPEN" }
```

Pour clôturer :

```json
{ "status": "CLOSED" }
```

Cycle autorisé : `PLANNED → OPEN → CLOSED`. Une seule année peut être ouverte à la fois. La base garantit qu'une année ouverte est marquée active et qu'une année planifiée ou clôturée ne l'est pas. Une année clôturée ne peut pas être rouverte par cette route.

Les opérations de création, d'ouverture et de clôture sont inscrites dans `audit_log`.
