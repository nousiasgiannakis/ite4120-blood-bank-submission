package ee.taltech.ite4120.bloodbank;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import ee.taltech.ite4120.bloodbank.central.CentralAuthorityUnavailableException;
import ee.taltech.ite4120.bloodbank.central.HttpCentralAuthorityAdapter;
import ee.taltech.ite4120.bloodbank.model.Operation;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class CentralHttpAdapterTest {
	@Test
	void sendsOperationDetailsAndReturnsProviderResponse() throws Exception {
		AtomicReference<String> request = new AtomicReference<>();
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/confirm", exchange -> {
			request.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
			byte[] response = "{\"confirmationCode\":\"provider-123\",\"availabilityStatus\":\"UNAVAILABLE\"}".getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(200, response.length);
			exchange.getResponseBody().write(response);
			exchange.close();
		});
		server.start();
		try {
			var adapter = new HttpCentralAuthorityAdapter("http://127.0.0.1:" + server.getAddress().getPort() + "/confirm");
			Operation operation = new Operation();
			operation.setOperationCode("TEST-OP");
			operation.setRequestedBloodTypeCode("O_NEG");
			operation.setRequiredUnits(2);
			var result = adapter.confirm(operation);
			assertThat(result.getConfirmationCode()).isEqualTo("provider-123");
			assertThat(result.getAvailabilityStatus()).isEqualTo("UNAVAILABLE");
			assertThat(request.get()).contains("TEST-OP", "O_NEG", "2");
		} finally { server.stop(0); }
	}

	@Test
	void rejectsInvalidProviderResponsesAndUnreachableService() throws Exception {
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/confirm", exchange -> {
			byte[] response = "{\"confirmationCode\":\"\",\"availabilityStatus\":\"AVAILABLE\"}".getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(200, response.length);
			exchange.getResponseBody().write(response);
			exchange.close();
		});
		server.start();
		String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/confirm";
		Operation operation = new Operation();
		operation.setOperationCode("TEST-OP");
		operation.setRequestedBloodTypeCode("O_NEG");
		operation.setRequiredUnits(1);
		try {
			assertThatThrownBy(() -> new HttpCentralAuthorityAdapter(url).confirm(operation)).isInstanceOf(CentralAuthorityUnavailableException.class);
		} finally { server.stop(0); }
		assertThatThrownBy(() -> new HttpCentralAuthorityAdapter(url).confirm(operation)).isInstanceOf(CentralAuthorityUnavailableException.class);
	}
}
