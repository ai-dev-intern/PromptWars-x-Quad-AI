import type { Express } from 'express';
import { z } from 'zod';
import { rateLimit } from 'express-rate-limit';
import type { Cloud } from '../app.js';
import { authenticate, cloudOrThrow } from '../middleware/auth.js';
import { evaluate } from '../domain/risk.js';
import { id, phone } from '../domain/schemas.js';
import { analyzeWithGemini } from '../providers/gemini.js';
import { phoneReputation, urlReputation } from '../providers/reputation.js';

const audio = z.object({
  mimeType: z.enum(['audio/wav', 'audio/mpeg', 'audio/mp4', 'audio/ogg', 'audio/flac', 'audio/aac']),
  data: z.string().min(4).max(2_000_000).regex(/^[a-zA-Z0-9+/]+={0,2}$/),
}).strict();
const analysis = z.object({
  callId: id, transcript: z.string().trim().max(8000).default(''),
  cloudConsent: z.boolean().default(false), audio: audio.optional(),
  demo: z.boolean().default(false),
}).strict().refine(value => Boolean(value.transcript || (value.audio && value.cloudConsent)));
const providerLimit = rateLimit({ windowMs: 60_000, limit: 12, standardHeaders: 'draft-8', legacyHeaders: false });

export function registerAnalysisRoutes(app: Express, cloud?: Cloud) {
  app.post('/api/calls/analyze', providerLimit, async (req, res) => {
    const data = analysis.parse(req.body);
    const local = evaluate(data.transcript, data.callId);
    if (data.cloudConsent && !data.demo) await authenticate(req, cloudOrThrow(cloud));
    if (!data.cloudConsent || data.demo) {
      res.json({ source: 'LOCAL_RULES', analysis: local, providerStatus: data.demo ? 'DEMO' : 'CONSENT_REQUIRED' });
      return;
    }
    try {
      const result = await analyzeWithGemini(data.callId, data.transcript, data.audio);
      res.json({ source: result ? 'GEMINI' : 'LOCAL_RULES', analysis: result ?? local, providerStatus: result ? 'OK' : 'UNCONFIGURED' });
    } catch {
      res.json({ source: 'LOCAL_RULES', analysis: local, providerStatus: 'UNAVAILABLE' });
    }
  });
  app.post('/api/calls/verify', providerLimit, async (req, res) => {
    await authenticate(req, cloudOrThrow(cloud));
    const data = z.object({ phone }).strict().parse(req.body);
    res.json(await phoneReputation(data.phone));
  });
  app.post('/api/links/scan', providerLimit, async (req, res) => {
    await authenticate(req, cloudOrThrow(cloud));
    const data = z.object({ url: z.url().max(2048) }).strict().parse(req.body);
    res.json(await urlReputation(data.url));
  });
}
