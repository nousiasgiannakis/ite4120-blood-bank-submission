package ee.taltech.ite4120.bloodbank.config;

import java.time.LocalDate;

public record BloodBankConfig(
		int shelfLifeDays,
		int minimumDonationMl,
		int maximumDonationMl,
		int cooldownDays,
		int recentDonationWarningDays,
		LocalDate simulatedDate) {
}
