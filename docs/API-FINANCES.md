# API Finances — Astra-School

Toutes les routes sont sous `/api/finance` et exigent une authentification JWT. Les écritures sont réservées à l'Économe ou à l'Administrateur selon les permissions attribuées.

## Règles métier

- Les frais de scolarité (`SCOLARITE`) sont générés uniquement pour les inscriptions `NON_REGULIER`.
- La tenue scolaire (`TENUE_SCOLAIRE`) et la masse de garantie (`MASSE_GARANTIE`) sont applicables à tous les élèves.
- Un barème appartient à une année scolaire et peut cibler un niveau ; sans niveau, il s'applique à tous les niveaux.
- La génération des créances est idempotente : relancer l'opération ne crée pas de doublons. Elle ne génère automatiquement que les barèmes marqués obligatoires ; les frais optionnels ne sont pas facturés en masse.
- Un paiement peut être réparti sur plusieurs créances de la même inscription. Le total affecté doit être exactement égal au montant encaissé.
- Les paiements partiels sont pris en charge. Le solde est calculé à partir des affectations de paiements confirmés.\n- L'historique des encaissements peut être filtré par année scolaire ; l'interface applique automatiquement l'année sélectionnée, tandis que l'API conserve une vue transversale si le paramètre est omis.
- L'annulation conserve le paiement, le reçu, ses affectations et le motif ; les soldes sont recalculés en excluant le paiement annulé.
- Les numéros de paiement et de reçu sont générés côté serveur. Le reçu conserve un instantané JSON des informations au moment de l'encaissement.
- Les barèmes ayant déjà généré des créances et les reçus émis sont protégés contre les modifications destructrices.
- Depuis V25, les données d'un paiement confirmé sont immuables : seule l'annulation motivée est permise. Les affectations de paiement et les preuves d'annulation ne peuvent pas être modifiées ; une correction passe par l'annulation puis un nouvel encaissement.

## Routes

| Méthode | Route | Permission | Fonction |
|---|---|---|---|
| GET | `/fee-schedules` | `FEE_CONFIGURE` ou `FINANCE_OVERVIEW` | Lister les barèmes |
| POST | `/fee-schedules` | `FEE_CONFIGURE` | Créer un barème |
| POST | `/academic-years/{yearId}/generate-charges` | `FEE_CONFIGURE` | Générer les créances des inscriptions actives |
| GET | `/charges` | `PAYMENT_READ` ou `FINANCE_OVERVIEW` | Lister créances et soldes |
| POST | `/payments` | `PAYMENT_CREATE` | Encaisser et émettre un reçu |
| GET | `/payments?academicYearId={id}` | `PAYMENT_READ` ou `FINANCE_OVERVIEW` | Historique des paiements filtrable par année scolaire ; sans filtre, toutes les années |
| GET | `/payments/{id}/receipt` | `PAYMENT_READ` ou `FINANCE_OVERVIEW` | Consulter l'instantané du reçu |
| POST | `/payments/{id}/cancel` | `PAYMENT_CANCEL` | Annuler avec motif et audit |

## Exemple — créer un barème

```json
{
  "academicYearId": "UUID",
  "feeCode": "SCOLARITE",
  "classLevelId": null,
  "amount": 150000,
  "dueDate": "2027-01-15",
  "mandatory": true
}
```

Codes de frais : `SCOLARITE`, `TENUE_SCOLAIRE`, `MASSE_GARANTIE`.

## Exemple — encaissement partiel

```json
{
  "enrollmentId": "UUID",
  "amount": 50000,
  "paymentMethod": "CASH",
  "reference": null,
  "notes": "Premier versement",
  "allocations": [
    { "chargeId": "UUID", "amount": 50000 }
  ]
}
```

Moyens : `CASH`, `BANK_TRANSFER`, `MOBILE_MONEY`, `CHEQUE`, `OTHER`.

## Limites actuelles

- Le module couvre les frais scolaires et encaissements, pas les dépenses ni la paie.
- Les reçus sont consultables en JSON ; leur mise en page et impression seront développées dans le module de documents scolaires, actuellement différé.
- Les règlements hors-ligne sur plusieurs postes ne sont pas synchronisés automatiquement : l'API centrale locale reste la source de vérité.
