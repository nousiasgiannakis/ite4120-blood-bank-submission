package ee.taltech.ite4120.bloodbank;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ee.taltech.ite4120.bloodbank.central.MockCentralAuthorityAdapter;
import ee.taltech.ite4120.bloodbank.config.BloodBankConfig;
import ee.taltech.ite4120.bloodbank.model.Donation;
import ee.taltech.ite4120.bloodbank.model.Donor;
import ee.taltech.ite4120.bloodbank.model.Operation;
import ee.taltech.ite4120.bloodbank.model.UnitEvent;
import ee.taltech.ite4120.bloodbank.model.BloodUnit;
import ee.taltech.ite4120.bloodbank.service.BloodBankService;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.helex.commons.exception.ApiClientException;
import org.helex.commons.exception.ConflictException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
@SpringBootTest
@ActiveProfiles("test")
class BloodBankBusinessRulesIT {

	@Container
	@ServiceConnection
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18-alpine");

	@Autowired
	BloodBankService service;

	@Autowired
	MockCentralAuthorityAdapter centralAuthority;

	@BeforeEach
	void resetCentralAuthorityAndConfig() {
		centralAuthority.setAvailable(true);
		service.updateConfiguration(new BloodBankConfig(42, 400, 550, 90, 90, LocalDate.now()));
	}

	@Test
	void rejectedDonationDoesNotCreateBloodUnitAndStartsCooldown() {
		Donor donor = service.createDonor(donor("DN-R-001", "O_NEG"));

		Donation donation = service.createDonation(donation(donor.getId(), "REJECTED", 450));

		assertThat(donation.getResult()).isEqualTo("REJECTED");
		assertThatThrownBy(() -> service.requireUnitByDonation(donation.getId()))
				.isInstanceOf(org.helex.commons.exception.NotFoundException.class);
		assertThatThrownBy(() -> service.createDonation(donation(donor.getId(), "ACCEPTED", 450)))
				.isInstanceOf(ConflictException.class)
				.hasMessageContaining("cooldown");
		service.advanceClock(90);
		assertThat(service.createDonation(donation(donor.getId(), "ACCEPTED", 450)).getResult())
				.isEqualTo("ACCEPTED");
	}

	@Test
	void acceptedDonationCreatesOneAvailableUnitAndDonationEvent() {
		Donor donor = service.createDonor(donor("DN-A-001", "A_POS"));

		Donation donation = service.createDonation(donation(donor.getId(), "ACCEPTED", 450));
		BloodUnit unit = service.requireUnitByDonation(donation.getId());

		assertThat(unit.getStatus()).isEqualTo("AVAILABLE");
		assertThat(service.events(unit.getId()).stream()
				.map(UnitEvent::getEventType)
				.filter(type -> type.equals("DONATED") || type.equals("AVAILABLE"))
				.count()).isEqualTo(2);
	}

	@Test
	void incompatibleUnitCannotBeAllocated() {
		Donor donor = service.createDonor(donor("DN-X-001", "A_POS"));
		Donation donation = service.createDonation(donation(donor.getId(), "ACCEPTED", 450));
		BloodUnit unit = service.requireUnitByDonation(donation.getId());
		Operation operation = service.createOperation(operation("OP-O-001", "O_NEG", 1));

		assertThatThrownBy(() -> service.allocateUnit(operation.getId(), unit.getId()))
				.isInstanceOf(ApiClientException.class)
				.hasMessageContaining("incompatible");
	}

	@Test
	void unitCannotBeAllocatedTwice() {
		Donor donor = service.createDonor(donor("DN-D-001", "O_NEG"));
		Donation donation = service.createDonation(donation(donor.getId(), "ACCEPTED", 450));
		BloodUnit unit = service.requireUnitByDonation(donation.getId());
		Operation first = service.createOperation(operation("OP-D-001", "O_NEG", 1));
		Operation second = service.createOperation(operation("OP-D-002", "O_NEG", 1));

		service.allocateUnit(first.getId(), unit.getId());

		assertThatThrownBy(() -> service.allocateUnit(second.getId(), unit.getId()))
				.isInstanceOf(ConflictException.class)
				.hasMessageContaining("already allocated");
	}

