import type { Firestore } from 'firebase-admin/firestore';
import type { Messaging } from 'firebase-admin/messaging';
import { escalateDueIncidents, pendingIncidents } from './incidents.js';
import { dispatchQueued } from './push.js';

const report = () => process.stderr.write('Safety worker could not finish processing.\n');

export function startSafetyWorker(db: Firestore, messaging: Messaging) {
  let deadlineTimer: ReturnType<typeof setTimeout> | undefined;
  let escalationWatch: (() => void) | undefined;
  const attachDeadline = () => {
    escalationWatch?.();
    escalationWatch = pendingIncidents(db).limit(1).onSnapshot(snapshot => {
      if (deadlineTimer) clearTimeout(deadlineTimer);
      const due = snapshot.docs[0]?.get('escalationDeadline') as number | undefined;
      if (!due) return;
      deadlineTimer = setTimeout(() => {
        void escalateDueIncidents(db).catch(() => {
          report();
          setTimeout(attachDeadline, 5000).unref();
        });
      }, Math.max(0, due - Date.now())).unref();
    }, () => { report(); setTimeout(attachDeadline, 5000).unref(); });
  };
  let pushWatch: (() => void) | undefined;
  const attachPush = () => {
    pushWatch?.();
    pushWatch = db.collection('guardianAlerts').where('status', '==', 'QUEUED').limit(25).onSnapshot(snapshot => {
      if (!snapshot.docChanges().some(change => change.type === 'added')) return;
      void dispatchQueued(db, messaging).catch(() => {
        report();
        setTimeout(attachPush, 5000).unref();
      });
    }, () => { report(); setTimeout(attachPush, 5000).unref(); });
  };
  attachDeadline();
  attachPush();
}
