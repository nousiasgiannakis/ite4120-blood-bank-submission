import type { ReactElement } from 'react';
import { Route } from 'react-router-dom';
import { BloodBankApp } from './BloodBankApp';

export const routes: ReactElement[] = [
  <Route key="bloodbank" path="/bloodbank/*" element={<BloodBankApp />} />,
];
