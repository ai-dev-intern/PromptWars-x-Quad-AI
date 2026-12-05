import { z } from 'zod';

export const scoreSchema = z.number().int().min(0).max(100);
export const analysisSchema = z.object({
  callId: z.string().max(80),
  claimedIdentity: z.string().max(200),
  callPurpose: z.string().max(300),
  summary: z.string().min(1).max(1200),
  keyRequests: z.array(z.string().max(250)).max(10),
  financialDemands: z.array(z.string().max(250)).max(10),
  manipulationIndicators: z.array(z.string().max(250)).max(10),
  suspiciousStatements: z.array(z.string().max(250)).max(10),
  riskScore: scoreSchema,
  riskLevel: z.enum(['LOW', 'SUSPICIOUS', 'HIGH', 'INSUFFICIENT']),
  evidenceQuality: z.enum(['clear', 'uncertain', 'insufficient']),
  recommendedActions: z.array(z.string().max(250)).max(10),
  guardianAlertRecommended: z.boolean(),
  requiresHumanReview: z.boolean(),
}).strict();

export type Analysis = z.infer<typeof analysisSchema>;
export const levelFor = (score: number) => score >= 70 ? 'HIGH' : score >= 35 ? 'SUSPICIOUS' : 'LOW';

export function redact(text: string): string {
  return text
    .replace(/\b(?:\d[ -]?){4,}\b/g, '[number removed]')
    .replace(/\b(otp|pin|password|passcode|cvv|verification code)\s*(?:is\s+|[:=]\s*)[\w-]+/gi, '$1 [removed]')
    .replace(/\b[\w.%+-]+@[\w.-]+\.[a-z]{2,}\b/gi, '[email removed]')
    .replace(/https?:\/\/\S+/gi, '[link removed]');
}

export const signals = [
  { name: 'Digital arrest or police impersonation', score: 45, pattern: /digital arrest|arrest warrant|police.{0,50}(?:custody|investigation|payment)/i },
  { name: 'Request for a private code or credential', score: 45, pattern: /\b(?:tell|share|send|read|provide|give|enter)\b.{0,36}\b(?:otp|pin|password|cvv|verification code)\b/i },
  { name: 'Pressure to transfer money', score: 35, pattern: /\b(?:send|transfer|pay|deposit)\b.{0,45}\b(?:money|fee|amount|payment|rupees|account|funds)\b/i },
  { name: 'Threat or time pressure', score: 20, pattern: /immediately|within (?:ten|five|\d+) minutes|account.{0,24}(?:blocked|freeze)|will be arrested/i },
  { name: 'Secrecy or isolation', score: 20, pattern: /do not tell|don.t tell|keep (?:this|it) secret|stay on (?:this|the) call/i },
  { name: 'Request to install remote access', score: 45, pattern: /install.{0,32}(?:anydesk|teamviewer|remote access)|share your screen/i },
  { name: 'Unverified bank or family identity', score: 18, pattern: /calling from.{0,28}bank|new number.{0,36}(?:mom|dad|mum)|this is your (?:son|daughter)/i },
  { name: 'Suspicious investment or refund', score: 24, pattern: /guaranteed returns|double your money|pay.{0,24}to receive.{0,15}refund/i },
];

export function evaluate(text: string, callId = 'manual'): Analysis {
  const clauses = text.split(/[.!?;\n]+/).filter(clause =>
    !/\b(?:never|do not|don.t)\s+(?:share|give|send|provide|tell|enter|read)\b|\bwe (?:will )?never ask\b/i.test(clause));
  const matches = signals.filter(signal => clauses.some(clause => signal.pattern.test(clause)));
  const riskScore = Math.min(100, matches.reduce((total, signal) => total + signal.score, 0));
  const riskLevel = text.trim() ? levelFor(riskScore) : 'INSUFFICIENT';
  return {
    callId, claimedIdentity: '', callPurpose: '',
    summary: matches.length ? `Local analysis found ${matches.map(match => match.name.toLowerCase()).join(', ')}. Verify the claim using an established number.`
      : 'The available text contains no strong matches. Verify independently before sharing information.',
    keyRequests: [], financialDemands: [], suspiciousStatements: [],
    manipulationIndicators: matches.map(match => match.name),
    riskScore, riskLevel, evidenceQuality: text.trim() ? 'uncertain' : 'insufficient',
    recommendedActions: ['End the call if you feel pressured.', 'Use an established number to verify the claim.', 'Keep codes and passwords private.'],
    guardianAlertRecommended: riskScore >= 35, requiresHumanReview: true,
  };
}
