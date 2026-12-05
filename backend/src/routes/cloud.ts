import type { Express, Request, Response } from 'express';
import { z } from 'zod';
import type { Cloud } from '../app.js';
import { authenticate, cloudOrThrow } from '../middleware/auth.js';
import { HttpError } from '../domain/errors.js';
import { decisions, id, incident, invite, profile } from '../domain/schemas.js';
import { adult, assess, checkRole, createInvitation, respondToInvitation, revokeGuardian } from '../services/guardians.js';
import { createIncident, mutateIncident } from '../services/incidents.js';

export function registerCloudRoutes(app: Express, configured?: Cloud) {
  const route = (method: 'post' | 'delete', path: string, handler: (req: Request, res: Response, cloud: Cloud,
    actor: Awaited<ReturnType<typeof authenticate>>) => Promise<void>) => {
    app[method](`/api/${path}`, async (req, res) => {
      const cloud = cloudOrThrow(configured);
      await handler(req, res, cloud, await authenticate(req, cloud));
    });
  };
  route('post', 'profile', async (req, res, { db }, actor) => {
    const data = profile.parse(req.body);
    if (!actor.email_verified) throw new HttpError(403, 'Verify your email before creating a profile.');
    if (data.role === 'GUARDIAN' && !adult(data.dateOfBirth)) throw new HttpError(403, 'Guardians must be 18 or older.');
    await db.runTransaction(async tx => {
      const ref = db.doc(`users/${actor.uid}`);
      if ((await tx.get(ref)).exists) throw new HttpError(409, 'This account already has a profile.');
      tx.create(ref, { ...data, email: actor.email, createdAt: Date.now() });
      if (data.role === 'GUARDIAN') tx.create(db.doc(`guardianProfiles/${actor.uid}`), {
        ageVerified: false, educationVerified: false, assessmentPassed: false, verificationStatus: 'Pending',
      });
    });
    res.status(201).json({ status: 'CREATED' });
  });
  route('post', 'guardians/invite', async (req, res, { db, auth }, actor) => {
    const data = invite.parse(req.body);
    if (Date.now() / 1000 - actor.auth_time > 300) throw new HttpError(401, 'Sign out and sign in again to change your circle.');
    if (actor.email?.toLowerCase() === data.email) throw new HttpError(400, 'Invite a different person.');
    let target;
    try { target = await auth.getUserByEmail(data.email); } catch { throw new HttpError(400, 'Ask your guardian to register first.'); }
    await checkRole(db, target.uid, 'GUARDIAN');
    res.status(201).json(await createInvitation(db, actor.uid, data.email, data.slot));
  });
  route('post', 'guardians/accept', async (req, res, { db }, actor) => {
    if (!actor.email_verified || !actor.email) throw new HttpError(403, 'Verify your email to continue.');
    const data = z.object({ code: z.string().regex(/^[\w-]{32}$/), accept: z.boolean() }).strict().parse(req.body);
    await respondToInvitation(db, actor.uid, actor.email, data.code, data.accept);
    res.json({ status: data.accept ? 'ACCEPTED' : 'REJECTED' });
  });
  route('post', 'guardians/revoke', async (req, res, { db }, actor) => {
    if (Date.now() / 1000 - actor.auth_time > 300) throw new HttpError(401, 'Sign out and sign in again to revoke access.');
    const data = z.object({ slot: z.enum(['primary', 'secondary']) }).strict().parse(req.body);
    await revokeGuardian(db, actor.uid, data.slot);
    res.json({ status: 'REVOKED' });
  });
  route('post', 'guardians/assessment', async (req, res, { db }, actor) => {
    const data = z.object({ choices: z.array(z.string().max(24)).length(3) }).strict().parse(req.body);
    res.json(await assess(db, actor.uid, data.choices));
  });
  route('post', 'devices/register', async (req, res, { db }, actor) => {
    await checkRole(db, actor.uid, 'GUARDIAN');
    const data = z.object({ id, token: z.string().min(30).max(1024) }).strict().parse(req.body);
    await db.doc(`users/${actor.uid}/deviceTokens/${data.id}`).set({ registrationToken: data.token, updatedAt: Date.now() });
    res.json({ status: 'REGISTERED' });
  });
  route('delete', 'devices/:id', async (req, res, { db }, actor) => {
    await db.doc(`users/${actor.uid}/deviceTokens/${id.parse(req.params.id)}`).delete();
    res.status(204).end();
  });
  route('post', 'incidents/create', async (req, res, { db }, actor) => {
    const input = incident.parse(req.body);
    if (input.type === 'EMERGENCY' || input.type === 'OTP_SAFETY') {
      throw new HttpError(400, 'Use the emergency endpoint for a safety event.');
    }
    res.status(201).json(await createIncident(db, actor.uid, input));
  });
  route('post', 'emergency/activate', async (req, res, { db }, actor) => {
    const input = incident.parse(req.body);
    const type = input.type === 'OTP_SAFETY' ? 'OTP_SAFETY' : 'EMERGENCY';
    const summary = type === 'OTP_SAFETY' ? 'The user activated verification-code safety mode.' : 'The user requested immediate help.';
    res.status(201).json(await createIncident(db, actor.uid, { ...input, type, summary, score: 100 }));
  });
  for (const action of ['acknowledge', 'review', 'resolve'] as const) {
    route('post', `incidents/:id/${action}`, async (req, res, { db }, actor) => {
      const data = z.object({ owner: id, ...(action === 'review' ? { decision: decisions } : {}) }).strict().parse(req.body);
      await mutateIncident(db, actor.uid, data.owner, id.parse(req.params.id), action,
        'decision' in data ? decisions.parse(data.decision) : undefined);
      res.json({ status: 'UPDATED' });
    });
  }
}