	@Test
	void transfusionRequiresReservationForSelectedOperation() {
		Donor donor = service.createDonor(donor("DN-T-001", "O_NEG"));
		Donation donation = service.createDonation(donation(donor.getId(), "ACCEPTED", 450));
		BloodUnit unit = service.requireUnitByDonation(donation.getId());
		Operation operation = service.createOperation(operation("OP-T-001", "O_NEG", 1));

		assertThatThrownBy(() -> service.transfuseUnit(unit.getId(), operation.getId()))
				.isInstanceOf(ConflictException.class)
				.hasMessageContaining("reserved");
	}

	@Test
	void unitEventHistoryIsAppendOnlyAndChronological() {
		Donor donor = service.createDonor(donor("DN-E-001", "O_NEG"));
		Donation donation = service.createDonation(donation(donor.getId(), "ACCEPTED", 450));
		BloodUnit unit = service.requireUnitByDonation(donation.getId());
		List<UnitEvent> before = service.events(unit.getId());

		service.discardUnit(unit.getId(), "Test discard");
		List<UnitEvent> after = service.events(unit.getId());

		assertThat(after).hasSizeGreaterThan(before.size());
		assertThat(after.subList(0, before.size()).stream().map(UnitEvent::getId).toList())
				.containsExactlyElementsOf(before.stream().map(UnitEvent::getId).toList());
		assertThat(after).extracting(UnitEvent::getOccurredAt)
				.isSortedAccordingTo(OffsetDateTime::compareTo);
	}

	@Test
	void mockXRoadFailureDoesNotChangeLocalAllocation() {
		Donor donor = service.createDonor(donor("DN-XR-001", "O_NEG"));
		Donation donation = service.createDonation(donation(donor.getId(), "ACCEPTED", 450));
		BloodUnit unit = service.requireUnitByDonation(donation.getId());
		Operation operation = service.createOperation(operation("OP-XR-001", "O_NEG", 1));
		service.allocateUnit(operation.getId(), unit.getId());
		centralAuthority.setAvailable(false);

		assertThatThrownBy(() -> service.confirmCentralAuthority(operation.getId()))
				.isInstanceOf(ApiClientException.class)
				.hasMessageContaining("central authority unavailable");

		assertThat(service.requireUnit(unit.getId()).getStatus()).isEqualTo("RESERVED");
		assertThat(service.requireOperation(operation.getId()).getStatus()).isEqualTo("PLANNED");
	}

	@Test
	void pastDonationDateAndVolumeCanBeCorrected() {
		Donor donor = service.createDonor(donor("DN-C-001", "O_NEG"));
		Donation donation = service.createDonation(donation(donor.getId(), "ACCEPTED", 450));
		BloodUnit unit = service.requireUnitByDonation(donation.getId());

		Donation correction = new Donation();
		correction.setDonorId(donor.getId());
		correction.setDonatedOn(LocalDate.now().minusDays(2));
		correction.setVolumeMl(480);
		correction.setResult("ACCEPTED");
		Donation updated = service.updateDonation(donation.getId(), correction);

		assertThat(updated.getVolumeMl()).isEqualTo(480);
		assertThat(service.requireUnit(unit.getId()).getStatus()).isEqualTo("AVAILABLE");
		assertThat(service.events(unit.getId())).hasSizeGreaterThanOrEqualTo(2);
	}

	@Test
	void acceptedDonationCannotBeRejectedAfterUnitIsReserved() {
		Donor donor = service.createDonor(donor("DN-RC-001", "O_NEG"));
		Donation donation = service.createDonation(donation(donor.getId(), "ACCEPTED", 450));
		BloodUnit unit = service.requireUnitByDonation(donation.getId());
		Operation operation = service.createOperation(operation("OP-RC-001", "O_NEG", 1));
		service.allocateUnit(operation.getId(), unit.getId());

		Donation correction = new Donation();
		correction.setDonorId(donor.getId());
		correction.setDonatedOn(donation.getDonatedOn());
		correction.setVolumeMl(donation.getVolumeMl());
		correction.setResult("REJECTED");

		assertThatThrownBy(() -> service.updateDonation(donation.getId(), correction))
				.isInstanceOf(ConflictException.class)
				.hasMessageContaining("unit is reserved");

		assertThat(service.requireUnit(unit.getId()).getStatus()).isEqualTo("RESERVED");
	}

