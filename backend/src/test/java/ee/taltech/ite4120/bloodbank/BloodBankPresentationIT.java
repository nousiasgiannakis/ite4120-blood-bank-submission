package ee.taltech.ite4120.bloodbank;

import static org.assertj.core.api.Assertions.assertThat;

import ee.taltech.ite4120.bloodbank.service.BloodBankService;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = "spring.liquibase.contexts=demo")
@ActiveProfiles({"local", "test"})
class BloodBankPresentationIT {
	@Container @ServiceConnection
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18-alpine");
	@Autowired JdbcTemplate jdbc;
	@Autowired BloodBankService service;
	@Value("${local.server.port}") int port;
	static boolean freshChecked;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) {
		Path absentFile = Path.of(System.getProperty("java.io.tmpdir"), "bloodbank-presentation-absent-" + UUID.randomUUID() + ".json");
		registry.add("bloodbank.config-path", absentFile::toString);
	}

	@BeforeEach
	void prepare() throws Exception {
		if (!freshChecked) {
			assertThat(service.configuration().shelfLifeDays()).isEqualTo(40);
			assertThat(service.configuration().rowsPerPage()).isEqualTo(10);
			assertThat(jdbc.queryForObject("select count(*) from bloodbank.operation where operation_code = 'OP-PLANNED'", Integer.class)).isEqualTo(1);
			assertThat(jdbc.queryForObject("select count(*) from bloodbank.donor where donor_code = 'D-101'", Integer.class)).isZero();
			freshChecked = true;
		}
		assertThat(putSettings(25, 17, LocalDate.of(2026, 11, 20)).statusCode()).isEqualTo(200);
		assertThat(post("/api/bloodbank/settings/demo/reset").statusCode()).isEqualTo(200);
	}

	@Test
	void resetReplacesBusinessDataAndPreservesSettingsAndReferences() throws Exception {
		Long donor = jdbc.queryForObject("insert into bloodbank.donor (donor_code, display_name, blood_type_code) values ('CUSTOM', 'Custom', 'O_NEG') returning id", Long.class);
		Long donation = jdbc.queryForObject("insert into bloodbank.donation (donor_id, donated_on, volume_ml, result) values (?, date '2026-11-19', 400, 'ACCEPTED') returning id", Long.class, donor);
		Long unit = jdbc.queryForObject("insert into bloodbank.blood_unit (unit_code, donation_id, blood_type_code, status, expires_on) values ('CUSTOM-U', ?, 'O_NEG', 'QUARANTINED', date '2026-12-29') returning id", Long.class, donation);
		jdbc.update("insert into bloodbank.unit_event (unit_id, event_type, occurred_at) values (?, 'DONATED', now())", unit);
		jdbc.update("insert into bloodbank.donation_event (donation_id, event_type, occurred_at, note) values (?, 'VOIDED', now(), 'Custom history')", donation);
		int references = jdbc.queryForObject("select count(*) from bloodbank.blood_type", Integer.class);
		assertThat(post("/api/bloodbank/settings/demo/reset").statusCode()).isEqualTo(200);
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.donor where donor_code = 'CUSTOM'", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.donation_event where donation_id = ?", Integer.class, donation)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.unit_event where unit_id = ?", Integer.class, unit)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.blood_type", Integer.class)).isEqualTo(references);
		assertThat(service.configuration().shelfLifeDays()).isEqualTo(40);
		assertThat(getSettings().body()).contains("\"rowsPerPage\":17", "2026-11-20");
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.blood_unit u join bloodbank.donation d on d.id = u.donation_id where u.expires_on <> d.donated_on + 40", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.donor", Integer.class)).isGreaterThan(0);
	}

	@Test
	void fixtureSupportsPartialCloseoutAndShowsDonationOutcomes() {
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.donor where donor_code ilike '%demo%'", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.blood_unit where unit_code ilike '%demo%'", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.operation where operation_code ilike '%demo%'", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.donation d left join bloodbank.blood_unit u on u.donation_id=d.id where d.result='REJECTED' and u.id is null", Integer.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.donation d join bloodbank.blood_unit u on u.donation_id=d.id where d.result='LOW_VOLUME' and d.volume_ml < 400 and u.status='DISCARDED' and exists (select 1 from bloodbank.unit_event e where e.unit_id=u.id and e.event_type='LOW_VOLUME')", Integer.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(distinct volume_ml) from bloodbank.donation where result='ACCEPTED'", Integer.class)).isGreaterThan(1);
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.donation where result='ACCEPTED' and volume_ml not between 400 and 550", Integer.class)).isZero();
		var operation = service.operations().stream().filter(o -> o.getOperationCode().equals("OP-RETURN")).findFirst().orElseThrow();
		assertThat(operation.getScheduledAt().toLocalDate()).isEqualTo(service.configuration().simulatedDate().minusDays(1));
		assertThat(operation.getRequiredUnits()).isEqualTo(3);
		var reserved = service.reservedUnits(operation.getId());
		assertThat(reserved).hasSize(3).allSatisfy(unit -> {
			assertThat(unit.getBloodTypeCode()).isEqualTo("O_NEG");
			assertThat(unit.getExpiresOn()).isAfter(service.configuration().simulatedDate());
		});
		service.closeOperation(operation.getId(), java.util.List.of(reserved.get(0).getId(), reserved.get(1).getId()));
		assertThat(service.requireUnit(reserved.get(0).getId()).getStatus()).isEqualTo("TRANSFUSED");
		assertThat(service.requireUnit(reserved.get(1).getId()).getStatus()).isEqualTo("TRANSFUSED");
		assertThat(service.requireUnit(reserved.get(2).getId()).getStatus()).isEqualTo("AVAILABLE");
		assertThat(service.events(reserved.get(2).getId())).extracting(e -> e.getEventType()).contains("RETURNED");
	}

	@Test
	void failedResetRollsBackDataAndShelfLife() throws Exception {
		assertThat(putSettings(25, 17, LocalDate.of(2026, 11, 20)).statusCode()).isEqualTo(200);
		jdbc.update("insert into bloodbank.donor (donor_code, display_name, blood_type_code) values ('CUSTOM', 'Custom', 'O_NEG')");
		jdbc.execute("create function bloodbank.fail_demo_seed() returns trigger language plpgsql as $$ begin raise exception 'test failure'; end $$");
		jdbc.execute("create trigger fail_demo_seed before insert on bloodbank.donor for each row execute function bloodbank.fail_demo_seed()");
		try {
			assertThat(post("/api/bloodbank/settings/demo/reset").statusCode()).isGreaterThanOrEqualTo(500);
			assertThat(jdbc.queryForObject("select count(*) from bloodbank.donor where donor_code = 'CUSTOM'", Integer.class)).isEqualTo(1);
			assertThat(service.configuration().shelfLifeDays()).isEqualTo(25);
		} finally {
			jdbc.execute("drop trigger fail_demo_seed on bloodbank.donor");
			jdbc.execute("drop function bloodbank.fail_demo_seed()");
		}
	}

	@Test
	void releasePreservesHistoryAndRejectsInvalidPairs() throws Exception {
		Long operation = jdbc.queryForObject("select id from bloodbank.operation where operation_code = 'OP-PLANNED'", Long.class);
		Long unit = jdbc.queryForObject("select id from bloodbank.blood_unit where unit_code = 'U-RESERVED'", Long.class);
		String path = "/api/bloodbank/operations/" + operation + "/allocations/" + unit + "/release";
		assertThat(post(path).statusCode()).isEqualTo(200);
		assertThat(jdbc.queryForObject("select status from bloodbank.blood_unit where id = ?", String.class, unit)).isEqualTo("AVAILABLE");
		assertThat(jdbc.queryForObject("select state from bloodbank.unit_allocation where unit_id = ?", String.class, unit)).isEqualTo("CANCELLED");
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.unit_event where unit_id = ? and event_type = 'RETURNED'", Integer.class, unit)).isEqualTo(1);
		assertThat(post(path).statusCode()).isBetween(400, 499);
		assertThat(post("/api/bloodbank/operations/999999999/allocations/" + unit + "/release").statusCode()).isEqualTo(404);
		assertThat(post("/api/bloodbank/operations/" + operation + "/allocations/999999999/release").statusCode()).isEqualTo(404);
	}

	@Test
	void delayedOperationReleasesExpiringReservationAndAcceptsCompatibleReplacement() {
		var operation = service.operations().stream().filter(o -> o.getOperationCode().equals("OP-PLANNED")).findFirst().orElseThrow();
		var units = service.searchUnits(null, null);
		var reserved = units.stream().filter(u -> u.getUnitCode().equals("U-RESERVED")).findFirst().orElseThrow();
		var replacement = units.stream().filter(u -> u.getUnitCode().equals("U-AVAILABLE")).findFirst().orElseThrow();
		var expiring = units.stream().filter(u -> u.getUnitCode().equals("U-EXPIRING")).findFirst().orElseThrow();
		assertThat(operation.getRequiredUnits() - operation.getAllocatedUnits()).isEqualTo(1);
		assertThat(reserved.getExpiresOn()).isEqualTo(service.configuration().simulatedDate().plusDays(30));
		assertThat(expiring.getExpiresOn()).isEqualTo(service.configuration().simulatedDate().plusDays(2));
		assertThat(replacement.getExpiresOn()).isAfter(reserved.getExpiresOn());
		service.updateOperation(operation.getId(), reserved.getExpiresOn().atTime(10, 0).atOffset(java.time.ZoneOffset.UTC), "ROOM-01", 2);
		assertThat(service.reservedUnits(operation.getId())).isEmpty();
		assertThat(service.requireUnit(reserved.getId()).getStatus()).isEqualTo("AVAILABLE");
		assertThat(service.events(reserved.getId())).extracting(e -> e.getEventType()).contains("RETURNED");
		assertThat(service.operations().stream().filter(o -> o.getId().equals(operation.getId())).findFirst().orElseThrow().getAllocatedUnits()).isZero();
		org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.allocateUnit(operation.getId(), expiring.getId()))
				.isInstanceOf(org.helex.commons.exception.ConflictException.class).hasMessageContaining("expiry");
		assertThat(service.allocateUnit(operation.getId(), replacement.getId()).getStatus()).isEqualTo("RESERVED");
		assertThat(service.operations().stream().filter(o -> o.getId().equals(operation.getId())).findFirst().orElseThrow().getAllocatedUnits()).isEqualTo(1);
		var donor = service.donors().stream().filter(d -> d.getDonorCode().equals("D-ELIGIBLE")).findFirst().orElseThrow();
		assertThat(donor.getCooldownDaysRemaining()).isZero();
		var donation = new ee.taltech.ite4120.bloodbank.model.Donation();
		donation.setDonorId(donor.getId());
		donation.setDonatedOn(service.configuration().simulatedDate());
		donation.setVolumeMl(service.configuration().minimumDonationMl());
		donation.setResult("ACCEPTED");
		assertThat(service.requireUnitByDonation(service.createDonation(donation).getId()).getStatus()).isEqualTo("QUARANTINED");
	}

	@Test
	void rowsPerPageValidationAndPersistence() throws Exception {
		assertThat(putSettings(40, 0, LocalDate.of(2026, 11, 20)).statusCode()).isBetween(400, 499);
		assertThat(putSettings(40, 101, LocalDate.of(2026, 11, 20)).statusCode()).isBetween(400, 499);
		assertThat(getSettings().body()).contains("\"rowsPerPage\":17");
	}

	@Test
	void expiredAndTerminalReleasesAreHandledSafely() throws Exception {
		Long op = jdbc.queryForObject("select id from bloodbank.operation where operation_code = 'OP-PLANNED'", Long.class);
		Long unit = jdbc.queryForObject("select id from bloodbank.blood_unit where unit_code = 'U-RESERVED'", Long.class);
		String path = "/api/bloodbank/operations/" + op + "/allocations/" + unit + "/release";
		jdbc.update("update bloodbank.operation set status = 'CANCELLED' where id = ?", op);
		assertThat(post(path).statusCode()).isEqualTo(409);
		assertThat(jdbc.queryForObject("select state from bloodbank.unit_allocation where unit_id = ?", String.class, unit)).isEqualTo("ACTIVE");
		jdbc.update("update bloodbank.operation set status = 'PLANNED' where id = ?", op);
		jdbc.update("update bloodbank.blood_unit set expires_on = ? where id = ?", LocalDate.of(2026, 11, 20), unit);
		assertThat(post(path).statusCode()).isEqualTo(200);
		assertThat(jdbc.queryForObject("select status from bloodbank.blood_unit where id = ?", String.class, unit)).isEqualTo("TO_BE_DISCARDED");
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.unit_event where unit_id = ? and event_type = 'EXPIRED'", Integer.class, unit)).isEqualTo(1);
	}

	@Test
	void concurrentReleasesHaveExactlyOneWinner() throws Exception {
		Long op = jdbc.queryForObject("select id from bloodbank.operation where operation_code = 'OP-PLANNED'", Long.class);
		Long unit = jdbc.queryForObject("select id from bloodbank.blood_unit where unit_code = 'U-RESERVED'", Long.class);
		String path = "/api/bloodbank/operations/" + op + "/allocations/" + unit + "/release";
		var executor = java.util.concurrent.Executors.newFixedThreadPool(2);
		try {
			var ready = new java.util.concurrent.CountDownLatch(2);
			var start = new java.util.concurrent.CountDownLatch(1);
			java.util.concurrent.Callable<Integer> task = () -> { ready.countDown(); start.await(); return post(path).statusCode(); };
			var a = executor.submit(task); var b = executor.submit(task);
			assertThat(ready.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue(); start.countDown();
			assertThat(java.util.List.of(a.get(), b.get())).containsExactlyInAnyOrder(200, 409);
			assertThat(jdbc.queryForObject("select count(*) from bloodbank.unit_event where unit_id = ? and event_type = 'RETURNED'", Integer.class, unit)).isEqualTo(1);
		} finally { executor.shutdownNow(); }
	}

	@Test
	void fixtureRespectsUnusualRetainedSettingsAndDoesNotTouchOtherSchemas() throws Exception {
		String body = "{\"shelfLifeDays\":22,\"minimumDonationMl\":1,\"maximumDonationMl\":1,\"cooldownDays\":365,\"recentDonationWarningDays\":1,\"simulatedDate\":\"2040-01-02\",\"rowsPerPage\":99}";
		assertThat(send("PUT", "/api/bloodbank/settings", body).statusCode()).isEqualTo(200);
		jdbc.execute("create table animals.reset_protection_test (value int)");
		try {
			jdbc.update("insert into animals.reset_protection_test values (42)");
			assertThat(post("/api/bloodbank/settings/demo/reset").statusCode()).isEqualTo(200);
			assertThat(getSettings().body()).contains("\"minimumDonationMl\":1", "\"maximumDonationMl\":1", "\"cooldownDays\":365", "\"recentDonationWarningDays\":1", "2040-01-02", "\"rowsPerPage\":99");
			assertThat(jdbc.queryForObject("select count(*) from bloodbank.donation where volume_ml <> 1", Integer.class)).isZero();
			assertThat(jdbc.queryForObject("select count(*) from bloodbank.donation where result = 'LOW_VOLUME'", Integer.class)).isEqualTo(1);
			assertThat(jdbc.queryForObject("select count(*) from bloodbank.blood_unit u join bloodbank.donation d on u.donation_id = d.id where u.expires_on <> d.donated_on + 40", Integer.class)).isZero();
			assertThat(jdbc.queryForObject("select value from animals.reset_protection_test", Integer.class)).isEqualTo(42);
			assertThat(service.donors()).filteredOn(d -> d.getDonorCode().equals("D-ELIGIBLE")).singleElement().satisfies(d -> assertThat(d.getCooldownDaysRemaining()).isZero());
		} finally { jdbc.execute("drop table animals.reset_protection_test"); }
	}

	private HttpResponse<String> getSettings() throws Exception { return send("GET", "/api/bloodbank/settings", ""); }
	private HttpResponse<String> post(String path) throws Exception { return send("POST", path, "{}"); }
	private HttpResponse<String> putSettings(int shelf, int rows, LocalDate date) throws Exception {
		return send("PUT", "/api/bloodbank/settings", "{\"shelfLifeDays\":" + shelf + ",\"minimumDonationMl\":400,\"maximumDonationMl\":550,\"cooldownDays\":90,\"recentDonationWarningDays\":90,\"simulatedDate\":\"" + date + "\",\"rowsPerPage\":" + rows + "}");
	}
	private HttpResponse<String> send(String method, String path, String body) throws Exception {
		return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
				.header("Authorization", "Bearer bloodbank-test").header("Content-Type", "application/json")
				.method(method, method.equals("GET") ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
	}
}
