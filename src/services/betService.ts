import { FirebaseError } from 'firebase/app';
import { getFunctions, httpsCallable } from 'firebase/functions';
import { app } from '../firebase';
import { SaleBlockedError } from '../utils/serverTime';

export interface BetLimitRequest {
  drawId: string;
  type: 'PALÉ' | 'BILLETE' | 'BILLETE_ESPECIAL';
  number: string;
  amount: number;
}

interface BetLimitValidation {
  success: boolean;
  message?: string;
}

const functions = getFunctions(app, 'us-central1');

function throwCallableError(error: unknown): never {
  if (error instanceof FirebaseError && error.code === 'functions/failed-precondition') {
    throw new SaleBlockedError(error.message);
  }
  throw error;
}

export async function validateTicketBetLimits(
  bets: BetLimitRequest[],
  excludedTicketId?: string,
): Promise<BetLimitValidation> {
  try {
    const callable = httpsCallable<
      { bets: BetLimitRequest[]; excludedTicketId?: string },
      BetLimitValidation
    >(functions, 'validateTicketBetLimits');
    const result = await callable({ bets, excludedTicketId });
    return result.data;
  } catch (error) {
    throwCallableError(error);
  }
}

export function warmUpBetValidation(): void {
  validateTicketBetLimits([]).catch(() => undefined);
}
