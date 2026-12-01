import { getFunctions, httpsCallable } from 'firebase/functions';
import { app } from '../firebase';

const functions = getFunctions(app, 'us-central1');

export async function updateDrawResults(drawId: string, results: string[] | null): Promise<void> {
  const callable = httpsCallable<
    { drawId: string; results: string[] | null },
    { success: boolean }
  >(functions, 'updateDrawResults');
  await callable({ drawId, results });
}
