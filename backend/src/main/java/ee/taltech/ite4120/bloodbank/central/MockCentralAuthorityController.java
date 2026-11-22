package ee.taltech.ite4120.bloodbank.central;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("local")
public class MockCentralAuthorityController {
	@PostMapping("/mock-registry/bloodbank/confirm")
	public HttpCentralAuthorityAdapter.Response confirm(@RequestBody HttpCentralAuthorityAdapter.Request request) {
		return new HttpCentralAuthorityAdapter.Response("MOCK-" + request.operationCode(), "AVAILABLE");
	}
}
