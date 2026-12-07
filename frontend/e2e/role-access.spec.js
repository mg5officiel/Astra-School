import { test, expect } from '@playwright/test';

const roleCases = [
  {
    role: 'SECRETAIRE',
    username: 'test-secretaire',
    permissions: ['STUDENT_READ', 'ENROLLMENT_READ', 'ACADEMIC_PERIOD_READ', 'ASSESSMENT_READ', 'GRADE_ENTRY', 'GRADE_READ'],
    landing: 'Gestion des élèves',
    allowed: ['Élèves et inscriptions', 'Périodes et notes'],
  },
  {
    role: 'SURVEILLANT_GENERAL',
    username: 'test-sg',
    permissions: ['ATTENDANCE_READ', 'DISCIPLINE_READ'],
    landing: 'Vie scolaire',
    allowed: ['Vie scolaire'],
  },
  {
    role: 'CENSEUR',
    username: 'test-censeur',
    permissions: ['CLASS_MANAGE', 'TEACHER_ASSIGNMENT_READ', 'ACADEMIC_PERIOD_READ', 'ASSESSMENT_READ', 'GRADE_READ', 'GRADE_REVIEW', 'GRADE_ENTRY'],
    landing: 'Organisation pédagogique',
    allowed: ['Organisation pédagogique', 'Périodes et notes'],
  },
  {
    role: 'ENSEIGNANT',
    username: 'test-enseignant',
    permissions: ['TEACHER_ASSIGNMENT_READ', 'ACADEMIC_PERIOD_READ', 'ASSESSMENT_READ', 'GRADE_READ', 'GRADE_ENTRY'],
    landing: 'Périodes, évaluations et notes',
    allowed: ['Périodes et notes'],
    forbidden: ['Élèves et inscriptions', 'Conseils de classe'],
  },
  {
    role: 'PROVISEUR',
    username: 'test-proviseur',
    permissions: ['ANNUAL_RESULT_READ', 'ENROLLMENT_READ', 'CLASS_MANAGE', 'ANNUAL_DECISION_REVIEW'],
    landing: 'Conseils de classe',
    allowed: ['Conseils de classe'],
  },
  {
    role: 'ADMINISTRATEUR',
    username: 'test-administrateur',
    permissions: ['USER_READ', 'ESTABLISHMENT_READ', 'ACADEMIC_YEAR_READ'],
    landing: 'Administration du logiciel',
    allowed: ['Administration du logiciel'],
  },
  {
    role: 'ECONOME',
    username: 'test-econome',
    permissions: ['PAYMENT_READ', 'FINANCE_OVERVIEW', 'PAYMENT_CREATE'],
    landing: 'Bonjour, test-econome',
    allowed: ['Vue d’ensemble', 'Encaissements'],
  },
  {
    role: 'PROMOTEUR',
    username: 'test-promoteur',
    permissions: ['PAYMENT_READ', 'FINANCE_OVERVIEW'],
    landing: 'Bonjour, test-promoteur',
    allowed: ['Vue d’ensemble'],
    forbidden: ['Élèves et inscriptions', 'Encaissements'],
  },
];

async function mockBackend(page, account) {
  await page.route('**/api/**', async route => {
    const request = route.request();
    const url = new URL(request.url());
    if (url.pathname.endsWith('/auth/login')) {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          accessToken: 'e2e-token',
          tokenType: 'Bearer',
          expiresIn: 900,
          username: account.username,
          mustChangePassword: false,
          roles: [account.role],
          permissions: account.permissions,
        }),
      });
      return;
    }
    if (url.pathname.endsWith('/academic-years')) {
      await route.fulfill({ status: 200, contentType: 'application/json', body: '[]' });
      return;
    }
    await route.fulfill({ status: 200, contentType: 'application/json', body: '[]' });
  });
}

for (const account of roleCases) {
  test(`connexion et espace initial : ${account.role}`, async ({ page }) => {
    const pageErrors = [];
    page.on('pageerror', error => pageErrors.push(error.message));
    await mockBackend(page, account);
    await page.goto('/');
    await page.getByLabel('Identifiant').fill(account.username);
    await page.getByLabel('Mot de passe').fill('MotDePasse-E2E-2026!');
    await page.getByRole('button', { name: 'Se connecter' }).click();

    await expect(page.getByRole('heading', { name: account.landing })).toBeVisible();
    for (const item of account.allowed) {
      await expect(page.locator('.nav-item', { hasText: item })).toBeVisible();
    }
    for (const item of account.forbidden ?? []) {
      await expect(page.locator('.nav-item', { hasText: item })).toHaveCount(0);
    }
    expect(pageErrors).toEqual([]);
  });
}

test('un enseignant ne voit pas l’annuaire général ni les conseils de classe', async ({ page }) => {
  const teacher = roleCases.find(item => item.role === 'ENSEIGNANT');
  await mockBackend(page, teacher);
  await page.goto('/');
  await page.getByLabel('Identifiant').fill(teacher.username);
  await page.getByLabel('Mot de passe').fill('MotDePasse-E2E-2026!');
  await page.getByRole('button', { name: 'Se connecter' }).click();

  await expect(page.getByRole('heading', { name: teacher.landing })).toBeVisible();
  await expect(page.locator('.nav-item', { hasText: 'Élèves et inscriptions' })).toHaveCount(0);
  await expect(page.locator('.nav-item', { hasText: 'Conseils de classe' })).toHaveCount(0);
});

test('la secrétaire accède à la gestion des élèves et au cahier de notes', async ({ page }) => {
  const secretary = roleCases.find(item => item.role === 'SECRETAIRE');
  await mockBackend(page, secretary);
  await page.goto('/');
  await page.getByLabel('Identifiant').fill(secretary.username);
  await page.getByLabel('Mot de passe').fill('MotDePasse-E2E-2026!');
  await page.getByRole('button', { name: 'Se connecter' }).click();

  await page.getByRole('button', { name: /Périodes et notes/ }).click();
  await expect(page.getByRole('heading', { name: 'Périodes, évaluations et notes' })).toBeVisible();
});
