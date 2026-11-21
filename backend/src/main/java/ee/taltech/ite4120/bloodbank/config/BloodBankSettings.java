package ee.taltech.ite4120.bloodbank.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import org.helex.commons.exception.ApiClientException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class BloodBankSettings {
	private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules()
			.configure(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS, false);
	private final Path configPath;
	private BloodBankConfig current;

	public BloodBankSettings(@Value("${bloodbank.config-path:config/bloodbank-local-config.json}") String configPath) {
		this.configPath = Path.of(configPath).toAbsolutePath().normalize();
	}

	@PostConstruct
	public synchronized void load() {
		try {
			if (Files.exists(configPath)) {
				current = objectMapper.readValue(configPath.toFile(), BloodBankConfig.class);
				validate(current);
			} else {
				current = defaults();
				write(current);
			}
		} catch (IOException e) {
			throw new IllegalStateException("Could not load blood-bank settings from " + configPath, e);
		}
	}

	public synchronized BloodBankConfig get() {
		return current;
	}

	public synchronized BloodBankConfig update(BloodBankConfig config) {
		validate(config);
		write(config);
		current = config;
		return current;
	}

	public synchronized BloodBankConfig advance(int days) {
		if (days < 1 || days > 3650) {
			throw new ApiClientException("days must be between 1 and 3650");
		}
		return update(new BloodBankConfig(current.shelfLifeDays(), current.minimumDonationMl(),
				current.maximumDonationMl(), current.cooldownDays(), current.recentDonationWarningDays(),
				current.simulatedDate().plusDays(days)));
	}

	public synchronized BloodBankConfig resetClock() {
		return update(new BloodBankConfig(current.shelfLifeDays(), current.minimumDonationMl(),
				current.maximumDonationMl(), current.cooldownDays(), current.recentDonationWarningDays(),
				LocalDate.now()));
	}

	private BloodBankConfig defaults() {
		return new BloodBankConfig(42, 400, 550, 90, 90, LocalDate.now());
	}

	private void validate(BloodBankConfig config) {
		if (config == null || config.simulatedDate() == null) {
			throw new ApiClientException("simulatedDate is required");
		}
		if (config.shelfLifeDays() < 1 || config.shelfLifeDays() > 365) {
			throw new ApiClientException("shelfLifeDays must be between 1 and 365");
		}
		if (config.minimumDonationMl() < 1 || config.minimumDonationMl() > config.maximumDonationMl()) {
			throw new ApiClientException("minimumDonationMl must be positive and no greater than maximumDonationMl");
		}
		if (config.maximumDonationMl() > 2000) {
			throw new ApiClientException("maximumDonationMl must not exceed 2000");
		}
		if (config.cooldownDays() < 1 || config.cooldownDays() > 365) {
			throw new ApiClientException("cooldownDays must be between 1 and 365");
		}
		if (config.recentDonationWarningDays() < 1 || config.recentDonationWarningDays() > 365) {
			throw new ApiClientException("recentDonationWarningDays must be between 1 and 365");
		}
	}

	private void write(BloodBankConfig config) {
		try {
			Files.createDirectories(configPath.getParent());
			Path temporary = configPath.resolveSibling(configPath.getFileName() + ".tmp");
			objectMapper.writerWithDefaultPrettyPrinter().writeValue(temporary.toFile(), config);
			try {
				Files.move(temporary, configPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
						java.nio.file.StandardCopyOption.ATOMIC_MOVE);
			} catch (java.nio.file.AtomicMoveNotSupportedException | java.nio.file.AccessDeniedException e) {
				Files.move(temporary, configPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (IOException e) {
			throw new IllegalStateException("Could not save blood-bank settings to " + configPath, e);
		}
	}
}
