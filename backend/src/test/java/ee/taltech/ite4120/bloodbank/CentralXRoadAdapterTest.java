package ee.taltech.ite4120.bloodbank;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ee.taltech.ite4120.bloodbank.central.CentralAuthorityAdapter;
import ee.taltech.ite4120.bloodbank.central.CentralAuthorityUnavailableException;
import ee.taltech.ite4120.bloodbank.central.HttpCentralAuthorityAdapter;
import ee.taltech.ite4120.bloodbank.central.LocalCentralAuthorityConfiguration;
import ee.taltech.ite4120.bloodbank.central.XRoadCentralAuthorityAdapter;
import ee.taltech.ite4120.bloodbank.central.XRoadCentralAuthorityConfiguration;
import ee.taltech.ite4120.bloodbank.model.Operation;
import java.net.ServerSocket;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class CentralXRoadAdapterTest {
	@Test
	void choosesMockOnlyInLocalProfileAndCanSelectXRoad() {
		var runner = new ApplicationContextRunner()
				.withUserConfiguration(LocalCentralAuthorityConfiguration.class, XRoadCentralAuthorityConfiguration.class);
		runner.run(context -> assertThat(context.getBean(CentralAuthorityAdapter.class))
				.isInstanceOf(XRoadCentralAuthorityAdapter.class));
		runner.withInitializer(context -> context.getEnvironment().setActiveProfiles("local"))
				.withPropertyValues("server.port=18440")
				.run(context -> assertThat(context.getBean(CentralAuthorityAdapter.class))
						.isInstanceOf(HttpCentralAuthorityAdapter.class));
		runner.withInitializer(context -> context.getEnvironment().setActiveProfiles("local"))
				.withPropertyValues("server.port=18440", "bloodbank.central.mode=xroad")
				.run(context -> assertThat(context.getBean(CentralAuthorityAdapter.class))
						.isInstanceOf(XRoadCentralAuthorityAdapter.class));
		runner.withInitializer(context -> context.getEnvironment().setActiveProfiles("local"))
				.withPropertyValues("server.port=18440", "bloodbank.central.mode=invalid")
				.run(context -> assertThat(context).hasFailed());
	}

	@Test
	void missingSecurityServerFailsClearlyWithoutReturningMockSuccess() {
		var adapter = new XRoadCentralAuthorityAdapter("");
		assertThatThrownBy(() -> adapter.confirm(operation()))
				.isInstanceOf(CentralAuthorityUnavailableException.class)
				.hasMessageContaining("security server");
	}

	@Test
	void unreachableSecurityServerFailsClearly() throws Exception {
		int port;
		try (ServerSocket socket = new ServerSocket(0)) {
			port = socket.getLocalPort();
		}
		var adapter = new XRoadCentralAuthorityAdapter("http://127.0.0.1:" + port);
		assertThatThrownBy(() -> adapter.confirm(operation()))
				.isInstanceOf(CentralAuthorityUnavailableException.class)
				.hasMessageContaining("X-Road");
	}

	private Operation operation() {
		Operation operation = new Operation();
		operation.setOperationCode("TEST-OP");
		operation.setRequestedBloodTypeCode("O_NEG");
		operation.setRequiredUnits(2);
		return operation;
	}
}
