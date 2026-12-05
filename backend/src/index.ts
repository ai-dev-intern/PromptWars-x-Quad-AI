import { applicationDefault, initializeApp } from 'firebase-admin/app';
import { getAuth } from 'firebase-admin/auth';
import { getFirestore } from 'firebase-admin/firestore';
import { getMessaging } from 'firebase-admin/messaging';
import { createApp } from './app.js';
import { startSafetyWorker } from './services/worker.js';

const projectId = process.env.FIREBASE_PROJECT_ID?.trim();
const firebase = projectId ? initializeApp({ projectId, credential: applicationDefault() }) : undefined;
const cloud = firebase ? { auth: getAuth(firebase), db: getFirestore(firebase) } : undefined;
const app = createApp(cloud);
app.listen(Number(process.env.PORT || 8080), () => {
  process.stdout.write('SAFE Layer API is listening.\n');
});

if (firebase && cloud) startSafetyWorker(cloud.db, getMessaging(firebase));