	@Test
	void presenterCanConfigureShelfLifeAndCollectionRange() {
		LocalDate today = LocalDate.now();
		service.updateConfiguration(new BloodBankConfig(30, 350, 600, 90, 90, today));
		Donor donor = service.createDonor(donor("DN-CFG-001", "O_NEG"));
		Donation donation = service.createDonation(donation(donor.getId(), "ACCEPTED", 500));

		BloodUnit unit = service.requireUnitByDonation(donation.getId());

		assertThat(unit.getExpiresOn()).isEqualTo(today.minusDays(1).plusDays(30));
		assertThat(service.configuration().minimumDonationMl()).isEqualTo(350);
		assertThatThrownBy(() -> service.createDonation(donation(donor.getId(), "ACCEPTED", 601)))
				.isInstanceOf(ApiClientException.class)
				.hasMessageContaining("between 1 and 600");
	}

	@Test
	void acceptedDonationStartsCooldown() {
		Donor donor = service.createDonor(donor("DN-ACCEPT-COOLDOWN-001", "O_NEG"));
		service.createDonation(donation(donor.getId(), "ACCEPTED", 450));

		assertThatThrownBy(() -> service.createDonation(donation(donor.getId(), "ACCEPTED", 450)))
				.isInstanceOf(ConflictException.class)
				.hasMessageContaining("cooldown");

		service.advanceClock(90);
		assertThat(service.createDonation(donation(donor.getId(), "ACCEPTED", 450)).getResult())
				.isEqualTo("ACCEPTED");
	}

	@Test
	void lowVolumeCollectionIsRecordedDiscardedAndStartsCooldown() {
		Donor donor = service.createDonor(donor("DN-LOW-001", "O_NEG"));
		Donation low = service.createDonation(donation(donor.getId(), "ACCEPTED", 350));
		BloodUnit unit = service.requireUnitByDonation(low.getId());

		assertThat(low.getResult()).isEqualTo("LOW_VOLUME");
		assertThat(unit.getStatus()).isEqualTo("DISCARDED");
		assertThatThrownBy(() -> service.createDonation(donation(donor.getId(), "ACCEPTED", 450)))
				.isInstanceOf(ConflictException.class)
				.hasMessageContaining("cooldown");

		service.advanceClock(90);
		assertThat(service.createDonation(donation(donor.getId(), "ACCEPTED", 450)).getResult())
				.isEqualTo("ACCEPTED");
	}

	@Test
	void recentDonationWarningIsIndependentAfterConfiguredCooldownEnds() {
		service.updateConfiguration(new BloodBankConfig(42, 400, 550, 30, 90, LocalDate.now()));
		Donor donor = service.createDonor(donor("DN-REC-001", "O_NEG"));
		Donation first = service.createDonation(donation(donor.getId(), "ACCEPTED", 450));
		service.advanceClock(30);

		assertThat(service.recentDonations(donor.getId()))
				.extracting(Donation::getId)
				.contains(first.getId());
		assertThat(service.createDonation(donation(donor.getId(), "ACCEPTED", 450)).getId())
				.isNotEqualTo(first.getId());
	}

	@Test
	void quarantineReleasesReservationAndKeepsUnitTraceable() {
		Donor donor = service.createDonor(donor("DN-Q-001", "O_NEG"));
		Donor replacementDonor = service.createDonor(donor("DN-Q-002", "O_NEG"));
		BloodUnit first = service.requireUnitByDonation(service.createDonation(donation(donor.getId(), "ACCEPTED", 450)).getId());
		BloodUnit replacement = service.requireUnitByDonation(service.createDonation(donation(replacementDonor.getId(), "ACCEPTED", 450)).getId());
		Operation operation = service.createOperation(operation("OP-Q-001", "O_NEG", 1));
		service.allocateUnit(operation.getId(), first.getId());

		service.quarantineUnit(first.getId(), "Temperature excursion review");

		assertThat(service.requireUnit(first.getId()).getStatus()).isEqualTo("QUARANTINED");
		assertThat(service.reservedUnits(operation.getId())).isEmpty();
		assertThat(service.requireOperation(operation.getId()).getRequestedBloodTypeCode()).isEqualTo("O_NEG");
		assertThat(service.requireOperation(operation.getId()).getScheduledAt()).isNotNull();
		assertThat(service.requireUnit(replacement.getId()).getStatus()).isEqualTo("AVAILABLE");
		assertThat(service.events(first.getId())).extracting(UnitEvent::getEventType)
				.contains("QUARANTINED");
		assertThat(service.allocateUnit(operation.getId(), replacement.getId()).getStatus()).isEqualTo("RESERVED");
	}

