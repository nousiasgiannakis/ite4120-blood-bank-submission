package ee.taltech.ite4120.bloodbank.central;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration
@Profile("local")
public class LocalCentralAuthorityConfiguration {
	@Bean
	CentralAuthorityAdapter localCentralAuthorityAdapter(
			@Value("${bloodbank.central.mode:http}") String mode,
			@Value("${bloodbank.central.url:http://localhost:${server.port}/mock-registry/bloodbank/confirm}") String url,
			@Value("${bloodbank.central.xroad.security-server-url:}") String securityServerUrl) {
		return switch (mode) {
			case "http" -> new HttpCentralAuthorityAdapter(url);
			case "xroad" -> new XRoadCentralAuthorityAdapter(securityServerUrl);
			default -> throw new IllegalArgumentException("Unknown bloodbank.central.mode: " + mode);
		};
	}
}
