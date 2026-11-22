package ee.taltech.ite4120.bloodbank.api;

import ee.taltech.ite4120.bloodbank.config.BloodBankConfig;
import ee.taltech.ite4120.bloodbank.service.BloodBankDemoResetService;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("local")
@RequestMapping("/api/bloodbank/settings/demo")
public class BloodBankDemoResetController {
	private final BloodBankDemoResetService service;

	public BloodBankDemoResetController(BloodBankDemoResetService service) { this.service = service; }

	@PostMapping("/reset")
	public BloodBankConfig reset() { return service.reset(); }
}
