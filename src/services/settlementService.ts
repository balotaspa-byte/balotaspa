import { getFunctions, httpsCallable } from 'firebase/functions';
import type { User } from '../store/useStore';
import { app } from '../firebase';
import { normalizeUserRole } from '../utils/helpers';

interface SettlementUserProfile {
  id: string;
  name: string;
  username: string;
  role: User['role'];
  status: User['status'];
  commission: number;
  sellerId?: string;
}

const functions = getFunctions(app, 'us-central1');

export async function getSettlementUsers(): Promise<User[]> {
  const callable = httpsCallable<void, { users: SettlementUserProfile[] }>(
    functions,
    'getSettlementUsers',
  );
  const result = await callable();
  return result.data.users.map((user) => ({
    ...user,
    role: normalizeUserRole(user.role) ?? 'USUARIO',
  }));
}
