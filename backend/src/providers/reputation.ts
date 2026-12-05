import { z } from 'zod';

const ipqsResult = z.object({
  success: z.literal(true), valid: z.boolean(), fraud_score: z.number().min(0).max(100),
  recent_abuse: z.boolean().nullish(), risky: z.boolean().nullish(), spammer: z.boolean().nullish(),
  carrier: z.string().nullish(), country: z.string().nullish(), line_type: z.string().nullish(),
});

export async function phoneReputation(phone: string) {
  const key = process.env.IPQS_API_KEY;
  if (!key) return { status: 'UNCONFIGURED' };
  try {
    const url = `https://www.ipqualityscore.com/api/json/phone/${encodeURIComponent(key)}/${encodeURIComponent(phone)}`;
    const response = await fetch(url, { signal: AbortSignal.timeout(2600) });
    if (!response.ok) return { status: 'UNAVAILABLE' };
    const data = ipqsResult.parse(await response.json());
    const configured = Number(process.env.IPQS_RISK_THRESHOLD || 85);
    const threshold = configured >= 50 && configured <= 100 ? configured : 85;
    return { status: 'CHECKED', ...data, flagged: !data.valid || data.fraud_score >= threshold ||
      Boolean(data.recent_abuse || data.spammer || data.risky) };
  } catch {
    return { status: 'UNAVAILABLE' };
  }
}

export async function urlReputation(input: string) {
  const url = new URL(input);
  if (!['https:', 'http:'].includes(url.protocol) || url.username || url.password) return { status: 'INVALID' };
  const key = process.env.SAFE_BROWSING_API_KEY;
  if (!key) return { status: 'UNCONFIGURED' };
  try {
    url.hash = '';
    const response = await fetch(`https://safebrowsing.googleapis.com/v4/threatMatches:find?key=${encodeURIComponent(key)}`, {
      method: 'POST', signal: AbortSignal.timeout(4000), headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ threatInfo: {
        threatTypes: ['MALWARE', 'SOCIAL_ENGINEERING', 'UNWANTED_SOFTWARE', 'POTENTIALLY_HARMFUL_APPLICATION'],
        platformTypes: ['ANY_PLATFORM'], threatEntryTypes: ['URL'], threatEntries: [{ url: url.href }],
      } }),
    });
    if (!response.ok) return { status: 'UNAVAILABLE' };
    const data = z.object({ matches: z.array(z.object({ threatType: z.string() })).optional() }).parse(await response.json());
    const threats = data.matches?.map(match => match.threatType) ?? [];
    return { status: 'CHECKED', threats };
  } catch {
    return { status: 'UNAVAILABLE' };
  }
}
