package ee.taltech.ite4120.bloodbank.api;

import ee.taltech.ite4120.bloodbank.config.BloodBankConfig;
import ee.taltech.ite4120.bloodbank.service.BloodBankService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/bloodbank/settings")
public class BloodBankSettingsController {
	private final BloodBankService service;

	public BloodBankSettingsController(BloodBankService service) {
		this.service = service;
	}

	@GetMapping
	public BloodBankConfig get() {
		return service.configuration();
	}

	@PutMapping
	public BloodBankConfig update(@RequestBody BloodBankConfig config) {
		return service.updateConfiguration(config);
	}

	@PostMapping("/clock/advance")
	public BloodBankConfig advance(@Valid @RequestBody ClockAdvanceRequest request) {
		return service.advanceClock(request.days());
	}

	@PostMapping("/clock/reset")
	public BloodBankConfig reset() {
		return service.resetClock();
	}

	public record ClockAdvanceRequest(@NotNull @Min(1) @Max(3650) Integer days) {}
}
