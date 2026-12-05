import { applicationDefault, initializeApp } from 'firebase-admin/app';
import { getFirestore } from 'firebase-admin/firestore';

const [uid, decision, confirmation] = process.argv.slice(2);
if (!process.env.FIREBASE_PROJECT_ID || !uid || !/^[A-Za-z0-9_-]{8,80}$/.test(uid) ||
    !['Verified', 'Rejected', 'Expired'].includes(decision) || confirmation !== '--synthetic-proof-reviewed') {
  process.stderr.write('Usage: node --env-file-if-exists=.env backend/scripts/review-guardian.mjs UID Verified|Rejected|Expired --synthetic-proof-reviewed\n');
  process.exit(1);
}
const db = getFirestore(initializeApp({ projectId: process.env.FIREBASE_PROJECT_ID, credential: applicationDefault() }));
try {
  await db.runTransaction(async tx => {
    const user = await tx.get(db.doc(`users/${uid}`));
    const profile = db.doc(`guardianProfiles/${uid}`);
    const review = await tx.get(profile);
    if (user.get('role') !== 'GUARDIAN' || !review.exists ||
        (decision === 'Verified' && (!review.get('assessmentPassed') || review.get('verificationStatus') !== 'Under Review'))) {
      throw new Error('Guardian is not ready for this review.');
    }
    tx.update(profile, { verificationStatus: decision, ageVerified: decision === 'Verified',
      educationVerified: decision === 'Verified', verificationMethod: 'Synthetic proof reviewed outside the app', reviewedAt: Date.now() });
  });
  process.stdout.write('Demonstration review status saved.\n');
} catch {
  process.stderr.write('Could not save the demonstration review. Verify the account and operator access.\n');
  process.exitCode = 1;
}
