package ee.taltech.ite4120.bloodbank.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import ee.taltech.ite4120.bloodbank.repository.BloodBankDemoFixture;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import org.helex.commons.exception.ApiClientException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
@DependsOnDatabaseInitialization
public class BloodBankSettings {
	private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
	private final Path configPath;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transactions;
	private final BloodBankDemoFixture fixture;
	private final Environment environment;

	public BloodBankSettings(@Value("${bloodbank.config-path:config/bloodbank-local-config.json}") String configPath,
			JdbcTemplate jdbc, TransactionTemplate transactions, BloodBankDemoFixture fixture, Environment environment) {
		this.configPath = Path.of(configPath).toAbsolutePath().normalize();
		this.jdbc = jdbc;
		this.transactions = transactions;
		this.fixture = fixture;
		this.environment = environment;
	}

	@PostConstruct
	public void load() {
		transactions.executeWithoutResult(status -> {
			jdbc.execute("lock table bloodbank.settings in exclusive mode");
			if (jdbc.queryForObject("select count(*) from bloodbank.settings", Integer.class) != 0) return;
			BloodBankConfig config = importOrDefault();
			validate(config);
			jdbc.update("insert into bloodbank.settings (id, shelf_life_days, minimum_donation_ml, maximum_donation_ml, cooldown_days, recent_warning_days, simulated_date, rows_per_page) values (1, ?, ?, ?, ?, ?, ?, ?)",
					config.shelfLifeDays(), config.minimumDonationMl(), config.maximumDonationMl(), config.cooldownDays(), config.recentDonationWarningDays(), config.simulatedDate(), config.rowsPerPage());
			boolean fresh = Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from public.databasechangelog a join public.databasechangelog b on a.deployment_id = b.deployment_id where a.id = 'bloodbank-schema' and b.id = 'bloodbank-16-presentation-settings' and a.author = 'ite4120' and b.author = 'ite4120')", Boolean.class));
			if (fresh && environment.acceptsProfiles(Profiles.of("local"))) {
				fixture.lockBusinessTables();
				if (fixture.isEmpty()) fixture.seed(config);
			}
		});
	}

	private BloodBankConfig importOrDefault() {
		if (Files.notExists(configPath)) return new BloodBankConfig(40, 400, 550, 90, 90, LocalDate.now(), 10);
		try {
			return objectMapper.readValue(configPath.toFile(), BloodBankConfig.class);
		} catch (IOException e) {
			throw new IllegalStateException("Could not import blood-bank settings from " + configPath, e);
		}
	}

	public BloodBankConfig get() {
		return jdbc.queryForObject("select shelf_life_days, minimum_donation_ml, maximum_donation_ml, cooldown_days, recent_warning_days, simulated_date, rows_per_page from bloodbank.settings where id = 1", (rs, row) ->
				new BloodBankConfig(rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5), rs.getObject(6, LocalDate.class), rs.getInt(7)));
	}

	public void lockForMutation() { jdbc.queryForObject("select id from bloodbank.settings where id = 1 for share", Integer.class); }
	public void lockForUpdate() { jdbc.queryForObject("select id from bloodbank.settings where id = 1 for update", Integer.class); }

	public BloodBankConfig update(BloodBankConfig config) {
		validate(config);
		int changed = jdbc.update("update bloodbank.settings set shelf_life_days = ?, minimum_donation_ml = ?, maximum_donation_ml = ?, cooldown_days = ?, recent_warning_days = ?, simulated_date = ?, rows_per_page = ? where id = 1",
				config.shelfLifeDays(), config.minimumDonationMl(), config.maximumDonationMl(), config.cooldownDays(), config.recentDonationWarningDays(), config.simulatedDate(), config.rowsPerPage());
		if (changed != 1) throw new IllegalStateException("Blood-bank settings row is missing");
		return config;
	}

	public BloodBankConfig advance(int days) {
		if (days < 1 || days > 3650) throw new ApiClientException("days must be between 1 and 3650");
		BloodBankConfig c = get();
		return update(new BloodBankConfig(c.shelfLifeDays(), c.minimumDonationMl(), c.maximumDonationMl(), c.cooldownDays(), c.recentDonationWarningDays(), c.simulatedDate().plusDays(days), c.rowsPerPage()));
	}

	public BloodBankConfig resetClock() {
		BloodBankConfig c = get();
		return update(new BloodBankConfig(c.shelfLifeDays(), c.minimumDonationMl(), c.maximumDonationMl(), c.cooldownDays(), c.recentDonationWarningDays(), LocalDate.now(), c.rowsPerPage()));
	}

	private void validate(BloodBankConfig c) {
		if (c == null || c.simulatedDate() == null) throw new ApiClientException("simulatedDate is required");
		if (c.shelfLifeDays() < 1 || c.shelfLifeDays() > 365) throw new ApiClientException("shelfLifeDays must be between 1 and 365");
		if (c.minimumDonationMl() < 1 || c.minimumDonationMl() > c.maximumDonationMl()) throw new ApiClientException("minimumDonationMl must be positive and no greater than maximumDonationMl");
		if (c.maximumDonationMl() > 2000) throw new ApiClientException("maximumDonationMl must not exceed 2000");
		if (c.cooldownDays() < 1 || c.cooldownDays() > 365) throw new ApiClientException("cooldownDays must be between 1 and 365");
		if (c.recentDonationWarningDays() < 1 || c.recentDonationWarningDays() > 365) throw new ApiClientException("recentDonationWarningDays must be between 1 and 365");
		if (c.rowsPerPage() < 1 || c.rowsPerPage() > 100) throw new ApiClientException("rowsPerPage must be between 1 and 100");
	}
}
