package ee.taltech.ite4120.bloodbank;

import static org.assertj.core.api.Assertions.assertThat;

import ee.taltech.ite4120.bloodbank.config.BloodBankSettings;
import ee.taltech.ite4120.bloodbank.repository.BloodBankDemoFixture;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import liquibase.integration.spring.SpringLiquibase;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class BloodBankUpgradeIT {
	@Container static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18-alpine");

	@Test
	void existingMigrationHistoryAndUserDataSurviveUpgrade() throws Exception {
		var source = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
		var jdbc = new JdbcTemplate(source);
		migrate(source, "classpath:bloodbank-before-settings.xml");
		jdbc.update("insert into bloodbank.donor (donor_code, display_name, blood_type_code) values ('CUSTOM-UPGRADE', 'Before upgrade', 'O_NEG')");
		jdbc.update("update bloodbank.donor set display_name = 'User changed demo donor' where donor_code = 'D-101'");
		int before = jdbc.queryForObject("select count(*) from bloodbank.donor", Integer.class);
		migrate(source, "classpath:animals/db/changelog/changelog.xml");
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.donor", Integer.class)).isEqualTo(before);
		assertThat(jdbc.queryForObject("select display_name from bloodbank.donor where donor_code = 'D-101'", String.class)).isEqualTo("User changed demo donor");
		Path path = Path.of(System.getProperty("java.io.tmpdir"), "bloodbank-upgrade-settings-" + UUID.randomUUID() + ".json");
		Files.writeString(path, "{\"shelfLifeDays\":31,\"minimumDonationMl\":300,\"maximumDonationMl\":650,\"cooldownDays\":77,\"recentDonationWarningDays\":66,\"simulatedDate\":\"2030-04-12\"}");
		try {
			var env = new StandardEnvironment(); env.setActiveProfiles("local");
			var settings = new BloodBankSettings(path.toString(), jdbc, new TransactionTemplate(new DataSourceTransactionManager(source)), new BloodBankDemoFixture(jdbc), env);
			settings.load();
			assertThat(settings.get().shelfLifeDays()).isEqualTo(31);
			assertThat(settings.get().rowsPerPage()).isEqualTo(10);
			assertThat(jdbc.queryForObject("select count(*) from bloodbank.donor", Integer.class)).isEqualTo(before);
			assertThat(jdbc.queryForObject("select display_name from bloodbank.donor where donor_code = 'CUSTOM-UPGRADE'", String.class)).isEqualTo("Before upgrade");
		} finally { Files.deleteIfExists(path); }
	}

	private static void migrate(DriverManagerDataSource source, String changelog) throws Exception {
		SpringLiquibase liquibase = new SpringLiquibase();
		liquibase.setDataSource(source);
		liquibase.setChangeLog(changelog);
		liquibase.setContexts("demo");
		liquibase.setDefaultSchema("public");
		liquibase.setLiquibaseSchema("public");
		liquibase.setChangeLogParameters(Map.of("app-username", "test", "viewer-username", "test"));
		liquibase.afterPropertiesSet();
	}
}
