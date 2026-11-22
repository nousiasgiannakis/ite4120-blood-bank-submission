import type { ReactElement } from 'react';
import { Route } from 'react-router-dom';
import { BloodBankApp } from './BloodBankApp';
import { DonorDetail } from './DonorDetail';

export const routes: ReactElement[] = [
  <Route key="bloodbank-donor" path="/bloodbank/donors/:id" element={<DonorDetail />} />,
  <Route key="bloodbank" path="/bloodbank/*" element={<BloodBankApp />} />,
];
