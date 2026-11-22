package ee.taltech.ite4120.bloodbank;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ee.taltech.ite4120.bloodbank.config.BloodBankSettings;
import java.nio.file.Files;
import java.nio.file.Path;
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
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
@SpringBootTest
@ActiveProfiles("test")
class BloodBankLegacySettingsIT {
	@Container @ServiceConnection
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18-alpine");
	static final Path FILE = Path.of(System.getProperty("java.io.tmpdir"), "bloodbank-legacy-settings-" + UUID.randomUUID() + ".json");
	static final String LEGACY = "{\"shelfLifeDays\":31,\"minimumDonationMl\":300,\"maximumDonationMl\":650,\"cooldownDays\":77,\"recentDonationWarningDays\":66,\"simulatedDate\":\"2030-04-12\"}";
	@Autowired BloodBankSettings settings;
	@Autowired JdbcTemplate jdbc;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) throws Exception {
		Files.writeString(FILE, LEGACY);
		registry.add("bloodbank.config-path", () -> FILE.toString());
	}

	@AfterAll
	static void cleanup() throws Exception { Files.deleteIfExists(FILE); }

	@Test
	void legacyFileIsImportedOnceAndInvalidImportsFailClosed() throws Exception {
		assertThat(settings.get().shelfLifeDays()).isEqualTo(31);
		assertThat(settings.get().simulatedDate().toString()).isEqualTo("2030-04-12");
		assertThat(settings.get().minimumDonationMl()).isEqualTo(300);
		assertThat(settings.get().cooldownDays()).isEqualTo(77);
		assertThat(jdbc.queryForObject("select rows_per_page from bloodbank.settings where id = 1", Integer.class)).isEqualTo(10);
		Files.writeString(FILE, "invalid JSON");
		settings.load();
		assertThat(settings.get().shelfLifeDays()).isEqualTo(31);
		jdbc.update("delete from bloodbank.settings");
		assertThatThrownBy(settings::load).isInstanceOf(IllegalStateException.class);
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.settings", Integer.class)).isZero();
		Files.writeString(FILE, LEGACY.replace("\"shelfLifeDays\":31", "\"shelfLifeDays\":0"));
		assertThatThrownBy(settings::load).isInstanceOf(org.helex.commons.exception.ApiClientException.class);
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.settings", Integer.class)).isZero();
	}
}
