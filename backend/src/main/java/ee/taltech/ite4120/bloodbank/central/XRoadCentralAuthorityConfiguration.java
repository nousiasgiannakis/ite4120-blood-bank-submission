package ee.taltech.ite4120.bloodbank.central;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration
@Profile("!local & !test")
public class XRoadCentralAuthorityConfiguration {
	@Bean
	CentralAuthorityAdapter xRoadCentralAuthorityAdapter(
			@Value("${bloodbank.central.xroad.security-server-url:}") String securityServerUrl) {
		return new XRoadCentralAuthorityAdapter(securityServerUrl);
	}
}
