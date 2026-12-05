import { FieldValue, type Firestore } from 'firebase-admin/firestore';
import { createHash, randomBytes } from 'node:crypto';
import { HttpError, requireValue } from '../domain/errors.js';
import { assessmentAnswers } from '../domain/schemas.js';

export const slots = ['primary', 'secondary'] as const;
export type Slot = typeof slots[number];
export type Circle = Partial<Record<Slot, string>>;

export async function checkRole(db: Firestore, uid: string, role: 'USER' | 'GUARDIAN') {
  const snapshot = await db.doc(`users/${uid}`).get();
  if (snapshot.get('role') !== role) throw new HttpError(403, 'This action is unavailable for your account.');
  return snapshot;
}

const digest = (code: string) => createHash('sha256').update(code).digest('hex');
export function adult(dateOfBirth: string, now = new Date()): boolean {
  const date = new Date(dateOfBirth);
  date.setUTCFullYear(date.getUTCFullYear() + 18);
  return date <= now;
}

export async function createInvitation(db: Firestore, uid: string, email: string, slot: Slot) {
  await checkRole(db, uid, 'USER');
  const code = randomBytes(24).toString('base64url');
  const expiresAt = Date.now() + 24 * 60 * 60 * 1000;
  await db.runTransaction(async tx => {
    const circle = db.doc(`guardianCircles/${uid}`);
    const current = await tx.get(circle);
    if (current.get(slot)) throw new HttpError(409, 'Remove the current guardian before inviting a replacement.');
    const invitation = db.doc(`guardianInvitations/${digest(code)}`);
    tx.set(invitation, { uid, email, slot, expiresAt });
    tx.set(circle, { [`${slot}Invite`]: invitation.id }, { merge: true });
  });
  return { code, expiresAt };
}

export async function respondToInvitation(db: Firestore, uid: string, email: string, code: string, accept: boolean) {
  const guardianUser = await checkRole(db, uid, 'GUARDIAN');
  const invitation = db.doc(`guardianInvitations/${digest(code)}`);
  await db.runTransaction(async tx => {
    const pending = requireValue((await tx.get(invitation)).data(), new HttpError(404, 'Invitation unavailable.'));
    if (pending.email !== email.toLowerCase() || pending.expiresAt <= Date.now()) {
      throw new HttpError(403, 'This invitation has expired or belongs to another email.');
    }
    const slot = pending.slot as Slot;
    const circle = db.doc(`guardianCircles/${pending.uid}`);
    const state = await tx.get(circle);
    if (state.get(`${slot}Invite`) !== invitation.id || state.get(slot)) {
      throw new HttpError(409, 'This invitation was replaced or the slot was filled.');
    }
    if (slots.some(key => state.get(key) === uid)) throw new HttpError(409, 'Choose two different guardians.');
    const verification = await tx.get(db.doc(`guardianProfiles/${uid}`));
    if (accept && verification.get('verificationStatus') !== 'Verified') {
      throw new HttpError(409, 'Complete guardian verification before accepting.');
    }
    const linked = db.doc(`users/${uid}/protectedUsers/${pending.uid}`);
    const protectedUser = await tx.get(db.doc(`users/${pending.uid}`));
    tx.update(circle, { [`${slot}Invite`]: FieldValue.delete(), ...(accept ? { [slot]: uid, [`${slot}Phone`]: guardianUser.get('phone') } : {}) });
    if (accept) tx.set(linked, { protectedUserId: pending.uid, slot, name: protectedUser.get('name'), phone: protectedUser.get('phone') });
    tx.delete(invitation);
  });
}

export async function revokeGuardian(db: Firestore, uid: string, slot: Slot) {
  await checkRole(db, uid, 'USER');
  const circle = db.doc(`guardianCircles/${uid}`);
  await db.runTransaction(async tx => {
    const state = await tx.get(circle);
    if (!state.exists) return;
    const guardian = state.get(slot) as string | undefined;
    if (guardian) tx.delete(db.doc(`users/${guardian}/protectedUsers/${uid}`));
    tx.update(circle, { [slot]: FieldValue.delete(), [`${slot}Phone`]: FieldValue.delete(), [`${slot}Invite`]: FieldValue.delete() });
  });
}

export async function assess(db: Firestore, uid: string, choices: string[]) {
  const user = await checkRole(db, uid, 'GUARDIAN');
  if (!adult(user.get('dateOfBirth') as string)) throw new HttpError(403, 'Guardians must be 18 or older.');
  const assessmentScore = assessmentAnswers.filter((answer, index) => choices[index] === answer).length;
  const guardian = db.doc(`guardianProfiles/${uid}`);
  await db.runTransaction(async tx => {
    const state = await tx.get(guardian);
    if (state.get('verificationStatus') === 'Verified') throw new HttpError(409, 'Assessment already verified.');
    tx.set(guardian, {
      assessmentScore, assessmentPassed: assessmentScore === 3,
      verificationStatus: assessmentScore === 3 ? 'Under Review' : 'Pending',
    }, { merge: true });
  });
  return { passed: assessmentScore === 3 };
}
