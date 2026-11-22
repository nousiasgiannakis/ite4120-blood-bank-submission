package ee.taltech.ite4120.bloodbank.central;

import com.fasterxml.jackson.databind.ObjectMapper;
import ee.taltech.ite4120.bloodbank.model.Operation;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Set;

public class HttpCentralAuthorityAdapter implements CentralAuthorityAdapter {
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
	private final ObjectMapper json = new ObjectMapper();
	private final URI url;

	public HttpCentralAuthorityAdapter(String url) {
		this.url = URI.create(url);
	}

	public record Request(String operationCode, String bloodTypeCode, int requiredUnits) {}
	public record Response(String confirmationCode, String availabilityStatus) {}

	@Override
	public CentralConfirmation confirm(Operation operation) {
		try {
			String body = json.writeValueAsString(new Request(operation.getOperationCode(), operation.getRequestedBloodTypeCode(), operation.getRequiredUnits()));
			HttpRequest request = HttpRequest.newBuilder(url).timeout(Duration.ofSeconds(10))
					.header("Content-Type", "application/json").header("Accept", "application/json")
					.POST(HttpRequest.BodyPublishers.ofString(body)).build();
			HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() != 200) throw new CentralAuthorityUnavailableException("Central authority returned HTTP " + response.statusCode());
			Response wire = json.readValue(response.body(), Response.class);
			if (wire == null || wire.confirmationCode() == null || wire.confirmationCode().isBlank()
					|| wire.availabilityStatus() == null || !Set.of("AVAILABLE", "UNAVAILABLE").contains(wire.availabilityStatus())) {
				throw new CentralAuthorityUnavailableException("Central authority returned an invalid response");
			}
			return new CentralConfirmation(wire.confirmationCode(), wire.availabilityStatus());
		} catch (IOException e) {
			throw new CentralAuthorityUnavailableException("Central authority could not be reached or returned invalid data");
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new CentralAuthorityUnavailableException("Central authority request was interrupted");
		}
	}
}
