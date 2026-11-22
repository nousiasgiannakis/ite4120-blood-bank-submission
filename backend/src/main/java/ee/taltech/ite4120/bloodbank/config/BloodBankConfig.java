package ee.taltech.ite4120.bloodbank.config;

import java.time.LocalDate;

public record BloodBankConfig(
		int shelfLifeDays,
		int minimumDonationMl,
		int maximumDonationMl,
		int cooldownDays,
		int recentDonationWarningDays,
		LocalDate simulatedDate,
		Integer rowsPerPage) {
	public BloodBankConfig {
		if (rowsPerPage == null) rowsPerPage = 10;
	}

	public BloodBankConfig(int shelfLifeDays, int minimumDonationMl, int maximumDonationMl,
			int cooldownDays, int recentDonationWarningDays, LocalDate simulatedDate) {
		this(shelfLifeDays, minimumDonationMl, maximumDonationMl, cooldownDays,
				recentDonationWarningDays, simulatedDate, 10);
	}
}
