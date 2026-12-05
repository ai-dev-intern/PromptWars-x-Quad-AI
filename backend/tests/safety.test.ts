import request from 'supertest';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { Cloud } from '../../dist/app.js';
import { createApp } from '../../dist/app.js';
import { evaluate, redact } from '../../dist/domain/risk.js';
import { adult } from '../../dist/services/guardians.js';
import { escalationDue } from '../../dist/services/incidents.js';
import { phoneReputation, urlReputation } from '../../dist/providers/reputation.js';

afterEach(() => {
  vi.unstubAllEnvs();
  vi.unstubAllGlobals();
});

describe('safety policy', () => {
  it('scores a digital arrest demand as high risk', () => {
    expect(evaluate('You are under digital arrest. Transfer money immediately. Do not tell your family.').riskLevel).toBe('HIGH');
  });
  it('recognizes that an OTP education warning is low risk', () => {
    expect(evaluate('Do not share your OTP. We will never ask for your verification code.').riskScore).toBe(0);
  });
  it('redacts labeled passwords, numbers, links and emails', () => {
    const result = redact('OTP is 123456, password: samplesecret, person@example.com https://example.invalid/q');
    for (const value of ['123456', 'samplesecret', 'person@example.com', 'https://']) expect(result).not.toContain(value);
  });
  it('requires the guardian to have passed their eighteenth birthday', () => {
    const now = new Date('2026-12-05T12:00:00Z');
    expect(adult('2008-12-05', now)).toBe(true);
    expect(adult('2008-12-06', now)).toBe(false);
  });
  it('only escalates open incidents with an elapsed deadline', () => {
    expect(escalationDue({ status: 'OPEN', escalationDeadline: 30000 }, 29999)).toBe(false);
    expect(escalationDue({ status: 'OPEN', escalationDeadline: 30000 }, 30000)).toBe(true);
    expect(escalationDue({ status: 'ACKNOWLEDGED', escalationDeadline: 30000 }, 40000)).toBe(false);
    expect(escalationDue({ status: 'OPEN', escalationDeadline: null }, 40000)).toBe(false);
  });
});

describe('REST boundaries', () => {
  const app = createApp();

  it('exposes health without exposing secrets', async () => {
    vi.stubEnv('GEMINI_API_KEY', 'synthetic-secret-value');
    const response = await request(app).get('/api/health').expect(200);
    expect(response.body).toEqual({ status: 'ok', cloud: false, gemini: true });
    expect(response.text).not.toContain('synthetic-secret-value');
  });

  it('runs an offline demo without an account', async () => {
    const response = await request(app).post('/api/calls/analyze').send({
      callId: 'synthetic-001', demo: true, transcript: 'This is digital arrest. Pay the fee immediately.',
    }).expect(200);
    expect(response.body.source).toBe('LOCAL_RULES');
    expect(response.body.analysis.riskLevel).toBe('HIGH');
  });

  it('rejects empty or oversized-in-field analysis', async () => {
    await request(app).post('/api/calls/analyze').send({ callId: 'synthetic-001', transcript: '' }).expect(400);
    await request(app).post('/api/calls/analyze').send({ callId: 'synthetic-001', transcript: 'a'.repeat(8001) }).expect(400);
  });

  it('returns a safe validation response for malformed JSON', async () => {
    await request(app).post('/api/calls/analyze').type('application/json').send('{').expect(400);
  });

  it('denies unsigned cloud actions before any datastore operation', async () => {
    const cloud = { auth: { verifyIdToken: vi.fn() }, db: {} } as unknown as Cloud;
    await request(createApp(cloud)).post('/api/incidents/synthetic-001/acknowledge').send({ owner: 'other-user' }).expect(401);
    expect(cloud.auth.verifyIdToken).not.toHaveBeenCalled();
  });

  it('does not send demo input to Gemini even when an API key is present', async () => {
    vi.stubEnv('GEMINI_API_KEY', 'synthetic-secret-value');
    await request(app).post('/api/calls/analyze').send({
      callId: 'synthetic-001', demo: true, cloudConsent: true, transcript: 'Hello.',
    }).expect(200).expect(response => expect(response.body.providerStatus).toBe('DEMO'));
  });

  it('returns service unavailable for cloud requests with no credentials', async () => {
    await request(app).post('/api/calls/verify').send({ phone: '+919000000000' }).expect(503);
  });
});

describe('provider failure handling', () => {
  it('falls back when IPQS times out', async () => {
    vi.stubEnv('IPQS_API_KEY', 'placeholder');
    const provider = vi.fn().mockRejectedValue(new DOMException('Timed out', 'TimeoutError'));
    vi.stubGlobal('fetch', provider);
    expect(await phoneReputation('+919000000000')).toEqual({ status: 'UNAVAILABLE' });
    expect(provider).toHaveBeenCalledOnce();
  });

  it('rejects non-HTTP URLs without fetching them', async () => {
    const provider = vi.fn();
    vi.stubGlobal('fetch', provider);
    expect(await urlReputation('file:///private.txt')).toEqual({ status: 'INVALID' });
    expect(provider).not.toHaveBeenCalled();
  });

  it('sends a reference to the reputation provider without visiting the supplied link', async () => {
    vi.stubEnv('SAFE_BROWSING_API_KEY', 'placeholder');
    const provider = vi.fn().mockResolvedValue(new Response(JSON.stringify({ matches: [{ threatType: 'MALWARE' }] })));
    vi.stubGlobal('fetch', provider);
    expect(await urlReputation('https://fictional.invalid/example')).toEqual({ status: 'CHECKED', threats: ['MALWARE'] });
    expect(provider.mock.calls[0]?.[0]).toMatch(/^https:\/\/safebrowsing\.googleapis\.com\//);
  });
});
