package ee.taltech.ite4120.bloodbank;

import static org.assertj.core.api.Assertions.assertThat;

import ee.taltech.ite4120.bloodbank.config.BloodBankConfig;
import ee.taltech.ite4120.bloodbank.config.BloodBankSettings;
import ee.taltech.ite4120.bloodbank.repository.BloodBankDemoFixture;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
@SpringBootTest(properties = "spring.liquibase.contexts=demo")
@ActiveProfiles({"local", "test"})
class BloodBankFreshImportedFixtureIT {
	@Container @ServiceConnection
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18-alpine");
	static final Path FILE = Path.of(System.getProperty("java.io.tmpdir"), "bloodbank-fresh-settings-" + UUID.randomUUID() + ".json");
	@Autowired BloodBankSettings settings;
	@Autowired JdbcTemplate jdbc;
	@Autowired BloodBankDemoFixture fixture;
	@Autowired TransactionTemplate transaction;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) throws Exception {
		Files.writeString(FILE, "{\"shelfLifeDays\":31,\"minimumDonationMl\":300,\"maximumDonationMl\":650,\"cooldownDays\":77,\"recentDonationWarningDays\":66,\"simulatedDate\":\"2030-04-12\"}");
		registry.add("bloodbank.config-path", () -> FILE.toString());
	}

	@AfterAll
	static void cleanup() throws Exception { Files.deleteIfExists(FILE); }

	@Test
	void freshLocalImportSeedsUsingRetainedShelfLifeAndCoherentDates() {
		assertThat(settings.get().shelfLifeDays()).isEqualTo(31);
		assertThat(settings.get().simulatedDate()).isEqualTo(LocalDate.of(2030, 4, 12));
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.blood_unit u join bloodbank.donation d on d.id=u.donation_id where u.expires_on <> d.donated_on + 31", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.blood_unit where status in ('AVAILABLE', 'RESERVED', 'QUARANTINED') and expires_on <= date '2030-04-12'", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.blood_unit u join bloodbank.donation d on d.id=u.donation_id where u.status = 'DISCARDED' and d.result='ACCEPTED' and u.expires_on > date '2030-04-12'", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.unit_event e join bloodbank.blood_unit u on u.id = e.unit_id where e.event_type = 'EXPIRED' and e.occurred_at::date <> u.expires_on", Integer.class)).isZero();
	}

	@Test
	void shelfLifeBoundariesSeedCoherentUsableReservations() {
		transaction.executeWithoutResult(status -> {
			fixture.lockBusinessTables();
			LocalDate date = LocalDate.of(2030, 4, 12);
			for (int days : new int[] {1, 2, 3, 31, 40, 365}) {
				fixture.clear();
				fixture.seed(new BloodBankConfig(days, 300, 650, 77, 66, date, 10));
				assertThat(jdbc.queryForObject("select count(*) from bloodbank.blood_unit u join bloodbank.donation d on d.id=u.donation_id where u.expires_on <> d.donated_on + ?", Integer.class, days)).isZero();
				assertThat(jdbc.queryForObject("select count(*) from bloodbank.blood_unit where status in ('AVAILABLE', 'RESERVED', 'QUARANTINED') and expires_on <= ?", Integer.class, date)).isZero();
				assertThat(jdbc.queryForObject("select count(*) from bloodbank.unit_allocation a join bloodbank.operation o on a.operation_id=o.id join bloodbank.blood_unit u on a.unit_id=u.id where u.expires_on <= (o.scheduled_at at time zone 'UTC')::date", Integer.class)).isZero();
				assertThat(jdbc.queryForObject("select count(*) from bloodbank.donation where donated_on > ?", Integer.class, date)).isZero();
				assertThat(jdbc.queryForObject("select count(*) from bloodbank.unit_allocation a join bloodbank.operation o on o.id=a.operation_id join bloodbank.blood_unit u on u.id=a.unit_id where o.operation_code='OP-RETURN' and a.state='ACTIVE' and u.status='RESERVED' and u.expires_on > ?", Integer.class, date)).isEqualTo(3);
				assertThat(jdbc.queryForObject("select count(*) from bloodbank.unit_event e join bloodbank.blood_unit u on u.id=e.unit_id where e.event_type='EXPIRED' and e.occurred_at::date <> u.expires_on", Integer.class)).isZero();
			}
			status.setRollbackOnly();
		});
	}
}