	@Test
	void donorListIncludesLastDonationAndRemainingCooldownDays() {
		Donor donor = service.createDonor(donor("DN-COOLDOWN-001", "O_NEG"));
		Donation accepted = donation(donor.getId(), "ACCEPTED", 450);
		accepted.setDonatedOn(LocalDate.now());
		service.createDonation(accepted);

		service.advanceClock(30);

		Donor listed = service.donors().stream()
				.filter(entry -> entry.getId().equals(donor.getId()))
				.findFirst().orElseThrow();
		assertThat(listed.getLastDonationDate()).isEqualTo(LocalDate.now());
		assertThat(listed.getCooldownDaysRemaining()).isEqualTo(60);
	}

	@Test
	void mistakenDiscardCanBeRestoredBeforeExpiryAndHistoryIsKept() {
		Donor donor = service.createDonor(donor("DN-REST-001", "O_NEG"));
		BloodUnit unit = service.requireUnitByDonation(service.createDonation(donation(donor.getId(), "ACCEPTED", 450)).getId());
		service.discardUnit(unit.getId(), "Mis-entered disposal");

		service.restoreUnit(unit.getId(), "Correction before physical disposal");

		assertThat(service.requireUnit(unit.getId()).getStatus()).isEqualTo("AVAILABLE");
		assertThat(service.events(unit.getId())).extracting(UnitEvent::getEventType)
				.contains("TO_BE_DISCARDED", "RESTORED");
	}

	@Test
	void operationCloseoutReturnsUnusedUnitsToAvailable() {
		List<BloodUnit> units = java.util.stream.IntStream.range(0, 5)
				.mapToObj(i -> {
					Donor donor = service.createDonor(donor("DN-CLOSE-00" + i, "O_NEG"));
					return service.requireUnitByDonation(
							service.createDonation(donation(donor.getId(), "ACCEPTED", 450)).getId());
				})
				.toList();
		Operation operation = service.createOperation(operation("OP-CLOSE-001", "O_NEG", 5));
		units.forEach(unit -> service.allocateUnit(operation.getId(), unit.getId()));

		service.closeOperation(operation.getId(), units.subList(0, 3).stream().map(BloodUnit::getId).toList());

		assertThat(units.subList(0, 3)).allSatisfy(unit ->
				assertThat(service.requireUnit(unit.getId()).getStatus()).isEqualTo("TRANSFUSED"));
		assertThat(units.subList(3, 5)).allSatisfy(unit ->
				assertThat(service.requireUnit(unit.getId()).getStatus()).isEqualTo("AVAILABLE"));
		assertThat(service.requireOperation(operation.getId()).getStatus()).isEqualTo("COMPLETED");
		assertThat(service.events(units.get(3).getId())).extracting(UnitEvent::getEventType)
				.contains("RETURNED");
	}

	@Test
	void advancingPresenterClockExpiresUnitsAndAddsAnEvent() {
		Donor donor = service.createDonor(donor("DN-TIME-001", "O_NEG"));
		BloodUnit unit = service.requireUnitByDonation(service.createDonation(donation(donor.getId(), "ACCEPTED", 450)).getId());

		service.advanceClock(43);

		assertThat(service.requireUnit(unit.getId()).getStatus()).isEqualTo("EXPIRED");
		assertThat(service.events(unit.getId())).extracting(UnitEvent::getEventType)
				.contains("EXPIRED");
		assertThatThrownBy(() -> service.createOperation(operation("OP-PAST-TIME", "O_NEG", 1)))
				.isInstanceOf(ApiClientException.class)
				.hasMessageContaining("simulated date");
	}

	private static Donor donor(String code, String bloodType) {
		Donor donor = new Donor();
		donor.setDonorCode(code);
		donor.setDisplayName("Fictional donor " + code);
		donor.setBloodTypeCode(bloodType);
		return donor;
	}

	private static Donation donation(Long donorId, String result, int volume) {
		Donation donation = new Donation();
		donation.setDonorId(donorId);
		donation.setDonatedOn(LocalDate.now().minusDays(1));
		donation.setVolumeMl(volume);
		donation.setResult(result);
		return donation;
	}

	private static Operation operation(String code, String bloodType, int requiredUnits) {
		Operation operation = new Operation();
		operation.setOperationCode(code);
		operation.setHospitalName("Fictional Hospital");
		operation.setScheduledAt(OffsetDateTime.now().plusDays(7));
		operation.setRequestedBloodTypeCode(bloodType);
		operation.setRequiredUnits(requiredUnits);
		return operation;
	}
}
