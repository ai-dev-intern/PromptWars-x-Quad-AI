import { type Request } from 'express';
import type { Cloud } from '../app.js';
import { HttpError } from '../domain/errors.js';

export function cloudOrThrow(cloud?: Cloud): Cloud {
  if (!cloud) throw new HttpError(503, 'Cloud services have not been configured.');
  return cloud;
}

export async function authenticate(req: Request, cloud: Cloud) {
  const token = req.get('Authorization')?.match(/^Bearer ([\w.-]+)$/)?.[1];
  if (!token || token.length > 4096) throw new HttpError(401, 'Sign in to continue.');
  try {
    return await cloud.auth.verifyIdToken(token, true);
  } catch {
    throw new HttpError(401, 'Sign in again to continue.');
  }
}
