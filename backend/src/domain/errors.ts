export class HttpError extends Error {
  constructor(readonly status: number, message: string) {
    super(message);
  }
}

export function requireValue<T>(value: T | undefined | null, error: HttpError): T {
  if (value == null) throw error;
  return value;
}
