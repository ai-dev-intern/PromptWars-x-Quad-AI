import { z } from 'zod';
import { scoreSchema } from './risk.js';

export const id = z.string().regex(/^[A-Za-z0-9_-]{8,80}$/);
export const email = z.email().max(254).transform(value => value.toLowerCase());
export const phone = z.string().regex(/^\+[1-9]\d{6,14}$/);
export const roles = z.enum(['USER', 'GUARDIAN']);
export const profile = z.object({
  role: roles, name: z.string().trim().min(2).max(80), phone,
  dateOfBirth: z.iso.date().refine(value => value < new Date().toISOString().slice(0, 10)),
  consent: z.literal(true), relationship: z.string().trim().max(100).default(''),
  qualification: z.string().trim().max(120).default(''),
}).strict().refine(value => value.role !== 'GUARDIAN' || Boolean(value.relationship && value.qualification));

export const assessmentAnswers = ['end_call', 'official_number', 'keep_code_private'];
export const invite = z.object({ email, slot: z.enum(['primary', 'secondary']) }).strict();
export const incident = z.object({
  id, score: scoreSchema, summary: z.string().trim().min(1).max(1200),
  type: z.enum(['CALL', 'EMERGENCY', 'OTP_SAFETY', 'LINK']),
  shareWithGuardians: z.boolean(),
}).strict();
export const decisions = z.enum(['KNOWN_PERSON', 'SUSPECTED_FRAUD', 'INDEPENDENTLY_VERIFIED', 'INSUFFICIENT_INFORMATION', 'REQUEST_EVIDENCE', 'RECOMMEND_REPORTING', 'USER_SAFE']);
