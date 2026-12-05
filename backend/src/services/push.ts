import type { Firestore } from 'firebase-admin/firestore';
import type { Messaging } from 'firebase-admin/messaging';
import { slots } from './guardians.js';

export async function dispatchQueued(db: Firestore, messaging: Messaging) {
  const queue = await db.collection('guardianAlerts').where('status', '==', 'QUEUED').limit(25).get();
  for (const item of queue.docs) {
    const event = await db.runTransaction(async tx => {
      const row = await tx.get(item.ref);
      if (row.get('status') !== 'QUEUED') return null;
      const owner = row.get('protectedUserId') as string;
      const guardian = row.get('recipientGuardianId') as string;
      const incidentId = row.get('incidentId') as string;
      const circle = await tx.get(db.doc(`guardianCircles/${owner}`));
      const incident = await tx.get(db.doc(`users/${owner}/incidents/${incidentId}`));
      const verified = await tx.get(db.doc(`guardianProfiles/${guardian}`));
      if (!slots.some(slot => circle.get(slot) === guardian) || incident.get('status') === 'RESOLVED' ||
          verified.get('verificationStatus') !== 'Verified') {
        tx.update(item.ref, { status: 'CANCELLED' });
        return null;
      }
      tx.update(item.ref, { status: 'SENDING' });
      return { guardian };
    });
    if (!event) continue;
    try {
      const tokens = await db.collection(`users/${event.guardian}/deviceTokens`).limit(10).get();
      const results = await Promise.allSettled(tokens.docs.map(token => messaging.send({
        token: token.get('registrationToken') as string,
        android: { priority: 'high' },
        data: { type: 'SAFETY_ALERT' },
      })));
      const delivered = results.some(value => value.status === 'fulfilled');
      await item.ref.update({ status: delivered ? 'PUSH_ACCEPTED' : 'IN_APP_ONLY', sentAt: delivered ? Date.now() : null });
    } catch {
      await item.ref.update({ status: 'IN_APP_ONLY' });
    }
  }
}
