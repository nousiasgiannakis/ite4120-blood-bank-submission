package ee.taltech.ite4120.bloodbank.central;

import ee.taltech.ite4120.bloodbank.model.Operation;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("test & !local")
public class MockCentralAuthorityAdapter implements CentralAuthorityAdapter {
	private boolean available = true;

	public void setAvailable(boolean available) {
		this.available = available;
	}

	@Override
	public CentralConfirmation confirm(Operation operation) {
		if (!available) {
			throw new CentralAuthorityUnavailableException("central authority unavailable");
		}
		return new CentralConfirmation("MOCK-" + operation.getOperationCode(), "AVAILABLE");
	}
}
