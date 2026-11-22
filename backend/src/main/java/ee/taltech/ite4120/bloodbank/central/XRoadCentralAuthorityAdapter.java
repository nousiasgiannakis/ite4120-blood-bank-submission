package ee.taltech.ite4120.bloodbank.central;

import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlRootElement;
import ee.taltech.ite4120.bloodbank.model.Operation;
import java.net.URI;
import java.time.Duration;
import java.util.Set;
import org.helex.forge.xroad.XRoadClient;
import org.helex.forge.xroad.XRoadClientConfig;
import org.helex.forge.xroad.XRoadClientId;
import org.helex.forge.xroad.XRoadException;
import org.helex.forge.xroad.XRoadServiceId;

/** Teaching skeleton: identifiers and XML schema must be replaced with a real provider contract. */
public class XRoadCentralAuthorityAdapter implements CentralAuthorityAdapter {
	private static final String NS = "urn:ite4120:bloodbank:demo";
	private final String securityServerUrl;

	public XRoadCentralAuthorityAdapter(String securityServerUrl) {
		this.securityServerUrl = securityServerUrl;
	}

	@JacksonXmlRootElement(localName = "bloodAvailability", namespace = NS)
	public record Request(@JacksonXmlProperty(localName = "operationCode", namespace = NS) String operationCode,
			@JacksonXmlProperty(localName = "bloodTypeCode", namespace = NS) String bloodTypeCode,
			@JacksonXmlProperty(localName = "requiredUnits", namespace = NS) int requiredUnits) {}

	@JacksonXmlRootElement(localName = "bloodAvailabilityResponse", namespace = NS)
	public record Response(@JacksonXmlProperty(localName = "confirmationCode", namespace = NS) String confirmationCode,
			@JacksonXmlProperty(localName = "availabilityStatus", namespace = NS) String availabilityStatus) {}

	@Override
	public CentralConfirmation confirm(Operation operation) {
		if (securityServerUrl == null || securityServerUrl.isBlank()) {
			throw new CentralAuthorityUnavailableException("X-Road security server is not configured");
		}
		try {
			var clientId = new XRoadClientId("ee-test", "EDU", "taltech", "ite4120");
			var client = new XRoadClient(new XRoadClientConfig(URI.create(securityServerUrl), clientId,
					"ITE4120", Duration.ofSeconds(5)));
			var service = new XRoadServiceId("ee-test", "GOV", "demo", "bloodbank", "bloodAvailability", "v1");
			Response wire = client.send(service, new Request(operation.getOperationCode(),
					operation.getRequestedBloodTypeCode(), operation.getRequiredUnits()), Response.class).body();
			if (wire == null || wire.confirmationCode() == null || wire.confirmationCode().isBlank()
					|| wire.availabilityStatus() == null || !Set.of("AVAILABLE", "UNAVAILABLE").contains(wire.availabilityStatus())) {
				throw new CentralAuthorityUnavailableException("X-Road central authority returned an invalid response");
			}
			return new CentralConfirmation(wire.confirmationCode(), wire.availabilityStatus());
		} catch (XRoadException | IllegalArgumentException e) {
			throw new CentralAuthorityUnavailableException("X-Road central authority call failed: " + e.getMessage());
		}
	}
}
