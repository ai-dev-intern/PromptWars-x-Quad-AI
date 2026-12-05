import express, { type NextFunction, type Request, type Response } from 'express';
import helmet from 'helmet';
import { rateLimit } from 'express-rate-limit';
import type { Auth } from 'firebase-admin/auth';
import type { Firestore } from 'firebase-admin/firestore';
import { z } from 'zod';
import { HttpError } from './domain/errors.js';
import { registerCloudRoutes } from './routes/cloud.js';
import { registerAnalysisRoutes } from './routes/analysis.js';

export interface Cloud { auth: Auth; db: Firestore }

export function createApp(cloud?: Cloud) {
  const app = express();
  app.disable('x-powered-by');
  app.use(helmet());
  app.use('/api', rateLimit({ windowMs: 60_000, limit: 90, standardHeaders: 'draft-8', legacyHeaders: false,
    handler: (_req, res) => { res.status(429).json({ error: 'Please wait and try again.' }); } }));
  app.use(express.json({ limit: '3mb', strict: true }));
  app.get('/api/health', (_req, res) => res.json({ status: 'ok', cloud: Boolean(cloud), gemini: Boolean(process.env.GEMINI_API_KEY) }));
  app.get('/', (_req, res) => res.type('html').send('<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>SAFE Layer</title><main><h1>SAFE Layer</h1><p>Detect. Protect. Connect. Prevent.</p><p>Install the Android app to try the built-in safety demonstration.</p><p><a href="https://github.com/ai-dev-intern/PromptWars-x-Quad-AI">Source and Android setup</a></p></main></html>'));
  registerAnalysisRoutes(app, cloud);
  registerCloudRoutes(app, cloud);
  app.use((_req, res) => { res.status(404).json({ error: 'This endpoint is unavailable.' }); });
  app.use((error: unknown, _req: Request, res: Response, _next: NextFunction) => {
    void _next;
    if (error instanceof HttpError) { res.status(error.status).json({ error: error.message }); return; }
    if (error instanceof z.ZodError || error instanceof SyntaxError) { res.status(400).json({ error: 'Check the submitted fields and try again.' }); return; }
    if (typeof error === 'object' && error !== null && 'status' in error && error.status === 413) {
      res.status(413).json({ error: 'The attachment is too large.' }); return;
    }
    res.status(503).json({ error: 'This service is temporarily unavailable.' });
  });
  return app;
}
