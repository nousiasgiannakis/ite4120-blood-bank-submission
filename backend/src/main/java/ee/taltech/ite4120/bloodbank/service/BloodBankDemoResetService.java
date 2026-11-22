package ee.taltech.ite4120.bloodbank.service;

import ee.taltech.ite4120.bloodbank.config.BloodBankConfig;
import ee.taltech.ite4120.bloodbank.config.BloodBankSettings;
import ee.taltech.ite4120.bloodbank.repository.BloodBankDemoFixture;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("local")
public class BloodBankDemoResetService {
	private final BloodBankSettings settings;
	private final BloodBankDemoFixture fixture;

	public BloodBankDemoResetService(BloodBankSettings settings, BloodBankDemoFixture fixture) {
		this.settings = settings;
		this.fixture = fixture;
	}

	@Transactional
	public BloodBankConfig reset() {
		settings.lockForUpdate();
		BloodBankConfig old = settings.get();
		BloodBankConfig updated = new BloodBankConfig(40, old.minimumDonationMl(), old.maximumDonationMl(),
				old.cooldownDays(), old.recentDonationWarningDays(), old.simulatedDate(), old.rowsPerPage());
		fixture.lockBusinessTables();
		settings.update(updated);
		fixture.clear();
		fixture.seed(updated);
		return updated;
	}
}
