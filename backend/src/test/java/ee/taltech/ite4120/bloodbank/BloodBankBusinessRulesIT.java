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
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.helex.commons.exception.ApiClientException;
import org.helex.commons.exception.ConflictException;
import org.helex.commons.exception.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class BloodBankBusinessRulesIT {

	@Container
	@ServiceConnection
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18-alpine");

	@Autowired
	BloodBankService service;

	@Autowired
	MockCentralAuthorityAdapter centralAuthority;

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Value("${local.server.port}")
	int serverPort;

	@BeforeEach
	void resetCentralAuthorityAndConfig() {
		centralAuthority.setAvailable(true);
		service.updateConfiguration(new BloodBankConfig(42, 400, 550, 90, 90, LocalDate.now()));
	}

	@Test
	void destructiveResetIsUnavailableOutsideLocalProfile() throws Exception {
		int before = jdbcTemplate.queryForObject("select count(*) from bloodbank.donor", Integer.class);
		assertThat(sendJson("POST", "/api/bloodbank/settings/demo/reset", "{}").statusCode()).isEqualTo(404);
		assertThat(jdbcTemplate.queryForObject("select count(*) from bloodbank.donor", Integer.class)).isEqualTo(before);
	}

	@Test
	void presentationSeedDataShowcasesDonationAndUnitLifecycles() {
		List<Donor> donors = service.donors();
		assertThat(donors).extracting(Donor::getDonorCode)
				.contains("D-101", "D-105", "D-106", "D-112")
				.doesNotContain("D-001", "D-002", "D-003", "D-004", "D-005", "D-006", "D-007", "D-008");
		assertThat(donors).filteredOn(donor -> donor.getDonorCode().equals("D-105")).singleElement()
				.satisfies(donor -> assertThat(donor.getCooldownDaysRemaining()).isEqualTo(89));

		List<String> seedUnitCodes = List.of("BU-101", "BU-102", "BU-103", "BU-104", "BU-106", "BU-107",
				"BU-108", "BU-109", "BU-110", "BU-111", "BU-112");
		List<BloodUnit> seedUnits = service.searchUnits(null, null).stream()
				.filter(unit -> seedUnitCodes.contains(unit.getUnitCode())).toList();
		assertThat(seedUnits).hasSize(11);
		assertThat(seedUnits).extracting(BloodUnit::getStatus).containsExactlyInAnyOrder(
				"AVAILABLE", "AVAILABLE", "AVAILABLE", "AVAILABLE", "AVAILABLE", "RESERVED", "DISCARDED",
				"QUARANTINED", "TO_BE_DISCARDED", "TO_BE_DISCARDED", "TRANSFUSED");

		Operation scheduled = service.operations().stream().filter(operation -> operation.getOperationCode().equals("OP-101"))
				.findFirst().orElseThrow();
		assertThat(scheduled.getRequiredUnits()).isEqualTo(2);
		assertThat(scheduled.getAllocatedUnits()).isEqualTo(1);
		assertThat(service.operations()).extracting(Operation::getStatus).contains("COMPLETED");
		assertThat(service.events(seedUnits.stream().filter(unit -> unit.getUnitCode().equals("BU-111")).findFirst().orElseThrow().getId()))
				.extracting(UnitEvent::getEventType).contains("TRANSFUSED");
		assertThat(service.events(seedUnits.stream().filter(unit -> unit.getUnitCode().equals("BU-112")).findFirst().orElseThrow().getId()))
				.extracting(UnitEvent::getEventType).contains("RETURNED");
	}

	@Test
	void presentationDonorsWithElapsedCooldownCanDonateImmediately() {
		List<Donor> donors = service.donors().stream()
				.filter(donor -> List.of("D-113", "D-114").contains(donor.getDonorCode()))
				.toList();
		assertThat(donors).hasSize(2).allSatisfy(donor -> {
			assertThat(donor.getLastDonationDate()).isBefore(LocalDate.now().minusDays(90));
			assertThat(donor.getCooldownDaysRemaining()).isZero();
		});

		Donation donation = service.createDonation(donation(donors.getFirst().getId(), "ACCEPTED", 450));

		assertThat(donation.getResult()).isEqualTo("ACCEPTED");
		assertThat(service.requireUnitByDonation(donation.getId()).getStatus()).isEqualTo("QUARANTINED");
	}

	@Test
	void openApiDocumentsOnlyBloodBankEndpointsAndModels() throws Exception {
		HttpRequest request = HttpRequest.newBuilder()
				.uri(URI.create("http://localhost:" + serverPort + "/v3/api-docs"))
				.GET().build();
		HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body()).contains("/api/bloodbank/donors", "Blood bank")
				.doesNotContain("/api/animals", "AnimalQueryParams", "OwnerInfo", "/mock-registry");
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
	void acceptedDonationCreatesOneQuarantinedUnitAndDonationEvent() {
		Donor donor = service.createDonor(donor("DN-A-001", "A_POS"));

		Donation donation = service.createDonation(donation(donor.getId(), "ACCEPTED", 450));
		BloodUnit unit = service.requireUnitByDonation(donation.getId());

		assertThat(unit.getStatus()).isEqualTo("QUARANTINED");
		assertThat(service.events(unit.getId()).stream()
				.map(UnitEvent::getEventType)
				.filter(type -> type.equals("DONATED") || type.equals("QUARANTINED"))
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
		service.restoreUnit(unit.getId(), "Testing complete");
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
		service.restoreUnit(unit.getId(), "Testing complete");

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
		service.restoreUnit(unit.getId(), "Testing complete");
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
		assertThat(service.requireUnit(unit.getId()).getStatus()).isEqualTo("QUARANTINED");
		assertThat(service.events(unit.getId())).hasSizeGreaterThanOrEqualTo(3);
	}

	@Test
	void acceptedDonationCannotBeRejectedAfterUnitIsReserved() {
		Donor donor = service.createDonor(donor("DN-RC-001", "O_NEG"));
		Donation donation = service.createDonation(donation(donor.getId(), "ACCEPTED", 450));
		BloodUnit unit = service.requireUnitByDonation(donation.getId());
		Operation operation = service.createOperation(operation("OP-RC-001", "O_NEG", 1));
		service.restoreUnit(unit.getId(), "Testing complete");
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
		service.restoreUnit(first.getId(), "Testing complete");
		service.restoreUnit(replacement.getId(), "Testing complete");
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
		service.restoreUnit(unit.getId(), "Testing complete");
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
					BloodUnit unit = service.requireUnitByDonation(
							service.createDonation(donation(donor.getId(), "ACCEPTED", 450)).getId());
					service.restoreUnit(unit.getId(), "Testing complete");
					return unit;
				})
				.toList();
		Operation operationRequest = operation("OP-CLOSE-001", "O_NEG", 5);
		operationRequest.setScheduledAt(service.configuration().simulatedDate().atTime(10, 0).atOffset(OffsetDateTime.now().getOffset()));
		Operation operation = service.createOperation(operationRequest);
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

		assertThat(service.requireUnit(unit.getId()).getStatus()).isEqualTo("TO_BE_DISCARDED");
		assertThat(service.events(unit.getId())).extracting(UnitEvent::getEventType)
				.contains("EXPIRED");
		assertThatThrownBy(() -> service.restoreUnit(unit.getId(), "Expired unit"))
				.isInstanceOf(ConflictException.class)
				.hasMessageContaining("expired");
		assertThatThrownBy(() -> service.createOperation(operation("OP-PAST-TIME", "O_NEG", 1)))
				.isInstanceOf(ApiClientException.class)
				.hasMessageContaining("simulated date");

		service.updateConfiguration(new BloodBankConfig(42, 400, 550, 90, 90, unit.getExpiresOn().minusDays(1)));
		assertThat(service.restoreUnit(unit.getId(), "Clock corrected to before expiry").getStatus()).isEqualTo("AVAILABLE");
	}

	@Test
	void newlyAcceptedDonationsAreQuarantinedUntilExplicitlyReleased() {
		Donor donor = service.createDonor(donor("DN-QUARANTINE-NEW-001", "O_NEG"));
		Donation donation = service.createDonation(donation(donor.getId(), "ACCEPTED", 450));
		BloodUnit unit = service.requireUnitByDonation(donation.getId());

		assertThat(unit.getStatus()).isEqualTo("QUARANTINED");
		assertThat(service.restoreUnit(unit.getId(), "Testing complete").getStatus()).isEqualTo("AVAILABLE");
		assertThat(service.events(unit.getId())).extracting(UnitEvent::getEventType)
				.contains("DONATED", "QUARANTINED", "RESTORED");
	}

	@Test
	void correctionFromRejectedToAcceptedCreatesQuarantinedUnit() {
		Donor donor = service.createDonor(donor("DN-CORRECT-ACCEPT-001", "O_NEG"));
		Donation rejected = service.createDonation(donation(donor.getId(), "REJECTED", 450));
		Donation correction = new Donation();
		correction.setDonatedOn(rejected.getDonatedOn());
		correction.setVolumeMl(rejected.getVolumeMl());
		correction.setResult("ACCEPTED");

		service.updateDonation(rejected.getId(), correction);

		assertThat(service.requireUnitByDonation(rejected.getId()).getStatus()).isEqualTo("QUARANTINED");
	}

	@Test
	void correctingDonationDateCannotInvalidateAnActiveReservation() {
		Donor donor = service.createDonor(donor("DN-CORRECT-RESERVATION-001", "O_NEG"));
		Donation donation = service.createDonation(donation(donor.getId(), "ACCEPTED", 450));
		BloodUnit unit = service.requireUnitByDonation(donation.getId());
		service.restoreUnit(unit.getId(), "Testing complete");
		Operation operation = service.createOperation(operationAt("OP-CORRECT-RESERVATION-001", LocalDate.now().plusDays(5)));
		service.allocateUnit(operation.getId(), unit.getId());
		LocalDate priorExpiry = unit.getExpiresOn();
		Donation validCorrection = new Donation();
		validCorrection.setDonatedOn(donation.getDonatedOn().minusDays(1));
		validCorrection.setVolumeMl(donation.getVolumeMl());
		validCorrection.setResult("ACCEPTED");

		service.updateDonation(donation.getId(), validCorrection);
		assertThat(service.requireUnit(unit.getId()).getStatus()).isEqualTo("RESERVED");
		assertThat(service.requireUnit(unit.getId()).getExpiresOn()).isAfter(operation.getScheduledAt().toLocalDate());
		assertThat(service.requireUnit(unit.getId()).getExpiresOn()).isBefore(priorExpiry);

		Donation invalidCorrection = new Donation();
		invalidCorrection.setDonatedOn(operation.getScheduledAt().toLocalDate().minusDays(42));
		invalidCorrection.setVolumeMl(donation.getVolumeMl());
		invalidCorrection.setResult("ACCEPTED");
		assertThatThrownBy(() -> service.updateDonation(donation.getId(), invalidCorrection))
				.isInstanceOf(ConflictException.class).hasMessageContaining("reserved unit");
		assertThat(service.requireUnit(unit.getId()).getStatus()).isEqualTo("RESERVED");
	}

	@Test
	void allocationUsesOperationDateAndRescheduleAtomicallyReleasesInvalidReservations() {
		Donor donor = service.createDonor(donor("DN-RESCHEDULE-EXPIRY-001", "O_NEG"));
		BloodUnit unit = service.requireUnitByDonation(service.createDonation(donation(donor.getId(), "ACCEPTED", 450)).getId());
		service.restoreUnit(unit.getId(), "Testing complete");
		Operation operation = service.createOperation(operationAt("OP-RESCHEDULE-EXPIRY-001", LocalDate.now().plusDays(5)));
		LocalDate expiry = unit.getExpiresOn();

		service.updateOperation(operation.getId(), expiry.atTime(10, 0).atOffset(OffsetDateTime.now().getOffset()), "ROOM-01", 1);
		assertThatThrownBy(() -> service.allocateUnit(operation.getId(), unit.getId()))
				.isInstanceOf(ConflictException.class).hasMessageContaining("operation date");

		service.updateOperation(operation.getId(), LocalDate.now().plusDays(5).atTime(10, 0)
				.atOffset(OffsetDateTime.now().getOffset()), "ROOM-01", 1);
		service.allocateUnit(operation.getId(), unit.getId());
		service.updateOperation(operation.getId(), expiry.atTime(10, 0).atOffset(OffsetDateTime.now().getOffset()), "ROOM-01", 1);

		assertThat(service.reservedUnits(operation.getId())).isEmpty();
		assertThat(service.requireUnit(unit.getId()).getStatus()).isEqualTo("AVAILABLE");
		assertThat(service.events(unit.getId())).extracting(UnitEvent::getEventType).contains("RESERVED", "RETURNED");
	}

	@Test
	void reschedulingUsesUtcOperationDateForExpiry() {
		LocalDate today = service.configuration().simulatedDate();
		Donor donor = service.createDonor(donor("DN-UTC-RESCHEDULE-001", "O_NEG"));
		Donation donation = donation(donor.getId(), "ACCEPTED", 450);
		donation.setDonatedOn(today.minusDays(41));
		BloodUnit unit = service.requireUnitByDonation(service.createDonation(donation).getId());
		service.restoreUnit(unit.getId(), "Testing complete");
		Operation operation = service.createOperation(operationAt("OP-UTC-RESCHEDULE-001", today));
		service.allocateUnit(operation.getId(), unit.getId());

		OffsetDateTime nearMidnightWithOffset = today.atTime(23, 30).atOffset(java.time.ZoneOffset.ofHours(-3));
		service.updateOperation(operation.getId(), nearMidnightWithOffset, "ROOM-01", 1);

		assertThat(service.reservedUnits(operation.getId())).isEmpty();
		assertThat(service.requireUnit(unit.getId()).getStatus()).isEqualTo("AVAILABLE");
	}

	@Test
	void lockingMissingOperationOrUnitStillReturnsNotFound() {
		Long missingId = Long.MAX_VALUE;
		assertThatThrownBy(() -> service.updateOperation(missingId, OffsetDateTime.now(), "ROOM-01", 1))
				.isInstanceOf(NotFoundException.class);
		assertThatThrownBy(() -> service.allocateUnit(missingId, missingId))
				.isInstanceOf(NotFoundException.class);

		Operation operation = service.createOperation(operation("OP-MISSING-UNIT-001", "O_NEG", 1));
		assertThatThrownBy(() -> service.allocateUnit(operation.getId(), missingId))
				.isInstanceOf(NotFoundException.class);
		assertThatThrownBy(() -> service.restoreUnit(missingId, "Unknown unit"))
				.isInstanceOf(NotFoundException.class);
	}

	@Test
	void rejectedAndLowVolumeDonationUnitsCannotBeReleased() {
		Donor rejectedDonor = service.createDonor(donor("DN-RESTORE-REJECTED-001", "O_NEG"));
		Donation rejected = service.createDonation(donation(rejectedDonor.getId(), "ACCEPTED", 450));
		BloodUnit rejectedUnit = service.requireUnitByDonation(rejected.getId());
		Donation rejectedCorrection = new Donation();
		rejectedCorrection.setDonatedOn(rejected.getDonatedOn());
		rejectedCorrection.setVolumeMl(rejected.getVolumeMl());
		rejectedCorrection.setResult("REJECTED");
		service.updateDonation(rejected.getId(), rejectedCorrection);
		assertThat(service.requireUnit(rejectedUnit.getId()).getStatus()).isEqualTo("TO_BE_DISCARDED");
		assertThatThrownBy(() -> service.restoreUnit(rejectedUnit.getId(), "Cannot release rejected donation"))
				.isInstanceOf(ConflictException.class).hasMessageContaining("rejected");

		Donor lowVolumeDonor = service.createDonor(donor("DN-RESTORE-LOW-VOLUME-001", "O_NEG"));
		Donation lowVolume = service.createDonation(donation(lowVolumeDonor.getId(), "ACCEPTED", 450));
		BloodUnit lowVolumeUnit = service.requireUnitByDonation(lowVolume.getId());
		Donation lowVolumeCorrection = new Donation();
		lowVolumeCorrection.setDonatedOn(lowVolume.getDonatedOn());
		lowVolumeCorrection.setVolumeMl(350);
		lowVolumeCorrection.setResult("ACCEPTED");
		service.updateDonation(lowVolume.getId(), lowVolumeCorrection);
		assertThat(service.requireUnit(lowVolumeUnit.getId()).getStatus()).isEqualTo("DISCARDED");
		jdbcTemplate.update("update bloodbank.blood_unit set status = 'QUARANTINED' where id = ?", lowVolumeUnit.getId());
		assertThatThrownBy(() -> service.restoreUnit(lowVolumeUnit.getId(), "Cannot release low-volume donation"))
				.isInstanceOf(ConflictException.class).hasMessageContaining("low-volume");
	}

	@Test
	void resultCorrectionCannotChangePhysicallyDiscardedUnitsIncludingLegacyDiscardedStatus() {
		Donor confirmedDonor = service.createDonor(donor("DN-DISCARD-CORRECTION-001", "O_NEG"));
		Donation confirmed = service.createDonation(donation(confirmedDonor.getId(), "ACCEPTED", 450));
		BloodUnit confirmedUnit = service.requireUnitByDonation(confirmed.getId());
		service.markUnitForDiscard(confirmedUnit.getId(), "Discard approved");
		service.confirmDiscardUnit(confirmedUnit.getId(), "Physically discarded");
		Donation rejectedCorrection = new Donation();
		rejectedCorrection.setDonatedOn(confirmed.getDonatedOn());
		rejectedCorrection.setVolumeMl(confirmed.getVolumeMl());
		rejectedCorrection.setResult("REJECTED");
		assertThatThrownBy(() -> service.updateDonation(confirmed.getId(), rejectedCorrection))
				.isInstanceOf(ConflictException.class).hasMessageContaining("discarded");

		Donor legacyDonor = service.createDonor(donor("DN-LEGACY-DISCARD-CORRECTION-001", "O_NEG"));
		Donation legacy = service.createDonation(donation(legacyDonor.getId(), "ACCEPTED", 450));
		BloodUnit legacyUnit = service.requireUnitByDonation(legacy.getId());
		jdbcTemplate.update("update bloodbank.blood_unit set status = 'DISCARDED' where id = ?", legacyUnit.getId());
		assertThatThrownBy(() -> service.updateDonation(legacy.getId(), rejectedCorrection))
				.isInstanceOf(ConflictException.class).hasMessageContaining("discarded");
	}

	@Test
	void reservedDonationCorrectionExpiryMustRemainAfterSimulatedDateForPastOperation() {
		Donor donor = service.createDonor(donor("DN-CORRECT-PAST-OP-001", "O_NEG"));
		Donation donation = service.createDonation(donation(donor.getId(), "ACCEPTED", 450));
		BloodUnit unit = service.requireUnitByDonation(donation.getId());
		service.restoreUnit(unit.getId(), "Testing complete");
		Operation operation = service.createOperation(operationAt("OP-CORRECT-PAST-001", LocalDate.now().plusDays(5)));
		service.allocateUnit(operation.getId(), unit.getId());
		service.updateOperation(operation.getId(), LocalDate.now().minusDays(1).atTime(10, 0)
				.atOffset(OffsetDateTime.now().getOffset()), "ROOM-01", 1);

		Donation correction = new Donation();
		correction.setDonatedOn(LocalDate.now().minusDays(42));
		correction.setVolumeMl(donation.getVolumeMl());
		correction.setResult("ACCEPTED");
		assertThatThrownBy(() -> service.updateDonation(donation.getId(), correction))
				.isInstanceOf(ConflictException.class).hasMessageContaining("simulated date");
		assertThat(service.requireUnit(unit.getId()).getStatus()).isEqualTo("RESERVED");
	}

	@Test
	void confirmedPhysicalDiscardCannotBeRestored() {
		Donor donor = service.createDonor(donor("DN-DISCARD-IRREVERSIBLE-001", "O_NEG"));
		BloodUnit unit = service.requireUnitByDonation(service.createDonation(donation(donor.getId(), "ACCEPTED", 450)).getId());
		service.markUnitForDiscard(unit.getId(), "Discard approved");
		service.confirmDiscardUnit(unit.getId(), "Physically discarded");

		assertThatThrownBy(() -> service.restoreUnit(unit.getId(), "Erroneous restore"))
				.isInstanceOf(ConflictException.class);
		assertThat(service.requireUnit(unit.getId()).getStatus()).isEqualTo("DISCARDED");
	}

	@Test
	void donationVoidIsAuditedHidesDonationAndUnitAndExcludesCooldown() throws Exception {
		Donor donor = service.createDonor(donor("DN-VOID-001", "O_NEG"));
		Donation donation = service.createDonation(donation(donor.getId(), "REJECTED", 450));

		HttpResponse<String> voidResponse = sendJson("POST", "/api/bloodbank/donations/" + donation.getId() + "/void", "{}");
		assertThat(voidResponse.statusCode()).isEqualTo(204);
		assertThat(service.donations()).extracting(Donation::getId).doesNotContain(donation.getId());
		assertThat(jdbcTemplate.queryForObject("select count(1) from bloodbank.donation_event where donation_id = ? and event_type = 'VOIDED'",
				Integer.class, donation.getId())).isEqualTo(1);
		assertThat(service.createDonation(donation(donor.getId(), "ACCEPTED", 450)).getResult()).isEqualTo("ACCEPTED");

		Donor unitDonor = service.createDonor(donor("DN-VOID-UNIT-001", "O_NEG"));
		Donation accepted = service.createDonation(donation(unitDonor.getId(), "ACCEPTED", 450));
		BloodUnit unit = service.requireUnitByDonation(accepted.getId());
		List<Long> priorEventIds = service.events(unit.getId()).stream().map(UnitEvent::getId).toList();
		assertThat(sendJson("POST", "/api/bloodbank/donations/" + accepted.getId() + "/void", "{}").statusCode()).isEqualTo(204);
		assertThat(service.donations()).extracting(Donation::getId).doesNotContain(accepted.getId());
		assertThat(service.searchUnits(null, null)).extracting(BloodUnit::getId).doesNotContain(unit.getId());
		assertThat(service.events(unit.getId()).stream().map(UnitEvent::getId).toList()).containsExactlyElementsOf(priorEventIds);
	}

	@Test
	void voidRejectsReservedTransfusedAndPhysicallyDiscardedUnits() throws Exception {
		Donor reservedDonor = service.createDonor(donor("DN-VOID-RESERVED-001", "O_NEG"));
		Donation reservedDonation = service.createDonation(donation(reservedDonor.getId(), "ACCEPTED", 450));
		BloodUnit reservedUnit = service.requireUnitByDonation(reservedDonation.getId());
		service.restoreUnit(reservedUnit.getId(), "Testing complete");
		Operation reservedOperation = service.createOperation(operation("OP-VOID-RESERVED-001", "O_NEG", 1));
		service.allocateUnit(reservedOperation.getId(), reservedUnit.getId());
		assertThat(sendJson("POST", "/api/bloodbank/donations/" + reservedDonation.getId() + "/void", "{}").statusCode())
				.isEqualTo(409);

		Donor transfusedDonor = service.createDonor(donor("DN-VOID-TRANSFUSED-001", "O_NEG"));
		Donation transfusedDonation = service.createDonation(donation(transfusedDonor.getId(), "ACCEPTED", 450));
		BloodUnit transfusedUnit = service.requireUnitByDonation(transfusedDonation.getId());
		service.restoreUnit(transfusedUnit.getId(), "Testing complete");
		Operation transfusedOperation = service.createOperation(operation("OP-VOID-TRANSFUSED-001", "O_NEG", 1));
		service.allocateUnit(transfusedOperation.getId(), transfusedUnit.getId());
		service.transfuseUnit(transfusedUnit.getId(), transfusedOperation.getId());
		assertThat(sendJson("POST", "/api/bloodbank/donations/" + transfusedDonation.getId() + "/void", "{}").statusCode())
				.isEqualTo(409);

		Donor discardedDonor = service.createDonor(donor("DN-VOID-DISCARDED-001", "O_NEG"));
		Donation discardedDonation = service.createDonation(donation(discardedDonor.getId(), "ACCEPTED", 450));
		BloodUnit discardedUnit = service.requireUnitByDonation(discardedDonation.getId());
		jdbcTemplate.update("update bloodbank.blood_unit set status = 'DISCARDED' where id = ?", discardedUnit.getId());
		assertThat(sendJson("POST", "/api/bloodbank/donations/" + discardedDonation.getId() + "/void", "{}").statusCode())
				.isEqualTo(409);

		Donor lowVolumeDonor = service.createDonor(donor("DN-VOID-LOW-VOLUME-001", "O_NEG"));
		Donation lowVolumeDonation = service.createDonation(donation(lowVolumeDonor.getId(), "ACCEPTED", 350));
		assertThat(service.requireUnitByDonation(lowVolumeDonation.getId()).getStatus()).isEqualTo("DISCARDED");
		assertThat(sendJson("POST", "/api/bloodbank/donations/" + lowVolumeDonation.getId() + "/void", "{}").statusCode())
				.isEqualTo(409);
	}

	@Test
	void concurrentAllocationsCannotExceedOperationCapacity() throws Exception {
		Donor firstDonor = service.createDonor(donor("DN-ALLOC-RACE-001", "O_NEG"));
		Donor secondDonor = service.createDonor(donor("DN-ALLOC-RACE-002", "O_NEG"));
		BloodUnit firstUnit = service.requireUnitByDonation(service.createDonation(donation(firstDonor.getId(), "ACCEPTED", 450)).getId());
		BloodUnit secondUnit = service.requireUnitByDonation(service.createDonation(donation(secondDonor.getId(), "ACCEPTED", 450)).getId());
		service.restoreUnit(firstUnit.getId(), "Testing complete");
		service.restoreUnit(secondUnit.getId(), "Testing complete");
		Operation operation = service.createOperation(operation("OP-ALLOC-RACE-001", "O_NEG", 1));
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		var executor = Executors.newFixedThreadPool(2);
		try {
			var first = executor.submit(() -> tryAllocate(operation.getId(), firstUnit.getId(), ready, start));
			var second = executor.submit(() -> tryAllocate(operation.getId(), secondUnit.getId(), ready, start));
			assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
			start.countDown();
			int successfulAllocations = (first.get(10, TimeUnit.SECONDS) ? 1 : 0)
					+ (second.get(10, TimeUnit.SECONDS) ? 1 : 0);
			assertThat(successfulAllocations).isEqualTo(1);
			assertThat(service.reservedUnits(operation.getId())).hasSize(1);
		} finally {
			executor.shutdownNow();
		}
	}

	private boolean tryAllocate(Long operationId, Long unitId, CountDownLatch ready, CountDownLatch start) throws InterruptedException {
		ready.countDown();
		start.await();
		try {
			service.allocateUnit(operationId, unitId);
			return true;
		} catch (ConflictException conflict) {
			return false;
		}
	}

	@Test
	void donorExternalDateCanBeEditedAndControlsCooldownWithoutChangingIdentity() throws Exception {
		Donor donor = service.createDonor(donor("DN-EXTERNAL-DATE-001", "A_POS"));
		LocalDate localDate = LocalDate.now().minusDays(50);
		Donation localDonation = donation(donor.getId(), "ACCEPTED", 450);
		localDonation.setDonatedOn(localDate);
		service.createDonation(localDonation);
		LocalDate externalDate = LocalDate.now().minusDays(10);
		HttpResponse<String> update = sendJson("PUT", "/api/bloodbank/donors/" + donor.getId(),
				"{\"displayName\":\"Updated name\",\"externalLastDonationDate\":\"" + externalDate + "\"}");

		assertThat(update.statusCode()).isEqualTo(200);
		assertThat(update.body()).contains("Updated name", "externalLastDonationDate", externalDate.toString());
		Donor updated = service.donors().stream().filter(entry -> entry.getId().equals(donor.getId())).findFirst().orElseThrow();
		assertThat(updated.getDonorCode()).isEqualTo(donor.getDonorCode());
		assertThat(updated.getBloodTypeCode()).isEqualTo(donor.getBloodTypeCode());
		assertThat(updated.getLastDonationDate()).isEqualTo(externalDate);
		assertThat(updated.getCooldownDaysRemaining()).isEqualTo(80);
		assertThatThrownBy(() -> service.createDonation(donation(donor.getId(), "ACCEPTED", 450)))
				.isInstanceOf(ConflictException.class).hasMessageContaining("cooldown");

		HttpResponse<String> future = sendJson("PUT", "/api/bloodbank/donors/" + donor.getId(),
				"{\"displayName\":\"Updated name\",\"externalLastDonationDate\":\"" + LocalDate.now().plusDays(1) + "\"}");
		assertThat(future.statusCode()).isBetween(400, 499);
		assertThat(sendJson("PUT", "/api/bloodbank/donors/" + donor.getId(),
				"{\"displayName\":\"Updated name\",\"externalLastDonationDate\":\"" + localDate.minusDays(10) + "\"}").statusCode()).isEqualTo(200);
		assertThat(service.donors().stream().filter(entry -> entry.getId().equals(donor.getId())).findFirst().orElseThrow()
				.getLastDonationDate()).isEqualTo(localDate);
		assertThat(sendJson("PUT", "/api/bloodbank/donors/" + donor.getId(),
				"{\"displayName\":\"Updated name\",\"externalLastDonationDate\":null}").statusCode()).isEqualTo(200);
		Donor cleared = service.donors().stream().filter(entry -> entry.getId().equals(donor.getId())).findFirst().orElseThrow();
		assertThat(cleared.getExternalLastDonationDate()).isNull();
		assertThat(cleared.getLastDonationDate()).isEqualTo(localDate);
	}

	private HttpResponse<String> sendJson(String method, String path, String json) throws Exception {
		HttpRequest request = HttpRequest.newBuilder().uri(URI.create("http://localhost:" + serverPort + path))
				.header("Content-Type", "application/json")
				.header("Authorization", "Bearer bloodbank-test")
				.method(method, HttpRequest.BodyPublishers.ofString(json)).build();
		return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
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

	@Test
	void presentationOperationsAreOrderedBySignedDaysFromSimulatedToday() {
		List<Operation> operations = service.operations().stream()
				.filter(operation -> operation.getOperationCode().matches("OP-1(0[1-9]|1[0-5])"))
				.toList();
		assertThat(operations).as("Operation codes: %s", operations.stream().map(Operation::getOperationCode).toList())
				.hasSize(15)
				.extracting(Operation::getDaysFromToday)
				.containsExactly(5, 5, 2, 2, 1, 0, 0, 0, -1, -2, -2, -2, -2, -5, -5);
	}

	@Test
	void surgeryRoomsAreSelectableAndPlannedOperationEditsAreLimited() {
		assertThat(service.surgeryRooms()).extracting(room -> room.getCode())
				.containsExactly("ROOM-01", "ROOM-02", "ROOM-03", "ROOM-04");
		Operation operation = service.createOperation(operation("OP-EDIT-001", "O_NEG", 2));
		Donor donor = service.createDonor(donor("DN-EDIT-001", "O_NEG"));
		BloodUnit unit = service.requireUnitByDonation(service.createDonation(donation(donor.getId(), "ACCEPTED", 450)).getId());
		service.restoreUnit(unit.getId(), "Testing complete");
		service.allocateUnit(operation.getId(), unit.getId());

		assertThatThrownBy(() -> service.updateOperation(operation.getId(), OffsetDateTime.now(), "ROOM-02", 0))
				.isInstanceOf(ConflictException.class)
				.hasMessageContaining("reservation");
		Operation updated = service.updateOperation(operation.getId(), OffsetDateTime.now(), "ROOM-02", 2);

		assertThat(updated.getSurgeryRoomCode()).isEqualTo("ROOM-02");
		assertThat(updated.getOperationCode()).isEqualTo("OP-EDIT-001");
		assertThat(updated.getRequestedBloodTypeCode()).isEqualTo("O_NEG");
	}

	@Test
	void futureOperationCannotBeCompletedUntilRescheduledOrCancelled() {
		Operation operation = service.createOperation(operation("OP-EARLY-001", "O_NEG", 1));

		assertThatThrownBy(() -> service.closeOperation(operation.getId(), List.of()))
				.isInstanceOf(ConflictException.class)
				.hasMessageContaining("future");

		service.updateOperation(operation.getId(), OffsetDateTime.now(), "ROOM-01", 1);
		Operation completed = service.closeOperation(operation.getId(), List.of());

		assertThat(completed.getStatus()).isEqualTo("COMPLETED");
		assertThat(completed.getScheduleAssessment()).isEqualTo("EXPEDITED");
	}

	@Test
	void cancellingOperationReleasesReservedUnits() {
		Donor donor = service.createDonor(donor("DN-CANCEL-001", "O_NEG"));
		BloodUnit unit = service.requireUnitByDonation(service.createDonation(donation(donor.getId(), "ACCEPTED", 450)).getId());
		service.restoreUnit(unit.getId(), "Testing complete");
		Operation operation = service.createOperation(operation("OP-CANCEL-001", "O_NEG", 1));
		service.allocateUnit(operation.getId(), unit.getId());

		Operation cancelled = service.cancelOperation(operation.getId());

		assertThat(cancelled.getStatus()).isEqualTo("CANCELLED");
		assertThat(service.requireUnit(unit.getId()).getStatus()).isEqualTo("AVAILABLE");
		assertThat(service.events(unit.getId())).extracting(UnitEvent::getEventType).contains("RETURNED");
	}

	@Test
	void completedOperationsShowExpeditedOnTimeAndDelayedOutcomes() {
		LocalDate today = service.configuration().simulatedDate();
		Operation expedited = service.createOperation(operationAt("OP-VAR-EXP-001", today.plusDays(2)));
		service.updateOperation(expedited.getId(), OffsetDateTime.now(), "ROOM-01", 1);
		assertThat(service.closeOperation(expedited.getId(), List.of()).getScheduleAssessment()).isEqualTo("EXPEDITED");

		Operation onTime = service.createOperation(operationAt("OP-VAR-ONT-001", today));
		assertThat(service.closeOperation(onTime.getId(), List.of()).getScheduleAssessment()).isEqualTo("ON_TIME");

		Operation delayed = service.createOperation(operationAt("OP-VAR-DEL-001", today));
		service.advanceClock(1);
		assertThat(service.closeOperation(delayed.getId(), List.of()).getScheduleAssessment()).isEqualTo("DELAYED");
	}

	@Test
	void inventoryIsSortedAvailableThenReservedThenOtherAndTerminalUnits() {
		LocalDate simulatedDate = service.configuration().simulatedDate();
		List<Integer> priority = service.searchUnits(null, null).stream().map(unit -> {
			if ("AVAILABLE".equals(unit.getStatus())) return 0;
			if ("RESERVED".equals(unit.getStatus())) return 1;
			if (("QUARANTINED".equals(unit.getStatus()) || "TO_BE_DISCARDED".equals(unit.getStatus()))
					&& unit.getExpiresOn().isAfter(simulatedDate)) return 2;
			if ("QUARANTINED".equals(unit.getStatus()) || "TO_BE_DISCARDED".equals(unit.getStatus())
					|| "TRANSFUSED".equals(unit.getStatus()) || "DISCARDED".equals(unit.getStatus())) return 3;
			throw new AssertionError("Unexpected unit status: " + unit.getStatus());
		}).toList();

		assertThat(priority).isSorted();
	}

	private static Operation operation(String code, String bloodType, int requiredUnits) {
		Operation operation = operationAt(code, LocalDate.now().plusDays(7));
		operation.setRequestedBloodTypeCode(bloodType);
		operation.setRequiredUnits(requiredUnits);
		return operation;
	}

	private static Operation operationAt(String code, LocalDate scheduledDate) {
		Operation operation = new Operation();
		operation.setOperationCode(code);
		operation.setSurgeryRoomCode("ROOM-01");
		operation.setScheduledAt(scheduledDate.atTime(10, 0).atOffset(OffsetDateTime.now().getOffset()));
		operation.setRequestedBloodTypeCode("O_NEG");
		operation.setRequiredUnits(1);
		return operation;
	}
}
