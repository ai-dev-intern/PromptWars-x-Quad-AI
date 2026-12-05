import type { Firestore, Transaction } from 'firebase-admin/firestore';
import type { z } from 'zod';
import type { decisions, incident } from '../domain/schemas.js';
import { HttpError, requireValue } from '../domain/errors.js';
import { redact } from '../domain/risk.js';
import { checkRole, slots, type Circle } from './guardians.js';

type IncidentInput = z.infer<typeof incident>;
export type Incident = Omit<IncidentInput, 'shareWithGuardians'> & {
  protectedUserId: string; protectedName: string; shared: boolean; createdAt: number;
  status: 'OPEN' | 'ACKNOWLEDGED' | 'RESOLVED'; escalationDeadline: number | null;
  secondaryGuardian: string | null; recipients: string[];
};

export function escalationDue(record: Pick<Incident, 'status' | 'escalationDeadline'>, now: number): boolean {
  return record.status === 'OPEN' && record.escalationDeadline !== null && now >= record.escalationDeadline;
}

function alert(tx: Transaction, db: Firestore, record: Incident, guardian: string) {
  const key = `${record.protectedUserId}_${record.id}_${guardian}`;
  tx.set(db.doc(`guardianAlerts/${key}`), {
    id: key, incidentId: record.id, protectedUserId: record.protectedUserId,
    recipientGuardianId: guardian, status: 'QUEUED', sentAt: null, createdAt: Date.now(),
  });
}

export async function createIncident(db: Firestore, uid: string, input: IncidentInput) {
  const user = await checkRole(db, uid, 'USER');
  const ref = db.doc(`users/${uid}/incidents/${input.id}`);
  return db.runTransaction(async tx => {
    const existing = await tx.get(ref);
    if (existing.exists) return existing.data() as Incident;
    const snapshot = await tx.get(db.doc(`guardianCircles/${uid}`));
    const circle = snapshot.data() as Circle | undefined;
    const profiles = await Promise.all(slots.map(slot => {
      const value = circle?.[slot];
      return value ? tx.get(db.doc(`guardianProfiles/${value}`)) : null;
    }));
    const active = profiles.every(value => value?.get('verificationStatus') === 'Verified');
    const primary = active && input.shareWithGuardians ? circle?.primary : undefined;
    const secondary = active && input.shareWithGuardians ? circle?.secondary : undefined;
    const both = input.type === 'EMERGENCY' || input.type === 'OTP_SAFETY';
    const recipients = [primary && (both || input.score >= 35) ? primary : null, both ? secondary : null]
      .filter((value): value is string => Boolean(value));
    const now = Date.now();
    const cooldown = db.doc(`users/${uid}/incidentLimits/${input.type}`);
    if (both && recipients.length) {
      const previous = await tx.get(cooldown);
      const createdAt = previous.get('createdAt') as number | undefined;
      if (createdAt && now - createdAt < 30_000) {
        throw new HttpError(429, 'A safety alert was just created. Use phone options if you need immediate help.');
      }
      tx.set(cooldown, { createdAt: now });
    }
    const record: Incident = {
      id: input.id, type: input.type, score: input.score, summary: redact(input.summary),
      protectedUserId: uid, protectedName: user.get('name') as string, createdAt: now,
      shared: recipients.length > 0, status: 'OPEN', recipients,
      escalationDeadline: secondary && !both && input.score >= 70 ? now + 30_000 : null,
      secondaryGuardian: secondary ?? null,
    };
    tx.create(ref, record);
    for (const guardian of recipients) alert(tx, db, record, guardian);
    return record;
  });
}

type Mutation = 'acknowledge' | 'review' | 'resolve';
export async function mutateIncident(
  db: Firestore, uid: string, owner: string, incidentId: string, operation: Mutation,
  decision?: z.infer<typeof decisions>,
) {
  const ref = db.doc(`users/${owner}/incidents/${incidentId}`);
  return db.runTransaction(async tx => {
    const record = requireValue((await tx.get(ref)).data() as Incident | undefined, new HttpError(404, 'Incident unavailable.'));
    if (operation === 'resolve') {
      if (owner !== uid) throw new HttpError(403, 'Only the protected user can resolve the incident.');
      tx.update(ref, { status: 'RESOLVED', escalationDeadline: null, resolvedAt: Date.now() });
      return;
    }
    const circle = await tx.get(db.doc(`guardianCircles/${owner}`));
    const guardian = await tx.get(db.doc(`guardianProfiles/${uid}`));
    if (!record.recipients.includes(uid) || !slots.some(slot => circle.get(slot) === uid) ||
        guardian.get('verificationStatus') !== 'Verified') throw new HttpError(403, 'Incident unavailable.');
    if (record.status === 'RESOLVED') throw new HttpError(409, 'This incident was resolved.');
    if (operation === 'acknowledge' && record.status === 'OPEN') {
      tx.update(ref, { status: 'ACKNOWLEDGED', escalationDeadline: null, acknowledgedBy: uid, acknowledgedAt: Date.now() });
    }
    if (operation === 'review') {
      tx.create(ref.collection('reviews').doc(), { guardianId: uid, decision, createdAt: Date.now() });
      tx.update(ref, { latestReview: decision, reviewedAt: Date.now() });
    }
  });
}

export function pendingIncidents(db: Firestore) {
  return db.collectionGroup('incidents').where('escalationDeadline', '>', 0).orderBy('escalationDeadline');
}

export async function escalateDueIncidents(db: Firestore, now = Date.now()) {
  const due = await pendingIncidents(db).where('escalationDeadline', '<=', now).limit(25).get();
  for (const item of due.docs) {
    await db.runTransaction(async tx => {
      const record = (await tx.get(item.ref)).data() as Incident | undefined;
      if (!record || !escalationDue(record, now)) return;
      const circle = await tx.get(db.doc(`guardianCircles/${record.protectedUserId}`));
      const secondary = record.secondaryGuardian;
      const verified = secondary ? await tx.get(db.doc(`guardianProfiles/${secondary}`)) : null;
      const current = secondary && circle.get('secondary') === secondary &&
        verified?.get('verificationStatus') === 'Verified' && !record.recipients.includes(secondary);
      tx.update(item.ref, { escalationDeadline: null, ...(current ? { recipients: [...record.recipients, secondary] } : {}) });
      if (current) alert(tx, db, record, secondary);
    });
  }
}
