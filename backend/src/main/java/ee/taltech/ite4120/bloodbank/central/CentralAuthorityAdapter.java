package ee.taltech.ite4120.bloodbank.central;

import ee.taltech.ite4120.bloodbank.model.Operation;

public interface CentralAuthorityAdapter {
	CentralConfirmation confirm(Operation operation);
}
