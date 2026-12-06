const API_BASE = import.meta.env.VITE_API_URL ?? '';

export type Session = {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
  username: string;
  mustChangePassword: boolean;
  roles: string[];
  permissions: string[];
};

export type AcademicYear = {
  id: string; label: string; startDate: string; endDate: string;
  active: boolean; status: 'OPEN' | 'CLOSED' | string;
};

export type Charge = {
  id: string; enrollment_id: string; academic_year_id: string;
  student_number: string; first_name: string; last_name: string;
  fee_code: string; fee_label: string; amount_due: number | string;
  amount_paid: number | string; balance: number | string;
  due_date: string | null; status: string;
};

export type Payment = {
  id: string; payment_number: string; enrollment_id: string;
  amount: number | string; payment_method: string; paid_at: string;
  reference: string | null; notes: string | null; status: string;
  receipt_id: string | null; receipt_number: string | null; issued_at: string | null;
};

export type FeeSchedule = {
  id: string; academic_year_id: string; fee_code: string; fee_label: string;
  class_level_id: string | null; class_level_code: string | null;
  amount: number | string; due_date: string | null; is_mandatory: boolean;
};

export async function api<T>(path: string, token: string, init: RequestInit = {}): Promise<T> {
  const response = await fetch(`${API_BASE}/api${path}`, {
    ...init,
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...init.headers,
    },
  });
  if (response.status === 204) return undefined as T;
  const body = await response.json().catch(() => null);
  if (!response.ok) {
    const message = body?.detail ?? body?.message ?? body?.error ?? `Erreur HTTP ${response.status}`;
    throw new Error(message);
  }
  return body as T;
}

export function money(value: number | string | null | undefined) {
  return new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 0 }).format(Number(value ?? 0)) + ' F CFA';
}

export function dateLabel(value: string | null | undefined) {
  if (!value) return '—';
  return new Intl.DateTimeFormat('fr-FR', { dateStyle: 'medium' }).format(new Date(value));
}
